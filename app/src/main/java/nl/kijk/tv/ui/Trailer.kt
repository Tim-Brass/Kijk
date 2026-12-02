package nl.kijk.tv.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

/**
 * Trailer binnen Kijk, met de officiële ingesloten YouTube-speler (IFrame API).
 * Terug sluit hem meteen. Mag een video niet ingesloten worden (of start hij niet), dan gaat hij naar de YouTube-app.
 * De WebView bestaat alleen zolang de trailer open is.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrailerPlayer(key: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val close by rememberUpdatedState(onClose)
    var started by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf(true) }
    val focus = remember { FocusRequester() }
    val main = remember { Handler(Looper.getMainLooper()) }

    fun fallback() { close(); openTrailer(ctx, key) }

    val web = remember {
        WebView(ctx).apply {
            isFocusable = false; isFocusableInTouchMode = false
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            addJavascriptInterface(object {
                @JavascriptInterface fun playing() { main.post { started = true } }
                @JavascriptInterface fun ended() { main.post { close() } }
                @JavascriptInterface fun error(code: Int) { main.post { if (!started) fallback() else close() } }
            }, "K")
            // een https-herkomst is nodig, anders weigert YouTube de ingesloten speler (fout 153)
            loadDataWithBaseURL(ORIGIN, html(key), "text/html", "utf-8", null)
        }
    }
    DisposableEffect(Unit) { onDispose { runCatching { web.stopLoading(); web.loadUrl("about:blank"); web.destroy() } } }
    LaunchedEffect(Unit) { repeat(5) { delay(100); if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect } }
    LaunchedEffect(Unit) { delay(12_000); if (!started) fallback() }   // speelt niet: dan de YouTube-app
    LaunchedEffect(started) { if (started) { delay(4_000); hint = false } }
    fun js(s: String) = web.evaluateJavascript(s, null)
    // Eigen venster: de schermen in Kijk hebben een fade-in (graphicsLayer), en daarin tekent de
    // videolaag van de WebView niet (wel geluid, geen beeld).
    androidx.compose.ui.window.Dialog(onDismissRequest = { close() }, properties = androidx.compose.ui.window.DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
    Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(focus).focusable().onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (e.key.nativeKeyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                js("toggle()"); hint = true; true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { js("seek(-10)"); true }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { js("seek(10)"); true }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> true
            else -> false
        }
    }) {
        AndroidView({ web }, Modifier.fillMaxSize())
        if (!started) Label("Trailer laden…", Modifier.align(Alignment.Center), size = Kijk.Body, color = Kijk.Secondary)
        if (hint && started) Label("OK = pauze  ·  ◀ ▶ = 10 sec  ·  Terug = sluiten",
            Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp).background(Color(0xB3000000), RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
            size = Kijk.Caption, color = Color(0xFFD1D1D6))
    }
    }
}

private const val ORIGIN = "https://tim-brass.github.io"

private fun html(key: String) = """
<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body,#p{margin:0;width:100%;height:100%;background:#000;overflow:hidden}iframe{width:100%;height:100%;border:0}</style></head>
<body><div id="p"></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
var player, ready = false;
function onYouTubeIframeAPIReady() {
  player = new YT.Player('p', {
    width: '100%', height: '100%', videoId: '$key', host: 'https://www.youtube-nocookie.com',
    playerVars: { autoplay: 1, controls: 0, rel: 0, playsinline: 1, fs: 0, iv_load_policy: 3, disablekb: 1, origin: '$ORIGIN' },
    events: {
      onReady: function (e) { ready = true; e.target.playVideo(); },
      onStateChange: function (e) { if (e.data == 1) K.playing(); if (e.data == 0) K.ended(); },
      onError: function (e) { K.error(e.data); }
    }
  });
}
function toggle() { if (!ready) return; if (player.getPlayerState() == 1) player.pauseVideo(); else player.playVideo(); }
function seek(s) { if (!ready) return; player.seekTo(Math.max(0, player.getCurrentTime() + s), true); }
</script></body></html>
""".trimIndent()
