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
            var done = false
            addJavascriptInterface(object {
                @JavascriptInterface fun playing() { main.post { started = true } }
                @JavascriptInterface fun ended() { main.post { if (!done) { done = true; close() } } }
                @JavascriptInterface fun error(code: Int) { main.post { if (!done) { done = true; if (!started) fallback() else close() } } }
            }, "K")
            // Het script moet vóór YouTube draaien: dan kiest de speler H.264 (hardware op elke tv).
            // VP9/AV1 gaf op tv's wel geluid maar geen beeld.
            val early = runCatching {
                if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    androidx.webkit.WebViewCompat.addDocumentStartJavaScript(this, SCRIPT, setOf(YT)); true
                } else false
            }.getOrDefault(false)
            webViewClient = object : android.webkit.WebViewClient() {
                override fun onPageStarted(v: WebView, url: String?, f: android.graphics.Bitmap?) { if (!early) v.evaluateJavascript(SCRIPT, null) }
                override fun onPageFinished(v: WebView, url: String?) { v.evaluateJavascript("window.kHook&&kHook()", null) }
            }
            // de speler rechtstreeks als pagina; de Referer is nodig, anders weigert YouTube hem (fout 153)
            loadUrl("$YT/embed/$key?autoplay=1&controls=0&rel=0&playsinline=1&fs=0&iv_load_policy=3&disablekb=1&modestbranding=1",
                mapOf("Referer" to "$ORIGIN/"))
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
                js("window.kToggle&&kToggle()"); hint = true; true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { js("window.kSeek&&kSeek(-10)"); true }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { js("window.kSeek&&kSeek(10)"); true }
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

private const val YT = "https://www.youtube-nocookie.com"

/** H.264 afdwingen (VP9/AV1 als niet ondersteund melden) en de video koppelen aan Kijk (K). */
private val SCRIPT = """
(function(){
  if (window.kInit) return; window.kInit = true;
  var bad = /vp0?9|av01|av1/i;
  try { var ms = window.MediaSource; if (ms && ms.isTypeSupported) { var o = ms.isTypeSupported.bind(ms); ms.isTypeSupported = function(t){ return bad.test(t) ? false : o(t); }; } } catch(e) {}
  try { var cp = HTMLMediaElement.prototype.canPlayType; HTMLMediaElement.prototype.canPlayType = function(t){ return bad.test(t) ? '' : cp.call(this, t); }; } catch(e) {}
  try { var mc = navigator.mediaCapabilities; if (mc && mc.decodingInfo) { var d = mc.decodingInfo.bind(mc); mc.decodingInfo = function(c){ var t = (c && c.video && c.video.contentType) || ''; return bad.test(t) ? Promise.resolve({supported:false, smooth:false, powerEfficient:false}) : d(c); }; } } catch(e) {}
  function vid(){ return document.querySelector('video'); }
  var hooked = false;
  window.kHook = function(){
    var v = vid(); if (!v) { setTimeout(window.kHook, 300); return; }
    if (hooked) return; hooked = true;
    v.addEventListener('playing', function(){ K.playing(); });
    v.addEventListener('ended', function(){ K.ended(); });
    if (v.paused) { var p = v.play(); if (p && p.catch) p.catch(function(){}); }
  };
  window.kToggle = function(){ var v = vid(); if (v) { if (v.paused) v.play(); else v.pause(); } };
  window.kSeek = function(s){ var v = vid(); if (v) v.currentTime = Math.max(0, v.currentTime + s); };
  setInterval(function(){ if (document.querySelector('.ytp-error')) K.error(0); }, 1000);
  document.addEventListener('DOMContentLoaded', window.kHook);
})();
""".trimIndent()
