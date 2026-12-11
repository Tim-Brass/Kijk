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
 * HIRU-laadscherm: rustig donker, het logo in het midden met een zacht ademende blauwe gloed en de echte laadstatus.
 * Zodra de app klaar is vloeit het weg naar Thuis; daar opent de menubalk met de zwaluw-animatie (WingIntro).
 * Geen video en geen minimumduur.
 */
@Composable
fun SplashScreen(vm: AppViewModel, intro: IntroState) {
    val ctx = LocalContext.current
    val focus = remember { FocusRequester() }
    var canSkip by remember { mutableStateOf(false) }
    val reduce = remember {
        runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    var show by remember { mutableFloatStateOf(if (reduce) 1f else 0f) }
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        delay(20_000)
        canSkip = true
    }
    LaunchedEffect(Unit) {
        if (!reduce) launch { animate(0f, 1f, animationSpec = tween(700, easing = FastOutSlowInEasing)) { v, _ -> show = v } }
        if (!reduce) launch { val start = withFrameNanos { it }; while (true) { val now = withFrameNanos { it }; t = (now - start) / 1e9f } }
        snapshotFlow { vm.startupReady }.first { it }
        if (!reduce) delay(150)
        intro.logoIn = 1f
        intro.released = true
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xFF0B0B0F)).focusRequester(focus)
            .onKeyEvent { event ->
                val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (event.type == KeyEventType.KeyDown && ok && canSkip) { vm.finishStartup(); true } else false
            }.focusable(),
    ) {
        SplashLogo(show) { t }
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

/** Gecentreerd HIRU-logo met ademende gloed; [show] = invloeien. */
@Composable
private fun SplashLogo(show: Float, time: () -> Float) {
    val u = LocalConfiguration.current.screenWidthDp.dp / 1920f
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(u * 1100, u * 520).drawWithContent {
            val breathe = 0.5f - 0.5f * kotlin.math.cos(time() / 4f * 2f * Math.PI.toFloat())
            drawCircle(Brush.radialGradient(listOf(Wing.Blue.copy(alpha = (0.10f + 0.08f * breathe) * show), Color.Transparent),
                center = center, radius = size.width * 0.45f), radius = size.width * 0.45f)
        })
        Image(backdropBitmap(R.drawable.hiru_logo, alpha = true), "HIRU",
            Modifier.size(u * 760, u * (760f / (1125f / 384f))).graphicsLayer { alpha = show; val sc = 0.97f + 0.03f * show; scaleX = sc; scaleY = sc },
            contentScale = ContentScale.Fit, filterQuality = FilterQuality.High)
    }
}

/** Overgang: het laadscherm vloeit weg naar Thuis (daar opent daarna de menubalk met de zwaluw). */
@Composable
fun SplashExit(vm: AppViewModel, intro: IntroState) {
    var fade by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) {
        withFrameNanos { }; withFrameNanos { }
        animate(1f, 0f, animationSpec = tween(400, easing = LinearEasing)) { v, _ -> fade = v }
        vm.finishStartup()
        intro.clearImages()
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade }.background(Color(0xFF0B0B0F))) { SplashLogo(1f) { 0f } }
}
