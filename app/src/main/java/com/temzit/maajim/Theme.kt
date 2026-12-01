package com.temzit.maajim

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Petrol = Color(0xFF075B55)
val Gold = Color(0xFFC58A35)
val Ivory = Color(0xFFF7F2E8)
val Brown = Color(0xFF49392D)

val PlexFamily = FontFamily(Font(R.font.plex_regular, FontWeight.Normal), Font(R.font.plex_medium, FontWeight.Medium), Font(R.font.plex_bold, FontWeight.Bold))
val AmiriFamily = FontFamily(Font(R.font.amiri_regular, FontWeight.Normal), Font(R.font.amiri_bold, FontWeight.Bold))
val NaskhFamily = FontFamily(Font(R.font.noto_naskh, FontWeight.Normal), Font(R.font.noto_naskh, FontWeight.Bold))

private val light = lightColorScheme(
    primary = Petrol, onPrimary = Ivory, secondary = Gold, onSecondary = Color.White,
    primaryContainer = Color(0xFFD6E6E2), onPrimaryContainer = Color(0xFF03302D),
    secondaryContainer = Color(0xFFF1DFC2), onSecondaryContainer = Brown,
    background = Ivory, onBackground = Brown, surface = Ivory, onSurface = Brown,
    surfaceVariant = Color(0xFFEDE5D4), onSurfaceVariant = Color(0xFF6B5A4B), outline = Color(0xFFB9A98F),
    surfaceContainer = Color(0xFFEFE8D8), surfaceContainerHigh = Color(0xFFE9E0CE), surfaceContainerLowest = Color(0xFFFBF8F1),
)
private val dark = darkColorScheme(
    primary = Color(0xFF4FB3AA), onPrimary = Color(0xFF00201E), secondary = Gold, onSecondary = Color(0xFF2A1A05),
    primaryContainer = Color(0xFF0B4D48), onPrimaryContainer = Color(0xFFCDEAE6),
    secondaryContainer = Color(0xFF4A3516), onSecondaryContainer = Color(0xFFF3DDB8),
    background = Color(0xFF14110E), onBackground = Ivory, surface = Color(0xFF14110E), onSurface = Ivory,
    surfaceVariant = Color(0xFF2A241E), onSurfaceVariant = Color(0xFFCFC3B1), outline = Color(0xFF7D6F5E),
    surfaceContainer = Color(0xFF1D1813), surfaceContainerHigh = Color(0xFF27201A), surfaceContainerLowest = Color(0xFF0F0C0A),
)

private fun style(size: Int, w: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = PlexFamily, fontWeight = w, fontSize = size.sp, lineHeight = (size * 1.5).sp)
private val typo = Typography(
    headlineMedium = style(26, FontWeight.Bold), titleLarge = style(21, FontWeight.Bold), titleMedium = style(17, FontWeight.Medium),
    bodyLarge = style(16), bodyMedium = style(14), bodySmall = style(12), labelLarge = style(14, FontWeight.Medium),
    labelMedium = style(12, FontWeight.Medium), labelSmall = style(11),
)

@Composable
fun MaajimTheme(mode: String, content: @Composable () -> Unit) {
    val isDark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (isDark) dark else light, typography = typo, content = content)
}

/** Header bar color: petrol in light mode, a deeper petrol in dark mode so ivory text and gold subtitle stay readable. */
@Composable
fun headerBg(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF0B4D48) else Petrol
