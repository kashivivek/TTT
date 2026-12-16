package online.tvtime.app.ui.tv

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import online.tvtime.app.data.AuthRepo
import online.tvtime.app.data.Backend
import online.tvtime.app.ui.HomeState
import online.tvtime.app.ui.TttColors

internal val tvScheme = darkColorScheme(
    primary = TttColors.Yellow,
    onPrimary = Color.Black,
    background = TttColors.Bg,
    onBackground = TttColors.Text,
    surface = TttColors.Card,
    onSurface = TttColors.Text,
    surfaceVariant = TttColors.CardHigh,
    onSurfaceVariant = TttColors.Muted,
    border = TttColors.Yellow,
)

internal data class TvTile(val key: String, val title: String, val subtitle: String, val image: String?, val poster: Boolean, val type: String, val id: Int)

/** 10-foot home for Android TV: rows of large focusable cards, driven by the D-pad. */
@Composable
fun TvHome(state: HomeState, email: String?, onOpen: (String, Int) -> Unit, onExplore: () -> Unit, onSearch: () -> Unit) {
    val scope = rememberCoroutineScope()
    MaterialTheme(colorScheme = tvScheme) {
        val rows = buildList {
            if (state.upNext.isNotEmpty()) add("Up next" to state.upNext.map { TvTile("t${it.tmdbId}", it.name, it.subtitle, Backend.image(it.backdropPath), false, "tv", it.tmdbId) })
            if (state.waiting.isNotEmpty()) add("Waiting for new episodes" to state.waiting.map { TvTile("w${it.tmdbId}", it.name, it.subtitle, Backend.image(it.backdropPath), false, "tv", it.tmdbId) })
            if (state.movies.isNotEmpty()) add("Movies" to state.movies.map { TvTile("m${it.tmdbId}", it.name, it.subtitle, Backend.image(it.backdropPath), false, "movie", it.tmdbId) })
            if (state.trending.isNotEmpty()) add("Trending this week" to state.trending.map { TvTile("x${it.mediaType}${it.id}", it.displayName, it.year, Backend.image(it.posterPath, "w342"), true, it.mediaType ?: "tv", it.id) })
        }
        LazyColumn(
            Modifier.fillMaxSize().background(TttColors.Bg),
            contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 32.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("TTT", color = TttColors.Yellow, fontSize = 36.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.weight(1f))
                    Button(onClick = onSearch, modifier = Modifier.padding(end = 12.dp)) { Text("Search") }
                    Button(onClick = onExplore, modifier = Modifier.padding(end = 24.dp)) { Text("Explore") }
                    email?.let { Text(it, color = TttColors.Muted, modifier = Modifier.padding(end = 16.dp)) }
                    OutlinedButton(onClick = { scope.launch { AuthRepo.signOut() } }) { Text("Sign out") }
                }
            }
            if (state.loading && rows.isEmpty()) item { Text("Loading…", color = TttColors.Muted) }
            state.error?.let { item { Text(it, color = TttColors.Error) } }
            items(rows, key = { it.first }) { (title, tiles) ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TttColors.Text)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(tiles, key = { it.key }) { TvCard(it) { onOpen(it.type, it.id) } }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TvCard(tile: TvTile, onClick: () -> Unit) {
    Column(Modifier.width(if (tile.poster) 150.dp else 300.dp)) {
        Card(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(if (tile.poster) 2f / 3f else 16f / 9f),
            shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
            scale = CardDefaults.scale(focusedScale = 1.08f),
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(model = tile.image, contentDescription = tile.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (!tile.poster) {
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xCC000000))))
                    Text(
                        tile.title, Modifier.align(Alignment.BottomStart).padding(12.dp),
                        fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Text(
            if (tile.poster) tile.title else tile.subtitle, Modifier.padding(top = 8.dp),
            color = TttColors.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
