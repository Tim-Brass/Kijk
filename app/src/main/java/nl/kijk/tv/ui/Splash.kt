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
 * HIRU Silver Flight als video (ontwerp/hiru/silver_flight): de intro (3,2 s) wordt door de videochip afgespeeld,
 * zodat hij ook op tragere tv's vloeiend loopt terwijl de app laadt. Is de app daarna nog niet klaar, dan gaat hij
 * naadloos over in de laadlus (1,8 s, herhaalt). Eerste beeld staat als plaatje klaar (geen zwart vóór de film);
 * het eindbeeld blijft als plaatje staan voor de overgang naar Thuis, zodra de speler vrij is gegeven.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun SplashScreen(vm: AppViewModel, intro: IntroState) {
    val ctx = LocalContext.current
    val focus = remember { FocusRequester() }
    var canSkip by remember { mutableStateOf(false) }
    val reduce = remember {
        runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    var firstFrame by remember { mutableStateOf(false) }
    var introDone by remember { mutableStateOf(reduce) }     // intro uitgespeeld (lus loopt of overgeslagen)
    var cover by remember { mutableStateOf(false) }
    val endImg = backdropBitmap(R.drawable.hiru_intro_end)   // al bij de start inlezen, niet pas bij de overgang
    var failedVideo by remember { mutableStateOf(false) }   // film speelt niet: eindbeeld rustig invloeien
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        delay(20_000)
        canSkip = true
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY) }
        onDispose { runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY) } }
    }
    val player = remember {
        if (reduce) null else runCatching {
            fun raw(id: Int) = androidx.media3.common.MediaItem.fromUri(androidx.media3.datasource.RawResourceDataSource.buildRawResourceUri(id))
            androidx.media3.exoplayer.ExoPlayer.Builder(ctx).build().apply {
                volume = 0f
                setMediaItems(listOf(raw(R.raw.hiru_intro), raw(R.raw.hiru_loading_loop)))
                repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF
                addListener(object : androidx.media3.common.Player.Listener {
                    override fun onRenderedFirstFrame() { firstFrame = true }
                    override fun onMediaItemTransition(item: androidx.media3.common.MediaItem?, reason: Int) {
                        if (currentMediaItemIndex == 1) {
                            repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE   // laadlus blijft herhalen
                            introDone = true
                        }
                    }
                    override fun onPlaybackStateChanged(state: Int) { if (state == androidx.media3.common.Player.STATE_ENDED) introDone = true }
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) { failedVideo = true; introDone = true }
                })
                playWhenReady = true
                prepare()
            }
        }.getOrNull()
    }
    LaunchedEffect(player) {
        if (player == null) { introDone = true; return@LaunchedEffect }
        // vangnet: na 3 s nog geen filmbeeld, dan het eindbeeld laten invloeien in plaats van te blijven wachten
        delay(3_000)
        if (!firstFrame) { failedVideo = true; introDone = true }
    }
    var endIn by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(failedVideo) { if (failedVideo) animate(0f, 1f, animationSpec = tween(500, easing = LinearEasing)) { v, _ -> endIn = v } }
    androidx.compose.runtime.DisposableEffect(player) {
        onDispose { runCatching { player?.clearVideoSurface(); player?.release() } }
    }
    LaunchedEffect(Unit) {
        // intro altijd afmaken, en pas door als de app echt gereed is
        snapshotFlow { introDone && vm.startupReady }.first { it }
        // eerst het eindbeeld als plaatje óver de film leggen en een paar beelden laten staan; pas dan de speler weg.
        // Zo valt er nooit een zwart gat als de video-laag verdwijnt (sommige tv's tonen dan kort zwart).
        cover = true
        repeat(3) { withFrameNanos { } }
        intro.logoIn = 1f
        intro.released = true
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xFF060A14)).focusRequester(focus)
            .onKeyEvent { event ->
                val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (event.type != KeyEventType.KeyDown || !ok) return@onKeyEvent false
                when {
                    canSkip -> vm.finishStartup()
                    !introDone -> runCatching { player?.seekTo(1, 0) }   // OK = intro overslaan, door naar de lus
                }
                true
            }.focusable(),
    ) {
        if (player != null) androidx.compose.ui.viewinterop.AndroidView(
            factory = { c -> android.view.SurfaceView(c).also { player.setVideoSurfaceView(it) } },
            modifier = Modifier.fillMaxSize(),
        )
        // tot het eerste filmbeeld er is: hetzelfde beeld als plaatje (geen zwart scherm); zonder film het eindbeeld
        if (player == null) Image(endImg, "HIRU", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (!firstFrame) Image(backdropBitmap(R.drawable.hiru_intro_first), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (player != null && cover && !failedVideo) Image(endImg, "HIRU", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (player != null && failedVideo) Image(endImg, "HIRU", Modifier.fillMaxSize().graphicsLayer { alpha = endIn }, contentScale = ContentScale.Crop)
        // rustige statusregel onderin (echte laadstap, foutmeldingen)
        val steps = vm.steps
        val failed = steps.firstOrNull { it.state == 4 }
        val cur = steps.indexOfFirst { it.state == 1 }.takeIf { it >= 0 }
            ?: steps.indexOfFirst { it.state == 0 }.takeIf { it >= 0 }
            ?: steps.lastIndex
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp).width(560.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val title = when {
                failed != null -> "${failed.label}: ${failed.note ?: "niet gelukt"}"
                vm.startupReady || !introDone -> " "
                else -> DOING.getOrElse(cur) { steps.getOrNull(cur)?.label ?: "" } + "…"
            }
            Label(title, size = Kijk.Caption, color = if (failed != null) Color(0xFFFF6961) else Kijk.Secondary, maxLines = 2)
            Spacer(Modifier.height(8.dp))
            Label(if (canSkip && !vm.startupReady) "Druk op OK om alvast te beginnen" else " ", size = Kijk.Caption, color = Kijk.Secondary)
        }
    }
}

/** Overgang: het eindbeeld (als plaatje, speler is al vrij) vloeit in ± 180 ms weg naar Thuis; daar opent de menubalk. */
@Composable
fun SplashExit(vm: AppViewModel, intro: IntroState) {
    var fade by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        animate(1f, 0f, animationSpec = tween(320, easing = FastOutSlowInEasing)) { v, _ -> fade = v }
        vm.finishStartup()
        intro.clearImages()
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade }.background(Color(0xFF060A14))) {
        Image(backdropBitmap(R.drawable.hiru_intro_end), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
