package com.malmostosa.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.malmostosa.R

/** Same tokens as web/style.css: the black tee and the same print on a white tee. */
@Immutable
data class MalmColors(
    val bg: Color, val surface: Color, val surface2: Color, val line: Color,
    val ink: Color, val ink2: Color,
    val pink: Color, val pinkInk: Color, val pinkSoft: Color, val onPink: Color,
    val bubbleAlt: Color, val seriesMe: Color, val seriesThem: Color, val stoneHi: Color,
    val dark: Boolean,
)

val DarkColors = MalmColors(
    bg = Color(0xFF090909), surface = Color(0xFF121112), surface2 = Color(0xFF1B181A), line = Color(0xFF2A2629),
    ink = Color(0xFFF3EEF0), ink2 = Color(0xFFA79DA2),
    pink = Color(0xFFE8106E), pinkInk = Color(0xFFFF2E88), pinkSoft = Color(0xFF3A0D22), onPink = Color.White,
    bubbleAlt = Color(0xFF2A1520), seriesMe = Color(0xFFFF2E88), seriesThem = Color(0xFFE9E2E6), stoneHi = Color(0xFFFFE3EF),
    dark = true,
)

val LightColors = MalmColors(
    bg = Color(0xFFF7F3F5), surface = Color.White, surface2 = Color(0xFFF1EAEE), line = Color(0xFFE4D9DF),
    ink = Color(0xFF161214), ink2 = Color(0xFF675C62),
    pink = Color(0xFFE8106E), pinkInk = Color(0xFFC4095B), pinkSoft = Color(0xFFFDE3EE), onPink = Color.White,
    bubbleAlt = Color(0xFFF6E4EC), seriesMe = Color(0xFFE8106E), seriesThem = Color(0xFF3D3539), stoneHi = Color(0xFFFFD0E4),
    dark = false,
)

// cobalt, chosen in Settings: the greys lose their pink tint too
val CobaltDark = DarkColors.copy(
    surface = Color(0xFF111215), surface2 = Color(0xFF18191D), line = Color(0xFF26272C), ink = Color(0xFFEFF0F4), ink2 = Color(0xFF9EA0AB),
    pink = Color(0xFF2B50E6), pinkInk = Color(0xFF5C82FF), pinkSoft = Color(0xFF101A3D),
    bubbleAlt = Color(0xFF151C2E), seriesMe = Color(0xFF5C82FF), seriesThem = Color(0xFFE2E4EA), stoneHi = Color(0xFFDCE5FF),
)

val CobaltLight = LightColors.copy(
    bg = Color(0xFFF5F5F7), surface2 = Color(0xFFECEDF1), line = Color(0xFFDCDEE5), ink = Color(0xFF131418), ink2 = Color(0xFF5F6170),
    pink = Color(0xFF2B50E6), pinkInk = Color(0xFF1F3FC4), pinkSoft = Color(0xFFE3E9FD),
    bubbleAlt = Color(0xFFE6EBF8), seriesMe = Color(0xFF2B50E6), seriesThem = Color(0xFF35373F), stoneHi = Color(0xFFD0DBFF),
)

// red, chosen in Settings: warm greys as the fuchsia
val RedDark = DarkColors.copy(
    pink = Color(0xFFD42A2A), pinkInk = Color(0xFFFF5A52), pinkSoft = Color(0xFF3A0E10),
    bubbleAlt = Color(0xFF2A1416), seriesMe = Color(0xFFFF5A52), stoneHi = Color(0xFFFFE0DE),
)

val RedLight = LightColors.copy(
    pink = Color(0xFFD42A2A), pinkInk = Color(0xFFB5161B), pinkSoft = Color(0xFFFDE4E3),
    bubbleAlt = Color(0xFFF7E3E2), seriesMe = Color(0xFFD42A2A), stoneHi = Color(0xFFFFD3D0),
)

/** The accent colour, chosen in Settings; fuchsia is the brand and the default for everyone. */
enum class Accent(val label: String) { FUCHSIA("Fucsia"), COBALT("Cobalto"), RED("Rosso") }

object Space { val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp; val s5 = 24.dp; val s6 = 32.dp; val s7 = 48.dp; val s8 = 64.dp }

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
object Fonts {
    val paint = FontFamily(Font(R.font.rubik_wet_paint))
    val brush = FontFamily(Font(R.font.nanum_brush_script))
    val script = FontFamily(Font(R.font.caveat))
    val ui = FontFamily(
        listOf(400, 500, 700, 800).map { w ->
            Font(R.font.montserrat, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
        }
    )
}

object Type {
    val body = TextStyle(fontFamily = Fonts.ui, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 22.sp)
    val small = TextStyle(fontFamily = Fonts.ui, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 19.sp)
    val tiny = TextStyle(fontFamily = Fonts.ui, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, lineHeight = 16.sp)
    val title = TextStyle(fontFamily = Fonts.ui, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp)
    val h3 = TextStyle(fontFamily = Fonts.ui, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, lineHeight = 21.sp)
    val label = TextStyle(fontFamily = Fonts.ui, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp)
    val brush = TextStyle(fontFamily = Fonts.brush, fontSize = 30.sp, lineHeight = 32.sp)
    val paint = TextStyle(fontFamily = Fonts.paint, fontSize = 36.sp, lineHeight = 38.sp)
}

val LocalMalm = staticCompositionLocalOf { DarkColors }
/** Who uses the app and who they write to: the words on every screen. */
val LocalProfile = staticCompositionLocalOf { com.malmostosa.core.Profile.DEFAULT }

enum class ThemeChoice { DARK, LIGHT, SYSTEM }

@Composable
fun MalmTheme(choice: ThemeChoice, profile: com.malmostosa.core.Profile = com.malmostosa.core.Profile.DEFAULT,
              accent: Accent = Accent.FUCHSIA, content: @Composable () -> Unit) {
    val dark = when (choice) { ThemeChoice.DARK -> true; ThemeChoice.LIGHT -> false; ThemeChoice.SYSTEM -> isSystemInDarkTheme() }
    val c = when (accent) {
        Accent.FUCHSIA -> if (dark) DarkColors else LightColors
        Accent.COBALT -> if (dark) CobaltDark else CobaltLight
        Accent.RED -> if (dark) RedDark else RedLight
    }
    val scheme = if (dark) darkColorScheme(primary = c.pink, onPrimary = c.onPink, background = c.bg, surface = c.surface, onSurface = c.ink, onBackground = c.ink)
    else lightColorScheme(primary = c.pink, onPrimary = c.onPink, background = c.bg, surface = c.surface, onSurface = c.ink, onBackground = c.ink)
    androidx.compose.runtime.CompositionLocalProvider(LocalMalm provides c, LocalProfile provides profile) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
