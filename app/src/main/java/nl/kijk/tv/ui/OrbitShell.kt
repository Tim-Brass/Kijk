@file:OptIn(ExperimentalTvMaterial3Api::class)

package nl.kijk.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import nl.kijk.tv.R

/** ORBIT-menubalk (maten in pixels van het 1920×1080-ontwerp; u = dp per ontwerppixel). */
object OrbitNav {
    const val BAR_H = 104f
    const val LOGO_X = 72f
    const val LOGO = 56f
    const val PILL_H = 60f
    const val GAP = 18f
    const val ICON_BTN = 60f
}

class OrbitTab(val label: String, val icon: Int)

val ORBIT_TABS = listOf(
    OrbitTab("Thuis", R.drawable.orbit_ic_home),
    OrbitTab("Live", R.drawable.orbit_ic_live),
    OrbitTab("Gids", R.drawable.orbit_ic_guide),
    OrbitTab("Films", R.drawable.orbit_ic_films),
    OrbitTab("Series", R.drawable.orbit_ic_series),
)

private fun navBorder(w: Dp, c: androidx.compose.ui.graphics.Color, shape: Shape) = Border(BorderStroke(w, c), inset = 1.dp, shape = shape)

/**
 * Knop in de menubalk. Rust: alleen icoon + tekst; actief tabblad: blauwe tint met dunne blauwe rand;
 * focus: cyaan rand (één focusdoel); actief blijft zichtbaar als de focus elders staat. Geen schaal, geen gloed.
 */
@Composable
fun OrbitNavPill(
    label: String?, icon: Int, active: Boolean, u: Dp, modifier: Modifier = Modifier,
    contentDescription: String? = label, onClick: () -> Unit,
) {
    val shape = if (label == null) CircleShape else RoundedCornerShape(50)
    val fs = with(LocalDensity.current) { (u * 28f).toSp() }
    Surface(
        onClick = onClick,
        modifier = modifier.height(u * OrbitNav.PILL_H).then(if (label == null) Modifier.width(u * OrbitNav.ICON_BTN) else Modifier),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(),
        border = ClickableSurfaceDefaults.border(
            border = if (active) navBorder(1.5.dp, Orbit.Blue, shape) else Border.None,
            focusedBorder = navBorder(Orbit.FocusWidth, Orbit.Focus, shape),
            pressedBorder = navBorder(Orbit.FocusWidth, Orbit.Focus, shape),
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (active) Orbit.FocusFill else androidx.compose.ui.graphics.Color.Transparent,
            contentColor = Orbit.Text,
            focusedContainerColor = if (active) Orbit.FocusFill else Orbit.Surface,
            focusedContentColor = Orbit.Text,
            pressedContainerColor = Orbit.Background, pressedContentColor = Orbit.Text,
        ),
    ) {
        // breedte volgt de inhoud (fillMaxSize zou de pil de hele balk laten vullen)
        Row(
            (if (label == null) Modifier.fillMaxSize() else Modifier.fillMaxHeight()).padding(horizontal = if (label == null) 0.dp else u * 22f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (label == null) Arrangement.Center else Arrangement.Start,
        ) {
            Image(painterResource(icon), contentDescription, Modifier.size(u * 32f),
                colorFilter = ColorFilter.tint(if (active || label == null) Orbit.Text else Orbit.Secondary))
            if (label != null) {
                Spacer(Modifier.width(u * 12f))
                Label(label, size = fs, weight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) Orbit.Text else Orbit.Secondary)
            }
        }
    }
}

/** Dunne verticale scheidingslijn in de menubalk. */
@Composable
fun OrbitNavDivider(u: Dp) {
    Box(Modifier.padding(horizontal = u * 18f).width(1.dp).height(u * 52f).background(Orbit.Border))
}
