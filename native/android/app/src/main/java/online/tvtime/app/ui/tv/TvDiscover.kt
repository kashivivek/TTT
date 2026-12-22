package online.tvtime.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import online.tvtime.app.data.Backend
import online.tvtime.app.data.TmdbItem
import online.tvtime.app.ui.ExploreViewModel
import online.tvtime.app.ui.TttColors

@Composable
private fun tvFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = TttColors.Yellow, cursorColor = TttColors.Yellow,
    unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
    focusedTextColor = TttColors.Text, unfocusedTextColor = TttColors.Text,
)

@Composable
private fun PosterGrid(items: List<TmdbItem>, onOpen: (String, Int) -> Unit, header: @Composable () -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        modifier = Modifier.fillMaxSize().background(TttColors.Bg),
        contentPadding = PaddingValues(start = 56.dp, end = 56.dp, top = 40.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { header() }
        items(items, key = { "${it.mediaType}-${it.id}" }) { item ->
            TvCard(TvTile("${item.mediaType}-${item.id}", item.displayName, item.year, Backend.image(item.posterPath, "w342"), true, item.mediaType ?: "tv", item.id)) {
                onOpen(item.mediaType ?: "tv", item.id)
            }
        }
    }
}

@Composable
fun TvSearch(vm: ExploreViewModel, onOpen: (String, Int) -> Unit) {
    val s by vm.search.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    PosterGrid(s.results, onOpen) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Search", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = TttColors.Text)
            OutlinedTextField(
                value = s.query, onValueChange = vm::setQuery,
                modifier = Modifier.fillMaxWidth(0.6f).focusRequester(focus),
                placeholder = { androidx.compose.material3.Text("Shows and movies") },
                singleLine = true, colors = tvFieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            when {
                s.loading -> Text("Searching…", color = TttColors.Muted)
                s.error != null -> Text(s.error!!, color = TttColors.Muted)
                s.query.isNotBlank() && s.results.isEmpty() -> Text("No shows or movies found.", color = TttColors.Muted)
            }
        }
    }
}

@Composable
fun TvExplore(vm: ExploreViewModel, onOpen: (String, Int) -> Unit) {
    val s by vm.explore.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    PosterGrid(s.results.ifEmpty { s.trending }, onOpen) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Explore", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = TttColors.Text)
                TvPlusChip()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { vm.suggestForMe() }, Modifier.focusRequester(first), enabled = !s.loading) { Text("✨ Suggest me something") }
                OutlinedTextField(
                    value = s.prompt, onValueChange = vm::setPrompt, modifier = Modifier.fillMaxWidth(0.5f),
                    placeholder = { androidx.compose.material3.Text("Or ask for a mood or genre…") },
                    singleLine = true, colors = tvFieldColors(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { vm.askAi() }),
                )
                if (s.prompt.isNotBlank()) Button(onClick = { vm.askAi() }, enabled = !s.loading) { Text("Ask") }
                if (s.results.isNotEmpty()) OutlinedButton(onClick = { vm.showTrending() }) { Text("Trending") }
            }
            Text(if (s.loading) "Finding suggestions…" else s.heading, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TttColors.Text, modifier = Modifier.padding(top = 8.dp))
            s.error?.let { Text(it, color = TttColors.Muted) }
        }
    }
}
