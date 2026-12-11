package nl.kijk.tv.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import nl.kijk.tv.AppViewModel
import nl.kijk.tv.R
import kotlin.math.PI
import kotlin.math.sin

/** Dezelfde echte laadstappen als voorheen (alleen nog als rustige statusregel). */
private val DOING = listOf("Playlist laden", "Zenders laden", "Terugkijken controleren", "Gids laden", "Films en series laden")

/** Hoogte van de Notare-lijn (midden van de streep) als deel van het logocanvas, van x = 0,078 tot 0,922 in 18 gelijke stappen. */
private val LINE_Y = floatArrayOf(0.825f, 0.851f, 0.869f, 0.873f, 0.859f, 0.828f, 0.782f, 0.738f, 0.713f, 0.716f, 0.748f, 0.798f, 0.843f, 0.872f, 0.881f, 0.875f, 0.859f, 0.831f, 0.806f)
private const val LINE_X0 = 0.078f
private const val LINE_X1 = 0.922f
private fun lineY(fx: Float): Float {
    val p = ((fx - LINE_X0) / (LINE_X1 - LINE_X0)).coerceIn(0f, 1f) * (LINE_Y.size - 1)
    val i = p.toInt().coerceAtMost(LINE_Y.size - 2)
    return LINE_Y[i] + (LINE_Y[i + 1] - LINE_Y[i]) * (p - i)
}

private const val LOOP_MS = 3600f
private const val EDGE_MS = 450f

/**
 * Hamon-laadscherm (Silver Edge / Notare). Eén state-machine: Intro → Laden → Gereed → Exit.
 * Alles draait op de echte laadstatus (vm.startupReady): is alles eerder klaar, dan wordt de intro ingekort.
 * De lijn en de letters staan stil; alleen de lichtreflectie beweegt. Alle lagen zijn vaste plaatjes (één keer ingelezen),
 * en er wordt alleen alpha/verschuiving/schaal geanimeerd. Na de exit staat het logo precies op de plek van het menulogo.
 */
@Composable
fun SplashScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val focus = remember { FocusRequester() }
    var canSkip by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        delay(20_000)
        canSkip = true
    }
    // systeeminstelling "animaties uit": stilstaand logo en korte overgang
    val reduce = remember {
        runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }

    var lineA by remember { mutableFloatStateOf(0f) }     // Notare-lijn
    var lettersA by remember { mutableFloatStateOf(0f) }  // woordmerk-letters
    var reflX by remember { mutableFloatStateOf(0.2f) }   // reflectie langs de lijn (0 … 1)
    var reflA by remember { mutableFloatStateOf(0f) }
    var playA by remember { mutableFloatStateOf(0f) }
    var exitP by remember { mutableFloatStateOf(0f) }     // 0 midden … 1 op de plek van het menulogo
    var phase by remember { mutableIntStateOf(0) }        // 0 intro, 1 laden, 2 gereed, 3 exit

    LaunchedEffect(Unit) {
        val ease = FastOutSlowInEasing
        if (reduce) { lineA = 0.9f; lettersA = 1f }
        else {
            // ontwaken, Notare, woordmerk; korter als alles al klaar is
            animate(0f, 0.18f, animationSpec = tween(if (vm.startupReady) 150 else 600, easing = ease)) { v, _ -> lineA = v }
            launch { animate(0f, 0.6f, animationSpec = tween(700)) { v, _ -> if (phase == 0) reflA = v } }
            animate(0.18f, 0.9f, animationSpec = tween(if (vm.startupReady) 200 else 700, easing = ease)) { v, _ -> lineA = v }
            animate(0f, 1f, animationSpec = tween(if (vm.startupReady) 200 else 450, easing = ease)) { v, _ -> lettersA = v }
        }
        phase = 1
        snapshotFlow { vm.startupReady }.first { it }
        phase = 2
        // gereed: glans zacht naar het midden, play-indicator verschijnt, even vasthouden
        if (!reduce) {
            launch { animate(reflA, 0.9f, animationSpec = tween(200)) { v, _ -> reflA = v } }
            launch { animate(lineA, 1f, animationSpec = tween(200)) { v, _ -> lineA = v } }
            animate(reflX, 0.5f, animationSpec = tween(200, easing = ease)) { v, _ -> reflX = v }
            animate(0f, 1f, animationSpec = tween(250, easing = ease)) { v, _ -> playA = v }
            delay(500)
        } else { lineA = 1f; playA = 1f; delay(300) }
        phase = 3
        // exit: logo naar het menulogo, achtergrond en menubalk erbij, play-indicator en glans weg
        animate(0f, 1f, animationSpec = tween(if (reduce) 250 else 550, easing = ease)) { v, _ -> exitP = v }
        vm.finishStartup()
    }

    // laden: reflectie loopt lineair van links naar rechts, zacht in- en uitfaden aan de randen; de lijn ademt licht
    LaunchedEffect(phase) {
        if (phase != 1 || reduce) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val ms = ((now - start) / 1_000_000f) % LOOP_MS
            reflX = ms / LOOP_MS
            val edge = minOf(ms, LOOP_MS - ms) / EDGE_MS
            reflA = 0.9f * (if (edge >= 1f) 1f else (0.5f - 0.5f * kotlin.math.cos(edge * PI.toFloat())))
            lineA = 0.875f + 0.125f * sin(ms / LOOP_MS * 2f * PI.toFloat())
        }
    }

    val u = LocalConfiguration.current.screenWidthDp.dp / 1920f   // dp per pixel van het 1920×1080-ontwerp
    Box(
        Modifier.fillMaxSize().background(Color(0xFF0B0B0F)).focusRequester(focus)
            .onKeyEvent { event ->
                if (canSkip && event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                    vm.finishStartup()
                    true
                } else false
            }.focusable(),
    ) {
        // Thuis-achtergrond: eerst op 15%, bij de exit naar volledig
        Image(backdropBitmap(R.drawable.hamon_thuis_achtergrond, alpha = true), null,
            Modifier.fillMaxSize().graphicsLayer { alpha = 0.15f + 0.85f * exitP }, contentScale = ContentScale.Crop)
        // menubalk met de menu-items in rust (Thuis met focus), zoals het menu straks opent
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = exitP }) {
            Image(backdropBitmap(R.drawable.hamon_menu_balk, alpha = true), null,
                Modifier.fillMaxWidth().height(u * 220), contentScale = ContentScale.FillBounds)
            val items = listOf(R.drawable.hamon_menu_thuis_sel, R.drawable.hamon_menu_live, R.drawable.hamon_menu_gids, R.drawable.hamon_menu_films,
                R.drawable.hamon_menu_series, R.drawable.hamon_menu_zoeken, R.drawable.hamon_menu_instellingen, R.drawable.hamon_menu_exit)
            var x = 315f
            items.forEachIndexed { i, res ->
                val w = if (i < 5) 174f else 72f
                Image(backdropBitmap(res, alpha = true), null, Modifier.offset(u * x, u * 92).size(u * w, u * 64))
                x += w + 8f
            }
        }

        // logo: vast canvas van 880 × 275 op (520, 394); bij de exit verschuiven en verkleinen naar het menulogo (58, 88, 200 breed)
        val sc = 200f / 880f
        Box(
            Modifier.offset(u * 520, u * 394).size(u * 880, u * 275).graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                val s = 1f + (sc - 1f) * exitP
                scaleX = s; scaleY = s
                translationX = (58f - 520f) * exitP * u.toPx()
                translationY = (88f + (63f - 275f * sc) / 2f - 394f) * exitP * u.toPx()
            },
        ) {
            // reflectie onder de lijn (vooraf gerenderde gloed), meebewegend met de kromming
            Image(backdropBitmap(R.drawable.hamon_reflectie, alpha = true), null,
                Modifier.size(u * (880f * 512f / 1600f), u * (275f * 180f / 500f)).graphicsLayer {
                    val fx = LINE_X0 + (LINE_X1 - LINE_X0) * reflX
                    translationX = (fx * 880f - 880f * 256f / 1600f) * u.toPx()
                    translationY = (lineY(fx) * 275f - 275f * 90f / 500f) * u.toPx()
                    alpha = reflA * (1f - exitP)
                })
            Image(backdropBitmap(R.drawable.hamon_lijn, alpha = true), null, Modifier.fillMaxSize().graphicsLayer { alpha = maxOf(lineA, exitP) })
            Image(backdropBitmap(R.drawable.hamon_letters, alpha = true), "Hamon", Modifier.fillMaxSize().graphicsLayer { alpha = maxOf(lettersA, exitP) })
            // gereed: kleine play-indicator onder het midden van de lijn
            Image(backdropBitmap(R.drawable.hamon_play, alpha = true), null,
                Modifier.size(u * 56f).graphicsLayer {
                    translationX = (440f - 28f) * u.toPx()
                    translationY = (275f * 0.93f - 28f) * u.toPx()
                    alpha = playA * (1f - exitP)
                    val s = 0.85f + 0.15f * playA; scaleX = s; scaleY = s
                })
        }

        // rustige statusregel onderin (echte laadstap, foutmeldingen), zonder voortgangsbalk
        val steps = vm.steps
        val failed = steps.firstOrNull { it.state == 4 }
        val cur = steps.indexOfFirst { it.state == 1 }.takeIf { it >= 0 }
            ?: steps.indexOfFirst { it.state == 0 }.takeIf { it >= 0 }
            ?: steps.lastIndex
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp).width(560.dp).graphicsLayer { alpha = 1f - exitP },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val title = when {
                failed != null -> "${failed.label}: ${failed.note ?: "niet gelukt"}"
                vm.startupReady -> " "
                else -> DOING.getOrElse(cur) { steps.getOrNull(cur)?.label ?: "" } + "…"
            }
            Label(title, size = Kijk.Caption, color = if (failed != null) Color(0xFFFF6961) else Kijk.Secondary, maxLines = 2)
            Spacer(Modifier.height(8.dp))
            Label(if (canSkip && !vm.startupReady) "Druk op OK om alvast te beginnen" else " ", size = Kijk.Caption, color = Kijk.Secondary)
        }
    }
}
