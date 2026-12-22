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
import androidx.compose.ui.draw.alpha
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
import online.tvtime.app.data.BADGES
import online.tvtime.app.data.Backend
import online.tvtime.app.data.badgeEmoji
import online.tvtime.app.data.CalendarEntry
import online.tvtime.app.data.ProfileRepo
import online.tvtime.app.data.Stats
import online.tvtime.app.ui.ProfileViewModel
import online.tvtime.app.ui.TttColors

/** TV profile: stats and sign out. Settings and account management stay on the phone / website. */
@Composable
fun TvProfile(vm: ProfileViewModel, email: String?, onOpen: (String, Int) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    LazyColumn(
        Modifier.fillMaxSize().background(TttColors.Bg),
        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item {
            Row {
                Column(Modifier.weight(1f)) {
                    Text(s.name, fontSize = 34.sp, fontWeight = FontWeight.Black, color = TttColors.Text)
                    email?.let { Text(it, color = TttColors.Muted, fontSize = 16.sp) }
                }
                OutlinedButton(onClick = vm::signOut, modifier = Modifier.focusRequester(focus)) { Text("Sign out") }
            }
        }
        item {
            val st = s.stats
            if (st == null) Text(if (s.loading) "Loading…" else "Couldn't load stats", color = TttColors.Muted)
            else Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                TvStat("📺 TV time", span(st.tvTime))
                TvStat("📋 Episodes", "%,d".format(st.episodes))
                TvStat("🎬 Movie time", span(st.movieTime))
                TvStat("🎥 Movies", "%,d".format(st.movies))
            }
        }
        s.insights?.let { i ->
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    TvStat("${if (i.streak.current > 0) "🔥" else "🕯️"} Watch streak", "${i.streak.current} d", "Best: ${i.streak.longest} days")
                    Column(Modifier.width(460.dp).clip(RoundedCornerShape(12.dp)).background(TttColors.Card).padding(20.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("Your ${i.recap.year} so far", color = TttColors.Muted, fontSize = 16.sp, modifier = Modifier.padding(end = 10.dp))
                            TvPlusChip()
                        }
                        Text("${i.recap.episodes} eps · ${i.recap.movies} movies", color = TttColors.Yellow, fontSize = 30.sp, fontWeight = FontWeight.Black)
                        Text("${i.recap.hours} hours" + if (i.recap.topShows.isNotEmpty()) " · Top: ${i.recap.topShows.joinToString(", ")}" else "", color = TttColors.Muted, fontSize = 14.sp, maxLines = 2)
                    }
                }
            }
            item {
                TvSection("Badges") {
                    val earned = i.badges.map { it.name }.toSet()
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(i.badges, key = { "e_${it.name}" }) { b -> TvBadge(badgeEmoji(b.name), b.name, true) }
                        items(BADGES.filter { it.name !in earned }, key = { "l_${it.name}" }) { b -> TvBadge(b.emoji, b.name, false) }
                    }
                }
            }
        }
        if (s.favourites.isNotEmpty()) item { TvSection("Favourites") { TvPosterRow(s.favourites, onOpen) } }
        if (s.reviews.isNotEmpty()) item { TvSection("My reviews") { TvPosterRow(s.reviews, onOpen) } }
        item {
            Text(
                "Notifications, email alerts and account settings are in the TTT phone app or at tvtime.online/profile.",
                color = TttColors.Muted, fontSize = 16.sp,
            )
        }
        item { Text("TTT ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = TttColors.Muted, fontSize = 14.sp) }
    }
}

@Composable
private fun TvBadge(emoji: String, name: String, earned: Boolean) {
    // A Card so the remote can scroll along the row; nothing happens on click.
    androidx.tv.material3.Card(onClick = {}, modifier = Modifier.width(150.dp)) {
        Column(Modifier.padding(14.dp).alpha(if (earned) 1f else 0.45f)) {
            Text(emoji, fontSize = 30.sp)
            Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, color = TttColors.Text)
            Text(if (earned) "Earned" else "Locked", fontSize = 12.sp, color = TttColors.Muted)
        }
    }
}

@Composable
private fun TvPosterRow(list: List<online.tvtime.app.data.SavedTitle>, onOpen: (String, Int) -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
        items(list, key = { "${it.mediaType}_${it.tmdbId}" }) { t ->
            Column(Modifier.width(140.dp)) {
                androidx.tv.material3.Card(onClick = { onOpen(t.mediaType, t.tmdbId) }, modifier = Modifier.width(140.dp).aspectRatio(2f / 3f)) {
                    AsyncImage(Backend.image(t.posterPath, "w342"), t.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Text(t.name, Modifier.padding(top = 6.dp), fontSize = 14.sp, maxLines = 1, color = TttColors.Text)
                t.rating?.takeIf { it > 0 }?.let { Text("★ %.1f".format(it), fontSize = 13.sp, color = TttColors.Yellow) }
            }
        }
    }
}

private fun span(s: Stats.Span) = "${s.months}mo ${s.days}d ${s.hours}h"

@Composable
private fun TvStat(label: String, value: String, sub: String? = null) {
    Column(Modifier.width(220.dp).clip(RoundedCornerShape(12.dp)).background(TttColors.Card).padding(20.dp)) {
        Text(label, color = TttColors.Muted, fontSize = 16.sp)
        Text(value, color = TttColors.Yellow, fontSize = 30.sp, fontWeight = FontWeight.Black)
        sub?.let { Text(it, color = TttColors.Muted, fontSize = 13.sp) }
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
