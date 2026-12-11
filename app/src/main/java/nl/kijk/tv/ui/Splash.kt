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
 * HIRU Silver Wing-opstart (storyboard in ontwerp/hiru/silver_wing):
 * 1. een zwaluw vliegt als lichtstreep binnen, 2. zijn spoor vormt de vleugel, 3. de menubalk staat (zachte glans zolang
 * de app laadt), 4. zodra de app echt klaar is verschijnen logo, knoppen en Thuis-achtergrond, 5. interactief.
 * Alles op exact de plekken van het echte menu; geen video en geen minimumduur.
 */
@Composable
fun SplashScreen(vm: AppViewModel, intro: IntroState) {
    val ctx = LocalContext.current
    val focus = remember { FocusRequester() }
    var canSkip by remember { mutableStateOf(false) }
    val reduce = remember {
        runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    var fly by remember { mutableFloatStateOf(if (reduce) 1f else 0f) }     // zwaluw: 0 links buiten beeld … 1 bij de punt
    var reveal by remember { mutableFloatStateOf(if (reduce) 1f else 0f) }  // vleugel zichtbaar van links tot …
    var shine by remember { mutableFloatStateOf(-1f) }                      // glans over de vleugel tijdens het wachten
    var appear by remember { mutableFloatStateOf(0f) }                      // logo, knoppen, achtergrond
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        delay(20_000)
        canSkip = true
    }
    LaunchedEffect(Unit) {
        if (!reduce) {
            // 1+2: zwaluw vliegt in en trekt de vleugel achter zich aan
            launch { animate(0f, 1f, animationSpec = tween(1500, easing = FastOutSlowInEasing)) { v, _ -> fly = v } }
            delay(250)
            animate(0f, 1f, animationSpec = tween(1250, easing = FastOutSlowInEasing)) { v, _ -> reveal = v }
            // 3: wachten op de echte gereed-status; intussen glijdt af en toe een zachte glans over de vleugel
            if (!vm.startupReady) {
                val loop = launch {
                    while (true) {
                        animate(0f, 1f, animationSpec = tween(1800, easing = LinearEasing)) { v, _ -> shine = v }
                        shine = -1f; delay(1400)
                    }
                }
                snapshotFlow { vm.startupReady }.first { it }
                loop.cancel(); shine = -1f
            }
            // 4: logo, knoppen en achtergrond verschijnen
            animate(0f, 1f, animationSpec = tween(450, easing = FastOutSlowInEasing)) { v, _ -> appear = v }
        } else {
            snapshotFlow { vm.startupReady }.first { it }
            appear = 1f
        }
        intro.logoIn = 1f
        intro.released = true
    }

    val u = LocalConfiguration.current.screenWidthDp.dp / 1920f
    Box(
        Modifier.fillMaxSize().background(Color(0xFF0B0B0F)).focusRequester(focus)
            .onKeyEvent { event ->
                val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (event.type == KeyEventType.KeyDown && ok && canSkip) { vm.finishStartup(); true } else false
            }.focusable(),
    ) {
        // Thuis-achtergrond komt er bij stap 4 onder (net als straks in het menu)
        Image(backdropBitmap(R.drawable.hamon_thuis_achtergrond, alpha = true), null,
            Modifier.fillMaxSize().graphicsLayer { alpha = appear }, contentScale = ContentScale.Crop)
        // de vleugel: van links naar rechts onthuld; daarna eventueel een glans erover
        Image(backdropBitmap(R.drawable.hiru_wing_bar, alpha = true), null,
            Modifier.fillMaxWidth().height(u * Wing.BAR_H).drawWithContent {
                val edge = (size.width * reveal * 1.05f).coerceAtMost(size.width)
                if (edge > 0f) clipRect(right = edge) { this@drawWithContent.drawContent() }
                if (shine in 0f..1f) {
                    val x = -0.1f * size.width + shine * 1.2f * size.width; val band = size.width * 0.06f
                    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color(0x66CFE6FF), Color.Transparent),
                        start = Offset(x - band, 0f), end = Offset(x + band, size.height * 0.6f)), blendMode = BlendMode.Plus)
                }
            }, contentScale = ContentScale.FillBounds)
        // de zwaluw als lichtstreep: vliegt laag links binnen en stijgt met de vleugel mee naar de punt
        if (!reduce && fly < 1f) {
            val x = -260f + fly * 2120f
            val y = 190f - fly * 180f
            val s = 1f - 0.55f * fly
            val a = when { fly < 0.12f -> fly / 0.12f; fly > 0.85f -> (1f - fly) / 0.15f; else -> 1f }
            Box(Modifier.fillMaxSize().drawWithContent {
                // spoor achter de zwaluw
                val px = u.toPx()
                val head = Offset(x * px, (y + 30f * s) * px)
                val tail = Offset((x - 460f) * px, (y + 30f * s + 60f) * px)
                drawLine(Brush.linearGradient(listOf(Color.Transparent, Wing.Blue.copy(alpha = 0.55f * a)), start = tail, end = head),
                    tail, head, strokeWidth = 10f * px, cap = StrokeCap.Round)
                drawLine(Brush.linearGradient(listOf(Color.Transparent, Color(0xFFDCEBFF).copy(alpha = 0.8f * a)), start = tail, end = head),
                    tail, head, strokeWidth = 3f * px, cap = StrokeCap.Round)
                drawContent()
            }) {
                // hiru_symbol is het logo-canvas (1125×384) met de zwaluw links (± 570 breed)
                val iw = 300f * s * (1125f / 570f); val ih = iw / (1125f / 384f)
                Image(backdropBitmap(R.drawable.hiru_symbol, alpha = true), null,
                    Modifier.offset(u * (x - 150f * s), u * y).size(u * iw, u * ih).graphicsLayer { alpha = a },
                    contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.High)
            }
        }
        // stap 4: logo en knoppen op exact de plekken van het menu
        Image(backdropBitmap(R.drawable.hiru_logo_menu, alpha = true), "HIRU",
            Modifier.offset(u * Wing.LOGO_X, u * Wing.LOGO_Y).size(u * Wing.LOGO_W, u * Wing.LOGO_H).graphicsLayer { alpha = appear },
            contentScale = ContentScale.Fit, filterQuality = FilterQuality.High)
        WingMenuStatic(u, Modifier.fillMaxSize().graphicsLayer { alpha = appear })

        // rustige statusregel onderin (echte laadstap, foutmeldingen)
        val steps = vm.steps
        val failed = steps.firstOrNull { it.state == 4 }
        val cur = steps.indexOfFirst { it.state == 1 }.takeIf { it >= 0 }
            ?: steps.indexOfFirst { it.state == 0 }.takeIf { it >= 0 }
            ?: steps.lastIndex
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp).width(560.dp).graphicsLayer { alpha = 1f - appear },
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

/** Overgang: het laadscherm eindigt al in precies het menu en Thuis staat eronder klaar, dus direct doorgeven. */
@Composable
fun SplashExit(vm: AppViewModel, intro: IntroState) {
    LaunchedEffect(Unit) {
        withFrameNanos { }; withFrameNanos { }
        vm.finishStartup()
        intro.clearImages()
    }
}
