@file:OptIn(ExperimentalTvMaterial3Api::class)

package nl.kijk.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import androidx.compose.ui.text.font.FontWeight

/**
 * Basis-bouwsteen: een element dat bij focus licht wordt en iets "optilt",
 * zoals cellen op tvOS. Zo is altijd in één oogopslag te zien waar de focus staat.
 */
/** Schermen in de "donker + blauw randje"-stijl (Live, Gids, Instellingen) zetten dit aan voor al hun tegels. */
val LocalDarkFocus = androidx.compose.runtime.staticCompositionLocalOf { true }   // overal de donkere stijl

/** Kleuren voor het rustrandje van kaarten. */
object Outline {
    val Steel = Hiru.Border         // titanium: standaard
    val Gold = Color(0xFFD9B26A)    // goud: uitgelichte kaart (volgende wedstrijd)
}

/** Titanium Edge-toestand: disabled > pressed > active_focused > focused > active > normal. */
enum class EdgeState { Normal, Active, Focused, ActiveFocused, Pressed, Disabled }

fun resolveEdge(enabled: Boolean, focused: Boolean, active: Boolean, pressed: Boolean) = when {
    !enabled -> EdgeState.Disabled
    pressed -> EdgeState.Pressed
    focused && active -> EdgeState.ActiveFocused
    focused -> EdgeState.Focused
    active -> EdgeState.Active
    else -> EdgeState.Normal
}

/** Zachte blauwe gloed buiten de rand: een paar goedkope lijnen, geen blur. Alleen voor de ene gefocuste kaart. */
fun Modifier.edgeGlow(radius: Dp, alpha: () -> Float): Modifier = this.drawBehind {
    val a = alpha()
    if (a <= 0.01f) return@drawBehind
    val r = radius.toPx()
    val steps = 4
    for (i in 1..steps) {
        val g = i * 2.2f * density / 1.5f
        drawRoundRect(
            color = Hiru.Highlight.copy(alpha = a * 0.20f * (1f - (i - 1) / steps.toFloat())),
            topLeft = androidx.compose.ui.geometry.Offset(-g, -g),
            size = androidx.compose.ui.geometry.Size(size.width + 2 * g, size.height + 2 * g),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(r + g),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.4f * density / 1.5f),
        )
    }
}

/**
 * Titanium Edge-tegel (HIRU Silver Wing). Donker titanium vlak met dunne rand;
 * focus = heldere zilverblauwe rand + kleine gloed (+1.03 schaal), actief = korte blauwe lijn onderin,
 * indrukken = blauwe rand, iets donkerder. Geen layoutverschuiving.
 * [grid] = Silver Grid-cel voor de gids: kleine radius, geen gloed/schaal/marker, lopend = lichter vlak.
 */
@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFocus: (() -> Unit)? = null,
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(Hiru.RadiusTile),
    focusedScale: Float = Hiru.TILE_SCALE,
    focusRing: Boolean = false,   // (oud) behouden voor bestaande aanroepen
    darkFocus: Boolean = false,   // (oud) alle tegels gebruiken nu de donkere Titanium Edge-stijl
    outline: Color? = null,       // randkleur in rust, bv. Outline.Gold voor een uitgelichte kaart
    enabled: Boolean = true,
    grid: Boolean = false,
    dim: Boolean = false,         // gids: verleden programma subtiel donkerder
    marker: Boolean = !grid,      // actief tonen als blauwe lijn
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    // uniform Titanium Edge: één tegelschaal (1.03) en één titanium rand; alleen de uitgelichte (gouden) kaart houdt zijn kleur
    val focusedScale = if (focusedScale > 1f) Hiru.TILE_SCALE else 1f
    val outline = outline?.takeIf { it == Outline.Gold }
    var focused by remember { mutableStateOf(false) }
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val state = resolveEdge(enabled, focused, selected, pressed)
    val glows = !grid && focusedScale > 1f
    val lit by animateFloatAsState(if (focused && glows) 1f else 0f, tween(Hiru.FOCUS_MS), label = "glow")
    val scale by animateFloatAsState(
        when { !focused -> 1f; pressed -> 1f + (focusedScale - 1f) * 0.4f; else -> focusedScale },
        tween(if (pressed) Hiru.PRESS_MS else Hiru.FOCUS_MS), label = "scale")
    val radius = if (grid) Hiru.RadiusEpg else Hiru.RadiusTile
    val rest = outline ?: if (grid) Hiru.BorderSubtle else Hiru.Border
    val edge = when (state) {
        EdgeState.Focused, EdgeState.ActiveFocused -> Hiru.FocusEdge
        EdgeState.Pressed -> Hiru.Highlight.copy(alpha = 0.8f)
        EdgeState.Active -> if (outline != null) outline else Color(0xFF55687D)
        EdgeState.Disabled -> Hiru.BorderSubtle
        EdgeState.Normal -> rest
    }
    val edgeW = if (state == EdgeState.Focused || state == EdgeState.ActiveFocused) 2.dp else 1.dp
    val fill = when {
        grid -> when {
            focused -> Hiru.SurfaceFocus
            selected -> Hiru.SurfaceCurrent
            dim -> Hiru.SurfacePast
            else -> Hiru.SurfaceRaised
        }
        state == EdgeState.Pressed -> Color(0xFF0E141B)
        state == EdgeState.ActiveFocused -> Hiru.SurfaceCurrent
        state == EdgeState.Focused -> Color(0xFF131C27)
        state == EdgeState.Active -> Hiru.SurfaceCurrent
        else -> Hiru.Surface
    }
    Surface(
        border = ClickableSurfaceDefaults.border(
            border = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(edgeW, edge), shape = shape),
            focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(edgeW, edge), shape = shape),
            pressedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(edgeW, edge), shape = shape),
            disabledBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(1.dp, Hiru.BorderSubtle), shape = shape),
        ),
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        interactionSource = source,
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (glows) Modifier.edgeGlow(radius) { lit } else Modifier)
            .onFocusChanged {
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    if (it.isFocused) onFocus?.invoke()
                }
            },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = fill, contentColor = Hiru.Text,
            focusedContainerColor = fill, focusedContentColor = Hiru.Text,
            pressedContainerColor = fill, pressedContentColor = Hiru.Text,
            disabledContainerColor = Hiru.Surface.copy(alpha = 0.6f), disabledContentColor = Hiru.TextMuted,
        ),
    ) {
        // inhoud blijft er bij focus hetzelfde uitzien (licht op donker); alleen rand/gloed veranderen
        content(false)
        if (marker && selected) Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp)
                .fillMaxWidth(0.28f).height(2.dp).clip(RoundedCornerShape(50)).background(Hiru.Highlight),
        )
    }
}

@Composable
fun Label(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = Kijk.Body,
    weight: FontWeight? = null,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
    align: androidx.compose.ui.text.style.TextAlign? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        fontSize = size,
        fontWeight = weight,
        color = color,
        maxLines = maxLines,
        textAlign = align,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun secondary(focused: Boolean) = if (focused) Kijk.SecondaryOnFocus else Kijk.Secondary

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, focused: Boolean = false, height: Dp = 3.dp) {
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(Hiru.BorderSubtle),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(Hiru.Highlight),
        )
    }
}

@Composable
fun ChannelLogo(url: String?, name: String, modifier: Modifier = Modifier.size(width = 64.dp, height = 40.dp), plate: Boolean = true) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (plate) Color(0x14FFFFFF) else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        // eerst het verzorgde logo; lukt dat niet, dan dat van de aanbieder; anders de naam
        val nice = androidx.compose.runtime.remember(name, nl.kijk.tv.data.TvLogos.enabled) { nl.kijk.tv.data.TvLogos.url(name) }
        var step by androidx.compose.runtime.remember(name, url, nice) { androidx.compose.runtime.mutableIntStateOf(if (nice != null) 0 else 1) }
        val model = when (step) { 0 -> nice; 1 -> url; else -> null }
        if (model != null) {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            androidx.compose.runtime.LaunchedEffect(Unit) { nl.kijk.tv.data.LogoTone.init(ctx) }
            val tone = nl.kijk.tv.data.LogoTone.tone(model)
            val req = androidx.compose.runtime.remember(ctx, model) {
                // Decodeer logo's maximaal op de kleine TV-weergavegrootte, zonder grote bronbitmaps.
                // Software-bitmap blijft nodig voor de eenmalige tintanalyse.
                coil.request.ImageRequest.Builder(ctx).data(model).size(256, 160)
                    .allowHardware(nl.kijk.tv.data.LogoTone.known(model)).crossfade(false).build()   // na de meting: via de grafische chip
            }
            Box(
                Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 2.dp)
                    .then(if (tone == 2) Modifier.background(Color(0xFFE5E5EA), RoundedCornerShape(6.dp)) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = req,
                    contentDescription = name,
                    contentScale = ContentScale.Fit,
                    colorFilter = if (tone == 1) androidx.compose.ui.graphics.ColorFilter.tint(Color.White) else null,
                    onError = { step++ },
                    onSuccess = { st ->
                        if (!nl.kijk.tv.data.LogoTone.known(model)) {
                            val bmp = (st.result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                            if (bmp != null && bmp.config != android.graphics.Bitmap.Config.HARDWARE)
                                nl.kijk.tv.data.LogoTone.measureLater(model, bmp)
                        }
                    },
                    modifier = Modifier.fillMaxSize().padding(horizontal = if (tone == 2) 5.dp else 2.dp, vertical = if (tone == 2) 3.dp else 2.dp),
                )
            }
        } else {
            Label(shortName(name).take(3).uppercase(), size = Kijk.Caption, weight = Kijk.Bold, color = Kijk.Secondary)
        }
    }
}

@Composable
fun LiveBadge(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Kijk.Live)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        Label("NU", size = Kijk.Caption, weight = Kijk.Bold, color = Color.White)
    }
}
