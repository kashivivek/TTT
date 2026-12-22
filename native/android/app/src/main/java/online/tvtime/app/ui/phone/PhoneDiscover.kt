package online.tvtime.app.ui.phone

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import online.tvtime.app.data.Backend
import online.tvtime.app.data.TmdbItem
import online.tvtime.app.ui.ExploreViewModel
import online.tvtime.app.ui.TttColors

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = TttColors.Yellow, cursorColor = TttColors.Yellow,
    unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
)

@Composable
fun PhoneSearch(vm: ExploreViewModel, onOpen: (String, Int) -> Unit) {
    val s by vm.search.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (s.query.isEmpty()) focus.requestFocus() }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        OutlinedTextField(
            value = s.query, onValueChange = vm::setQuery,
            modifier = Modifier.fillMaxWidth().padding(16.dp).focusRequester(focus),
            placeholder = { Text("Search shows and movies") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (s.query.isNotEmpty()) IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Default.Clear, "Clear") } },
            singleLine = true, shape = RoundedCornerShape(28.dp), colors = fieldColors(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        )
        when {
            s.loading && s.results.isEmpty() -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator(color = TttColors.Yellow) }
            s.error != null -> Text(s.error!!, Modifier.padding(16.dp), color = TttColors.Muted)
            s.query.isNotBlank() && !s.loading && s.results.isEmpty() -> Text("No shows or movies found.", Modifier.padding(16.dp), color = TttColors.Muted)
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(s.results, key = { "${it.mediaType}-${it.id}" }) { item ->
                Row(
                    Modifier.fillMaxWidth().clickable { keyboard?.hide(); onOpen(item.mediaType ?: "tv", item.id) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = Backend.image(item.posterPath, "w154"), contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.width(54.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp)).background(TttColors.Card),
                    )
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(item.displayName, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(if (item.mediaType == "movie") "Movie" else "TV show", item.year.ifBlank { null }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = TttColors.Muted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PhoneExplore(vm: ExploreViewModel, onOpen: (String, Int) -> Unit, onTrivia: () -> Unit) {
    val s by vm.explore.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val items = s.results.ifEmpty { s.trending }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Explore", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        }
        // Trivia Party: join a game from the phone (the TV app or tvtime.online/party hosts).
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(TttColors.Card)
                    .border(1.dp, TttColors.Yellow.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
                    .clickable(onClick = onTrivia)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("🎮", style = MaterialTheme.typography.headlineMedium)
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Trivia Party", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        PlusChip(compact = true)
                    }
                    Text("Join a movie and TV quiz on the TV with the room code.", style = MaterialTheme.typography.bodySmall, color = TttColors.Muted)
                }
                Text("→", color = TttColors.Yellow)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(TttColors.Card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, null, tint = TttColors.Yellow, modifier = Modifier.size(20.dp))
                    Text("TTT Suggestions", Modifier.padding(start = 8.dp, end = 8.dp), fontWeight = FontWeight.Bold)
                    PlusChip()
                }
                Text("Ask for a mood, genre or vibe.", style = MaterialTheme.typography.bodySmall, color = TttColors.Muted)
                OutlinedTextField(
                    value = s.prompt, onValueChange = vm::setPrompt, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Something scary and binge-worthy…") },
                    minLines = 2, maxLines = 4, shape = RoundedCornerShape(16.dp), colors = fieldColors(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { keyboard?.hide(); vm.askAi() }),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { keyboard?.hide(); vm.askAi() }, enabled = s.prompt.isNotBlank() && !s.loading,
                        colors = ButtonDefaults.buttonColors(containerColor = TttColors.Yellow, contentColor = Color.Black),
                    ) { Text("Get suggestions", fontWeight = FontWeight.Bold) }
                    OutlinedButton(onClick = { keyboard?.hide(); vm.suggestForMe() }, enabled = !s.loading) {
                        Text("✨ For me", color = TttColors.Text)
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.heading, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (s.results.isNotEmpty()) Text("Show trending", Modifier.clickable { vm.showTrending() }.padding(4.dp), color = TttColors.Yellow, style = MaterialTheme.typography.labelLarge)
                }
                if (s.loading) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = TttColors.Yellow, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Finding suggestions…", color = TttColors.Muted)
                }
                s.error?.let { Text(it, Modifier.padding(top = 6.dp), color = TttColors.Muted, style = MaterialTheme.typography.bodySmall) }
            }
        }
        items(items, key = { "${it.mediaType}-${it.id}" }) { item -> PosterTile(item) { onOpen(item.mediaType ?: "tv", item.id) } }
    }
}

@Composable
private fun PosterTile(item: TmdbItem, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)) {
        AsyncImage(
            model = Backend.image(item.posterPath, "w342"), contentDescription = item.displayName, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(TttColors.Card),
        )
        Text(item.displayName, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(if (item.mediaType == "movie") "Movie" else "TV", item.year.ifBlank { null }).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall, color = TttColors.Muted,
        )
    }
}
