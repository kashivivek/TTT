package online.tvtime.app.ui.phone

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import online.tvtime.app.BuildConfig
import online.tvtime.app.data.Backend
import online.tvtime.app.data.CalendarEntry
import online.tvtime.app.data.ProfileRepo
import online.tvtime.app.data.Push
import online.tvtime.app.data.Stats
import online.tvtime.app.ui.ProfileViewModel
import online.tvtime.app.ui.TttColors

fun openWeb(context: Context, path: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${Backend.SITE_URL}$path"))) }
}

@Composable
fun PhoneProfile(vm: ProfileViewModel, email: String?, onOpen: (String, Int) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setPushAlerts(true) else vm.permissionDenied()
    }
    LaunchedEffect(s.message) {
        s.message?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }

    Scaffold(
        containerColor = TttColors.Bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        PullToRefreshBox(isRefreshing = false, onRefresh = vm::load, modifier = Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(56.dp).clip(CircleShape).background(TttColors.Yellow),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(s.name.take(1).uppercase(), color = Color.Black, fontWeight = FontWeight.Black, fontSize = 24.sp)
                        }
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(s.name, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            email?.let { Text(it, color = TttColors.Muted, fontSize = 13.sp) }
                        }
                    }
                }
                item { SectionTitle("Stats") }
                item {
                    val st = s.stats
                    if (st == null) {
                        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                            if (s.loading) CircularProgressIndicator(color = TttColors.Yellow)
                            else Text("Couldn't load stats", color = TttColors.Muted)
                        }
                    } else StatsGrid(st)
                }
                s.insights?.let { ins ->
                    item { Spacer(Modifier.height(12.dp)) }
                    item { InsightsCards(ins) { vm.recapShare()?.let { (text, url) -> shareRecap(context, text, url) } } }
                    item { SectionTitle("Badges") }
                    item { BadgesRow(ins) }
                }
                if (s.favourites.isNotEmpty()) {
                    item { SectionTitle("Favourites") }
                    item { SavedRow(s.favourites, onOpen) }
                }
                if (s.reviews.isNotEmpty()) {
                    item { SectionTitle("My reviews") }
                    item { SavedRow(s.reviews, onOpen) }
                }
                if (s.history.isNotEmpty()) {
                    item { SectionTitle("Recently watched") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(s.history, key = { "${it.mediaType}_${it.tmdbId}" }) { h ->
                                Column(Modifier.width(100.dp).clickable { onOpen(h.mediaType, h.tmdbId) }) {
                                    AsyncImage(
                                        model = Backend.image(h.posterPath, "w342"),
                                        contentDescription = h.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(TttColors.Card),
                                    )
                                    Text(h.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                        }
                    }
                }
                item { SectionTitle("New episode alerts") }
                item {
                    if (s.pushAvailable) {
                        ToggleRow("Push notifications", "Alerts on this phone", s.pushAlerts, !s.busy) { on ->
                            when {
                                !on -> vm.setPushAlerts(false)
                                Build.VERSION.SDK_INT >= 33 && !Push.hasPermission(context) ->
                                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                else -> vm.setPushAlerts(true)
                            }
                        }
                    }
                    if (s.pushAvailable && s.pushAlerts) {
                        androidx.compose.material3.TextButton(onClick = vm::sendTestPush, enabled = !s.busy, modifier = Modifier.padding(start = 8.dp)) {
                            Text("Send test notification", color = TttColors.Yellow)
                        }
                    }
                    ToggleRow("Email digest", "One email on days your shows air", s.emailAlerts, !s.busy) { vm.setEmailAlerts(it) }
                }
                item { SectionTitle("More") }
                item {
                    LinkRow("Send feedback") { openWeb(context, "/contact") }
                    LinkRow("Privacy policy") { openWeb(context, "/privacy") }
                    LinkRow("Terms") { openWeb(context, "/terms") }
                    LinkRow("Delete account") { openWeb(context, "/account-deletion") }
                    OutlinedButton(onClick = vm::signOut, modifier = Modifier.padding(16.dp).fillMaxWidth()) { Text("Sign out") }
                    Text(
                        "TTT ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        color = TttColors.Muted, fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp))
}

@Composable
private fun StatsGrid(st: Stats) {
    Column(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp)).background(TttColors.Card)) {
        Row {
            StatBox("📺 TV time", Modifier.weight(1f)) { SpanText(st.tvTime) }
            StatBox("📋 Episodes", Modifier.weight(1f)) { Big("%,d".format(st.episodes)) }
        }
        HorizontalDivider(color = TttColors.Bg)
        Row {
            StatBox("🎬 Movie time", Modifier.weight(1f)) { SpanText(st.movieTime) }
            StatBox("🎥 Movies", Modifier.weight(1f)) { Big("%,d".format(st.movies)) }
        }
    }
}

@Composable
private fun StatBox(label: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.padding(14.dp)) {
        Text(label, color = TttColors.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun Big(text: String) = Text(text, fontWeight = FontWeight.Black, fontSize = 24.sp, color = TttColors.Yellow)

@Composable
private fun SpanText(span: Stats.Span) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(span.months to "MO", span.days to "D", span.hours to "H").forEach { (n, unit) ->
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$n", fontWeight = FontWeight.Black, fontSize = 22.sp, color = TttColors.Yellow)
                Text(unit, fontSize = 11.sp, color = TttColors.Muted, modifier = Modifier.padding(start = 2.dp, bottom = 3.dp))
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TttColors.Muted, fontSize = 13.sp)
        }
        Switch(
            checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = TttColors.Yellow, checkedThumbColor = Color.Black),
        )
    }
}

@Composable
private fun LinkRow(title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = TttColors.Muted, modifier = Modifier.size(18.dp))
    }
}

/** Upcoming tab: same sections as the web calendar. */
@Composable
fun PhoneUpcoming(vm: ProfileViewModel, onOpen: (String, Int) -> Unit) {
    val c by vm.calendar.collectAsStateWithLifecycle()
    PullToRefreshBox(isRefreshing = c.loading && c.data != null, onRefresh = vm::loadCalendar, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(16.dp)) {
                    Text("Upcoming", fontWeight = FontWeight.Black, fontSize = 26.sp)
                    Text("New episodes from shows you track", color = TttColors.Muted, fontSize = 14.sp)
                }
            }
            val d = c.data
            when {
                d == null && c.loading -> item {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = TttColors.Yellow) }
                }
                d == null -> item { Text(c.error.orEmpty(), color = TttColors.Muted, modifier = Modifier.padding(16.dp)) }
                d.tracked == 0 -> item { Text("Track shows to see their new episodes here.", color = TttColors.Muted, modifier = Modifier.padding(16.dp)) }
                else -> {
                    if (d.upcoming.isEmpty()) item {
                        Text("Nothing airing in the next 60 days.", color = TttColors.Muted, modifier = Modifier.padding(16.dp))
                    }
                    d.upcoming.groupBy { it.episode.airDate.orEmpty() }.forEach { (day, entries) ->
                        item(key = "day_$day") { DayHeader(ProfileRepo.formatDay(day)) }
                        items(entries, key = { "up_${it.tmdbId}_${it.episode.season}_${it.episode.episode}" }) { EpisodeRow(it, onOpen) }
                    }
                    if (d.recent.isNotEmpty()) {
                        item { DayHeader("Recently aired") }
                        items(d.recent, key = { "past_${it.tmdbId}_${it.episode.season}_${it.episode.episode}" }) { EpisodeRow(it, onOpen) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(text: String) {
    Text(text, color = TttColors.Yellow, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 8.dp))
}

@Composable
private fun EpisodeRow(e: CalendarEntry, onOpen: (String, Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onOpen("tv", e.tmdbId) }.padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = Backend.image(e.backdrop, "w300"),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(TttColors.Card),
        )
        Column(Modifier.padding(start = 12.dp)) {
            Text(e.showName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "S${e.episode.season} E${e.episode.episode}" + e.episode.name.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                color = TttColors.Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
