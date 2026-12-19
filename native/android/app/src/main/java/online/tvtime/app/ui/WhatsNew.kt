package online.tvtime.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Bump AppViewModel.WHATS_NEW_VERSION when this list changes. */
private val NEW_IN_THIS_VERSION = listOf(
    "⚡ Rebuilt as a native Android app: faster and smoother",
    "✅ One tap marks your next episode watched",
    "📅 New Upcoming tab with every new episode from your shows",
    "▶️ Where to watch opens the show straight in Netflix, Prime and more",
    "📺 On Android TV: made for your remote",
)

@Composable
fun WhatsNewDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = TttColors.Card,
        title = { Text("What's new in TTT", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NEW_IN_THIS_VERSION.forEach { Text(it, color = TttColors.Text) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Got it", color = TttColors.Yellow) } },
    )
}
