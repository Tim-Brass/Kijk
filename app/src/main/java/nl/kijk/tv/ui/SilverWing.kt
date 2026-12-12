package nl.kijk.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import nl.kijk.tv.R

/**
 * HIRU Silver Wing-menubalk (ontwerp/hiru/silver_wing). Alle maten in pixels van het 1920×1080-ontwerp (× u).
 * Lagen: vleugel (achtergrond, in Home), logo, knoppen met echte tekst + vector-iconen, rechts drie icoonknoppen.
 * Toestanden: standaard · focus (blauwe pil + gloed) · actief (blauwe onderlijn, ook zonder focus) · actief+focus (sterkst)
 * · ingedrukt (donkerder, iets kleiner) · uitgeschakeld (gedimd). Overgang ~180 ms.
 */
object Wing {
    const val BAR_H = 240f            // hoogte van de vleugel-afbeelding
    const val CONTENT_TOP = 186f      // hier begint de inhoud eronder
    const val LOGO_H = 80f
    const val LOGO_W = LOGO_H * (1125f / 384f)
    const val LOGO_X = 58f
    const val LOGO_Y = 42f
    const val PILL_Y = 124f
    const val PILL_H = 54f
    const val WIDE_W = 176f
    const val ICON_W = 64f
    const val NAV_X = 330f
    const val GAP = 16f
    const val ICONS_END = 1824f        // rechterrand van de icoonknoppen (veilige marge)
    const val CLOCK_END = 1580f        // rechterrand van de klok / update-melding
    val Blue = Color(0xFF0A84FF)
    val BlueLight = Color(0xFF40A0FF)
    val Text = Color(0xFFF5F5F7)
}

class WingItem(val label: String, val icon: Int, val wide: Boolean)

val WING_MENU = listOf(
    WingItem("Thuis", R.drawable.hiru_ic_thuis, true),
    WingItem("Live", R.drawable.hiru_ic_live, true),
    WingItem("Gids", R.drawable.hiru_ic_gids, true),
    WingItem("Films", R.drawable.hiru_ic_films, true),
    WingItem("Series", R.drawable.hiru_ic_series, true),
    WingItem("Zoeken", R.drawable.hiru_ic_zoeken, false),
    WingItem("Instellingen", R.drawable.hiru_ic_instellingen, false),
    WingItem("Afsluiten", R.drawable.hiru_ic_exit, false),
)

/** x-positie (referentiepixels) van menu-item [i]. */
fun wingItemX(i: Int): Float =
    if (i < 5) Wing.NAV_X + i * (Wing.WIDE_W + Wing.GAP)
    else Wing.ICONS_END - (8 - i) * Wing.ICON_W - (7 - i) * Wing.GAP

/**
 * Eén knop van de Silver Wing-balk. [interactive] = false tekent alleen de rusttoestand (laadscherm), zonder focus of klik.
 */
@Composable
fun WingButton(item: WingItem, active: Boolean, u: Dp, modifier: Modifier = Modifier, enabled: Boolean = true,
               interactive: Boolean = true, forceFocused: Boolean = false, onClick: () -> Unit = {}) {
    var focusedState by remember { mutableStateOf(false) }
    val focused = focusedState || forceFocused
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val f by animateFloatAsState(if (focused && enabled) 1f else 0f, tween(180), label = "wingFocus")
    val a by animateFloatAsState(if (active && enabled) 1f else 0f, tween(180), label = "wingActive")
    val p by animateFloatAsState(if (pressed) 1f else 0f, tween(90), label = "wingPress")
    val w = u * (if (item.wide) Wing.WIDE_W else Wing.ICON_W)
    val h = u * Wing.PILL_H
    // gloed buiten de knop (niet afgesneden door de klikvorm)
    Box(modifier.zIndex(if (focused) 1f else 0f).size(w, h).graphicsLayer {
        val s = 1f - 0.03f * p; scaleX = s; scaleY = s; alpha = if (enabled) 1f else 0.4f
    }.drawBehind {
        val cr = CornerRadius(size.height / 2)
        val strength = f * (0.75f + 0.25f * a)
        if (strength > 0.01f) for ((sw, al) in listOf(26f to 0.05f, 18f to 0.09f, 11f to 0.16f, 6f to 0.28f))
            drawRoundRect(Wing.Blue.copy(alpha = al * strength), cornerRadius = cr, style = Stroke(u.toPx() * sw))
    }) {
        val content: @Composable () -> Unit = {
            Box(Modifier.fillMaxSize().drawBehind {
                val cr = CornerRadius(size.height / 2)
                // vulling: rustig donker glas; focus → diep blauw; actief+focus → helderder blauw; ingedrukt → donkerder
                val base = Color(0x8C0E1118)
                val focusTop = Color(0xFF0E3A78).copy(alpha = 0.92f); val focusBottom = Color(0xFF07214A).copy(alpha = 0.92f)
                drawRoundRect(base, cornerRadius = cr)
                if (f > 0f) drawRoundRect(Brush.verticalGradient(listOf(
                    lerpC(focusTop, Color(0xFF1456B0), a), lerpC(focusBottom, Color(0xFF0A3270), a))), alpha = f * (1f - 0.35f * p), cornerRadius = cr)
                // rand: in rust een haarlijn, bij focus helder blauw
                val edge = lerpC(Color(0x33FFFFFF), lerpC(Wing.BlueLight, Color(0xFF9FD2FF), a), f)
                val ew = u.toPx() * (1.2f + 1.8f * f)
                drawRoundRect(edge, topLeft = Offset(ew / 2, ew / 2), size = Size(size.width - ew, size.height - ew), cornerRadius = cr, style = Stroke(ew))
                // actieve pagina: korte blauwe onderlijn met gloed, ook als de focus elders staat
                if (a > 0f) {
                    val lw = size.width * (if (item.wide) 0.36f else 0.5f); val lh = u.toPx() * 3f
                    val y = size.height + u.toPx() * 7f
                    drawRoundRect(Wing.Blue.copy(alpha = 0.35f * a), topLeft = Offset((size.width - lw) / 2 - lh, y - lh), size = Size(lw + 2 * lh, lh * 3), cornerRadius = CornerRadius(lh * 1.5f))
                    drawRoundRect(Wing.BlueLight.copy(alpha = a), topLeft = Offset((size.width - lw) / 2, y), size = Size(lw, lh), cornerRadius = CornerRadius(lh / 2))
                }
            }, contentAlignment = Alignment.Center) {
                val tint = when {
                    !enabled -> Color(0xFF6E7380)
                    focused -> Color.White
                    active -> Color(0xFF9FD2FF)
                    else -> Color(0xFFD7DCE5)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Image(painterResource(item.icon), null, Modifier.size(u * 30), colorFilter = ColorFilter.tint(tint))
                    if (item.wide) {
                        Spacer(Modifier.width(u * 12))
                        Label(item.label, size = with(LocalDensity.current) { (u * 27).toSp() }, color = tint)
                    }
                }
            }
        }
        if (!interactive) content()
        else androidx.tv.material3.Surface(
            onClick = onClick, enabled = enabled, interactionSource = source,
            modifier = Modifier.fillMaxSize().onFocusChanged { focusedState = it.isFocused }.semantics { contentDescription = item.label },
            shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
            scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 1f),
            colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent, contentColor = Color.White,
                focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
                pressedContainerColor = Color.Transparent, pressedContentColor = Color.White,
                disabledContainerColor = Color.Transparent, disabledContentColor = Color.White,
            ),
        ) { content() }
    }
}

private fun lerpC(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))

/** Stilstaande Silver Wing-knoppen (voor het laadscherm), op exact de plekken van het echte menu. */
@Composable
fun WingMenuStatic(u: Dp, modifier: Modifier = Modifier) {
    Box(modifier) {
        WING_MENU.forEachIndexed { i, item ->
            WingButton(item, active = i == 0, u = u, interactive = false, forceFocused = i == 0,
                modifier = Modifier.offset(u * wingItemX(i), u * Wing.PILL_Y))
        }
    }
}

/**
 * Openingsanimatie van de menubalk (storyboard ontwerp/hiru/silver_wing), één keer per app-start, boven de echte Thuis:
 * 1. zwaluw vliegt als lichtstreep binnen, 2. zijn spoor vormt de vleugel, 3. balk staat, 4. logo en knoppen verschijnen.
 * [fly], [reveal] en [appear] lopen van 0 naar 1; bij "animaties uit" staat alles meteen op 1.
 */
class WingIntro {
    var fly by mutableFloatStateOf(1f)
    var reveal by mutableFloatStateOf(1f)
    var appear by mutableFloatStateOf(1f)
    /** Animatie klaar (of overgeslagen): pas dan bouwt Thuis zijn inhoud op, zodat de zwaluw ook op trage tv's vloeiend vliegt. */
    var done by mutableStateOf(true)
    companion object { @Volatile var played = false }
}

@Composable
fun rememberWingIntro(start: Boolean): WingIntro {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val intro = remember {
        WingIntro().apply {
            val reduce = runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
            if (!WingIntro.played && !reduce) { fly = 0f; reveal = 0f; appear = 0f; done = false }
        }
    }
    androidx.compose.runtime.LaunchedEffect(start) {
        if (!start || WingIntro.played) return@LaunchedEffect
        WingIntro.played = true
        if (intro.appear >= 1f) { intro.done = true; return@LaunchedEffect }
        kotlinx.coroutines.coroutineScope {
            launch { androidx.compose.animation.core.animate(0f, 1f, animationSpec = tween(1500, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { v, _ -> intro.fly = v } }
            kotlinx.coroutines.delay(250)
            androidx.compose.animation.core.animate(0f, 1f, animationSpec = tween(1150, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { v, _ -> intro.reveal = v }
            androidx.compose.animation.core.animate(0f, 1f, animationSpec = tween(450, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { v, _ -> intro.appear = v }
        }
        intro.done = true
    }
    return intro
}

/** De zwaluw met blauw lichtspoor; vliegt laag links binnen en stijgt met de vleugel mee naar de punt. */
@Composable
fun WingSwallow(u: Dp, fly: Float) {
    if (fly <= 0f || fly >= 1f) return
    val x = -260f + fly * 2120f
    val y = 190f - fly * 180f
    val s = 1f - 0.55f * fly
    val a = when { fly < 0.12f -> fly / 0.12f; fly > 0.85f -> (1f - fly) / 0.15f; else -> 1f }
    Box(Modifier.fillMaxSize().drawWithContent {
        val px = u.toPx()
        val head = Offset(x * px, (y + 30f * s) * px)
        val tail = Offset((x - 460f) * px, (y + 30f * s + 60f) * px)
        drawLine(Brush.linearGradient(listOf(Color.Transparent, Wing.Blue.copy(alpha = 0.55f * a)), start = tail, end = head),
            tail, head, strokeWidth = 10f * px, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(Brush.linearGradient(listOf(Color.Transparent, Color(0xFFDCEBFF).copy(alpha = 0.8f * a)), start = tail, end = head),
            tail, head, strokeWidth = 3f * px, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawContent()
    }) {
        // kleine, vooraf verkleinde zwaluw (360 px breed): goedkoop te tekenen, ook op trage tv's
        val iw = 300f * s; val ih = iw * (235f / 360f)
        Image(backdropBitmap(R.drawable.hiru_zwaluw_vlucht, alpha = true), null,
            Modifier.offset(u * (x - 150f * s), u * y).size(u * iw, u * ih).graphicsLayer { alpha = a },
            contentScale = androidx.compose.ui.layout.ContentScale.FillBounds)
    }
}

/** Vleugel-modifier: onthult de balk van links naar rechts volgens [reveal] (0 … 1). */
fun Modifier.wingReveal(reveal: () -> Float): Modifier = this.drawWithContent {
    val r = reveal()
    if (r >= 1f) drawContent()
    else if (r > 0f) clipRect(right = (size.width * r * 1.05f).coerceAtMost(size.width)) { this@drawWithContent.drawContent() }
}
