package nl.kijk.tv.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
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
 * ORBIT-opstartscherm: plat donker vlak met het play-symbool, op exact dezelfde plek en grootte als het systeemscherm
 * (windowBackground), zodat er niets verspringt. Geen minimale duur en geen decoratie die het laden ophoudt:
 * zodra de app klaar is gaat hij door. Duurt het langer, dan een rustige statusregel en een kleine laadindicator.
 */
@Composable
fun SplashScreen(vm: AppViewModel, intro: IntroState) {
    val focus = remember { FocusRequester() }
    var canSkip by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        delay(1_500); slow = true
        delay(18_500); canSkip = true
    }
    LaunchedEffect(Unit) {
        snapshotFlow { vm.startupReady }.first { it }
        intro.logoIn = 1f
        intro.released = true
    }
    Box(
        Modifier.fillMaxSize().background(Orbit.Background).focusRequester(focus)
            .onKeyEvent { event ->
                val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (event.type == KeyEventType.KeyDown && ok && canSkip) { vm.finishStartup(); true } else false
            }.focusable(),
        contentAlignment = Alignment.Center,
    ) {
        OrbitMark()
        // pas als het laden langer duurt: statusregel en een kleine indicator onderin
        if (slow) {
            val steps = vm.steps
            val failed = steps.firstOrNull { it.state == 4 }
            val cur = steps.indexOfFirst { it.state == 1 }.takeIf { it >= 0 }
                ?: steps.indexOfFirst { it.state == 0 }.takeIf { it >= 0 }
                ?: steps.lastIndex
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp).width(560.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (failed == null && !vm.startupReady) {
                    OrbitSpinner(Modifier.size(22.dp))
                    Spacer(Modifier.height(12.dp))
                }
                val title = when {
                    failed != null -> "${failed.label}: ${failed.note ?: "niet gelukt"}"
                    vm.startupReady -> " "
                    else -> DOING.getOrElse(cur) { steps.getOrNull(cur)?.label ?: "" } + "…"
                }
                Label(title, size = Kijk.Caption, color = if (failed != null) Orbit.Live else Orbit.Secondary, maxLines = 2)
                Spacer(Modifier.height(6.dp))
                Label(if (canSkip && !vm.startupReady) "Druk op OK om alvast te beginnen" else " ", size = Kijk.Caption, color = Orbit.Secondary)
            }
        }
    }
}

/** Het play-symbool, even groot als in het systeemscherm (112 dp). */
@Composable
private fun OrbitMark() {
    Image(androidx.compose.ui.res.painterResource(R.drawable.orbit_play_mark), null, Modifier.size(112.dp))
}

/** Overgang: het opstartscherm vloeit in ± 200 ms weg naar Thuis. */
@Composable
fun SplashExit(vm: AppViewModel, intro: IntroState) {
    var fade by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        animate(1f, 0f, animationSpec = tween(200, easing = LinearEasing)) { v, _ -> fade = v }
        vm.finishStartup()
        intro.clearImages()
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade }.background(Orbit.Background), contentAlignment = Alignment.Center) { OrbitMark() }
}

/** Kleine laadindicator: één boogje dat draait (alleen dit blad tekent opnieuw). */
@Composable
fun OrbitSpinner(modifier: Modifier = Modifier) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "spin")
    val a by t.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(tween(900, easing = LinearEasing)), label = "a")
    androidx.compose.foundation.Canvas(modifier) {
        val w = 2.dp.toPx()
        drawCircle(Orbit.Border, size.minDimension / 2 - w / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
        drawArc(Orbit.Blue, a, 90f, false, topLeft = Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
            style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = StrokeCap.Round))
    }
}
