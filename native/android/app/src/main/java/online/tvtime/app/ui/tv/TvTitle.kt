package online.tvtime.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import online.tvtime.app.data.Backend
import online.tvtime.app.data.EpKey
import online.tvtime.app.data.Progress
import online.tvtime.app.data.Streaming
import online.tvtime.app.ui.TitleState
import online.tvtime.app.ui.TitleViewModel
import online.tvtime.app.ui.TttColors

@Composable
fun TvTitle(vm: TitleViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val firstButton = remember { FocusRequester() }
    var confirmUntrack by remember { mutableStateOf(false) }
    var pickCountry by remember { mutableStateOf(false) }
    val loaded = s.show != null || s.movie != null

    LaunchedEffect(loaded) { if (loaded) runCatching { firstButton.requestFocus() } }
    LaunchedEffect(s.message) { if (s.message != null) { delay(3500); vm.dismissMessage() } }

    Box(Modifier.fillMaxSize().background(TttColors.Bg)) {
        if (!loaded) {
            Text(s.error ?: "Loading…", Modifier.align(Alignment.Center), color = TttColors.Muted, fontSize = 20.sp)
            if (s.error != null) Button(onClick = { vm.load() }, Modifier.align(Alignment.Center).padding(top = 90.dp)) { Text("Try again") }
            return@Box
        }

        // Backdrop on the right, fading into the background behind the text.
        AsyncImage(
            model = Backend.image(s.backdrop, "w1280"), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth(0.7f).height(480.dp).align(Alignment.TopEnd),
        )
        Box(Modifier.fillMaxWidth().height(480.dp).background(Brush.horizontalGradient(0.3f to TttColors.Bg, 0.75f to Color.Transparent)))
        Box(Modifier.fillMaxWidth().height(480.dp).background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to TttColors.Bg)))

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 56.dp, end = 56.dp, top = 48.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            item { Hero(s, vm, firstButton, onUntrack = { confirmUntrack = true }) }

            if (s.providerList.isNotEmpty()) item {
                TvSection("Where to watch") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                        item { TvCountryButton(s) { pickCountry = true } }
                        items(s.providerList, key = { it.second.id }) { (tier, p) ->
                            Button(onClick = { Streaming.open(context, p.name, s.title, s.links, s.providers?.link, tv = true) }) {
                                AsyncImage(Backend.image(p.logoPath, "w92"), null, Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)))
                                Spacer(Modifier.width(10.dp))
                                Text("${p.name} · $tier")
                            }
                        }
                    }
                }
            }

            s.show?.let { show ->
                item {
                    TvSection("Episodes") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                            items(show.mainSeasons, key = { it.number }) { season ->
                                val label = "${season.name.ifBlank { "Season ${season.number}" }}  ${s.watchedIn(season.number)}/${season.episodeCount}"
                                if (s.expandedSeason == season.number) Button(onClick = {}) { Text(label) }
                                else OutlinedButton(onClick = { vm.toggleSeason(season.number) }) { Text(label) }
                            }
                        }
                    }
                }
                s.expandedSeason?.let { seasonNo ->
                    val season = show.mainSeasons.firstOrNull { it.number == seasonNo }
                    if (season != null) item {
                        val done = s.seasonDone(seasonNo, season.episodeCount)
                        OutlinedButton(onClick = { vm.toggleSeasonWatched(seasonNo) }, enabled = !s.busy) {
                            Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (done) "Mark season $seasonNo unwatched" else "Mark season $seasonNo watched")
                        }
                    }
                    val eps = s.episodes[seasonNo]
                    if (eps == null) item { Text("Loading episodes…", color = TttColors.Muted) }
                    else items(eps, key = { "ep-$seasonNo-${it.number}" }) { ep ->
                        val watched = EpKey(seasonNo, ep.number) in s.watched
                        val aired = Progress.isAired(ep)
                        ListItem(
                            selected = false,
                            onClick = { vm.tapEpisode(seasonNo, ep) },
                            enabled = !s.busy && (aired || watched),
                            headlineContent = { Text("${ep.number}. ${ep.name.ifBlank { "Episode ${ep.number}" }}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                Text(ep.airDate?.let { if (aired) it else "Airs $it" } ?: "Date not announced", color = TttColors.Muted)
                            },
                            trailingContent = {
                                Box(
                                    Modifier.size(34.dp).clip(CircleShape).background(if (watched) TttColors.Yellow else Color.White.copy(alpha = 0.1f)),
                                    contentAlignment = Alignment.Center,
                                ) { Icon(Icons.Default.Check, if (watched) "Watched" else "Not watched", Modifier.size(20.dp), tint = if (watched) Color.Black else TttColors.Muted) }
                            },
                        )
                    }
                }
            }

            if (s.cast.isNotEmpty()) item {
                TvSection("Cast") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(s.cast, key = { it.id }) { c ->
                            Column(Modifier.width(120.dp)) {
                                Card(onClick = {}, modifier = Modifier.size(120.dp, 160.dp)) {
                                    AsyncImage(Backend.image(c.profilePath, "w185"), c.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                }
                                Text(c.name, Modifier.padding(top = 6.dp), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                c.character?.let { Text(it, color = TttColors.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                }
            }

            item { TvRatingSection(s, vm) }
            item { TvCommunitySection(s, vm) }
        }

        s.message?.let {
            Text(
                it, Modifier.align(Alignment.BottomCenter).padding(32.dp).clip(RoundedCornerShape(12.dp)).background(TttColors.CardHigh).padding(16.dp),
                color = TttColors.Text,
            )
        }
    }

    if (confirmUntrack) {
        AlertDialog(
            onDismissRequest = { confirmUntrack = false },
            title = { androidx.compose.material3.Text("Stop tracking ${s.title}?") },
            text = { androidx.compose.material3.Text("Your watch history is kept.") },
            confirmButton = { TextButton(onClick = { confirmUntrack = false; vm.toggleTracked() }) { androidx.compose.material3.Text("Stop tracking") } },
            dismissButton = { TextButton(onClick = { confirmUntrack = false }) { androidx.compose.material3.Text("Cancel") } },
        )
    }
    if (pickCountry) TvCountryDialog(vm, s.country) { pickCountry = false }
    s.emotionPrompt?.let { TvEmotionDialog { e -> vm.answerEmotion(e) } }
    s.earlierPrompt?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.answerEarlier(null) },
            title = { androidx.compose.material3.Text("Mark earlier episodes too?") },
            text = { androidx.compose.material3.Text("You haven't watched ${p.earlier.size} earlier episode${if (p.earlier.size == 1) "" else "s"} of season ${p.season}.") },
            confirmButton = { TextButton(onClick = { vm.answerEarlier(true) }) { androidx.compose.material3.Text("Mark all ${p.earlier.size + 1}") } },
            dismissButton = { TextButton(onClick = { vm.answerEarlier(false) }) { androidx.compose.material3.Text("Just this one") } },
        )
    }
}

@Composable
private fun Hero(s: TitleState, vm: TitleViewModel, firstButton: FocusRequester, onUntrack: () -> Unit) {
    Column(Modifier.fillMaxWidth(0.55f).padding(top = 60.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(s.title, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val meta = listOfNotNull(
            s.year.ifBlank { null },
            s.show?.let { "${it.mainSeasons.size} season${if (it.mainSeasons.size == 1) "" else "s"}" },
            s.movie?.runtime?.takeIf { it > 0 }?.let { "${it / 60}h ${it % 60}m" },
            s.genres.ifBlank { null },
        ).joinToString(" · ")
        if (meta.isNotEmpty()) Text(meta, color = TttColors.Muted, fontSize = 16.sp)
        if (s.overview.isNotBlank()) Text(s.overview, color = TttColors.Text, fontSize = 16.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)

        if (s.show != null && s.tracked && s.nextUp != null) {
            Text(
                "Up next: S${s.nextUp.season} E${s.nextUp.episode}" + (s.nextUpTitle?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                color = TttColors.Yellow, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 8.dp)) {
            val first = Modifier.focusRequester(firstButton)
            when {
                s.show != null && s.tracked && s.nextUp != null -> {
                    Button(onClick = { vm.markNextUp() }, first, enabled = !s.busy) {
                        Icon(Icons.Default.Check, null); Spacer(Modifier.width(8.dp)); Text("Watched S${s.nextUp.season} E${s.nextUp.episode}")
                    }
                    OutlinedButton(onClick = onUntrack, enabled = !s.busy) { Text("Tracking") }
                }
                s.tracked -> OutlinedButton(onClick = onUntrack, first, enabled = !s.busy) {
                    Icon(Icons.Default.Check, null); Spacer(Modifier.width(8.dp)); Text(if (s.show != null) "Tracking" else "In my movies")
                }
                else -> Button(onClick = { vm.toggleTracked() }, first, enabled = !s.busy) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text(if (s.show != null) "Track show" else "Add to watchlist")
                }
            }
            if (s.movie != null) {
                if (s.movieWatched) OutlinedButton(onClick = { vm.toggleMovieWatched() }, enabled = !s.busy) {
                    Icon(Icons.Default.Check, null); Spacer(Modifier.width(8.dp)); Text("Watched")
                } else Button(onClick = { vm.toggleMovieWatched() }, enabled = !s.busy) { Text("Mark as watched") }
            }
            OutlinedButton(onClick = { vm.toggleFavourite() }, enabled = !s.busy) { Text(if (s.favourite) "❤️ Favourite" else "🤍 Favourite") }
        }
    }
}

@Composable
internal fun TvSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TttColors.Text)
        content()
    }
}
