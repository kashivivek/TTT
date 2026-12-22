package online.tvtime.app.ui.phone

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import online.tvtime.app.data.Backend
import online.tvtime.app.data.Countries
import online.tvtime.app.data.EpKey
import online.tvtime.app.data.Episode
import online.tvtime.app.data.Progress
import online.tvtime.app.data.Streaming
import online.tvtime.app.ui.TitleState
import online.tvtime.app.ui.TitleViewModel
import online.tvtime.app.ui.TttColors

@Composable
fun PhoneTitle(vm: TitleViewModel, onBack: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var confirmUntrack by remember { mutableStateOf(false) }
    var pickCountry by remember { mutableStateOf(false) }

    LaunchedEffect(s.message) {
        s.message?.let { snackbar.showSnackbar(it); vm.dismissMessage() }
    }

    Box(Modifier.fillMaxSize().background(TttColors.Bg)) {
        when {
            s.loading && s.show == null && s.movie == null ->
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = TttColors.Yellow)
            s.error != null && s.show == null && s.movie == null ->
                Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(s.error!!, color = TttColors.Muted)
                    TextButton(onClick = { vm.load() }) { Text("Try again", color = TttColors.Yellow) }
                }
            else -> TitleContent(s, vm, onUntrack = { confirmUntrack = true }, onCountry = { pickCountry = true }, onProvider = { name ->
                Streaming.open(context, name, s.title, s.links, s.providers?.link, tv = false)
            })
        }

        // Keeps the status bar and back button readable over scrolled content.
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(TttColors.Bg.copy(alpha = 0.85f)))

        IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(8.dp),
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color(0x99000000)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    if (confirmUntrack) {
        AlertDialog(
            onDismissRequest = { confirmUntrack = false },
            title = { Text("Stop tracking ${s.title}?") },
            text = { Text("Your watch history is kept.") },
            confirmButton = { TextButton(onClick = { confirmUntrack = false; vm.toggleTracked() }) { Text("Stop tracking") } },
            dismissButton = { TextButton(onClick = { confirmUntrack = false }) { Text("Cancel") } },
        )
    }

    if (pickCountry) CountryPicker(vm.countryCodes, s.country, onPick = { vm.chooseCountry(it) }, onClose = { pickCountry = false })
    s.emotionPrompt?.let { EmotionSheet { e -> vm.answerEmotion(e) } }

    s.earlierPrompt?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.answerEarlier(null) },
            title = { Text("Mark earlier episodes too?") },
            text = { Text("You haven't watched ${p.earlier.size} earlier episode${if (p.earlier.size == 1) "" else "s"} of season ${p.season}.") },
            confirmButton = { TextButton(onClick = { vm.answerEarlier(true) }) { Text("Mark all ${p.earlier.size + 1}") } },
            dismissButton = { TextButton(onClick = { vm.answerEarlier(false) }) { Text("Just this one") } },
        )
    }
}

@Composable
private fun TitleContent(s: TitleState, vm: TitleViewModel, onUntrack: () -> Unit, onCountry: () -> Unit, onProvider: (String) -> Unit) {
    val isShow = s.show != null
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { Header(s) }

        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (s.tracked) {
                    OutlinedButton(onClick = onUntrack, enabled = !s.busy) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = TttColors.Yellow)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isShow) "Tracking" else "In my movies", color = TttColors.Yellow)
                    }
                } else {
                    Button(onClick = { vm.toggleTracked() }, enabled = !s.busy, colors = yellowButton()) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isShow) "Track show" else "Add to watchlist", fontWeight = FontWeight.Bold)
                    }
                }
                if (!isShow) {
                    if (s.movieWatched) {
                        OutlinedButton(onClick = { vm.toggleMovieWatched() }, enabled = !s.busy) {
                            Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = TttColors.Yellow)
                            Spacer(Modifier.width(6.dp))
                            Text("Watched", color = TttColors.Yellow)
                        }
                    } else {
                        Button(onClick = { vm.toggleMovieWatched() }, enabled = !s.busy, colors = yellowButton()) {
                            Text("Mark as watched", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                IconButton(
                    onClick = { vm.toggleFavourite() }, enabled = !s.busy,
                    colors = IconButtonDefaults.iconButtonColors(containerColor = if (s.favourite) Color(0x33EF4444) else TttColors.Card),
                ) { Text(if (s.favourite) "❤️" else "🤍", modifier = Modifier.semantics { contentDescription = if (s.favourite) "Remove from favourites" else "Add to favourites" }) }
            }
        }

        if (isShow && s.tracked && s.nextUp != null) item { NextUpCard(s, s.nextUp, vm) }

        if (s.overview.isNotBlank()) item { Overview(s.overview) }

        if (s.providerList.isNotEmpty()) item {
            Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionTitle("Where to watch") }
                s.country?.let { c ->
                    TextButton(onClick = onCountry, modifier = Modifier.padding(top = 10.dp)) {
                        Text("${Countries.flag(c)} ${Countries.name(c)} ▾", color = TttColors.Text, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(s.providerList, key = { it.second.id }) { (tier, p) ->
                    Column(
                        Modifier.width(76.dp).clip(RoundedCornerShape(10.dp)).clickable { onProvider(p.name) }.padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AsyncImage(
                            model = Backend.image(p.logoPath, "w92"), contentDescription = p.name,
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(TttColors.Card),
                        )
                        Text(p.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        Text(tier, style = MaterialTheme.typography.labelSmall, color = TttColors.Muted)
                    }
                }
            }
            Text("Streaming availability by JustWatch.", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall, color = TttColors.Muted)
        }

        s.show?.let { show ->
            item { SectionTitle("Episodes") }
            show.mainSeasons.forEach { season ->
                item(key = "season-${season.number}") {
                    SeasonRow(
                        name = season.name.ifBlank { "Season ${season.number}" },
                        watched = s.watchedIn(season.number), total = season.episodeCount,
                        done = s.seasonDone(season.number, season.episodeCount),
                        expanded = s.expandedSeason == season.number,
                        busy = s.busy,
                        onToggleExpand = { vm.toggleSeason(season.number) },
                        onToggleWatched = { vm.toggleSeasonWatched(season.number) },
                    )
                }
                if (s.expandedSeason == season.number) {
                    val eps = s.episodes[season.number]
                    if (eps == null) item(key = "loading-${season.number}") {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp), color = TttColors.Yellow)
                    } else items(eps, key = { "ep-${season.number}-${it.number}" }) { ep ->
                        EpisodeRow(ep, EpKey(season.number, ep.number) in s.watched, s.busy) { vm.tapEpisode(season.number, ep) }
                    }
                }
            }
        }

        if (s.cast.isNotEmpty()) item {
            SectionTitle("Cast")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(s.cast, key = { it.id }) { c ->
                    Column(Modifier.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        AsyncImage(
                            model = Backend.image(c.profilePath, "w185"), contentDescription = c.name, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(72.dp).clip(CircleShape).background(TttColors.Card),
                        )
                        Text(c.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        c.character?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = TttColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }

        item { SectionTitle("Your review") }
        item { ReviewSection(s, vm) }
        item { SectionTitle("Community") }
        item { CommunitySection(s, vm, vm.userId) }
    }
}

@Composable
private fun yellowButton() = ButtonDefaults.buttonColors(containerColor = TttColors.Yellow, contentColor = Color.Black)

@Composable
private fun Header(s: TitleState) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f)) {
        AsyncImage(
            model = Backend.image(s.backdrop, "w1280"), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().background(TttColors.Card),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to TttColors.Bg)))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp)) {
            Text(s.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = Color.White)
            val meta = listOfNotNull(
                s.year.ifBlank { null },
                s.show?.let { "${it.mainSeasons.size} season${if (it.mainSeasons.size == 1) "" else "s"}" },
                s.movie?.runtime?.takeIf { it > 0 }?.let { "${it / 60}h ${it % 60}m" },
                s.genres.ifBlank { null },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, color = TttColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2)
        }
    }
}

@Composable
private fun NextUpCard(s: TitleState, next: EpKey, vm: TitleViewModel) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(TttColors.Card).border(1.dp, TttColors.Yellow.copy(alpha = 0.4f), RoundedCornerShape(14.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("UP NEXT", color = TttColors.Yellow, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text("S${next.season} E${next.episode}" + (s.nextUpTitle?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), fontWeight = FontWeight.SemiBold, maxLines = 2)
        }
        Button(onClick = { vm.markNextUp() }, enabled = !s.busy, colors = yellowButton()) {
            Icon(Icons.Default.Check, null, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Watched")
        }
    }
}

@Composable
private fun Overview(text: String) {
    var expanded by remember { mutableStateOf(false) }
    Text(
        text,
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).animateContentSize().clickable { expanded = !expanded },
        style = MaterialTheme.typography.bodyMedium,
        maxLines = if (expanded) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun SeasonRow(
    name: String, watched: Int, total: Int, done: Boolean, expanded: Boolean, busy: Boolean,
    onToggleExpand: () -> Unit, onToggleWatched: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(TttColors.Card)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggleExpand).padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.Bold)
                Text("$watched of $total watched", style = MaterialTheme.typography.bodySmall, color = TttColors.Muted)
            }
            CheckCircle(checked = done, enabled = !busy, label = if (done) "Mark $name unwatched" else "Mark $name watched", onClick = onToggleWatched)
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = TttColors.Muted, modifier = Modifier.padding(start = 4.dp))
        }
        if (total > 0) LinearProgressIndicator(
            progress = { (watched.toFloat() / total).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(3.dp), color = TttColors.Yellow, trackColor = TttColors.CardHigh,
        )
    }
}

@Composable
private fun EpisodeRow(ep: Episode, watched: Boolean, busy: Boolean, onToggle: () -> Unit) {
    val aired = Progress.isAired(ep)
    Row(Modifier.padding(start = 28.dp, end = 24.dp, top = 8.dp, bottom = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${ep.number}. ${ep.name.ifBlank { "Episode ${ep.number}" }}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(
                ep.airDate?.let { if (aired) it else "Airs $it" } ?: "Date not announced",
                style = MaterialTheme.typography.bodySmall, color = TttColors.Muted,
            )
        }
        CheckCircle(
            checked = watched, enabled = !busy && (aired || watched),
            label = when { watched -> "Mark episode ${ep.number} unwatched"; aired -> "Mark episode ${ep.number} watched"; else -> "Not aired yet" },
            onClick = onToggle,
        )
    }
}

@Composable
private fun CheckCircle(checked: Boolean, enabled: Boolean, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Box(
            Modifier.size(30.dp).clip(CircleShape)
                .background(if (checked) TttColors.Yellow else Color.White.copy(alpha = if (enabled) 0.1f else 0.04f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Check, label, Modifier.size(18.dp), tint = if (checked) Color.Black else TttColors.Muted.copy(alpha = if (enabled) 1f else 0.3f))
        }
    }
}
