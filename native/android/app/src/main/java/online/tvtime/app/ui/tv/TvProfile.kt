package online.tvtime.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ListItem
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import online.tvtime.app.BuildConfig
import online.tvtime.app.data.Backend
import online.tvtime.app.data.CalendarEntry
import online.tvtime.app.data.ProfileRepo
import online.tvtime.app.data.Stats
import online.tvtime.app.ui.ProfileViewModel
import online.tvtime.app.ui.TttColors

/** TV profile: stats and sign out. Settings and account management stay on the phone / website. */
@Composable
fun TvProfile(vm: ProfileViewModel, email: String?) {
    val s by vm.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Column(
        Modifier.fillMaxSize().background(TttColors.Bg).padding(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Row {
            Column(Modifier.weight(1f)) {
                Text(s.name, fontSize = 34.sp, fontWeight = FontWeight.Black, color = TttColors.Text)
                email?.let { Text(it, color = TttColors.Muted, fontSize = 16.sp) }
            }
            OutlinedButton(onClick = vm::signOut, modifier = Modifier.focusRequester(focus)) { Text("Sign out") }
        }
        val st = s.stats
        if (st == null) Text(if (s.loading) "Loading…" else "Couldn't load stats", color = TttColors.Muted)
        else Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            TvStat("📺 TV time", span(st.tvTime))
            TvStat("📋 Episodes", "%,d".format(st.episodes))
            TvStat("🎬 Movie time", span(st.movieTime))
            TvStat("🎥 Movies", "%,d".format(st.movies))
        }
        Text(
            "Notifications, email alerts and account settings are in the TTT phone app or at tvtime.online/profile.",
            color = TttColors.Muted, fontSize = 16.sp,
        )
        Text("TTT ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = TttColors.Muted, fontSize = 14.sp)
    }
}

private fun span(s: Stats.Span) = "${s.months}mo ${s.days}d ${s.hours}h"

@Composable
private fun TvStat(label: String, value: String) {
    Column(Modifier.width(220.dp).clip(RoundedCornerShape(12.dp)).background(TttColors.Card).padding(20.dp)) {
        Text(label, color = TttColors.Muted, fontSize = 16.sp)
        Text(value, color = TttColors.Yellow, fontSize = 30.sp, fontWeight = FontWeight.Black)
    }
}

/** Upcoming episodes on TV: one focusable row per episode, grouped by day. */
@Composable
fun TvUpcoming(vm: ProfileViewModel, onOpen: (String, Int) -> Unit) {
    val c by vm.calendar.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize().background(TttColors.Bg),
        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 12.dp)) {
                Text("Upcoming", fontSize = 34.sp, fontWeight = FontWeight.Black, color = TttColors.Text)
                Text("New episodes from shows you track", color = TttColors.Muted, fontSize = 16.sp)
            }
        }
        val d = c.data
        when {
            d == null -> item { Text(if (c.loading) "Loading…" else c.error.orEmpty(), color = TttColors.Muted) }
            d.tracked == 0 -> item { Text("Track shows to see their new episodes here.", color = TttColors.Muted) }
            else -> {
                if (d.upcoming.isEmpty()) item { Text("Nothing airing in the next 60 days.", color = TttColors.Muted) }
                d.upcoming.groupBy { it.episode.airDate.orEmpty() }.forEach { (day, entries) ->
                    item(key = "day_$day") { TvDay(ProfileRepo.formatDay(day)) }
                    items(entries, key = { "up_${it.tmdbId}_${it.episode.season}_${it.episode.episode}" }) { TvEpisodeRow(it, onOpen) }
                }
                if (d.recent.isNotEmpty()) {
                    item { TvDay("Recently aired") }
                    items(d.recent, key = { "past_${it.tmdbId}_${it.episode.season}_${it.episode.episode}" }) { TvEpisodeRow(it, onOpen) }
                }
            }
        }
    }
}

@Composable
private fun TvDay(text: String) {
    Text(text, color = TttColors.Yellow, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

@Composable
private fun TvEpisodeRow(e: CalendarEntry, onOpen: (String, Int) -> Unit) {
    ListItem(
        selected = false,
        onClick = { onOpen("tv", e.tmdbId) },
        headlineContent = { Text(e.showName, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
        supportingContent = {
            Text("S${e.episode.season} E${e.episode.episode}" + e.episode.name.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
        },
        leadingContent = {
            Box(Modifier.width(160.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(TttColors.Card)) {
                AsyncImage(model = Backend.image(e.backdrop, "w300"), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        },
    )
}
