@file:OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package nl.kijk.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import nl.kijk.tv.AppViewModel
import nl.kijk.tv.Format
import nl.kijk.tv.Nav
import nl.kijk.tv.Screen
import nl.kijk.tv.data.Channel
import nl.kijk.tv.data.Movie
import nl.kijk.tv.data.Show
import nl.kijk.tv.data.Sky
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val NL = Locale("nl", "NL")

/**
 * Thuis: groet, tijd en datum, het weer (week), Verder kijken, Nu op je favorieten, Nieuw binnen
 * en onderaan een vaste nieuws-lichtkrant. Alleen het weericoon, de lichtkrant en de oogjes bewegen.
 */
@Composable
fun HomeTab(vm: AppViewModel, nav: Nav, hs: HomeState, onPlay: ((List<Channel>, Int) -> Unit)? = null) {
    LaunchedEffect(Unit) { while (true) { vm.refreshHome(); delay(5 * 60_000L) } }
    // één frameklok voor alles wat beweegt (alleen gelezen tijdens het tekenen)

    val favs = remember(vm.channels, vm.favorites) { vm.channels.filter { it.key in vm.favorites && !vm.isAdult(it.group) && !vm.isAdult(it.name) } }   // nooit volwassen zenders op Thuis
    val newest = vm.newest   // één keer berekend en bewaard in het ViewModel

    // achtergrond: titel waar je op staat (na even wachten), anders de nieuwste
    var focusItem by remember { mutableStateOf<Any?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(focusItem, newest) {
        val it = focusItem ?: newest.firstOrNull() ?: run { hs.backdrop = null; return@LaunchedEffect }
        delay(600)
        hs.backdrop = when (it) { is Movie -> vm.movieInfo(it)?.backdrop ?: vm.knownPoster(it) ?: it.poster; is Show -> vm.knownPoster(it) ?: it.poster; else -> null }
    }

    fun openMovie(m: Movie, resume: Boolean) {
        vm.addRecentMovie(m)
        val pos = vm.store.progress(movieKey(m))?.takeIf { it.resumable }?.pos ?: 0L
        if (resume && pos > 0) nav.push(Screen.Vod(listOf(moviePlayable(m, null)), 0, pos, null)) else nav.push(Screen.MovieDetail(m))
    }
    fun openShow(s: Show) { vm.addRecentShow(s); nav.push(Screen.ShowDetail(s)) }

    val u = orbitU()
    // hero: laatst bekeken favoriet die nu iets uitzendt, anders de eerste favoriet met een lopend programma
    val heroPick = remember(favs, vm.recentChannels, vm.now / 60_000L, vm.epgMatch) {
        val order = vm.recentChannels.mapNotNull { k -> favs.firstOrNull { it.key == k } } + favs
        order.asSequence().mapNotNull { ch -> vm.nowNext(ch).firstOrNull()?.takeIf { it.isLive(vm.now) }?.let { ch to it } }.firstOrNull()
    }
    // alle favorieten met wat er nu (of straks) op is; zonder gids blijft de zender gewoon in de rij
    val favRow = remember(favs, vm.now, vm.epgMatch) { favs.map { ch -> ch to vm.nowNext(ch).firstOrNull() } }
    fun playChannel(ch: Channel) {
        val idx = vm.channels.indexOf(ch).coerceAtLeast(0)
        if (onPlay != null) onPlay(vm.channels, idx) else nav.push(Screen.Live(vm.channels, idx))
    }
    Column(Modifier.fillMaxSize()) {
        // ---- rijen
        // zacht verloop aan boven- en onderrand zodra er iets onder het welkomstblok of de lichtkrant verdwijnt
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        // geselecteerde rij (en kaart) altijd minstens 34dp van de rand houden, dus nooit in het verloop naar de lichtkrant
        // 76dp: ruimte voor titels van 2 regels onder een poster (die vallen buiten de kaart zelf)
        val dens = androidx.compose.ui.platform.LocalDensity.current
        val edgePx = with(dens) { 76.dp.toPx() }
        // hoge tegels (Sport, Huis: 186 dp; de vraag komt van de gekozen tegel, niet de hele rij) iets hoger, de andere rijen blijven op hun plek
        val tallPx = with(dens) { 160.dp.toPx() }; val liftPx = with(dens) { 24.dp.toPx() }; val headPx = with(dens) { 30.dp.toPx() }
        val keepClear = remember(edgePx) { PivotBottomSpec(edgePx, tallPx, liftPx, headPx) }
        val rowSpec = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current   // standaard tv-gedrag voor opzij
        // aarde-hero (in de shell) vervaagt zodra de hero uit beeld schuift; alleen in de tekenfase gelezen
        val heroPx = with(dens) { (u * 400f).toPx() }
        LaunchedEffect(listState) {
            androidx.compose.runtime.snapshotFlow { if (listState.firstVisibleItemIndex > 0) 0f else (1f - listState.firstVisibleItemScrollOffset / heroPx).coerceIn(0f, 1f) }
                .collect { hs.heroAlpha = it }
        }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { hs.heroAlpha = 1f } }
        Box(Modifier.weight(1f)) { androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides keepClear, LocalRowSpec provides rowSpec) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState, contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "hero") {
                val p = heroPick
                OrbitHero(vm, p?.first, p?.second, u,
                    onWatch = { p?.first?.let { playChannel(it) } },
                    onInfo = { p?.first?.let { hs.jump = it; hs.tab = TAB_GUIDE } },
                    onFav = { p?.first?.let { vm.toggleFavorite(it) } },
                    onLive = { hs.tab = TAB_LIVE })
            }
            if (favs.isNotEmpty()) item(key = "favorites") {
                HomeRow("Favorieten · nu op TV") {
                    items(favRow, key = { "fav:" + it.first.key }) { (ch, prog) ->
                        if (prog != null) OrbitNowCard(vm, ch, prog, u) { playChannel(ch) }
                        else OrbitNoInfoCard(ch, u) { playChannel(ch) }
                    }
                }
            }
            val f1 = vm.f1; val psv = vm.psvMatch; val table = vm.eredivisie
            if (f1 != null || psv != null || table != null || vm.youthTeams.isNotEmpty()) item(key = "sports") {
                SportRow { cardM ->
                    // OK: bezig → zender aan; nog niet begonnen → herinnering; niets gevonden → uitleg
                    fun act(tv: nl.kijk.tv.SportTv?, start: Long, live: Boolean, title: String) {
                        if (tv == null) { vm.notice = "Niet gevonden in de gids. Kies een vaste zender in Instellingen › Zenders en gids."; return }
                        if (live) {
                            val list = if (tv.channel in vm.channels) vm.channels else listOf(tv.channel)
                            val idx = list.indexOf(tv.channel).coerceAtLeast(0)
                            if (onPlay != null) onPlay(list, idx) else nav.push(Screen.Live(list, idx))
                        } else if (vm.now < start) vm.toggleSportReminder(tv, start, title)
                    }
                    if (f1 != null) {
                        val next = f1.sessions.firstOrNull { it.start + 2 * 3600_000L > vm.now }
                        F1Card(vm, f1, vm.f1Tv, cardM) { if (next != null) act(vm.f1Tv, next.start, sportLive(vm.f1Tv, next.start, next.name, vm.now), "F1: ${next.name}") }
                    }
                    if (table != null) TableCard(table, cardM)
                    if (psv != null) MatchCard(vm, psv, vm.psvTv, cardM) { act(vm.psvTv, psv.start, sportLive(vm.psvTv, psv.start, "Wedstrijd", vm.now), "${psv.home} – ${psv.away}") }
                    if (vm.youthTeams.isNotEmpty()) {
                        var open by remember { mutableStateOf(false) }
                        YouthCard(vm, vm.youthTeams, cardM) { open = true }
                        if (open) YouthDetail(vm, vm.youthTeams) { open = false }
                    }
                }
            }
            if (vm.homeyReady) item(key = "huis") { HuisRow(vm, nav) }
            if (newest.isNotEmpty()) item(key = "newest") {
                HomeRow("Nieuwste films en series") {
                    items(newest, key = { item -> when (item) { is Movie -> "movie:${item.id}"; is Show -> "show:${item.id}"; else -> item.hashCode().toString() } }) { item ->
                        when (item) {
                            is Movie -> PosterCard(item.name, item.poster, null, Modifier.width(92.dp), fav = vm.isFav(item), onLongClick = { vm.toggleFav(item) },
                                onFocus = { focusItem = item }, fallback = { vm.posterFallback(item) }, known = vm.knownPoster(item)) { openMovie(item, resume = false) }
                            is Show -> PosterCard(item.name, item.poster, null, Modifier.width(92.dp), fav = vm.isFav(item), onLongClick = { vm.toggleFav(item) },
                                onFocus = { focusItem = item }, fallback = { vm.posterFallback(item) }, known = vm.knownPoster(item), badge = if (vm.isNew(item)) "Nieuw" else null) { openShow(item) }
                        }
                    }
                }
            }
            if (false) item(key = "empty") {
                Label(if (vm.progress != null) "Even geduld, de lijsten worden geladen…" else "Kies Live, Gids, Films of Series in het menu.",
                    Modifier.padding(12.dp), color = Kijk.Secondary)
            }
        }
        } }
    }
}

/** Rij met de sportkaarten: verdelen de volle breedte gelijk, met gelijke tussenruimte. */
@Composable
private fun SportRow(content: @Composable androidx.compose.foundation.layout.RowScope.(Modifier) -> Unit) {
    Column {
        OrbitSection("Sport", orbitU())
        // vaste kaartbreedte (3 in beeld, zoals altijd); meer kaarten → de rij schuift, met hetzelfde gedrag als de andere rijen
        val side = LocalRowSpec.current ?: androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides side) {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val w = (maxWidth - 24.dp - 36.dp) / 3
                Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)) { content(Modifier.width(w)) }
            }
        }
    }
}

@Composable
private fun HomeRow(title: String, center: Boolean = false, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column {
        OrbitSection(title, orbitU())
        // zacht verloop links/rechts zodra er kaarten buiten beeld schuiven (net als boven/onder)
        val st = androidx.compose.foundation.lazy.rememberLazyListState()
        // opzij: het oorspronkelijke tv-gedrag (geselecteerde kaart schuift naar dezelfde plek in de rij)
        val side = LocalRowSpec.current ?: androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides side) {
        LazyRow(
            Modifier,
state = st, horizontalArrangement = if (center) Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), content = content,
        )
        }
    }
}

// ---------------------------------------------------------------- lichtkrant

/** NOS-lichtkrant over de volle schermbreedte (onderaan Thuis, buiten de marges). */
@Composable
fun NewsTicker(vm: AppViewModel) {
    val news = vm.news ?: return
    if (news.headlines.isEmpty()) return
    val frame = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { frame.longValue = it } }   // lichtkrant blijft lopen
    val tm = rememberTextMeasurer()
    val style = TextStyle(color = Orbit.Text, fontSize = 11.sp)
    val layouts = remember(news) { news.headlines.map { tm.measure(it, style) } }
    // zonder lezen-registratie: anders bouwt de lichtkrant zich elk frame opnieuw op
    val start = remember(news) { androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { frame.longValue } }
    Row(
        // strook loopt door tot de onderrand, maar de tekst staat iets hoger: valt ook op tv's met overscan (Xiaomi) niet weg
        Modifier.fillMaxWidth().background(Color(0xFF0A121B)).drawTopLine().padding(bottom = 14.dp).height(34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(28.dp))   // geen icoon: de koppen beginnen direct
        // scheidingsteken: een blauwe pipe in HIRU-blauw
        val pipe = remember { tm.measure("|", TextStyle(color = Orbit.Blue, fontSize = 12.5.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) }
        // Elke kop (met de pipe erachter) één keer als plaatje klaarzetten; per beeldje alleen die plaatjes
        // verschuiven. Tekst tekenen per beeldje was op trage tv's te zwaar (Thuis haperde continu).
        val dens = androidx.compose.ui.platform.LocalDensity.current
        val bg = Color(0xFF0A121B)
        val strips = remember(news, dens) {
            val gap = with(dens) { 18.dp.toPx() }
            val h = with(dens) { 34.dp.roundToPx() }
            layouts.map { tl ->
                val w = kotlin.math.ceil(tl.size.width + gap * 2 + pipe.size.width).toInt().coerceAtLeast(1)
                val bmp = androidx.compose.ui.graphics.ImageBitmap(w, h)
                androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(dens, androidx.compose.ui.unit.LayoutDirection.Ltr,
                    androidx.compose.ui.graphics.Canvas(bmp), Size(w.toFloat(), h.toFloat())) {
                    drawRect(bg)
                    drawText(tl, topLeft = Offset(gap, (h - tl.size.height) / 2f))
                    drawText(pipe, topLeft = Offset(gap * 2 + tl.size.width, (h - pipe.size.height) / 2f))
                }
                bmp
            }
        }
        Canvas(Modifier.weight(1f).fillMaxHeight()) {
            val total = strips.sumOf { it.width }.toFloat()
            if (total <= 0f) return@Canvas
            val t = ((frame.longValue - start).coerceAtLeast(0L)) / 1e9f
            val off = (t * 45.dp.toPx()) % total
            var x = -off
            var i = 0
            while (x < size.width) {
                val b = strips[i % strips.size]
                if (x + b.width > 0f) drawImage(b, topLeft = Offset(kotlin.math.round(x), (size.height - b.height) / 2f))
                x += b.width; i++
            }
            // zachte rand alleen rechts (links geen verloop: de koppen beginnen strak)
            val fade = 28.dp.toPx()
            // naar dezelfde kleur met alpha 0 (Color.Transparent is zwart en gaf een zwart verloopje)
            val clear = bg.copy(alpha = 0f)
            drawRect(Brush.horizontalGradient(listOf(clear, bg), startX = size.width - fade, endX = size.width), topLeft = Offset(size.width - fade, 0f), size = Size(fade, size.height))
        }
    }
}

private fun Modifier.drawTopLine(): Modifier = this.drawBehind {
    drawRect(Orbit.Border, size = Size(size.width, 1.dp.toPx()))
}


// ---------------------------------------------------------------- sport


private fun dayTime(t: Long) = SimpleDateFormat("EEE HH:mm", NL).format(t).replace(".", "")
private fun dayDateTime(t: Long) = SimpleDateFormat("EEE d MMM · HH:mm", NL).format(t).replace(".", "")

/** "over 1 dag 4 uur", "over 25 min", "nu bezig". */
private fun countdown(start: Long, now: Long, liveFor: Long): String {
    val d = start - now
    if (d <= 0) return if (now < start + liveFor) "Nu bezig" else "Afgelopen"
    val m = d / 60_000; val h = m / 60; val days = h / 24
    return when {
        days >= 1 -> "over $days ${if (days == 1L) "dag" else "dagen"}" + if (h % 24 > 0) " ${h % 24} uur" else ""
        h >= 1 -> "over $h uur" + if (m % 60 > 0) " ${m % 60} min" else ""
        else -> "over ${m.coerceAtLeast(1)} min"
    }
}

private val Grey = Color(0xFF8E8E93)
private val DividerC = Color(0xFF2A2A31)

/** Is het nu bezig? Volgens de gids als die het programma heeft, anders volgens de verwachte duur. */
private fun sportLive(tv: nl.kijk.tv.SportTv?, start: Long, name: String, now: Long): Boolean {
    tv?.programme?.let { return it.isLive(now) }
    val dur = when { name == "Race" || name == "Wedstrijd" -> 2 * 3600_000L; name == "Sprint" -> 45 * 60_000L; else -> 3600_000L }
    return now in start until start + dur
}

/** Onderregel van een sporttegel: dunne lijn en dan óf LIVE + zender, óf klokje + aftelling (+ 🔔 als er een herinnering staat). */
@Composable
private fun SportFooter(live: Boolean, countdown: String, channel: String?, accent: Color, reminder: Boolean) {
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(DividerC))
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (live) {
                Box(Modifier.background(Color(0xFFFF3B30), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                    Label("LIVE", size = 10.sp, weight = Kijk.Bold, color = Color.White)
                }
                Spacer(Modifier.width(8.dp))
                Label(if (channel != null) "Nu op $channel" else "Nu bezig", size = 10.sp, weight = Kijk.Semibold, color = Color.White, maxLines = 1)
                if (channel != null) Label(" · OK om te kijken", size = 10.sp, color = Color(0xFFC7C7CC), maxLines = 1)
            } else {
                Canvas(Modifier.size(16.dp)) {
                    val st = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(accent, size.minDimension / 2 - st.width / 2, style = st)
                    val c = Offset(size.width / 2, size.height / 2)
                    drawLine(accent, c, Offset(c.x, size.height * 0.24f), st.width, StrokeCap.Round)
                    drawLine(accent, c, Offset(size.width * 0.72f, c.y), st.width, StrokeCap.Round)
                }
                Spacer(Modifier.width(8.dp))
                Label(countdown, size = 10.sp, weight = Kijk.Semibold, color = accent, maxLines = 1)
                if (channel != null) Label(" · op $channel", Modifier.weight(1f, fill = false), size = 10.sp, color = Color(0xFFC7C7CC), maxLines = 1)
                if (reminder) Label("  🔔", size = 10.sp)
            }
        }
    }
}

/** Logo laden (officieel plaatje van de bron); lukt dat niet, dan de vervanger tonen. */
@Composable
private fun LogoOr(url: String?, modifier: Modifier, fallback: @Composable () -> Unit) {
    var failed by remember(url) { mutableStateOf(url == null) }
    if (failed) fallback()
    else coil.compose.AsyncImage(url, null, modifier = modifier, contentScale = androidx.compose.ui.layout.ContentScale.Fit, onError = { failed = true })
}

private val CardW = 268.dp
private val CardH = 186.dp

/** Achtergronden één keer inlezen (zuinig, 16-bits) en delen tussen alle kaarten, ook bij veel favorieten. */
private val backdropCache = java.util.concurrent.ConcurrentHashMap<Int, androidx.compose.ui.graphics.ImageBitmap>()

private fun decodeBackdrop(ctx: android.content.Context, res: Int, alpha: Boolean): androidx.compose.ui.graphics.ImageBitmap =
    backdropCache.getOrPut(res) {
        // achtergronden zuinig in 16 bits; plaatjes met doorzichtigheid (batterij, logo) in 32 bits
        android.graphics.BitmapFactory.decodeResource(ctx.resources, res, android.graphics.BitmapFactory.Options().apply {
            inPreferredConfig = if (alpha) android.graphics.Bitmap.Config.ARGB_8888 else android.graphics.Bitmap.Config.RGB_565 }).asImageBitmap()
    }

/** Direct (op de hoofdthread) inlezen: alleen voor kleine of al geladen beelden. */
@Composable
internal fun backdropBitmap(res: Int, alpha: Boolean = false): androidx.compose.ui.graphics.ImageBitmap {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return remember(res) { decodeBackdrop(ctx, res, alpha) }
}

/**
 * Achtergrondbeeld dat op de achtergrond wordt uitgepakt: het scherm wacht er niet op (geen stilstand bij het
 * opbouwen van Thuis); het beeld verschijnt zodra het klaar is, daarna direct uit het geheugen.
 */
@Composable
internal fun BackdropImage(
    res: Int, contentDescription: String?, modifier: Modifier = Modifier,
    contentScale: androidx.compose.ui.layout.ContentScale = androidx.compose.ui.layout.ContentScale.Crop,
    alignment: Alignment = Alignment.Center, alpha: Boolean = false,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val bmp by androidx.compose.runtime.produceState(backdropCache[res], res) {
        if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { decodeBackdrop(ctx, res, alpha) }
    }
    val b = bmp
    if (b != null) androidx.compose.foundation.Image(b, contentDescription, modifier, contentScale = contentScale, alignment = alignment)
    else Box(modifier)
}

/** Achtergrondbeeld van een sportkaart: rechts uitgelijnd, links extra donker zodat de tekst leesbaar blijft. */
@Composable
internal fun CardBackdrop(res: Int, bias: Float = 1f, light: Boolean = false, zoom: Float = 1f, vBias: Float = 0f) {
    // bias: welk deel van het beeld in een smalle kaart blijft (1 = rechterrand, 0 = midden)
    // zoom > 1 met vBias: beeld iets groter, zodat het onderwerp omhoog (vBias 1) of omlaag (-1) kan schuiven
    val scale = if (zoom == 1f) androidx.compose.ui.layout.ContentScale.Crop else object : androidx.compose.ui.layout.ContentScale {
        override fun computeScaleFactor(srcSize: androidx.compose.ui.geometry.Size, dstSize: androidx.compose.ui.geometry.Size): androidx.compose.ui.layout.ScaleFactor {
            val f = maxOf(dstSize.width / srcSize.width, dstSize.height / srcSize.height) * zoom
            return androidx.compose.ui.layout.ScaleFactor(f, f)
        }
    }
    BackdropImage(res, null, Modifier.fillMaxSize(),
        contentScale = scale, alignment = androidx.compose.ui.BiasAlignment(bias, vBias))
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(
        if (light) listOf(Color(0xA6050A10), Color(0x40050A10), Color(0x0D050A10))
        else listOf(Color(0xD9050A10), Color(0x80050A10), Color(0x1A050A10)))))
}
private val F1Red = Color(0xFFE10600)
private val PsvRed = Color(0xFFED1C24)
private val KnvbOrange = Color(0xFFFF7A00)

@Composable
private fun F1Card(vm: AppViewModel, w: nl.kijk.tv.data.F1Weekend, tv: nl.kijk.tv.SportTv?, modifier: Modifier, onClick: () -> Unit) {
    val now = vm.now
    val next = w.sessions.firstOrNull { it.start + 2 * 3600_000L > now }
    FocusCard(onClick = onClick, modifier = modifier.height(CardH), shape = RoundedCornerShape(Orbit.Radius), focusedScale = 1.04f, darkFocus = true, outline = F1Red) { _ ->
        CardBackdrop(nl.kijk.tv.R.drawable.orbit_sport_formula1)
        Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoOr(nl.kijk.tv.data.Sports.F1_LOGO, Modifier.height(26.dp).width(52.dp)) {
                    Box(Modifier.background(F1Red, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 2.dp)) { Label("F1", size = 11.5.sp, weight = Kijk.Bold, color = Color.White) }
                }
                Spacer(Modifier.width(8.dp))
                Label(w.name.removeSuffix(" Grand Prix").let { if (it != w.name) "GP $it" else it }, size = 12.5.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
            }
            Label("${w.circuit.removeSuffix(" Circuit").removeSuffix(" International")} · ronde ${w.round}/${w.rounds}", Modifier.padding(top = 1.dp, bottom = 4.dp), size = 10.sp, color = Grey, maxLines = 1)
            // sessies links, circuit rechts: allebei boven de lijn
            Row(Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.width(158.dp)) {
                    w.sessions.forEach { s ->
                        val past = s.start + 2 * 3600_000L < now
                        val isNext = s == next
                        Row(
                            Modifier.fillMaxWidth().then(if (isNext) Modifier.background(F1Red, RoundedCornerShape(50)) else Modifier)
                                .padding(horizontal = 8.dp, vertical = 1.dp),
                        ) {
                            val c = when { isNext -> Color.White; past -> Grey.copy(alpha = 0.55f); else -> Color(0xFFC7C7CC) }
                            Label(s.name.replace("Vrije training", "VT").replace("Sprintkwalificatie", "Sprint-kwal."), Modifier.weight(1f), size = 10.sp, weight = if (isNext) Kijk.Bold else null, color = c, maxLines = 1)
                            Label(dayTime(s.start), size = 10.sp, weight = if (isNext) Kijk.Bold else null, color = c)
                        }
                    }
                }
                // circuit gebruikt alle ruimte rechts van de sessies
                if (w.outline.size > 2) Canvas(Modifier.weight(1f).fillMaxHeight().padding(start = 8.dp, top = 2.dp, bottom = 6.dp)) {
                    // zo groot mogelijk binnen het vlak, met behoud van de vorm, en gecentreerd
                    val mx = w.outline.maxOf { it.first }.coerceAtLeast(0.01f); val my = w.outline.maxOf { it.second }.coerceAtLeast(0.01f)
                    val side = minOf(size.width / mx, size.height / my)
                    val dx = (size.width - mx * side) / 2f; val dy = (size.height - my * side) / 2f
                    val p = Path().apply { w.outline.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(dx + x * side, dy + y * side) else lineTo(dx + x * side, dy + y * side) } }
                    drawPath(p, F1Red, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round, cap = StrokeCap.Round))
                    val (sx, sy) = w.outline.first()
                    val cs = 2.5.dp.toPx(); val fx = dx + sx * side - cs * 1.5f; val fy = dy + sy * side - cs * 1.5f
                    for (r in 0..2) for (c in 0..2) drawRect(if ((r + c) % 2 == 0) Color.White else Color.Black, Offset(fx + c * cs, fy + r * cs), Size(cs, cs))
                }
            }
            if (next != null) SportFooter(sportLive(tv, next.start, next.name, now), "${next.name.replace("Vrije training", "VT")} ${countdown(next.start, now, 2 * 3600_000L).replaceFirstChar { it.lowercase() }}",
                tv?.channel?.name, F1Red, vm.hasSportReminder(tv, next.start))
        }
    }
}

/** Stand van de Eredivisie: top 5 (PSV erbij als die lager staat); elke rij is een balkje naar het aantal punten. */
@Composable
private fun TableCard(t: nl.kijk.tv.data.Table, modifier: Modifier) {
    val max = t.rows.maxOfOrNull { it.points }?.coerceAtLeast(1) ?: 1
    val psv = t.rows.firstOrNull { it.isPsv }
    val shown = if (psv == null || psv.rank <= 5) t.rows.take(5) else t.rows.take(4) + psv
    val round = t.rows.maxOfOrNull { it.played } ?: 0
    FocusCard(onClick = {}, modifier = modifier.height(CardH), shape = RoundedCornerShape(Orbit.Radius), focusedScale = 1.04f, darkFocus = true, outline = Color(0xFF5AB4E6)) { _ ->
        CardBackdrop(nl.kijk.tv.R.drawable.orbit_sport_eredivisie)
        Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoOr(t.logo, Modifier.size(26.dp)) { }
                if (t.logo != null) Spacer(Modifier.width(8.dp))
                Label(t.competition, Modifier.weight(1f), size = 12.5.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
                if (round > 0) Label("ronde $round", size = 10.sp, color = Grey)
            }
            Row(Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 1.dp, start = 8.dp, end = 8.dp)) {
                Label("#", Modifier.width(20.dp), size = 10.sp, color = Grey); Spacer(Modifier.width(24.dp))
                Label("Club", Modifier.weight(1f), size = 10.sp, color = Grey)
                Label("W", Modifier.width(24.dp), size = 10.sp, color = Grey, align = androidx.compose.ui.text.style.TextAlign.End)
                Label("Ptn", Modifier.width(30.dp), size = 10.sp, color = Grey, align = androidx.compose.ui.text.style.TextAlign.End)
            }
            shown.forEach { r ->
                Box(Modifier.fillMaxWidth().padding(bottom = 1.dp).height(19.dp)) {
                    // balkje achter de rij
                    Box(Modifier.fillMaxWidth(r.points.toFloat() / max).fillMaxHeight()
                        .background(if (r.isPsv) PsvRed.copy(alpha = 0.32f) else Color(0x12FFFFFF), RoundedCornerShape(6.dp)))
                    Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label("${r.rank}", Modifier.width(20.dp), size = 10.sp, weight = if (r.isPsv) Kijk.Bold else null, color = if (r.isPsv) Color.White else Grey)
                        Box(Modifier.size(16.dp)) { LogoOr(r.logo, Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().background(Color(0x22FFFFFF), RoundedCornerShape(50))) } }
                        Spacer(Modifier.width(6.dp))
                        Label(r.team, Modifier.weight(1f), size = 10.sp, weight = if (r.isPsv) Kijk.Bold else null, color = Color.White, maxLines = 1)
                        Label("${r.played}", Modifier.width(24.dp), size = 10.sp, color = Color(0xFFC7C7CC), align = androidx.compose.ui.text.style.TextAlign.End)
                        Label("${r.points}", Modifier.width(30.dp), size = 10.sp, weight = Kijk.Bold, color = Color.White, align = androidx.compose.ui.text.style.TextAlign.End)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (psv != null) {
                val other = if (psv.rank == 1) t.rows.getOrNull(1) else t.rows.firstOrNull()
                if (other != null) {
                    val d = psv.points - other.points
                    Column {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(DividerC))
                        Row(Modifier.padding(top = 8.dp)) {
                            Label(when { d > 0 -> "PSV $d ${if (d == 1) "punt" else "punten"} voor"; d < 0 -> "PSV ${-d} ${if (d == -1) "punt" else "punten"} achter"; else -> "PSV gelijk" },
                                size = 10.sp, weight = Kijk.Semibold, color = PsvRed, maxLines = 1)
                            Label(" op ${other.team}", size = 10.sp, color = Color(0xFFC7C7CC), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchCard(vm: AppViewModel, m: nl.kijk.tv.data.Match, tv: nl.kijk.tv.SportTv?, modifier: Modifier, onClick: () -> Unit) {
    val now = vm.now
    val accent = if (m.team == "PSV") PsvRed else KnvbOrange
    FocusCard(onClick = onClick, modifier = modifier.height(CardH), shape = RoundedCornerShape(Orbit.Radius), focusedScale = 1.04f, darkFocus = true, outline = if (m.team == "Oranje") KnvbOrange else PsvRed) { _ ->
        CardBackdrop(when { m.team == "Oranje" -> nl.kijk.tv.R.drawable.orbit_sport_netherlands; m.competition.contains("Champions", true) -> nl.kijk.tv.R.drawable.orbit_sport_champions_league; else -> nl.kijk.tv.R.drawable.orbit_sport_psv })
        Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoOr(m.competitionLogo, Modifier.size(26.dp)) { }
                if (m.competitionLogo != null) Spacer(Modifier.width(8.dp))
                Label(m.competition, size = 12.5.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
            }
            val live = vm.liveScore?.takeIf { it.state != "pre" && vm.psvMatch?.eventId == m.eventId }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TeamBadge(m.home, m.homeLogo, Modifier.weight(1f))
                if (live != null) Label("${live.home} – ${live.away}", size = 23.5.sp, weight = Kijk.Bold, color = Color.White)
                else Label("–", size = 15.5.sp, weight = Kijk.Bold, color = Color(0xFFC7C7CC))
                TeamBadge(m.away, m.awayLogo, Modifier.weight(1f))
            }
            if (live != null) LiveLine(live, Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp))
            else Label(dayDateTime(m.start), Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp), size = 12.5.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
            Label(listOfNotNull(m.venue, if (m.psvHome) "Thuis" else "Uit").joinToString(" · "), Modifier.align(Alignment.CenterHorizontally), size = 10.sp, color = Grey, maxLines = 1)
            Spacer(Modifier.weight(1f))
            SportFooter(sportLive(tv, m.start, "Wedstrijd", now), countdown(m.start, now, 2 * 3600_000L), tv?.channel?.name, accent, vm.hasSportReminder(tv, m.start))
        }
    }
}

/** "● LIVE 67'" (rood, knipperend bolletje), "Rust" of "Afgelopen". */
@Composable
private fun LiveLine(l: nl.kijk.tv.data.LiveScore, modifier: Modifier) {
    val d = l.detail.uppercase()
    val text = when {
        l.state == "post" -> "Afgelopen" + if ("PEN" in d) " (na strafschoppen)" else if ("AET" in d) " (na verlenging)" else ""
        d == "HT" || "HALFTIME" in d -> "Rust"
        "PEN" in d -> "Strafschoppen"
        else -> l.clock.ifEmpty { l.detail }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (l.state == "in") {
            val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "live")
            val a by t.animateFloat(1f, 0.25f, androidx.compose.animation.core.infiniteRepeatable<Float>(
                androidx.compose.animation.core.tween<Float>(900), androidx.compose.animation.core.RepeatMode.Reverse), label = "knipper")
            Box(Modifier.size(9.dp).background(Color(0xFFFF453A).copy(alpha = a), RoundedCornerShape(50)))
            Spacer(Modifier.width(6.dp))
            Label("LIVE", size = 10.sp, weight = Kijk.Bold, color = Color(0xFFFF453A))
            Spacer(Modifier.width(6.dp))
        }
        Label(text, size = 12.5.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
    }
}

@Composable
private fun TeamBadge(name: String, logo: String?, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            LogoOr(logo, Modifier.fillMaxSize()) { Box(Modifier.size(36.dp).background(Color(0x22FFFFFF), RoundedCornerShape(50))) }
        }
        Label(name, Modifier.padding(top = 3.dp), size = 10.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
    }
}


/** Scrollt zo weinig mogelijk, maar houdt het geselecteerde element [edge] px van de randen (buiten het verloop). */
private class KeepClearSpec(private val edge: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val end = offset + size
        return when {
            size > containerSize - 2 * edge -> offset - edge
            offset < edge -> offset - edge
            end > containerSize - edge -> end - (containerSize - edge)
            else -> 0f
        }
    }
}

/** Op en neer: de geselecteerde rij staat altijd op dezelfde plek, met de onderkant [edge] px boven de lichtkrant
 *  (zoals bij naar beneden gaan), ook als je weer omhoog gaat. Bovenaan de lijst kan dat niet verder en stopt hij. */
private class PivotBottomSpec(private val edge: Float, private val tall: Float = Float.MAX_VALUE, private val lift: Float = 0f, private val head: Float = 0f) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        // hoge tegels (Sport, Huis): onderkant iets hoger dan bij de andere rijen; past dat niet, dan bovenkant net onder
        // de kop van de rij (nooit lager uitlijnen dan de gewone rijen)
        if (size > tall) {
            val d = offset + size - (containerSize - edge - lift)
            return if (offset - d < head) offset - head else d
        }
        return if (size > containerSize - 2 * edge) offset - edge else offset + size - (containerSize - edge)
    }
}

internal val LocalRowSpec = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.foundation.gestures.BringIntoViewSpec?> { null }
