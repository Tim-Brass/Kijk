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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.asImageBitmap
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
    /** Logo op het eindbeeld: 0 … 1 (invloeien zodra de film stilstaat). */
    var logoIn by mutableFloatStateOf(0f)
    // stilstaande beelden (1920×1080, 32 bits): één keer op de achtergrond ingelezen, na de overgang weer vrijgegeven
    var startImg by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    var endImg by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    var logoImg by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    var symbolImg by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    var wordImg by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    var imagesLoaded by mutableStateOf(false)
    fun end() { if (!ended) ended = true }
    fun clearImages() { startImg = null; endImg = null; logoImg = null; symbolImg = null; wordImg = null }
    companion object {
        /** Eén intro per proces: alleen een echte koude start speelt de film. */
        @Volatile var playedThisProcess = false
    }
}

/**
 * Hamon-laadscherm: het zwaard uit de intro als stilstaand beeld, dat zelf leeft: het blauwe licht in het staal ademt
 * en een glans glijdt van het gevest naar de punt. Geen video, geen minimumduur; het laden gaat gewoon door.
 * Het woordmerk vloeit in en schuift daarna naar de menubalk (SplashExit).
 */
@Composable
fun SplashScreen(vm: AppViewModel, intro: IntroState) {
    val ctx = LocalContext.current
    val focus = remember { FocusRequester() }
    var canSkip by remember { mutableStateOf(false) }
    val reduce = remember {
        runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    remember { intro.end(); 0 }   // geen film meer: meteen het zwaard
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        delay(20_000)
        canSkip = true
    }
    // beelden op de achtergrond inlezen, niet in de gedeelde cache: na de overgang mogen ze weg
    LaunchedEffect(Unit) {
        if (intro.imagesLoaded) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            fun load(res: Int) = runCatching {
                android.graphics.BitmapFactory.decodeResource(ctx.resources, res, android.graphics.BitmapFactory.Options().apply {
                    inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }).asImageBitmap()
            }.getOrNull()
            intro.endImg = load(R.drawable.hamon_forge_end)
            intro.logoImg = load(R.drawable.hiru_logo)
            intro.symbolImg = load(R.drawable.hiru_symbol)
            intro.wordImg = load(R.drawable.hiru_wordmark)
        }
        intro.imagesLoaded = true
        intro.released = true
    }
    // zachte fade-in vanuit zwart zodra het beeld er is
    var veil by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(intro.imagesLoaded) {
        if (!intro.imagesLoaded) return@LaunchedEffect
        if (reduce) veil = 0f else animate(1f, 0f, animationSpec = tween(1000, easing = FastOutSlowInEasing)) { v, _ -> veil = v }
    }
    // logo laten invloeien, na de fade-in
    LaunchedEffect(intro.imagesLoaded) {
        if (!intro.imagesLoaded || intro.logoIn > 0f) return@LaunchedEffect
        if (reduce) intro.logoIn = 1f
        // HIRU-intro: zwaluw komt zacht binnen (450 ms), daarna het woordmerk (250 ms)
        else { delay(600); animate(0f, 1f, animationSpec = tween(700, easing = LinearEasing)) { v, _ -> intro.logoIn = v } }
    }
    // klok voor het zwaard (alleen zolang dit scherm er is)
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(intro.imagesLoaded) {
        if (!intro.imagesLoaded || reduce) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) { val now = withFrameNanos { it }; t = (now - start) / 1e9f }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(focus)
            .onKeyEvent { event ->
                val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (event.type != KeyEventType.KeyDown || !ok) false
                else if (canSkip) { vm.finishStartup(); true }         // bestaande optie: alvast beginnen
                else false
            }.focusable(),
        contentAlignment = Alignment.Center,
    ) {
        // vaste 16:9-vlak (zwarte balken bij een afwijkende verhouding); video en beelden precies even groot
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val w = if (maxWidth / maxHeight > 16f / 9f) maxHeight * 16f / 9f else maxWidth
            Box(Modifier.size(w, w * 9f / 16f)) {
                val end = intro.endImg
                if (end != null) {
                    Image(end, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    if (!reduce) LivingBlade(Modifier.fillMaxSize()) { t }
                    // HIRU-logo boven het zwaard (zie HIRU_SPLASH_*): zwaluw en woordmerk als twee geregistreerde lagen
                    val lw = w * (HIRU_SPLASH_W / 1280f); val lh = lw / HIRU_AR
                    val pos = Modifier.padding(start = w * (HIRU_SPLASH_X / 1280f), top = w * 9f / 16f * (HIRU_SPLASH_Y / 720f)).size(lw, lh)
                    intro.symbolImg?.let { sym ->
                        Image(sym, "HIRU", pos.graphicsLayer {
                            val p = FastOutSlowInEasing.transform((intro.logoIn * 700f / 450f).coerceIn(0f, 1f))
                            alpha = p; translationX = -0.04f * size.width * (1f - p)
                        }, contentScale = ContentScale.FillBounds, filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
                    }
                    intro.wordImg?.let { wm ->
                        Image(wm, null, pos.graphicsLayer { alpha = ((intro.logoIn * 700f - 450f) / 250f).coerceIn(0f, 1f) },
                            contentScale = ContentScale.FillBounds, filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
                    }
                }
                if (veil > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = veil }.background(Color.Black))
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

/** HIRU-logo op het laadscherm, in 1280×720-coördinaten: gecentreerd boven het zwaard. */
private const val HIRU_SPLASH_W = 420f
private const val HIRU_SPLASH_X = (1280f - HIRU_SPLASH_W) / 2f
private const val HIRU_SPLASH_Y = 60f

/** Vorm van het lemmet in het eindbeeld (deel van breedte/hoogte): rug, punt en snede. */
private fun bladePath(w: Float, h: Float) = androidx.compose.ui.graphics.Path().apply {
    moveTo(0f, 0.352f * h)
    cubicTo(0.30f * w, 0.372f * h, 0.62f * w, 0.398f * h, 0.976f * w, 0.413f * h)       // rug naar de punt
    cubicTo(0.93f * w, 0.50f * h, 0.88f * w, 0.575f * h, 0.815f * w, 0.612f * h)       // kromme punt
    cubicTo(0.62f * w, 0.64f * h, 0.30f * w, 0.665f * h, 0f, 0.692f * h)                // snede terug
    close()
}

/**
 * Het levende zwaard (alleen tekenen, geen opmaakwerk): binnen de vorm van het lemmet
 * 1) ademt het blauwe licht (4,8 s) en 2) glijdt elke 3,6 s een smalle glans van het gevest naar de punt.
 * Optelmenging (Plus) op het stilstaande beeld; leest de klok alleen in de tekenfase.
 */
@Composable
private fun LivingBlade(modifier: Modifier, time: () -> Float) {
    androidx.compose.foundation.Canvas(modifier) {
        val tt = time()
        val w = size.width; val h = size.height
        val blade = bladePath(w, h)
        clipPath(blade) {
            val breathe = 0.5f - 0.5f * kotlin.math.cos(tt / 4.8f * 2f * Math.PI.toFloat())
            drawRect(Color(0xFF3D7BFF).copy(alpha = 0.06f + 0.10f * breathe), blendMode = androidx.compose.ui.graphics.BlendMode.Plus)
            val cycle = 3.6f; val p = (tt % cycle) / 2.4f            // 2,4 s glijden, 1,2 s rust
            if (p in 0f..1f) {
                val e = FastOutSlowInEasing.transform(p)
                val cx = -0.15f * w + e * 1.25f * w
                val band = 0.09f * w
                val a = kotlin.math.sin(p * Math.PI.toFloat())          // zacht op en af
                drawRect(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        0f to Color.Transparent, 0.5f to Color(0xFFDCEBFF).copy(alpha = 0.55f * a), 1f to Color.Transparent,
                        start = androidx.compose.ui.geometry.Offset(cx - band, 0.30f * h), end = androidx.compose.ui.geometry.Offset(cx + band, 0.72f * h)),
                    blendMode = androidx.compose.ui.graphics.BlendMode.Plus)
            }
        }
    }
}

/**
 * Overgang van het eindbeeld naar Thuis (Thuis staat er al onder): het eindbeeld wordt de schone achtergrond met het losse
 * woordmerk op exact dezelfde plek; het woordmerk schuift in 550 ms naar het menulogo linksboven, de rest vloeit in 350 ms weg.
 */
@Composable
fun SplashExit(vm: AppViewModel, intro: IntroState) {
    var t by remember { mutableFloatStateOf(0f) }      // 0 … 1 over 550 ms
    LaunchedEffect(Unit) {
        withFrameNanos { }; withFrameNanos { }         // Thuis eerst een keer laten tekenen onder het eindbeeld
        animate(0f, 1f, animationSpec = tween(550, easing = LinearEasing)) { v, _ -> t = v }
        vm.finishStartup()
        intro.clearImages()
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
            intro.endImg?.let { Image(it, null, Modifier.padding(start = ox, top = oy).size(vw, vh), contentScale = ContentScale.Fit) }
        }
        // HIRU-logo: van de plek boven het zwaard naar het menulogo linksboven (zelfde afbeelding en verhouding)
        val sx = ox + vw * (HIRU_SPLASH_X / 1280f); val sy = oy + vh * (HIRU_SPLASH_Y / 720f); val sw = vw * (HIRU_SPLASH_W / 1280f)
        val tx = u * HIRU_MENU_X; val ty = u * HIRU_MENU_Y; val tw = u * HIRU_MENU_W
        intro.logoImg?.let { logo -> Image(logo, "HIRU",
            Modifier.padding(start = sx, top = sy).size(sw, sw / HIRU_AR).graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                val s = 1f + (tw / sw - 1f) * move
                scaleX = s; scaleY = s
                translationX = (tx - sx).toPx() * move
                translationY = (ty - sy).toPx() * move
            }, contentScale = ContentScale.FillBounds, filterQuality = androidx.compose.ui.graphics.FilterQuality.High) }
    }
}
