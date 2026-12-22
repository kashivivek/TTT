package online.tvtime.app.ui.tv

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import online.tvtime.app.data.Trivia
import online.tvtime.app.ui.HostUi
import online.tvtime.app.ui.TriviaHostViewModel
import online.tvtime.app.ui.TttColors

/** Trivia Party host on Android TV (native version of /party). Phones join at tvtime.online/play. */
@Composable
fun TvTrivia(vm: TriviaHostViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(TttColors.Bg)) {
        if (ui.stage != "game") Setup(vm, ui) else when (ui.view?.phase) {
            "lobby" -> Lobby(vm, ui)
            "question", "reveal" -> QuestionView(vm, ui)
            else -> Final(vm, ui)
        }
    }
}

@Composable
private fun Setup(vm: TriviaHostViewModel, ui: HostUi) {
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { start.requestFocus() } }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Trivia Party", fontSize = 40.sp, fontWeight = FontWeight.Black, color = TttColors.Text)
                        TvPlusChip()
                    }
                    Text("Friends join with their phones by scanning a code. No app needed to play.", color = TttColors.Muted, fontSize = 18.sp)
                }
                Button(onClick = vm::createRoom, enabled = ui.stage != "loading", modifier = Modifier.focusRequester(start)) {
                    Text(if (ui.stage == "loading") "Making questions…" else "Start game", fontSize = 20.sp)
                }
            }
        }
        if (ui.error.isNotEmpty()) item { Text(ui.error, color = TttColors.Error, fontSize = 18.sp) }
        item {
            Text("Pick a pack", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TttColors.Text)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                items(Trivia.PACKS, key = { it.id }) { p ->
                    val selected = ui.pack == p.id
                    Card(
                        onClick = { vm.setPack(p.id) },
                        modifier = Modifier.width(240.dp).heightIn(min = 150.dp)
                            .then(if (selected) Modifier.border(3.dp, TttColors.Yellow, RoundedCornerShape(12.dp)) else Modifier),
                        colors = CardDefaults.colors(containerColor = TttColors.Card),
                    ) {
                        Column(Modifier.padding(18.dp)) {
                            Text(p.emoji, fontSize = 30.sp)
                            Text(p.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TttColors.Text, modifier = Modifier.padding(top = 6.dp))
                            Text(p.description, color = TttColors.Muted, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(if (ui.pack == "custom") TttColors.Yellow.copy(alpha = 0.1f) else TttColors.Card)
                    .border(1.dp, TttColors.Yellow.copy(alpha = if (ui.pack == "custom") 1f else 0.3f), RoundedCornerShape(20.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("✨ Or create your own quiz with AI", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TttColors.Text)
                OutlinedTextField(
                    value = ui.idea, onValueChange = vm::setIdea, singleLine = true,
                    placeholder = { androidx.compose.material3.Text("e.g. 90s sitcoms, Shah Rukh Khan movies, Pixar") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TttColors.Yellow, focusedTextColor = TttColors.Text, unfocusedTextColor = TttColors.Text,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(Trivia.CUSTOM_EXAMPLES) { ex -> OutlinedButton(onClick = { vm.setIdea(ex) }) { Text(ex) } }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Questions", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TttColors.Text, modifier = Modifier.padding(end = 8.dp))
                listOf(5, 10, 15).forEach { n ->
                    if (ui.count == n) Button(onClick = { vm.setCount(n) }) { Text("$n") }
                    else OutlinedButton(onClick = { vm.setCount(n) }) { Text("$n") }
                }
            }
        }
    }
}

@Composable
private fun Lobby(vm: TriviaHostViewModel, ui: HostUi) {
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { start.requestFocus() } }
    val qr = remember(ui.joinUrl) { qrBitmap(ui.joinUrl) }
    Row(Modifier.fillMaxSize().padding(48.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        Column(Modifier.weight(1f)) {
            Text(ui.title, color = TttColors.Yellow, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Join on your phone", fontSize = 36.sp, fontWeight = FontWeight.Black, color = TttColors.Text, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(200.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp)) {
                    Image(qr, "QR code to join", Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
                }
                Column(Modifier.padding(start = 28.dp)) {
                    Text("Scan, or go to", color = TttColors.Muted, fontSize = 18.sp)
                    Text("tvtime.online/play", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TttColors.Text, maxLines = 1, softWrap = false)
                    Text("Room code", color = TttColors.Muted, fontSize = 18.sp, modifier = Modifier.padding(top = 20.dp))
                    Text(ui.code, fontSize = 64.sp, fontWeight = FontWeight.Black, color = TttColors.Yellow, letterSpacing = 6.sp, maxLines = 1, softWrap = false)
                }
            }
            Row(Modifier.padding(top = 32.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(onClick = vm::next, modifier = Modifier.focusRequester(start)) {
                    Text(if (ui.players.isEmpty()) "Waiting for players…" else "Start (${ui.players.size} ${if (ui.players.size == 1) "player" else "players"})", fontSize = 20.sp)
                }
                OutlinedButton(onClick = vm::endGame) { Text("Change pack") }
            }
        }
        Column(Modifier.width(300.dp).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(TttColors.Card).padding(24.dp)) {
            Text("Players", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TttColors.Text)
            if (ui.players.isEmpty()) Text("No one yet", color = TttColors.Muted, modifier = Modifier.padding(top = 12.dp))
            ui.players.values.sortedBy { it.name }.forEach { p ->
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(Color(p.color)))
                    Text(p.name, fontSize = 22.sp, color = TttColors.Text, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun QuestionView(vm: TriviaHostViewModel, ui: HostUi) {
    val v = ui.view ?: return
    val q = v.question ?: return
    val revealed = v.phase == "reveal"
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(v.phase, v.index) { while (true) { now = System.currentTimeMillis(); delay(250) } }
    val left = if (revealed) 0L else (Trivia.QUESTION_MS - (now - ui.questionStartedAt)).coerceAtLeast(0)
    val next = remember { FocusRequester() }
    LaunchedEffect(v.phase, v.index) { runCatching { next.requestFocus() } }

    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Question ${v.index + 1} of ${v.total}", color = TttColors.Muted, fontSize = 20.sp, modifier = Modifier.weight(1f))
            Text(
                if (revealed) "Answered: ${v.answered}" else "${(left + 999) / 1000}s · ${v.answered}/${ui.players.size} answered",
                fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TttColors.Text,
            )
            Button(onClick = vm::next, modifier = Modifier.padding(start = 24.dp).focusRequester(next)) { Text(if (revealed) "Next" else "Reveal") }
        }
        Text(q.prompt, fontSize = 30.sp, fontWeight = FontWeight.Black, color = TttColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 12.dp))
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            if (q.image != null) {
                // "Guess from the still": the picture sharpens as time runs out (blur needs Android 12+).
                val blurDp = if (q.blur && !revealed && Build.VERSION.SDK_INT >= 31) (24f * left / Trivia.QUESTION_MS).dp else 0.dp
                AsyncImage(
                    model = q.image, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxHeight().aspectRatio(16f / 9f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(16.dp)).blur(blurDp),
                )
            }
            if (revealed) Leaderboard(v.standings.take(5), Modifier.width(340.dp))
        }
        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            q.options.chunked(2).forEachIndexed { row, pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEachIndexed { col, text ->
                        val i = row * 2 + col
                        val right = revealed && v.reveal?.answer == i
                        val dim = revealed && !right
                        Row(
                            Modifier.weight(1f).height(76.dp).clip(RoundedCornerShape(16.dp))
                                .background(Color(Trivia.OPTION_COLORS[i]).copy(alpha = if (dim) 0.35f else 1f))
                                .then(if (right) Modifier.border(4.dp, Color.White, RoundedCornerShape(16.dp)) else Modifier)
                                .padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(Trivia.OPTION_SHAPES[i], fontSize = 26.sp, color = Color.White)
                            Text(text, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 14.dp).weight(1f))
                            if (right) Text("✓", fontSize = 26.sp, color = Color.White)
                            v.reveal?.counts?.getOrNull(i)?.let {
                                Text("$it", fontSize = 16.sp, color = Color.White, modifier = Modifier.padding(start = 10.dp).clip(CircleShape).background(Color(0x40000000)).padding(horizontal = 10.dp, vertical = 2.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Final(vm: TriviaHostViewModel, ui: HostUi) {
    val v = ui.view
    val again = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { again.requestFocus() } }
    Column(Modifier.fillMaxSize().padding(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🏆", fontSize = 64.sp)
        Text(v?.standings?.firstOrNull()?.let { "${it.name} wins!" } ?: "Game over", fontSize = 44.sp, fontWeight = FontWeight.Black, color = TttColors.Text)
        Spacer(Modifier.height(24.dp))
        Leaderboard(v?.standings.orEmpty().take(8), Modifier.width(560.dp))
        if (ui.error.isNotEmpty()) Text(ui.error, color = TttColors.Error, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = vm::playAgain, modifier = Modifier.focusRequester(again)) { Text("Play again", fontSize = 20.sp) }
            OutlinedButton(onClick = vm::endGame) { Text("New game", fontSize = 20.sp) }
        }
    }
}

@Composable
private fun Leaderboard(standings: List<Trivia.Standing>, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(TttColors.Card).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        standings.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = TttColors.Muted, fontSize = 20.sp, modifier = Modifier.width(32.dp))
                Box(Modifier.size(14.dp).clip(CircleShape).background(Color(android.graphics.Color.parseColor(s.color))))
                Text(s.name, fontSize = 22.sp, color = TttColors.Text, modifier = Modifier.padding(start = 10.dp).weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.delta > 0) Text("+${s.delta}", color = Color(0xFF4ADE80), fontSize = 16.sp, modifier = Modifier.padding(end = 10.dp))
                Text("%,d".format(s.score), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TttColors.Yellow)
            }
        }
    }
}

private fun qrBitmap(text: String): ImageBitmap {
    val m = QRCodeWriter().encode(text.ifEmpty { " " }, BarcodeFormat.QR_CODE, 0, 0)
    val bmp = Bitmap.createBitmap(m.width, m.height, Bitmap.Config.ARGB_8888)
    for (x in 0 until m.width) for (y in 0 until m.height) bmp.setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    return bmp.asImageBitmap()
}
