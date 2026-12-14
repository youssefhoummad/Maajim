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

// Calm-minimal identity: quiet petrol, ivory/white surfaces, restrained gold.
val Petrol = Color(0xFF12665E)
val PetrolDark = Color(0xFF164C46)
val Gold = Color(0xFFB99458)
val Ivory = Color(0xFFF7F5EF)
val Paper = Color(0xFFFFFFFF)
val InkGray = Color(0xFF777872)
val Brown = Color(0xFF49392D) // kept for legacy references; avoid in new UI

val PlexFamily = FontFamily(Font(R.font.plex_regular, FontWeight.Normal), Font(R.font.plex_medium, FontWeight.Medium), Font(R.font.plex_bold, FontWeight.Bold))
val AmiriFamily = FontFamily(Font(R.font.amiri_regular, FontWeight.Normal), Font(R.font.amiri_bold, FontWeight.Bold))
val NaskhFamily = FontFamily(Font(R.font.noto_naskh, FontWeight.Normal), Font(R.font.noto_naskh, FontWeight.Bold))

/** The Madinah mushaf hand (KFGQPC Uthman Taha Naskh, shipped unmodified), for the Quran card only.
 *  Its line box is 1.68em - ascent 2300 / descent 1150 at 2048 units - so the card sets its own
 *  line height from the font rather than reusing the entry text's. */
val QuranFamily = FontFamily(Font(R.font.uthman_taha_naskh, FontWeight.Normal))
val QuranLineBox = 1.70f
/** The device's own font, for the النظام choice. */
val SystemFamily = FontFamily.Default

/**
 * The entry font chosen in Settings; every book's content text uses it.
 * "system" is the device font, "custom" the font file the user picked from their own storage
 * (null when that file has gone missing, in which case Amiri stands in).
 */
fun entryFontOf(key: String, custom: FontFamily? = null): FontFamily = when (key) {
    "system" -> SystemFamily
    "custom" -> custom ?: AmiriFamily
    else -> AmiriFamily
}

private val light = lightColorScheme(
    primary = Petrol, onPrimary = Color.White, secondary = Gold, onSecondary = Color.White,
    primaryContainer = Color(0xFFD9E8E4), onPrimaryContainer = Color(0xFF0B3330),
    secondaryContainer = Color(0xFFEFE4D2), onSecondaryContainer = Color(0xFF4A3B22),
    background = Ivory, onBackground = Color(0xFF33332F), surface = Paper, onSurface = Color(0xFF33332F),
    surfaceVariant = Color(0xFFEDEAE2), onSurfaceVariant = InkGray, outline = Color(0xFFCFCBC2),
    surfaceContainer = Color(0xFFF3F0E9), surfaceContainerHigh = Color(0xFFEDEAE2), surfaceContainerLowest = Paper,
)
private val dark = darkColorScheme(
    primary = Color(0xFF5FB0A7), onPrimary = Color(0xFF0B2A27), secondary = Gold, onSecondary = Color(0xFF2A2214),
    primaryContainer = Color(0xFF155048), onPrimaryContainer = Color(0xFFCDEAE4),
    secondaryContainer = Color(0xFF4A3B22), onSecondaryContainer = Color(0xFFEFE4D2),
    background = Color(0xFF101614), onBackground = Color(0xFFE8E6E0), surface = Color(0xFF18201D), onSurface = Color(0xFFE8E6E0),
    surfaceVariant = Color(0xFF242E2A), onSurfaceVariant = Color(0xFFA8ACA4), outline = Color(0xFF4A554F),
    surfaceContainer = Color(0xFF1B2421), surfaceContainerHigh = Color(0xFF222C28), surfaceContainerLowest = Color(0xFF0C110F),
)

private fun style(size: Int, w: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = PlexFamily, fontWeight = w, fontSize = size.sp, lineHeight = (size * 1.5).sp)
private val typo = Typography(
    headlineMedium = style(26, FontWeight.SemiBold), titleLarge = style(21, FontWeight.SemiBold), titleMedium = style(17, FontWeight.Medium),
    bodyLarge = style(16), bodyMedium = style(14), bodySmall = style(12), labelLarge = style(14, FontWeight.Medium),
    labelMedium = style(12, FontWeight.Medium), labelSmall = style(11),
)

@Composable
fun MaajimTheme(mode: String, content: @Composable () -> Unit) {
    val isDark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (isDark) dark else light, typography = typo, content = content)
}

/** Header bar color: deep petrol in light mode, darker still in dark mode so light text stays readable. */
@Composable
fun headerBg(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF0D2420) else PetrolDark
