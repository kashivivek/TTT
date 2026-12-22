package online.tvtime.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ListItem
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import online.tvtime.app.data.Countries
import online.tvtime.app.data.EMOTIONS
import online.tvtime.app.data.Plus
import online.tvtime.app.data.REACTIONS
import online.tvtime.app.ui.TitleState
import online.tvtime.app.ui.TitleViewModel
import online.tvtime.app.ui.TttColors

/** Gold Plus label for the TV (not focusable: the explanation lives on the phone and web). */
@Composable
fun TvPlusChip() {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(TttColors.Yellow.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("★ PLUS", Modifier.clip(RoundedCornerShape(50)).background(TttColors.Yellow).padding(horizontal = 6.dp), color = androidx.compose.ui.graphics.Color.Black, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        Text(Plus.OFFER, Modifier.padding(start = 8.dp), color = TttColors.Yellow, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TvCountryButton(s: TitleState, onClick: () -> Unit) {
    val c = s.country ?: return
    OutlinedButton(onClick = onClick) { Text("${Countries.flag(c)} ${Countries.name(c)} ▾") }
}

@Composable
fun TvCountryDialog(vm: TitleViewModel, current: String?, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Where are you watching?", color = TttColors.Text) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp).width(420.dp)) {
                items(vm.countryCodes, key = { it }) { code ->
                    ListItem(
                        selected = code == current,
                        onClick = { vm.chooseCountry(code); onClose() },
                        headlineContent = { Text("${Countries.flag(code)}  ${Countries.name(code)}") },
                        modifier = if (code == vm.countryCodes.first()) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
        },
        confirmButton = {},
        containerColor = TttColors.Card,
    )
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

/** Rating with the remote: one button per star, saved at once. Reviews are typed on the phone or web. */
@Composable
fun TvRatingSection(s: TitleState, vm: TitleViewModel) {
    TvSection("Your rating") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            (1..5).forEach { n ->
                val on = s.rating >= n
                if (on) Button(onClick = { vm.rateAndSave(n.toDouble()) }, enabled = !s.busy) { Text("★ $n") }
                else OutlinedButton(onClick = { vm.rateAndSave(n.toDouble()) }, enabled = !s.busy) { Text("☆ $n") }
            }
            Text(if (s.rating > 0) "%.1f / 5".format(s.rating) else "Not rated", Modifier.padding(start = 12.dp), color = TttColors.Muted)
        }
        if (s.review.isNotBlank() && s.reviewSaved) Text("“${s.review}”", color = TttColors.Text, fontSize = 16.sp, maxLines = 3)
    }
}

/** Latest community comments; reactions work with the remote, posting is on the phone or web. */
@Composable
fun TvCommunitySection(s: TitleState, vm: TitleViewModel) {
    val list = s.comments ?: return
    var revealed by remember { mutableStateOf(setOf<String>()) }
    TvSection("Community") {
        if (list.isEmpty()) Text("No comments yet. Post one from the TTT app on your phone.", color = TttColors.Muted)
        list.take(10).forEach { c ->
            Column(Modifier.fillMaxWidth(0.8f).clip(RoundedCornerShape(14.dp)).background(TttColors.Card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(c.author, fontWeight = FontWeight.SemiBold, color = TttColors.Text)
                if (c.spoiler && c.userId != vm.userId && c.id !in revealed) {
                    OutlinedButton(onClick = { revealed = revealed + c.id }) { Text("⚠️ Spoiler — reveal") }
                } else Text(c.text, color = TttColors.Text, fontSize = 16.sp, maxLines = 6)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    REACTIONS.forEach { (id, emoji) ->
                        val n = c.counts[id] ?: 0
                        val label = "$emoji ${if (n > 0) n else ""}".trim()
                        if (c.mine == id) Button(onClick = { vm.react(c, id) }) { Text(label) }
                        else OutlinedButton(onClick = { vm.react(c, id) }) { Text(label) }
                    }
                }
            }
        }
    }
}

/** "How did this episode make you feel?" with the remote. */
@Composable
fun TvEmotionDialog(onAnswer: (String?) -> Unit) {
    val first = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = { onAnswer(null) },
        title = { Text("How did this episode make you feel?", color = TttColors.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EMOTIONS.chunked(4).forEachIndexed { row, items ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items.forEachIndexed { i, (label, emoji) ->
                            OutlinedButton(
                                onClick = { onAnswer(label) },
                                modifier = if (row == 0 && i == 0) Modifier.focusRequester(first) else Modifier,
                            ) { Text("$emoji $label") }
                        }
                    }
                }
                Box(Modifier.padding(top = 6.dp)) { OutlinedButton(onClick = { onAnswer("snooze") }) { Text("Snooze for 1 week") } }
            }
        },
        confirmButton = {},
        containerColor = TttColors.Card,
    )
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}
