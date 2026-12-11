package nl.kijk.tv.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import nl.kijk.tv.AppViewModel
import nl.kijk.tv.R

/** Dezelfde echte laadstappen als voorheen (alleen nog als rustige statusregel over het eindbeeld). */
private val DOING = listOf("Playlist laden", "Zenders laden", "Terugkijken controleren", "Gids laden", "Films en series laden")

/**
 * Toestand van de intro "The Forging", bewaard boven het laadscherm (MainActivity), zodat het stilstaande eindbeeld
 * van het laadscherm naadloos overgaat in de overgang naar Thuis.
 * - [ended]: het eindbeeld (PNG) staat over de video; de speler mag weg
 * - [released]: speler vrijgegeven, videolaag weg; vanaf nu mag Thuis eronder worden opgebouwd
 */
class IntroState {
    var firstFrame by mutableStateOf(false)
    var ended by mutableStateOf(false)
    var released by mutableStateOf(false)
    fun end() { if (!ended) ended = true }
    companion object {
        /** Eén intro per proces: alleen een echte koude start speelt de film. */
        @Volatile var playedThisProcess = false
    }
}

private const val FIRST_FRAME_TIMEOUT_MS = 2_500L
private const val COMPLETION_WATCHDOG_MS = 11_000L

/**
 * Laadscherm met de lokale intro (1280×720, 8 s, zonder geluid). Speelt één keer, parallel aan het opstarten.
 * Eigen, losse Media3-speler op een lokaal bestand: raakt de IPTV-speler en de providerlimiet niet.
 * Na afloop het exacte laatste beeld als PNG, daarna wordt de speler vrijgegeven. OK slaat de film over.
 */
@Composable
fun SplashScreen(vm: AppViewModel, intro: IntroState) {
    val ctx = LocalContext.current
    val focus = remember { FocusRequester() }
    var canSkip by remember { mutableStateOf(false) }
    val reduce = remember {
        runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    // geen film bij animaties uit, of als hij in dit proces al gespeeld heeft (geen koude start)
    remember { if (reduce || IntroState.playedThisProcess) intro.end(); IntroState.playedThisProcess = true; 0 }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        delay(20_000)
        canSkip = true
    }
    // bewakers alleen voor de video, nooit voor het laden van de app
    LaunchedEffect(Unit) {
        delay(FIRST_FRAME_TIMEOUT_MS)
        if (!intro.firstFrame) intro.end()
        delay(COMPLETION_WATCHDOG_MS - FIRST_FRAME_TIMEOUT_MS)
        intro.end()
    }
    // eindbeeld staat erover: na twee getekende frames de video loskoppelen en de speler vrijgeven
    LaunchedEffect(intro.ended) {
        if (!intro.ended || intro.released) return@LaunchedEffect
        withFrameNanos { }; withFrameNanos { }
        intro.released = true
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(focus)
            .onKeyEvent { event ->
                val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (event.type != KeyEventType.KeyDown || !ok) false
                else if (!intro.ended) { intro.end(); true }           // film overslaan: meteen het eindbeeld
                else if (canSkip) { vm.finishStartup(); true }         // bestaande optie: alvast beginnen
                else false
            }.focusable(),
        contentAlignment = Alignment.Center,
    ) {
        // vaste 16:9-vlak (zwarte balken bij een afwijkende verhouding); video en beelden precies even groot
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val w = if (maxWidth / maxHeight > 16f / 9f) maxHeight * 16f / 9f else maxWidth
            Box(Modifier.size(w, w * 9f / 16f)) {
                if (!intro.released) IntroVideo(intro)
                if (!intro.firstFrame && !intro.ended)
                    Image(backdropBitmap(R.drawable.hamon_forge_start, alpha = true), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                if (intro.ended)
                    Image(backdropBitmap(R.drawable.hamon_forge_end, alpha = true), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }

        // statusregel: pas over het eindbeeld; een fout altijd meteen
        val steps = vm.steps
        val failed = steps.firstOrNull { it.state == 4 }
        val cur = steps.indexOfFirst { it.state == 1 }.takeIf { it >= 0 }
            ?: steps.indexOfFirst { it.state == 0 }.takeIf { it >= 0 }
            ?: steps.lastIndex
        if (failed != null || intro.ended) Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp).width(560.dp),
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

/** De losse lokale speler: stil, geen herhaling, geen bediening; vrijgegeven zodra hij uit beeld gaat. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun IntroVideo(intro: IntroState) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember {
        androidx.media3.exoplayer.ExoPlayer.Builder(ctx).build().apply {
            volume = 0f
            repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF
            setMediaItem(androidx.media3.common.MediaItem.fromUri(
                androidx.media3.datasource.RawResourceDataSource.buildRawResourceUri(R.raw.hamon_forge_intro)))
            prepare()
        }
    }
    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onRenderedFirstFrame() { intro.firstFrame = true }
            override fun onPlaybackStateChanged(state: Int) { if (state == androidx.media3.common.Player.STATE_ENDED) intro.end() }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { intro.end() }
        }
        player.addListener(listener)
        // niet op de achtergrond afspelen: bij weggaan meteen naar het eindbeeld
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> player.playWhenReady = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> { player.playWhenReady = false; if (e == Lifecycle.Event.ON_STOP) intro.end() }
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) player.playWhenReady = true
        onDispose {
            lifecycle.removeObserver(obs)
            player.removeListener(listener)
            runCatching { player.clearVideoSurface(); player.release() }
        }
    }
    AndroidView(
        factory = { c -> android.view.SurfaceView(c).also { player.setVideoSurfaceView(it) } },
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * Overgang van het eindbeeld naar Thuis (Thuis staat er al onder): het eindbeeld wordt de schone achtergrond met het losse
 * woordmerk op exact dezelfde plek; het woordmerk schuift in 550 ms naar het menulogo linksboven, de rest vloeit in 350 ms weg.
 */
@Composable
fun SplashExit(vm: AppViewModel) {
    var t by remember { mutableFloatStateOf(0f) }      // 0 … 1 over 550 ms
    LaunchedEffect(Unit) {
        withFrameNanos { }; withFrameNanos { }         // Thuis eerst een keer laten tekenen onder het eindbeeld
        animate(0f, 1f, animationSpec = tween(550, easing = LinearEasing)) { v, _ -> t = v }
        vm.finishStartup()
    }
    val u = LocalConfiguration.current.screenWidthDp.dp / 1920f
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val vw = if (maxWidth / maxHeight > 16f / 9f) maxHeight * 16f / 9f else maxWidth
        val vh = vw * 9f / 16f
        val ox = (maxWidth - vw) / 2; val oy = (maxHeight - vh) / 2
        val fade = (t * 550f / 350f).coerceIn(0f, 1f)
        val move = FastOutSlowInEasing.transform(t)
        // schone achtergrond (met zwarte balken) vloeit weg
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - fade }.background(Color.Black)) {
            Image(backdropBitmap(R.drawable.hamon_forge_clean, alpha = true), null,
                Modifier.padding(start = ox, top = oy).size(vw, vh), contentScale = ContentScale.Fit)
        }
        // woordmerk: van de plek in de film (445, 72, 390×117 op 1280×720) naar het zichtbare menulogo (73,5, 93,6, 169 breed op 1920)
        val sx = ox + vw * (445f / 1280f); val sy = oy + vh * (72f / 720f); val sw = vw * (390f / 1280f)
        val tx = u * 73.5f; val ty = u * 93.625f; val tw = u * 169f
        Image(backdropBitmap(R.drawable.hamon_forge_logo, alpha = true), "Hamon",
            Modifier.padding(start = sx, top = sy).size(sw, sw * (117f / 390f)).graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                val s = 1f + (tw / sw - 1f) * move
                scaleX = s; scaleY = s
                translationX = (tx - sx).toPx() * move
                translationY = (ty - sy).toPx() * move
            }, contentScale = ContentScale.FillBounds)
    }
}
