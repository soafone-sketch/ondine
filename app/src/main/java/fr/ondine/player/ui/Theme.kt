package fr.ondine.player.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import fr.ondine.player.R

val Ink = Color(0xFF0B191D)
val Deep = Color(0xFF13262B)
val Raised = Color(0xFF1C343A)
val Foam = Color(0xFFEAF3F1)
val Mist = Color(0xFF9DB4B5)
val Apricot = Color(0xFFFFB088)
val Lagoon = Color(0xFF79D3C0)

private val Display = FontFamily(
    Font(R.font.bricolage_semibold, FontWeight.SemiBold),
    Font(R.font.bricolage_extrabold, FontWeight.ExtraBold),
)

private val colors = darkColorScheme(
    primary = Apricot,
    onPrimary = Color(0xFF3A1804),
    primaryContainer = Color(0xFF5A3017),
    onPrimaryContainer = Color(0xFFFFDCC9),
    secondary = Lagoon,
    onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF23454A),
    onSecondaryContainer = Foam,
    background = Ink,
    onBackground = Foam,
    surface = Ink,
    onSurface = Foam,
    surfaceVariant = Raised,
    onSurfaceVariant = Mist,
    surfaceContainerLow = Deep,
    surfaceContainer = Deep,
    surfaceContainerHigh = Raised,
    surfaceContainerHighest = Raised,
    outline = Color(0xFF54706F),
    outlineVariant = Color(0xFF2A454A),
    error = Color(0xFFFFB4AB),
)

private val type = Typography().let { base ->
    base.copy(
        displaySmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 38.sp, lineHeight = 42.sp),
        headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 32.sp),
        titleLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 26.sp),
    )
}

@Composable
fun OndineTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colors, typography = type, content = content)
