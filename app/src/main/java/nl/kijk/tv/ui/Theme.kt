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
    // Kleuren volgen de gekozen huisstijl (Look.noria): Hamon = staal en blauw, NORIA = obsidiaan, messing en goud.
    // Lezen in een composable of tekenfunctie = automatisch opnieuw tekenen als de huisstijl wisselt.
    val Background get() = if (Look.noria) Color(0xFF100E0B) else Color(0xFF0B0B0F)
    val Elevated get() = if (Look.noria) Color(0xFF211B15) else Color(0xFF1C1C22)
    val Fill get() = if (Look.noria) Color(0x1FF5E9D1) else Color(0x1AFFFFFF)                 // ongefocust element
    val FillSelected get() = if (Look.noria) Color(0x66BC914F) else Color(0x660A84FF)         // geselecteerd, niet gefocust
    val AccentSoft get() = if (Look.noria) Color(0x40E8BD70) else Color(0x400A84FF)           // lopende uitzending in de gids
    val Focused get() = if (Look.noria) Color(0xFFF5E9D1) else Color(0xFFF2F2F7)              // gefocust: licht "opgetild" element
    val Accent get() = if (Look.noria) Color(0xFFE8BD70) else Color(0xFF0A84FF)               // systemBlue / amber-goud
    val Live = Color(0xFFFF453A)           // systemRed (donker): alleen live en opnemen, in beide stijlen
    val Secondary get() = if (Look.noria) Color(0xFFC5B79C) else Color(0xFF98989F)            // secondaryLabel / gedempt ivoor
    val SecondaryOnFocus get() = if (Look.noria) Color(0xFF6B5A44) else Color(0xFF55555C)
    val Separator get() = if (Look.noria) Color(0x33BC914F) else Color(0x26FFFFFF)

    val SafeH = 48.dp
    val SafeV = 27.dp
    val Corner = 14.dp

    val LargeTitle = 30.sp
    val Title = 22.sp
    val Headline = 17.sp
    val Body = 15.sp
    val Caption = 13.sp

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
            onSurface = Color.White,
            onBackground = Color.White,
        ),
        // Tekst buiten een kaart was anders zwart (onleesbaar op de donkere achtergrond)
        content = { androidx.compose.runtime.CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides Color.White, content = content) },
    )
}
