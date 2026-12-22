package online.tvtime.app.ui.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import online.tvtime.app.data.Comment
import online.tvtime.app.data.Countries
import online.tvtime.app.data.EMOTIONS
import online.tvtime.app.data.MAX_COMMENT
import online.tvtime.app.data.Plus
import online.tvtime.app.data.REACTIONS
import online.tvtime.app.ui.TitleState
import online.tvtime.app.ui.TitleViewModel
import online.tvtime.app.ui.TttColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Gold "★ PLUS · Free for a limited time" chip (PlusBadge on the web). Tapping explains Plus; nothing is locked. */
@Composable
fun PlusChip(compact: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.clip(CircleShape).background(TttColors.Yellow.copy(alpha = 0.12f))
            .border(1.dp, TttColors.Yellow.copy(alpha = 0.4f), CircleShape)
            .clickable { open = true }.padding(horizontal = 8.dp, vertical = 3.dp)
            .semantics { contentDescription = "${Plus.NAME}: ${Plus.OFFER}. Learn more" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("★ PLUS", Modifier.clip(CircleShape).background(TttColors.Yellow).padding(horizontal = 5.dp), color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
        if (!compact) Text(Plus.OFFER, Modifier.padding(start = 6.dp), color = TttColors.Yellow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
    if (open) PlusDialog { open = false }
}

@Composable
fun PlusDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(Plus.SHEET_TITLE) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(Plus.SHEET_BODY, color = TttColors.Muted)
                Plus.FEATURES.forEach { (name, desc) ->
                    Column { Text(name, fontWeight = FontWeight.Bold); Text(desc, style = MaterialTheme.typography.bodySmall, color = TttColors.Muted) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Enjoy it free", color = TttColors.Yellow) } },
    )
}

@Composable
fun CountryPicker(codes: List<String>, current: String?, onPick: (String) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Where are you watching?") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(codes, key = { it }) { code ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(code); onClose() }
                            .background(if (code == current) TttColors.Yellow.copy(alpha = 0.12f) else Color.Transparent)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(Countries.flag(code), fontSize = 20.sp)
                        Spacer(Modifier.width(12.dp))
                        Text(Countries.name(code), fontWeight = if (code == current) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

/** Gold stars with half steps (StarRating.tsx). With [onChange], the left half of a star gives .5, the right half a full star. */
@Composable
fun StarRow(rating: Double, size: Int = 40, onChange: ((Double) -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        (0 until 5).forEach { i ->
            val fill = (rating - i).coerceIn(0.0, 1.0).toFloat()
            Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
                Text("★", color = TttColors.Muted.copy(alpha = 0.5f), fontSize = (size * 0.75).sp)
                if (fill > 0f) Box(Modifier.matchParentSize().drawWithContent {
                    clipRect(right = size.dp.toPx() * fill) { this@drawWithContent.drawContent() }
                }, contentAlignment = Alignment.Center) { Text("★", color = TttColors.Yellow, fontSize = (size * 0.75).sp) }
                if (onChange != null) Row(Modifier.matchParentSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight().clickable { onChange(i + 0.5) }.semantics { contentDescription = "${i + 0.5} stars" })
                    Box(Modifier.weight(1f).fillMaxHeight().clickable { onChange(i + 1.0) }.semantics { contentDescription = "${i + 1} stars" })
                }
            }
        }
        if (onChange != null || rating > 0) Text(
            if (rating == 0.0) "No rating" else "%.1f / 5".format(rating),
            Modifier.padding(start = 8.dp), color = TttColors.Muted, style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
    focusedBorderColor = TttColors.Yellow, unfocusedBorderColor = Color.White.copy(alpha = 0.15f), cursorColor = TttColors.Yellow,
)

@Composable
private fun yellow() = ButtonDefaults.buttonColors(containerColor = TttColors.Yellow, contentColor = Color.Black)

/** "Your review": stars + text, saved to user_ratings (ReviewEditor.tsx). */
@Composable
fun ReviewSection(s: TitleState, vm: TitleViewModel) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TttColors.Card).padding(16.dp)) {
        if (s.reviewSaved && (s.rating > 0 || s.review.isNotBlank())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your review", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                TextButton(onClick = { vm.editReview() }) { Text("Edit", color = TttColors.Yellow) }
            }
            if (s.rating > 0) StarRow(s.rating, size = 28, onChange = null)
            if (s.review.isNotBlank()) Text(s.review, Modifier.padding(top = 8.dp))
        } else {
            Text("Rate and review", fontWeight = FontWeight.Bold)
            StarRow(s.rating, size = 44) { vm.setRating(it) }
            OutlinedTextField(
                value = s.review, onValueChange = { vm.setReview(it.take(MAX_COMMENT)) },
                placeholder = { Text("Share your thoughts...", color = TttColors.Muted) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 3, colors = fieldColors(),
            )
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("You can change it anytime.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = TttColors.Muted)
                Button(onClick = { vm.saveReview() }, enabled = !s.busy && (s.rating > 0 || s.review.isNotBlank()), colors = yellow()) { Text("Save review", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

private val timeFormat = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
private fun whenText(iso: String) = runCatching { Instant.parse(iso).atZone(ZoneId.systemDefault()).format(timeFormat) }
    .recoverCatching { java.time.OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(timeFormat) }.getOrDefault("")

/** Community comments with reactions, spoilers, delete and report (CommunityTab.tsx). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunitySection(s: TitleState, vm: TitleViewModel, userId: String) {
    var draft by rememberSaveable { mutableStateOf("") }
    var spoiler by rememberSaveable { mutableStateOf(false) }
    var nameDraft by rememberSaveable { mutableStateOf("") }
    var revealed by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf<Comment?>(null) }
    var reporting by remember { mutableStateOf<Comment?>(null) }

    Column(Modifier.padding(horizontal = 16.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TttColors.Card).padding(16.dp)) {
            if (s.publicName == "") {
                Text("Pick a display name", fontWeight = FontWeight.Bold)
                Text("This is how other viewers will see you. Your email is never shown.", style = MaterialTheme.typography.bodySmall, color = TttColors.Muted)
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(nameDraft, { nameDraft = it.take(40) }, Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("e.g. BingeQueen", color = TttColors.Muted) }, colors = fieldColors())
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { vm.savePublicName(nameDraft) }, enabled = nameDraft.isNotBlank() && !s.busy, colors = yellow()) { Text("Save") }
                }
            } else {
                Text("Join the discussion", fontWeight = FontWeight.Bold)
                OutlinedTextField(draft, { draft = it.take(MAX_COMMENT) }, Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 3,
                    placeholder = { Text("What did you think of this title?", color = TttColors.Muted) }, colors = fieldColors())
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable { spoiler = !spoiler }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(spoiler, { spoiler = it }, colors = CheckboxDefaults.colors(checkedColor = TttColors.Yellow, checkmarkColor = Color.Black))
                        Text("Contains spoilers", style = MaterialTheme.typography.bodySmall, color = TttColors.Muted)
                    }
                    Button(onClick = { vm.postComment(draft, spoiler) { draft = ""; spoiler = false } }, enabled = draft.isNotBlank() && !s.busy, colors = yellow()) {
                        Text("Post", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        val list = s.comments
        when {
            list == null -> Text("Loading comments...", Modifier.padding(16.dp), color = TttColors.Muted)
            list.isEmpty() -> Text("No comments yet. Be the first to post.", Modifier.padding(16.dp), color = TttColors.Muted)
            else -> list.forEach { c ->
                val mine = c.userId == userId
                Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TttColors.Card).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.author + if (mine) "  (you)" else "", fontWeight = FontWeight.SemiBold)
                            Text(whenText(c.createdAt), style = MaterialTheme.typography.labelSmall, color = TttColors.Muted)
                        }
                        TextButton(onClick = { if (mine) confirmDelete = c else reporting = c }) {
                            Text(if (mine) "Delete" else "Report", color = TttColors.Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (c.spoiler && !mine && c.id !in revealed) {
                        Text("⚠️ Spoiler — tap to reveal", Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.3f)).clickable { revealed = revealed + c.id }.padding(12.dp), color = TttColors.Muted)
                    } else Text(c.text, Modifier.padding(top = 6.dp))
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        REACTIONS.forEach { (id, emoji) ->
                            val n = c.counts[id] ?: 0
                            val on = c.mine == id
                            Text("$emoji ${if (n > 0) n else ""}".trim(),
                                Modifier.clip(CircleShape).border(1.dp, if (on) TttColors.Yellow else Color.White.copy(alpha = 0.12f), CircleShape)
                                    .background(if (on) TttColors.Yellow.copy(alpha = 0.1f) else Color.Transparent)
                                    .clickable { vm.react(c, id) }.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { c ->
        AlertDialog(onDismissRequest = { confirmDelete = null }, title = { Text("Delete this comment?") },
            confirmButton = { TextButton(onClick = { confirmDelete = null; vm.deleteComment(c) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } })
    }
    reporting?.let { c ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { reporting = null }, title = { Text("Report this comment") },
            text = { OutlinedTextField(reason, { reason = it.take(500) }, placeholder = { Text("Spam, abuse, spoiler without tag…", color = TttColors.Muted) }, colors = fieldColors()) },
            confirmButton = { TextButton(onClick = { reporting = null; vm.report(c, reason) }) { Text("Report") } },
            dismissButton = { TextButton(onClick = { reporting = null }) { Text("Cancel") } })
    }
}

/** "How did this episode make you feel?" (EmotionMatrix.tsx), with "Snooze for 1 week". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmotionSheet(onAnswer: (String?) -> Unit) {
    ModalBottomSheet(onDismissRequest = { onAnswer(null) }, containerColor = TttColors.Card) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("How did this episode make you feel?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.padding(top = 16.dp).heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(EMOTIONS) { (label, emoji) ->
                    Column(
                        Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).clickable { onAnswer(label) }.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(emoji, fontSize = 30.sp)
                        Text(label, style = MaterialTheme.typography.labelSmall, color = TttColors.Muted)
                    }
                }
            }
            TextButton(onClick = { onAnswer("snooze") }, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)) {
                Text("Snooze for 1 week", color = TttColors.Muted)
            }
        }
    }
}
