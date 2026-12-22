package online.tvtime.app.ui.phone

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import online.tvtime.app.data.BADGES
import online.tvtime.app.data.Backend
import online.tvtime.app.data.InsightsData
import online.tvtime.app.data.SavedTitle
import online.tvtime.app.data.badgeEmoji
import online.tvtime.app.ui.TttColors

private fun plural(n: Int, word: String) = "$n $word${if (n == 1) "" else "s"}"

/** Streak card and "Your year so far" card with Share (ProfileInsights.tsx). */
@Composable
fun InsightsCards(i: InsightsData, onShare: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TttColors.Card).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (i.streak.current > 0) "🔥" else "🕯️", fontSize = 34.sp)
            Column(Modifier.padding(start = 14.dp)) {
                Text("WATCH STREAK", style = MaterialTheme.typography.labelSmall, color = TttColors.Muted)
                Text(plural(i.streak.current, "day"), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Best: ${plural(i.streak.longest, "day")}" + if (i.streak.current == 0) " · Watch an episode today to start one" else "",
                    style = MaterialTheme.typography.bodySmall, color = TttColors.Muted,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(listOf(TttColors.Yellow.copy(alpha = 0.2f), Color(0x1AF97316))))
                .border(1.dp, TttColors.Yellow.copy(alpha = 0.2f), RoundedCornerShape(14.dp)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("YOUR ${i.recap.year} SO FAR", style = MaterialTheme.typography.labelSmall, color = TttColors.Muted)
                    Spacer(Modifier.width(8.dp))
                    PlusChip(compact = true)
                }
                Text("${i.recap.episodes} eps · ${i.recap.movies} movies", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "${i.recap.hours} hours" + if (i.recap.topShows.isNotEmpty()) " · Top: ${i.recap.topShows.joinToString(", ")}" else "",
                    style = MaterialTheme.typography.bodySmall, color = TttColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Button(onClick = onShare, colors = ButtonDefaults.buttonColors(containerColor = TttColors.Yellow, contentColor = Color.Black)) {
                Text("Share", fontWeight = FontWeight.Bold)
            }
        }
    }
}

fun shareRecap(context: Context, text: String, url: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "My year in TV").putExtra(Intent.EXTRA_TEXT, "$text $url")
    context.startActivity(Intent.createChooser(send, "Share your recap"))
}

/** Earned badges first, then the ones still to earn (BadgesTab.tsx). */
@Composable
fun BadgesRow(i: InsightsData) {
    val earned = i.badges.map { it.name }.toSet()
    val locked = BADGES.filter { it.name !in earned }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(i.badges, key = { "e_${it.name}" }) { b ->
            BadgeTile(badgeEmoji(b.name), b.name, b.earnedAt.take(10), earned = true)
        }
        items(locked, key = { "l_${it.name}" }) { b -> BadgeTile(b.emoji, b.name, b.description, earned = false) }
    }
}

@Composable
private fun BadgeTile(emoji: String, name: String, sub: String, earned: Boolean) {
    Column(
        Modifier.width(112.dp).clip(RoundedCornerShape(14.dp)).background(TttColors.Card.copy(alpha = if (earned) 1f else 0.5f))
            .border(1.dp, if (earned) TttColors.Yellow.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .padding(10.dp).alpha(if (earned) 1f else 0.7f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(if (earned) TttColors.Yellow.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.05f)), contentAlignment = Alignment.Center) {
            Text(emoji, fontSize = 24.sp)
        }
        Text(name, Modifier.padding(top = 6.dp), fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (earned) sub else sub, fontSize = 10.sp, color = TttColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Poster row for favourites and reviews; reviews show the stars under the poster. */
@Composable
fun SavedRow(list: List<SavedTitle>, onOpen: (String, Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(list, key = { "${it.mediaType}_${it.tmdbId}" }) { t ->
            Column(Modifier.width(100.dp).clickable { onOpen(t.mediaType, t.tmdbId) }) {
                AsyncImage(
                    model = Backend.image(t.posterPath, "w342"), contentDescription = t.name, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(TttColors.Card),
                )
                Text(t.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                t.rating?.takeIf { it > 0 }?.let { Text("★ %.1f".format(it), fontSize = 11.sp, color = TttColors.Yellow) }
                t.review?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 10.sp, color = TttColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}
