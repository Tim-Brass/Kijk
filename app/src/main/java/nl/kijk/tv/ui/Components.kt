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
    val Steel = Orbit.Border
    val Gold = Color(0xFFD9B26A)    // uitgelichte kaart (volgende wedstrijd)
}

/**
 * ORBIT-kaart: één focusdoel, geen schaal, geen gloed. Rust = donker vlak met subtiele rand;
 * actief (selected) = blauwe tint + dunne blauwe rand; focus = cyaan rand; indrukken = donkerder vlak.
 * Actief en focus zijn onafhankelijk: actief blijft zichtbaar als de focus ergens anders staat.
 */
@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFocus: (() -> Unit)? = null,
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(Orbit.Radius),
    focusedScale: Float = 1f,     // (oud) ORBIT schaalt niet
    focusRing: Boolean = false,   // (oud)
    darkFocus: Boolean = false,   // (oud)
    outline: Color? = null,       // alleen Outline.Gold blijft als uitgelichte rand
    enabled: Boolean = true,
    current: Boolean = false,     // gids: lopend programma = subtiele tint, geen rand
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val rest = if (outline == Outline.Gold) outline else if (selected) Orbit.Blue else Orbit.Border.copy(alpha = 0.7f)
    fun b(w: Dp, c: Color) = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(w, c), inset = 0.dp, shape = shape)
    Surface(
        border = ClickableSurfaceDefaults.border(
            border = b(1.dp, rest),
            focusedBorder = b(Orbit.FocusWidth, Orbit.Focus),
            pressedBorder = b(Orbit.FocusWidth, Orbit.Focus),
            disabledBorder = b(1.dp, Orbit.Border.copy(alpha = 0.4f)),
        ),
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        modifier = modifier.onFocusChanged {
            if (it.isFocused != focused) {
                focused = it.isFocused
                if (it.isFocused) onFocus?.invoke()
            }
        },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Orbit.FocusFill else if (current) Orbit.CurrentFill else Orbit.Surface, contentColor = Orbit.Text,
            focusedContainerColor = if (selected) Orbit.FocusFill else if (current) Orbit.CurrentFill else Orbit.Surface, focusedContentColor = Orbit.Text,
            pressedContainerColor = Orbit.Background, pressedContentColor = Orbit.Text,
            disabledContainerColor = Orbit.Surface, disabledContentColor = Orbit.Disabled,
        ),
    ) {
        // inhoud blijft licht op donker; alleen de rand verandert
        content(false)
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
            .background(Orbit.Border),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(Kijk.Accent),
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
            androidx.compose.runtime.LaunchedEffect(model) { nl.kijk.tv.data.LogoTone.init(ctx); nl.kijk.tv.data.LogoTone.ensure(ctx, model) }
            val tone = nl.kijk.tv.data.LogoTone.tone(model)
            val req = androidx.compose.runtime.remember(ctx, model) {
                // Decodeer logo's op de kleine TV-weergavegrootte, altijd via de grafische chip;
                // de licht/donker-meting gebeurt apart op een piepklein plaatje (LogoTone.ensure).
                coil.request.ImageRequest.Builder(ctx).data(model).size(256, 160).crossfade(false).build()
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

/** Klokje (HH:mm) dat zelf bijwerkt; alleen dit stukje tekent opnieuw. */
@Composable
fun ClockText(vm: nl.kijk.tv.AppViewModel, size: TextUnit, weight: FontWeight? = null, color: Color = Orbit.Text) {
    Label(nl.kijk.tv.Format.time(vm.tick), size = size, weight = weight, color = color)
}

/** Tekst die met de snelle klok meeloopt (bv. "nog 12 min"); alleen dit stukje wordt opnieuw opgebouwd. */
@Composable
fun TickLabel(vm: nl.kijk.tv.AppViewModel, text: (Long) -> String, modifier: Modifier = Modifier, size: TextUnit = Kijk.Body, color: Color = Kijk.Secondary) {
    Label(text(vm.tick), modifier, size = size, color = color)
}

/** Voortgangsbalk die de tijd pas bij het tekenen leest: schuift mee zonder dat het scherm opnieuw wordt opgebouwd. */
@Composable
fun LiveProgress(fraction: () -> Float, modifier: Modifier = Modifier, height: Dp = 3.dp) {
    Box(modifier.height(height).clip(RoundedCornerShape(50)).background(Orbit.Border).drawBehind {
        val f = fraction().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
        if (f > 0f) drawRect(Orbit.Blue, size = androidx.compose.ui.geometry.Size(size.width * f, size.height))
    })
}

/** Zender die nu speelt (menu of gids over een zender): krijgt vast de blauwe "actief"-markering, los van de selectie. */
val LocalPlayingKey = androidx.compose.runtime.compositionLocalOf<String?> { null }
