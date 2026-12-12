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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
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

/** Dezelfde echte laadstappen als voorheen (alleen nog als rustige statusregel). */
private val DOING = listOf("Playlist laden", "Zenders laden", "Terugkijken controleren", "Gids laden", "Films en series laden")

/** Toestand van het laadscherm, bewaard boven het scherm (MainActivity), zodat de overgang naar Thuis naadloos is. */
class IntroState {
    /** Laadscherm klaar met zijn eindbeeld (het menu staat er): MainActivity mag Thuis eronder opbouwen. */
    var released by mutableStateOf(false)
    /** 0 … 1: logo en menu verschenen. */
    var logoIn by mutableFloatStateOf(0f)
    fun clearImages() {}
}

/**
 * HIRU Silver Flight (ontwerp/hiru/silver_flight): native Compose, geen videodecoder naast de IPTV-speler.
 * Eén 1920×1080-referentiecanvas, uniform geschaald. Tijdlijn (s): zwaluw schuift binnen 0,08–1,63 met blauw spoor,
 * woordmerk onthuld 1,10–2,02, slogan 1,95–2,50, laadlijn vanaf 2,42 (lichtpunt heen en weer zolang de app laadt).
 * De intro maakt altijd het logo af (± 2,5 s) en gaat daarna pas door naar Thuis, zodra de app ook echt klaar is.
 */
private object Flight {
    const val SW_X = 467f; const val SW_Y = 331f; const val SW_W = 489f; const val SW_H = 338f
    const val WM_X = 956f; const val WM_Y = 331f; const val WM_W = 497f; const val WM_H = 338f
    const val TG_X = 467f; const val TG_Y = 669f; const val TG_W = 986f; const val TG_H = 27f
    const val LINE_X0 = 840f; const val LINE_X1 = 1080f; const val LINE_Y = 755f
    const val LOGO_DONE = 2.5f
}

private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun easeInOut(x: Float) = FastOutSlowInEasing.transform(x)

@Composable
fun SplashScreen(vm: AppViewModel, intro: IntroState) {
    val ctx = LocalContext.current
    val focus = remember { FocusRequester() }
    var canSkip by remember { mutableStateOf(false) }
    val reduce = remember {
        runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    var t by remember { mutableFloatStateOf(if (reduce) 10f else 0f) }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        delay(20_000)
        canSkip = true
    }
    // tijdens de intro krijgt de UI-thread voorrang (zelfde idee als bij animaties in de systeem-UI)
    androidx.compose.runtime.DisposableEffect(Unit) {
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY) }
        onDispose { runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY) } }
    }
    LaunchedEffect(Unit) {
        if (!reduce) launch { val start = withFrameNanos { it }; while (true) { val now = withFrameNanos { it }; t = (now - start) / 1e9f } }
        // logo altijd afmaken, en pas door als de app echt gereed is
        snapshotFlow { (t >= Flight.LOGO_DONE || reduce) && vm.startupReady }.first { it }
        intro.logoIn = 1f
        intro.released = true
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xFF060A14)).focusRequester(focus)
            .onKeyEvent { event ->
                val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (event.type == KeyEventType.KeyDown && ok && canSkip) { vm.finishStartup(); true } else false
            }.focusable(),
    ) {
        FlightScene({ t }, loading = { !vm.startupReady })
        // rustige statusregel onderin (echte laadstap, foutmeldingen)
        val steps = vm.steps
        val failed = steps.firstOrNull { it.state == 4 }
        val cur = steps.indexOfFirst { it.state == 1 }.takeIf { it >= 0 }
            ?: steps.indexOfFirst { it.state == 0 }.takeIf { it >= 0 }
            ?: steps.lastIndex
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp).width(560.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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

/** De scène zelf; leest de klok alleen in de teken-/laagfase, zodat er per frame niets opnieuw wordt opgebouwd. */
@Composable
private fun FlightScene(time: () -> Float, loading: () -> Boolean) {
    val u = LocalConfiguration.current.screenWidthDp.dp / 1920f
    Box(Modifier.fillMaxSize()) {
        Image(backdropBitmap(R.drawable.hiru_flight_bg, alpha = true), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        // spoor achter de zwaluw (twee lijnen met verloop, geen blur per frame)
        Box(Modifier.fillMaxSize().drawWithContent {
            val tt = time(); val p = easeInOut(seg(tt, 0.08f, 1.63f)); val fade = 1f - seg(tt, 1.3f, 2.1f)
            if (p > 0f && fade > 0f) {
                val px = u.toPx()
                val headX = (Flight.SW_X - 700f * (1f - p) + Flight.SW_W * 0.55f) * px
                val headY = (Flight.SW_Y + 60f * (1f - p) + Flight.SW_H * 0.58f) * px
                val head = Offset(headX, headY); val tail = Offset(headX - 620f * px, headY + 46f * px)
                val a = seg(tt, 0.12f, 0.48f) * fade
                drawLine(Brush.linearGradient(listOf(Color.Transparent, Wing.Blue.copy(alpha = 0.5f * a)), start = tail, end = head), tail, head, 12f * px, StrokeCap.Round)
                drawLine(Brush.linearGradient(listOf(Color.Transparent, Color(0xFFCFE6FF).copy(alpha = 0.85f * a)), start = tail, end = head), tail, head, 3f * px, StrokeCap.Round)
            }
        })
        // zwaluw: schuift vanuit links binnen met een lichte stijging
        Image(backdropBitmap(R.drawable.hiru_flight_swallow, alpha = true), "HIRU",
            Modifier.offset(u * Flight.SW_X, u * Flight.SW_Y).size(u * Flight.SW_W, u * Flight.SW_H).graphicsLayer {
                val tt = time(); val p = easeInOut(seg(tt, 0.08f, 1.63f))
                translationX = -700f * (1f - p) * u.toPx(); translationY = 60f * (1f - p) * u.toPx()
                alpha = seg(tt, 0.12f, 0.48f)
            }, contentScale = ContentScale.FillBounds)
        // woordmerk: van links naar rechts onthuld met een zachte rand
        Image(backdropBitmap(R.drawable.hiru_flight_wordmark, alpha = true), null,
            Modifier.offset(u * Flight.WM_X, u * Flight.WM_Y).size(u * Flight.WM_W, u * Flight.WM_H)
                .graphicsLayer {
                    // aparte laag alleen tijdens het onthullen (nodig voor de zachte maskerrand), daarna gewoon tekenen
                    val r = seg(time(), 1.10f, 2.02f)
                    compositingStrategy = if (r > 0f && r < 1f) androidx.compose.ui.graphics.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.CompositingStrategy.Auto
                }
                .drawWithContent {
                    val r = easeInOut(seg(time(), 1.10f, 2.02f))
                    if (r <= 0f) return@drawWithContent
                    drawContent()
                    if (r < 1f) {
                        val edge = size.width * (r * 1.25f - 0.125f); val soft = size.width * 0.12f
                        drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = edge - soft, endX = edge + soft),
                            blendMode = BlendMode.DstIn)
                    }
                }, contentScale = ContentScale.FillBounds)
        // slogan: fade-in en 8 px omhoog
        Image(backdropBitmap(R.drawable.hiru_flight_tagline, alpha = true), "Forged to fly",
            Modifier.offset(u * Flight.TG_X, u * Flight.TG_Y).size(u * Flight.TG_W, u * Flight.TG_H).graphicsLayer {
                val p = easeInOut(seg(time(), 1.95f, 2.50f)); alpha = p; translationY = 8f * (1f - p) * u.toPx()
            }, contentScale = ContentScale.FillBounds)
        // laadlijn met lichtpunt dat heen en weer loopt zolang de app laadt
        Box(Modifier.fillMaxSize().drawWithContent {
            val tt = time(); val show = seg(tt, 2.42f, 3.04f) * (if (loading()) 1f else 0.6f)
            if (show <= 0f) return@drawWithContent
            val px = u.toPx(); val y = Flight.LINE_Y * px
            val x0 = Flight.LINE_X0 * px; val x1 = Flight.LINE_X1 * px
            drawLine(Wing.Blue.copy(alpha = 0.28f * show), Offset(x0, y), Offset(x1, y), 3f * px, StrokeCap.Round)
            val c = (960f + 80f * kotlin.math.sin(2f * Math.PI.toFloat() * tt / 1.8f)) * px
            drawCircle(Brush.radialGradient(listOf(Wing.BlueLight.copy(alpha = 0.55f * show), Color.Transparent), center = Offset(c, y), radius = 46f * px), 46f * px, Offset(c, y))
            drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFE6F2FF).copy(alpha = show), Color.Transparent), startX = c - 60f * px, endX = c + 60f * px),
                Offset(c - 60f * px, y), Offset(c + 60f * px, y), 3f * px, StrokeCap.Round)
        })
    }
}

/** Overgang: korte fade (± 150 ms) van het laadscherm naar Thuis; daar opent daarna de menubalk. */
@Composable
fun SplashExit(vm: AppViewModel, intro: IntroState) {
    var fade by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) {
        withFrameNanos { }; withFrameNanos { }
        animate(1f, 0f, animationSpec = tween(180, easing = LinearEasing)) { v, _ -> fade = v }
        vm.finishStartup()
        intro.clearImages()
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade }.background(Color(0xFF060A14))) { FlightScene({ 10f }, loading = { false }) }
}
