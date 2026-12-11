package nl.kijk.tv.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import nl.kijk.tv.AppViewModel
import nl.kijk.tv.R
import kotlin.math.ceil

/** Gekozen huisstijl (Instellingen › Over Hamon › Huisstijl). Standaard Hamon; NORIA is optioneel en omkeerbaar. */
object Look {
    var noria by mutableStateOf(false)
}

/** NORIA-palet (bouwbrief §1). */
object Noria {
    val Obsidian = Color(0xFF100E0B)
    val Brass = Color(0xFFBC914F)
    val Amber = Color(0xFFE8BD70)
    val FocusEdge = Color(0xFFFFE0A0)
    val Ivory = Color(0xFFF5E9D1)
    val MutedIvory = Color(0xFFC5B79C)
    val Disabled = Color(0xFF796E5E)
    // tekst/icoon per toestand (uit de iconen-SVG's)
    val IconNormal = Color(0xFFE7D7B9)
    val IconActive = Color(0xFFE8BD70)
    val IconFocused = Color(0xFFFFF1D6)
}

enum class NoriaState { INACTIVE, ACTIVE, FOCUSED, ACTIVE_FOCUSED, DISABLED, PRESSED }

fun noriaState(enabled: Boolean, active: Boolean, focused: Boolean, pressed: Boolean): NoriaState = when {
    !enabled -> NoriaState.DISABLED
    pressed && focused -> NoriaState.PRESSED
    active && focused -> NoriaState.ACTIVE_FOCUSED
    focused -> NoriaState.FOCUSED
    active -> NoriaState.ACTIVE
    else -> NoriaState.INACTIVE
}

/** Knopplaat per toestand, precies de kleuren uit ui/buttons/nav_*.svg (als Compose-vorm: scherp en zonder vervormde hoeken). */
private class Plate(val top: Color, val bottom: Color, val edge: Color, val edgeW: Float, val inner: Color, val glow: Boolean, val underline: Boolean)
private fun plate(s: NoriaState) = when (s) {
    NoriaState.INACTIVE -> Plate(Color(0xFF211B15), Color(0xFF100E0B), Color(0xFF5F482F), 1.5f, Color(0xFF998068), false, false)
    NoriaState.ACTIVE -> Plate(Color(0xFF553919), Color(0xFF251A10), Color(0xFFBC914F), 1.5f, Color(0xFFC69A54), false, true)
    NoriaState.FOCUSED -> Plate(Color(0xFF3B2918), Color(0xFF20160E), Color(0xFFFFCF79), 3f, Color(0xFFFFF0C9), true, false)
    NoriaState.ACTIVE_FOCUSED -> Plate(Color(0xFF8C5D24), Color(0xFF4D3218), Color(0xFFFFE0A0), 3f, Color(0xFFFFF0C9), true, true)
    NoriaState.PRESSED -> Plate(Color(0xFFA06A2B), Color(0xFF5D3919), Color(0xFFFFCE79), 1.5f, Color(0xFFE8BD70), false, false)
    NoriaState.DISABLED -> Plate(Color(0xFF25231F), Color(0xFF171613), Color(0xFF45413A), 1.5f, Color(0xFF615B52), false, false)
}

private fun iconTint(s: NoriaState) = when (s) {
    NoriaState.ACTIVE -> Noria.IconActive
    NoriaState.FOCUSED, NoriaState.ACTIVE_FOCUSED, NoriaState.PRESSED -> Noria.IconFocused
    NoriaState.DISABLED -> Noria.Disabled
    NoriaState.INACTIVE -> Noria.IconNormal
}

class NoriaItem(val label: String, val icon: Int, val wide: Boolean)
val NORIA_MENU = listOf(
    NoriaItem("Thuis", R.drawable.noria_ic_thuis, true),
    NoriaItem("Live", R.drawable.noria_ic_live, true),
    NoriaItem("Gids", R.drawable.noria_ic_gids, true),
    NoriaItem("Films", R.drawable.noria_ic_films, true),
    NoriaItem("Series", R.drawable.noria_ic_series, true),
    NoriaItem("Zoeken", R.drawable.noria_ic_zoeken, false),
    NoriaItem("Instellingen", R.drawable.noria_ic_instellingen, false),
    NoriaItem("Afsluiten", R.drawable.noria_ic_exit, false),
)

/** Plaatsen in de 1920×1080-referentie (previews/menu_detail.png). */
const val NORIA_LOGO_X = 56f
const val NORIA_LOGO_Y = 80f
const val NORIA_LOGO_W = 260f
const val NORIA_LOGO_H = 260f * 382f / 1600f
private const val BTN_Y = 76f
private const val BTN_H = 68f
private const val WIDE_W = 194f
private const val SQ_W = 64f

/**
 * NORIA-menubalk: texture over de volle breedte, logo links, knopplaten met echte tekst en iconen, klok rechts.
 * Actief (huidige pagina) en D-pad-focus zijn onafhankelijk; OK pas wisselt de pagina (die logica zit in [onPick]).
 */
@Composable
fun NoriaMenuBar(
    u: Dp, activeIndex: Int, showLogo: Boolean, clock: String?,
    itemModifier: (Int) -> Modifier, onPick: (Int) -> Unit, rowModifier: Modifier,
    trailing: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(u * 160)) {
        if (showLogo) Image(backdropBitmap(R.drawable.noria_wordmark_menu, alpha = true), "NORIA",
            Modifier.offset(u * NORIA_LOGO_X, u * NORIA_LOGO_Y).size(u * NORIA_LOGO_W, u * NORIA_LOGO_H),
            contentScale = ContentScale.Fit, filterQuality = FilterQuality.High)
        Row(rowModifier.offset(u * 353, u * BTN_Y), verticalAlignment = Alignment.CenterVertically) {
            NORIA_MENU.forEachIndexed { i, item ->
                if (i > 0) Spacer(Modifier.width(u * when { item.wide -> 22f; NORIA_MENU[i - 1].wide -> 30f; else -> 26f }))
                NoriaButton(item, active = i == activeIndex, width = u * (if (item.wide) WIDE_W else SQ_W), height = u * BTN_H, u = u,
                    modifier = itemModifier(i)) { onPick(i) }
            }
        }
        trailing()
        if (clock != null) Label(clock, Modifier.align(Alignment.TopEnd).padding(end = u * 50).offset(y = u * 92),
            size = with(LocalDensity.current) { (u * 30).toSp() }, color = Noria.Ivory)
    }
}

/** Eén NORIA-knop: plaat + icoon (+ label). Gloed buiten de knop, dus niet afgesneden door de klik-vorm. */
@Composable
fun NoriaButton(item: NoriaItem, active: Boolean, width: Dp, height: Dp, u: Dp, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val state = noriaState(enabled, active, focused, pressed)
    val p = plate(state)
    val glow by animateFloatAsState(if (p.glow) 1f else 0f, tween(140), label = "noriaGlow")
    Box(modifier.size(width, height).drawBehind {
        val cr = CornerRadius(u.toPx() * 13f)
        // beperkte halo (bouwbrief: niet op elke knop een voortdurende glans)
        if (glow > 0f) for ((w, a) in listOf(22f to 0.025f, 16f to 0.045f, 10f to 0.1f, 6f to 0.22f))
            drawRoundRect(Color(0xFFF7AE43).copy(alpha = a * glow), cornerRadius = cr, style = Stroke(u.toPx() * w))
    }) {
        androidx.tv.material3.Surface(
            onClick = onClick, enabled = enabled, interactionSource = source,
            modifier = Modifier.fillMaxSize().onFocusChanged { focused = it.isFocused }.semantics { contentDescription = item.label },
            shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(u * 13)),
            scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 1f),
            colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent, contentColor = Color.White,
                focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
                pressedContainerColor = Color.Transparent, pressedContentColor = Color.White,
                disabledContainerColor = Color.Transparent, disabledContentColor = Color.White,
            ),
        ) {
            Box(Modifier.fillMaxSize().drawBehind {
                val cr = CornerRadius(u.toPx() * 13f)
                drawRoundRect(Brush.verticalGradient(listOf(p.top, p.bottom)), cornerRadius = cr)
                val ew = u.toPx() * p.edgeW
                drawRoundRect(p.edge, topLeft = Offset(ew / 2, ew / 2), size = Size(size.width - ew, size.height - ew), cornerRadius = cr, style = Stroke(ew))
                val inset = u.toPx() * 4f
                drawRoundRect(p.inner.copy(alpha = 0.30f), topLeft = Offset(inset, inset), size = Size(size.width - 2 * inset, size.height - 2 * inset),
                    cornerRadius = CornerRadius(u.toPx() * 9f), style = Stroke(u.toPx()))
                // korte onderlijn = huidige pagina, ook als de focus ergens anders staat
                if (p.underline) {
                    val lw = u.toPx() * 38f; val lh = u.toPx() * 3f
                    drawRoundRect(Noria.Amber, topLeft = Offset((size.width - lw) / 2, size.height - u.toPx() * 10f), size = Size(lw, lh), cornerRadius = CornerRadius(lh / 2))
                }
            }, contentAlignment = Alignment.Center) {
                val tint = iconTint(state)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Image(painterResource(item.icon), null, Modifier.size(u * 34), colorFilter = ColorFilter.tint(tint))
                    if (item.wide) {
                        Spacer(Modifier.width(u * 12))
                        Label(item.label, size = with(LocalDensity.current) { (u * 28).toSp() }, color = tint)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- laadscherm "The world turns"

private const val NORIA_INTRO_MS = 900
private const val NORIA_LOOP_MS = 6400f
private const val ROTOR_PX = 0.33955f
private const val ROTOR_PY = 0.49565f
/** Woordmerk op het laadscherm: 48% van de schermbreedte, gecentreerd (1920-referentie). */
private const val SPLASH_W = 1920f * 0.48f
private const val SPLASH_H = SPLASH_W * 382f / 1600f
private const val SPLASH_X = (1920f - SPLASH_W) / 2f
private const val SPLASH_Y = (1080f - SPLASH_H) / 2f

/**
 * NORIA-laadscherm: kaartachtergrond, woordmerk; alleen het rad in de O draait (6,4 s per omwenteling) zolang de app echt laadt.
 * Gereed: rustig afremmen naar de eerstvolgende gelijke stand (het rad is 8-voudig symmetrisch, dus per 45°), dan naar het menu.
 * Geen minimumduur, geen video, geen percentages. Zet bij afloop de vlaggen van [intro], zodat MainActivity de overgang start.
 */
@Composable
fun NoriaSplash(vm: AppViewModel, intro: IntroState, reduce: Boolean) {
    var appear by remember { mutableFloatStateOf(if (reduce) 1f else 0f) }
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        if (!reduce) animate(0f, 1f, animationSpec = tween(NORIA_INTRO_MS, easing = FastOutSlowInEasing)) { v, _ -> appear = v }
    }
    LaunchedEffect(Unit) {
        if (!reduce) {
            // draaien tot de app gereed is
            val start = withFrameNanos { it }
            while (!vm.startupReady) {
                val now = withFrameNanos { it }
                angle = ((now - start) / 1_000_000f) / NORIA_LOOP_MS * 360f
            }
            // afremmen: met de huidige snelheid in een rechte vertraging naar de volgende stand van 45°
            val speed = 360f / NORIA_LOOP_MS          // graden per ms
            val target = ceil((angle + 12f) / 45f) * 45f
            val dur = ((target - angle) * 2f / speed).toInt().coerceIn(500, 1400)
            animate(angle, target, animationSpec = tween(dur, easing = LinearOutSlowInEasing)) { v, _ -> angle = v }
            angle = target
        } else snapshotFlow { vm.startupReady }.first { it }
        intro.ended = true; intro.released = true; intro.logoIn = 1f
    }
    val u = LocalConfiguration.current.screenWidthDp.dp / 1920f
    Box(Modifier.fillMaxSize().background(Noria.Obsidian)) {
        Image(backdropBitmap(R.drawable.noria_loading_bg, alpha = true), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        NoriaWordmarkLayers(Modifier.offset(u * SPLASH_X, u * SPLASH_Y).size(u * SPLASH_W, u * SPLASH_H).graphicsLayer { alpha = appear }, angle)
    }
}

/** Letters + ring statisch; alleen de rotor draait rond het opgegeven draaipunt. Drie gelijke canvassen op dezelfde plek. */
@Composable
private fun NoriaWordmarkLayers(modifier: Modifier, angle: Float) {
    Box(modifier) {
        Image(backdropBitmap(R.drawable.noria_wm_letters, alpha = true), "NORIA", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.High)
        Image(backdropBitmap(R.drawable.noria_wm_ring, alpha = true), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.High)
        Image(backdropBitmap(R.drawable.noria_wm_rotor, alpha = true), null, Modifier.fillMaxSize().graphicsLayer {
            transformOrigin = TransformOrigin(ROTOR_PX, ROTOR_PY); rotationZ = angle
        }, contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.High)
    }
}

/** Overgang: kaartachtergrond vloeit weg naar Thuis (350 ms), het woordmerk schuift naar het menulogo. */
@Composable
fun NoriaExit(vm: AppViewModel) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        withFrameNanos { }; withFrameNanos { }
        animate(0f, 1f, animationSpec = tween(450, easing = LinearEasing)) { v, _ -> t = v }
        vm.finishStartup()
    }
    val u = LocalConfiguration.current.screenWidthDp.dp / 1920f
    val fade = (t * 450f / 350f).coerceIn(0f, 1f)
    val move = FastOutSlowInEasing.transform(t)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - fade }.background(Noria.Obsidian)) {
            Image(backdropBitmap(R.drawable.noria_loading_bg, alpha = true), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        val s = NORIA_LOGO_W / SPLASH_W
        NoriaWordmarkLayers(Modifier.offset(u * SPLASH_X, u * SPLASH_Y).size(u * SPLASH_W, u * SPLASH_H).graphicsLayer {
            transformOrigin = TransformOrigin(0f, 0f)
            val sc = 1f + (s - 1f) * move
            scaleX = sc; scaleY = sc
            translationX = (NORIA_LOGO_X - SPLASH_X) * move * u.toPx()
            translationY = (NORIA_LOGO_Y - SPLASH_Y) * move * u.toPx()
        }, 0f)
    }
}

/** NORIA-schakelaar (ui/toggles): messing pil, knop rechts = aan. Focus zit op de hele instellingsrij, dus hier geen eigen gloed. */
@Composable
fun NoriaSwitch(on: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.size(46.dp, 22.dp).drawBehind {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(if (on) Color(0xFF9C6825) else Color(0xFF35322E), cornerRadius = r)
        drawRoundRect(if (on) Color(0xFFBC914F) else Color(0xFF666059), cornerRadius = r, style = Stroke(1.dp.toPx()))
        val kr = size.height * 0.39f
        drawCircle(if (on) Color(0xFFF6D694) else Color(0xFFA39E95), kr, Offset(if (on) size.width - size.height / 2 else size.height / 2, size.height / 2))
    })
}
