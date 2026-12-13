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

/** ORBIT-ontwerp (DESIGN_TOKENS.json v1.0): bijna-zwart marineblauw, ingetogen blauw, één heldere cyaan focus. */
object Orbit {
    val Background = Color(0xFF050A10)
    val Surface = Color(0xFF101B28)
    val Raised = Color(0xFF162534)
    val Border = Color(0xFF2B3D4D)
    val Text = Color(0xFFF3F7FC)
    val Secondary = Color(0xFFA6B6C7)
    val Blue = Color(0xFF0A84FF)
    val Focus = Color(0xFF43D1FF)
    val FocusFill = Color(0xFF102A40)
    val Live = Color(0xFFEF3038)
    val Success = Color(0xFF66C69A)
    val Warning = Color(0xFFFFC766)
    val Disabled = Color(0xFF647282)
    val Scrim = Color(0xE6050A10)
    val CurrentFill = Color(0xFF13263A)   // gids: wat nu loopt
    val Panel = Color(0xF20A121B)         // zijpanelen in de speler
    val Radius = 8.dp
    val FocusWidth = 2.dp
}

/** Oude namen, nu met ORBIT-waarden: zo volgen alle schermen het nieuwe palet. */
object Kijk {
    val Background = Orbit.Background
    val Elevated = Orbit.Raised
    val Fill = Orbit.Surface
    val FillSelected = Orbit.FocusFill
    val AccentSoft = Color(0x400A84FF)
    val Focused = Orbit.Surface
    val Accent = Orbit.Blue
    val Live = Orbit.Live
    val Secondary = Orbit.Secondary
    val SecondaryOnFocus = Orbit.Secondary
    val Separator = Orbit.Border

    val SafeH = 48.dp
    val SafeV = 27.dp
    val Corner = 8.dp

    // ORBIT-typografie (typography_px op 1920 breed, tv = 960 dp): schermtitel 48, sectie 32, kaarttitel 25, tekst 24, info 20
    val LargeTitle = 24.sp
    val Title = 16.sp
    val Headline = 13.sp
    val Body = 12.sp
    val Caption = 10.sp

    val Bold = FontWeight.Bold
    val Semibold = FontWeight.SemiBold
    val Medium = FontWeight.Medium
}

@Composable
fun KijkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Kijk.Accent,
            background = Kijk.Background,
            surface = Kijk.Background,
            onSurface = Orbit.Text,
            onBackground = Orbit.Text,
        ),
        // Tekst buiten een kaart was anders zwart (onleesbaar op de donkere achtergrond)
        content = { androidx.compose.runtime.CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides Color.White, content = content) },
    )
}
