@file:OptIn(ExperimentalTvMaterial3Api::class)

package nl.kijk.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/**
 * Kleuren en maten volgens de tvOS Human Interface Guidelines:
 * donkere weergave, systeemblauw als accent, grijze secundaire tekst,
 * en een veilige marge van ±5 % rondom (overscan).
 */
object Kijk {
    // HIRU Silver Wing-tokens (design_tokens.json v1.0); oude namen blijven zodat alle schermen meegaan
    val Background = Hiru.Background
    val Elevated = Hiru.SurfaceRaised
    val Fill = Hiru.Surface                // ongefocust element
    val FillSelected = Hiru.SurfaceCurrent // geselecteerd, niet gefocust
    val AccentSoft = Color(0x400A84FF)     // lopende uitzending
    val Focused = Hiru.SurfaceFocus        // gefocust vlak (donker blijft donker)
    val Accent = Hiru.Accent
    val Live = Hiru.Live
    val Secondary = Hiru.TextSecondary
    val SecondaryOnFocus = Hiru.TextSecondary
    val Separator = Hiru.BorderSubtle

    val SafeH = 48.dp
    val SafeV = 27.dp
    val Corner = 12.dp

    val LargeTitle = 30.sp
    val Title = 22.sp
    val Headline = 17.sp
    val Body = 15.sp
    val Caption = 13.sp

    val Bold = FontWeight.Bold
    val Semibold = FontWeight.SemiBold
    val Medium = FontWeight.Medium
}

/** HIRU Silver Wing design-tokens. */
object Hiru {
    val Background = Color(0xFF080B0F)
    val Surface = Color(0xFF11161D)
    val SurfaceRaised = Color(0xFF111923)
    val SurfaceCurrent = Color(0xFF15212E)
    val SurfaceFocus = Color(0xFF142B43)
    val SurfaceActiveFocus = Color(0xFF173B60)
    val SurfacePast = Color(0xFF0E131A)
    val Border = Color(0xFF354352)
    val BorderSubtle = Color(0xFF263646)
    val Titanium = Color(0xFF5E687A)
    val Silver = Color(0xFFC9D3DF)
    val Text = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFFA2B3C5)
    val TextMuted = Color(0xFF8095AA)
    val Accent = Color(0xFF0A84FF)
    val Highlight = Color(0xFF40A0FF)
    val FocusEdge = Color(0xFFBFE6FF)
    val Live = Color(0xFFFF535A)
    val Glass = Color(0xE60B1017)          // donker glas voor dialogen en overlays

    val RadiusTile = 12.dp
    val RadiusEpg = 5.dp
    val RadiusDialog = 16.dp

    const val FOCUS_MS = 150
    const val NAV_MS = 180
    const val PRESS_MS = 90
    const val SCREEN_MS = 200
    const val TILE_SCALE = 1.03f
}

@Composable
fun KijkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Kijk.Accent,
            background = Kijk.Background,
            surface = Kijk.Background,
            onSurface = Color.White,
            onBackground = Color.White,
        ),
        // Tekst buiten een kaart was anders zwart (onleesbaar op de donkere achtergrond)
        content = { androidx.compose.runtime.CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides Color.White, content = content) },
    )
}
