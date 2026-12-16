package online.tvtime.app.ui.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import online.tvtime.app.data.AuthRepo
import online.tvtime.app.data.Backend
import online.tvtime.app.data.TmdbItem
import online.tvtime.app.data.TrackedShow
import online.tvtime.app.data.isMovie
import online.tvtime.app.ui.HomeState
import online.tvtime.app.ui.TttColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneHome(state: HomeState, email: String?, onRefresh: () -> Unit, onOpen: (String, Int) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Scaffold(
        containerColor = TttColors.Bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("TTT", color = TttColors.Yellow, fontWeight = FontWeight.Black, fontSize = 24.sp) },
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.AccountCircle, "Account") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        email?.let { DropdownMenuItem(text = { Text(it, color = TttColors.Muted) }, onClick = {}, enabled = false) }
                        DropdownMenuItem(
                            text = { Text("Sign out") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, null) },
                            onClick = { menu = false; scope.launch { AuthRepo.signOut() } },
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = TttColors.Bg),
            )
        },
    ) { pad ->
        PullToRefreshBox(isRefreshing = state.loading, onRefresh = onRefresh, modifier = Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                state.error?.let { item { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) } }
                if (!state.loading && state.tracked.isEmpty()) {
                    item {
                        Column(Modifier.padding(16.dp)) {
                            Text("Nothing tracked yet", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("Pick something from Trending below to get started.", color = TttColors.Muted)
                        }
                    }
                }
                if (state.upNext.isNotEmpty()) item { Section("Up next") { ShowRow(state.upNext, onOpen) } }
                if (state.waiting.isNotEmpty()) item { Section("Waiting for new episodes") { ShowRow(state.waiting, onOpen) } }
                if (state.movies.isNotEmpty()) item { Section("Movies") { ShowRow(state.movies, onOpen) } }
                if (state.trending.isNotEmpty()) item { Section("Trending this week") { PosterRow(state.trending, onOpen) } }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun ShowRow(shows: List<TrackedShow>, onOpen: (String, Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(shows, key = { it.tmdbId }) { show -> BackdropCard(show) { onOpen(if (show.isMovie) "movie" else "tv", show.tmdbId) } }
    }
}

@Composable
private fun BackdropCard(show: TrackedShow, onClick: () -> Unit) {
    Column(Modifier.width(260.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(TttColors.Card)) {
            AsyncImage(
                model = Backend.image(show.backdropPath), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xCC000000))))
            Text(
                show.name, Modifier.align(Alignment.BottomStart).padding(10.dp),
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            show.subtitle, Modifier.padding(top = 6.dp), color = TttColors.Muted,
            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PosterRow(items: List<TmdbItem>, onOpen: (String, Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(items, key = { "${it.mediaType}-${it.id}" }) { item ->
            Column(Modifier.width(120.dp).clickable { onOpen(item.mediaType ?: "tv", item.id) }) {
                AsyncImage(
                    model = Backend.image(item.posterPath, "w342"), contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(TttColors.Card),
                )
                Row(Modifier.padding(top = 6.dp)) {
                    Text(item.displayName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
