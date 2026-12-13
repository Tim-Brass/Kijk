@file:OptIn(ExperimentalTvMaterial3Api::class)

package nl.kijk.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import nl.kijk.tv.AppViewModel
import nl.kijk.tv.Format
import nl.kijk.tv.R
import nl.kijk.tv.data.Channel
import nl.kijk.tv.data.Programme

/** dp per ontwerppixel (1920 breed). */
@Composable
fun orbitU(): Dp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp / 1920f

@Composable
fun px(u: Dp, v: Float): TextUnit = with(LocalDensity.current) { (u * v).toSp() }

/** Sectietitel boven een rij (32 ontwerppixels). */
@Composable
fun OrbitSection(title: String, u: Dp, modifier: Modifier = Modifier) {
    Label(title, modifier.padding(start = 12.dp), size = px(u, 32f), weight = FontWeight.SemiBold, color = Orbit.Text)
}

private fun b(w: Dp, c: Color, s: Shape) = Border(BorderStroke(w, c), inset = 0.dp, shape = s)

/** Knop in de hero: primair (wit) of rond icoon. Eén focusdoel, cyaan rand bij focus. */
@Composable
fun OrbitHeroButton(
    u: Dp, icon: Int, label: String? = null, primary: Boolean = false, active: Boolean = false,
    contentDescription: String? = label, modifier: Modifier = Modifier, onClick: () -> Unit,
) {
    val shape = if (label == null) CircleShape else RoundedCornerShape(50)
    val fill = if (primary) Color(0xFFF3F7FC) else if (active) Orbit.FocusFill else Orbit.Raised
    val fg = if (primary) Orbit.Background else if (active) Orbit.Focus else Orbit.Text
    Surface(
        onClick = onClick,
        modifier = modifier.height(u * 66f).then(if (label == null) Modifier.width(u * 66f) else Modifier),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(),
        border = ClickableSurfaceDefaults.border(
            border = if (primary) Border.None else b(1.dp, Orbit.Border, shape),
            focusedBorder = b(Orbit.FocusWidth + 1.dp, Orbit.Focus, shape),
            pressedBorder = b(Orbit.FocusWidth + 1.dp, Orbit.Focus, shape),
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = fill, contentColor = fg, focusedContainerColor = fill, focusedContentColor = fg,
            pressedContainerColor = if (primary) Color(0xFFD7E0EA) else Orbit.Background, pressedContentColor = fg,
        ),
    ) {
        Row((if (label == null) Modifier.fillMaxSize() else Modifier.fillMaxHeight()).padding(horizontal = if (label == null) 0.dp else u * 30f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (label == null) Arrangement.Center else Arrangement.Start) {
            Image(painterResource(icon), contentDescription, Modifier.size(u * 30f), colorFilter = ColorFilter.tint(fg))
            if (label != null) {
                Spacer(Modifier.width(u * 14f))
                Label(label, size = px(u, 26f), weight = FontWeight.SemiBold, color = fg)
            }
        }
    }
}

/** LIVE-label: rood, alleen als het programma echt nu loopt. */
@Composable
fun LiveBadge(u: Dp, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(u * 8f)).background(Orbit.Live).padding(horizontal = u * 12f, vertical = u * 4f)) {
        Label("LIVE", size = px(u, 20f), weight = FontWeight.Bold, color = Color.White)
    }
}

/**
 * Hero bovenaan Thuis (de aarde staat erachter, in de shell): het lopende programma van de laatst bekeken favoriet,
 * anders de eerste favoriet die nu iets uitzendt; anders een welkom. Wisselt niet mee met de focus.
 */
@Composable
fun OrbitHero(
    vm: AppViewModel, ch: Channel?, prog: Programme?, u: Dp,
    onWatch: () -> Unit, onInfo: () -> Unit, onFav: () -> Unit, onLive: () -> Unit,
    firstFocus: androidx.compose.ui.focus.FocusRequester? = null,
) {
    Column(Modifier.fillMaxWidth().height(u * 400f).padding(start = u * 24f, top = u * 30f)) {
        if (ch != null && prog != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiveBadge(u)
                Spacer(Modifier.width(u * 14f))
                Label(shortName(ch.name), size = px(u, 24f), weight = FontWeight.Medium, color = Orbit.Text)
            }
            Spacer(Modifier.height(u * 10f))
            Label(prog.title, Modifier.width(u * 900f), size = px(u, 64f), weight = FontWeight.Bold, color = Orbit.Text)
            prog.desc?.takeIf { it.isNotBlank() }?.let {
                Label(it, Modifier.width(u * 760f).padding(top = u * 6f), size = px(u, 24f), color = Orbit.Secondary, maxLines = 2)
            }
            Spacer(Modifier.height(u * 14f))
            Label("${Format.time(prog.start)} – ${Format.time(prog.stop)}", size = px(u, 24f), color = Orbit.Text)
            Spacer(Modifier.height(u * 10f))
            LiveProgress({ prog.progress(vm.tick) }, Modifier.width(u * 500f), height = u * 6f)
            Spacer(Modifier.height(u * 26f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OrbitHeroButton(u, R.drawable.orbit_ic_play, "Kijken", primary = true,
                    modifier = if (firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier, onClick = onWatch)
                Spacer(Modifier.width(u * 18f))
                OrbitHeroButton(u, R.drawable.orbit_ic_info, contentDescription = "Info in de gids", onClick = onInfo)
                Spacer(Modifier.width(u * 18f))
                OrbitHeroButton(u, R.drawable.orbit_ic_favorite, contentDescription = "Favoriet", active = ch.key in vm.favorites, onClick = onFav)
            }
        } else {
            Spacer(Modifier.height(u * 40f))
            Label(heroGreeting(vm.now), size = px(u, 64f), weight = FontWeight.Bold, color = Orbit.Text)
            Label(java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale("nl", "NL")).format(vm.now), Modifier.padding(top = u * 6f),
                size = px(u, 26f), color = Orbit.Secondary)
            Spacer(Modifier.height(u * 30f))
            OrbitHeroButton(u, R.drawable.orbit_ic_live, "Live tv", primary = true,
                modifier = if (firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier, onClick = onLive)
        }
    }
}

internal fun heroGreeting(now: Long): String = when (java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)) {
    in 6..11 -> "Goedemorgen"
    in 12..17 -> "Goedemiddag"
    in 18..23 -> "Goedenavond"
    else -> "Goedenacht"
}

/** Favoriet zonder gids: zelfde maat als de programmakaart, met het zenderlogo en "Geen programma-info". */
@Composable
fun OrbitNoInfoCard(ch: Channel, u: Dp, onClick: () -> Unit) {
    FocusCard(onClick = onClick, modifier = Modifier.width(u * 340f).height(u * 250f)) { _ ->
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f).background(Orbit.Raised)) {
                ChannelLogo(ch.logo, ch.name, Modifier.align(Alignment.Center).width(u * 150f).height(u * 76f), plate = false)
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = u * 16f, vertical = u * 10f)) {
                Label("Geen programma-info", size = px(u, 25f), weight = FontWeight.SemiBold, color = Orbit.Secondary)
                Label(shortName(ch.name), Modifier.padding(top = u * 2f), size = px(u, 20f), color = Orbit.Secondary)
                Spacer(Modifier.height(u * 13f))
            }
        }
    }
}

/** Favoriet met programma: beeld boven, titel, zender · tijd en voortgang (340×250). */
@Composable
fun OrbitNowCard(vm: AppViewModel, ch: Channel, prog: Programme, u: Dp, onClick: () -> Unit) {
    FocusCard(onClick = onClick, modifier = Modifier.width(u * 340f).height(u * 250f)) { _ ->
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f).background(Orbit.Raised)) {
                // programmabeeld (bestaande TMDB-bron), pas als het laden klaar is; anders het zenderlogo
                val title = prog.title
                var bg by remember(title) { mutableStateOf(vm.programBackdropCached(title)) }
                LaunchedEffect(title) { if (bg == null) {
                    androidx.compose.runtime.snapshotFlow { vm.heavyBusy }.first { !it }
                    delay(800); bg = vm.programBackdrop(title) } }
                val url = bg
                if (url != null) {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    coil.compose.AsyncImage(remember(url) { coil.request.ImageRequest.Builder(ctx).data(url).size(480, 270).crossfade(false).build() }, null,
                        Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else ChannelLogo(ch.logo, ch.name, Modifier.align(Alignment.Center).width(u * 150f).height(u * 76f), plate = false)
                if (prog.isLive(vm.now)) LiveBadge(u, Modifier.align(Alignment.TopStart).padding(u * 12f))
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = u * 16f, vertical = u * 10f)) {
                Label(prog.title, size = px(u, 25f), weight = FontWeight.SemiBold, color = Orbit.Text)
                Label("${shortName(ch.name)} · ${Format.time(prog.start)} – ${Format.time(prog.stop)}", Modifier.padding(top = u * 2f),
                    size = px(u, 20f), color = Orbit.Secondary)
                Spacer(Modifier.height(u * 8f))
                LiveProgress({ prog.progress(vm.tick) }, Modifier.fillMaxWidth(), height = u * 5f)
            }
        }
    }
}

/** Welkom + weer als één rustige kaart: groet, tijd en datum; huidig weer; zeven dagen. Statische iconen. */
@Composable
fun OrbitWelcomeCard(vm: AppViewModel, u: Dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Orbit.Radius)
    Row(modifier.fillMaxWidth().height(u * 186f).clip(shape).background(Orbit.Surface)
        .padding(horizontal = u * 28f), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(heroGreeting(vm.now), size = px(u, 44f), weight = FontWeight.SemiBold, color = Orbit.Text)
            Label("${Format.time(vm.now)}  ·  " + java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale("nl", "NL")).format(vm.now),
                Modifier.padding(top = u * 4f), size = px(u, 26f), color = Orbit.Secondary)
        }
        val w = vm.weather
        if (w == null) {
            Label("Weer nu niet beschikbaar", size = px(u, 22f), color = Orbit.Secondary)
        } else {
            Image(painterResource(orbitSky(w.sky, !w.isDay)), w.text, Modifier.size(u * 96f))
            Spacer(Modifier.width(u * 18f))
            Column(Modifier.width(u * 300f)) {
                Label("${w.temp}°  ${w.text}", size = px(u, 36f), weight = FontWeight.SemiBold, color = Orbit.Text)
                Label("Nuenen", Modifier.padding(top = u * 2f), size = px(u, 22f), color = Orbit.Secondary)
            }
            Spacer(Modifier.width(u * 24f))
            Row(Modifier.width(u * 720f), horizontalArrangement = Arrangement.SpaceBetween) {
                w.days.take(7).forEach { d ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Label(orbitDay(d.date), size = px(u, 20f), color = Orbit.Secondary)
                        Image(painterResource(orbitSky(d.sky, false)), null, Modifier.padding(vertical = u * 4f).size(u * 48f))
                        Label("${d.max}°", size = px(u, 22f), weight = FontWeight.SemiBold, color = Orbit.Text)
                        Label("${d.min}°", size = px(u, 18f), color = Orbit.Secondary)
                    }
                }
            }
        }
    }
}

private fun orbitDay(date: String): String = try {
    java.text.SimpleDateFormat("EEE", java.util.Locale("nl", "NL")).format(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(date)!!).trimEnd('.')
} catch (_: Exception) { "" }

/** Bestaande weertypen → ORBIT-weericonen (dag/nacht uit de weerbron). */
fun orbitSky(sky: nl.kijk.tv.data.Sky, night: Boolean): Int = when (sky) {
    nl.kijk.tv.data.Sky.Clear -> if (night) R.drawable.orbit_wx_clear_night else R.drawable.orbit_wx_clear_day
    nl.kijk.tv.data.Sky.Partly -> if (night) R.drawable.orbit_wx_partly_cloudy_night else R.drawable.orbit_wx_partly_cloudy_day
    nl.kijk.tv.data.Sky.Cloudy -> R.drawable.orbit_wx_cloudy
    nl.kijk.tv.data.Sky.Fog -> R.drawable.orbit_wx_fog
    nl.kijk.tv.data.Sky.Rain -> R.drawable.orbit_wx_rain
    nl.kijk.tv.data.Sky.Snow -> R.drawable.orbit_wx_snow
    nl.kijk.tv.data.Sky.Storm -> R.drawable.orbit_wx_thunder
}
