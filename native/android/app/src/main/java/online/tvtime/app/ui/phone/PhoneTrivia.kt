package online.tvtime.app.ui.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import online.tvtime.app.data.Trivia
import online.tvtime.app.ui.TriviaPlayViewModel
import online.tvtime.app.ui.TttColors

/** Join a Trivia Party from the phone (native version of /play). */
@Composable
fun PhoneTriviaPlay(vm: TriviaPlayViewModel, onBack: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val h = s.host
    if (s.status != "in" || h == null) {
        JoinForm(vm, onBack)
        return
    }
    val myIndex = h.standings.indexOfFirst { it.id == vm.me }
    val mine = h.standings.getOrNull(myIndex)
    val myChoice = s.picked?.takeIf { it.first == h.index }?.second
    val right = h.phase == "reveal" && myChoice != null && myChoice == h.reveal?.answer
    val bg = when {
        h.phase != "reveal" -> TttColors.Bg
        right -> Color(0xFF0A5C1A)
        else -> Color(0xFF5C1616)
    }

    Column(Modifier.fillMaxSize().background(bg).statusBarsPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(Color(Trivia.colorFor(vm.me))))
            Text(s.name, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp).weight(1f))
            mine?.let { Text("%,d pts".format(it.score), color = TttColors.Muted, fontSize = 14.sp) }
        }
        when (h.phase) {
            "lobby" -> Center("🎬", "You're in!", "Look at the TV. The game starts when the host is ready.")
            "question" -> {
                val q = h.question ?: return@Column
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(h.index) { while (true) { now = System.currentTimeMillis(); delay(250) } }
                val left = ((s.deadline - now + 999) / 1000).coerceAtLeast(0)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Text("Question ${h.index + 1} of ${h.total}", color = TttColors.Muted, modifier = Modifier.weight(1f))
                    Text("${left}s", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Text(q.prompt, fontWeight = FontWeight.Bold, fontSize = 19.sp, modifier = Modifier.padding(vertical = 12.dp))
                if (myChoice != null) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(TttColors.Card).padding(vertical = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("🔒", fontSize = 40.sp)
                        Text("Locked in", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(top = 8.dp))
                        Text("Waiting for everyone…", color = TttColors.Muted)
                    }
                } else {
                    val haptics = LocalHapticFeedback.current
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        q.options.forEachIndexed { i, text ->
                            OptionButton(i, text) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                vm.answer(i)
                            }
                        }
                    }
                }
            }
            "reveal" -> {
                val answer = h.reveal?.answer ?: 0
                Center(
                    if (right) "✓" else if (myChoice == null) "⏱" else "✗",
                    if (right) "Correct!" else if (myChoice == null) "Too slow" else "Not this time",
                    buildString {
                        if (right && mine != null) append("+${mine.delta} points") else h.question?.options?.getOrNull(answer)?.let { append("Answer: $it") }
                        if (mine != null) append("\n\nYou're #${myIndex + 1} of ${h.standings.size}")
                    },
                )
            }
            else -> Center(
                if (myIndex == 0) "🏆" else if (myIndex in 1..2) "🎉" else "🎬",
                if (myIndex >= 0) "You finished #${myIndex + 1}" else "Game over",
                (mine?.let { "%,d points".format(it.score) + "\n\n" } ?: "") + "The host can start another round. Stay on this screen.",
            )
        }
    }
}

@Composable
private fun JoinForm(vm: TriviaPlayViewModel, onBack: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = TttColors.Yellow, cursorColor = TttColors.Yellow,
        focusedTextColor = TttColors.Text, unfocusedTextColor = TttColors.Text,
    )
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.padding(bottom = 8.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text("TTT TRIVIA PARTY", color = TttColors.Yellow, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Text("Join the game", fontWeight = FontWeight.Black, fontSize = 30.sp)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = s.code, onValueChange = vm::setCode, singleLine = true,
            label = { Text("Room code (on the TV)") }, placeholder = { Text("ABCD") },
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = 12.sp, textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Next),
            colors = fieldColors, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = s.name, onValueChange = vm::setName, singleLine = true, label = { Text("Your name") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { vm.join() }),
            colors = fieldColors, modifier = Modifier.fillMaxWidth(),
        )
        when (s.status) {
            "notfound" -> ErrorBox("No game found with that code. Check the code on the TV.")
            "error" -> ErrorBox("Couldn't connect. Check your internet and try again.")
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = vm::join,
            enabled = s.code.length == 4 && s.name.isNotBlank() && s.status != "joining",
            colors = ButtonDefaults.buttonColors(containerColor = TttColors.Yellow, contentColor = Color.Black),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text(if (s.status == "joining") "Joining…" else "Join", fontWeight = FontWeight.Black, fontSize = 18.sp) }
        Spacer(Modifier.height(32.dp))
        Text("Hosting a game?", fontWeight = FontWeight.Bold)
        Text(
            "Open TTT on your Android TV, or go to tvtime.online/party on a TV or laptop. Friends join with the code.",
            color = TttColors.Muted, fontSize = 14.sp,
        )
        Text(
            "Open tvtime.online/party", color = TttColors.Yellow, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 8.dp).clickable { openWeb(context, "/party") },
        )
    }
}

@Composable
private fun ErrorBox(text: String) {
    Text(
        text, color = Color(0xFFFCA5A5), fontSize = 14.sp,
        modifier = Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x1AEF4444)).padding(12.dp),
    )
}

@Composable
private fun OptionButton(i: Int, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 84.dp).clip(RoundedCornerShape(16.dp)).background(Color(Trivia.OPTION_COLORS[i]))
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(Trivia.OPTION_SHAPES[i], fontSize = 24.sp, color = Color.White)
        Text(text, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun Center(icon: String, title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(icon, fontSize = 60.sp, color = Color.White)
        Text(title, fontWeight = FontWeight.Black, fontSize = 28.sp, color = Color.White, modifier = Modifier.padding(top = 12.dp), textAlign = TextAlign.Center)
        Text(body, color = Color.White.copy(alpha = 0.8f), fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}
