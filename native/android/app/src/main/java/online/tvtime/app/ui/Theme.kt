package online.tvtime.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Same palette as the website (tailwind.config.ts / globals.css). */
object TttColors {
    val Bg = Color(0xFF141414)
    val Card = Color(0xFF1F1F1F)
    val CardHigh = Color(0xFF2A2A2A)
    val Yellow = Color(0xFFFFD200)
    val Text = Color(0xFFF5F5F5)
    val Muted = Color(0xFFA3A3A3)
    val Error = Color(0xFFF87171)
}

private val scheme = darkColorScheme(
    primary = TttColors.Yellow,
    onPrimary = Color.Black,
    secondary = TttColors.Yellow,
    onSecondary = Color.Black,
    background = TttColors.Bg,
    onBackground = TttColors.Text,
    surface = TttColors.Bg,
    onSurface = TttColors.Text,
    surfaceVariant = TttColors.Card,
    onSurfaceVariant = TttColors.Muted,
    surfaceContainer = TttColors.Card,
    surfaceContainerHigh = TttColors.CardHigh,
    outline = Color(0xFF3A3A3A),
    error = TttColors.Error,
)

@Composable
fun TttTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, content = content)
