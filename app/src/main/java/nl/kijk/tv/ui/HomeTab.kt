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
    val frame = remember { mutableLongStateOf(0L) }
    LaunchedEffect(vm.heavyBusy) { if (!vm.heavyBusy) while (true) withFrameNanos { frame.longValue = it } }   // animaties stil tijdens laden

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
    val nowOnTv = remember(favs, vm.now / 60_000L, vm.epgMatch) {
        favs.mapNotNull { ch -> vm.nowNext(ch).firstOrNull()?.takeIf { it.isLive(vm.now) }?.let { ch to it } }
    }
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
            Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val fade = 22.dp.toPx()
                    if (listState.canScrollBackward) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = fade),
                        size = Size(size.width, fade), blendMode = BlendMode.DstIn)
                    if (listState.canScrollForward) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - fade, endY = size.height),
                        topLeft = Offset(0f, size.height - fade), size = Size(size.width, fade), blendMode = BlendMode.DstIn)
                },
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
                HomeRow("Favorieten") {
                    items(favs, key = { it.key }) { ch -> OrbitFavoriteCard(ch, u, onClick = { playChannel(ch) }) }
                }
            }
            if (nowOnTv.isNotEmpty()) item(key = "nowtv") {
                HomeRow("Nu op TV") {
                    items(nowOnTv, key = { "now:" + it.first.key }) { (ch, prog) -> OrbitNowCard(vm, ch, prog, u) { playChannel(ch) } }
                }
            }
            item(key = "welcome") {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Label("Welkom thuis", Modifier.padding(bottom = 10.dp), size = px(u, 32f), weight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = Orbit.Text)
                    OrbitWelcomeCard(vm, u)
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
            Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                val fade = 28.dp.toPx()
                if (st.canScrollBackward) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = fade),
                    size = Size(fade, size.height), blendMode = BlendMode.DstIn)
                if (st.canScrollForward) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade, endX = size.width),
                    topLeft = Offset(size.width - fade, 0f), size = Size(fade, size.height), blendMode = BlendMode.DstIn)
            },
            state = st, horizontalArrangement = if (center) Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), content = content,
        )
        }
    }
}

@Composable
private fun FavChannelCard(vm: AppViewModel, ch: Channel, onClick: () -> Unit) {
    val cur = vm.nowNext(ch).firstOrNull()?.takeIf { it.isLive(vm.now) }
    // zelfde stijl als de andere kaarten: donker blijven, blauw randje bij selectie
    FocusCard(onClick = onClick, modifier = Modifier.width(230.dp).height(82.dp), focusedScale = 1.06f, darkFocus = true, outline = Color(0xFF2E8BFF)) { _ ->
        // achtergrond: gedeeld beeld, gedimd zodat logo en titel goed leesbaar blijven
        androidx.compose.foundation.Image(backdropBitmap(nl.kijk.tv.R.drawable.fav_kaart), null, Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = androidx.compose.ui.BiasAlignment(0f, -0.15f))
        // zonder programmabeeld: het zenderlogo piepklein geladen (16×10) en opgerekt = vanzelf zacht en wazig,
        // werkt op elke Android-versie en kost vrijwel geen geheugen of rekenkracht
        // zelfde logo als op het kaartje: eerst het verzorgde, anders dat van de aanbieder
        val nice = remember(ch.name, nl.kijk.tv.data.TvLogos.enabled) { nl.kijk.tv.data.TvLogos.url(ch.name) }
        val sources = remember(nice, ch.logo) { listOfNotNull(nice, ch.logo?.takeIf { it.isNotBlank() }).distinct() }
        var src by remember(sources) { mutableIntStateOf(0) }
        var logoOk by remember(sources) { mutableStateOf(false) }
        if (!vm.heavyBusy) sources.getOrNull(src)?.let { logo ->
            val ctx = androidx.compose.ui.platform.LocalContext.current
            // geladen: donkere ondergrond, zodat de oude afbeelding niet door doorzichtige randen schemert
            if (logoOk) Box(Modifier.fillMaxSize().background(Color(0xFF12151C)))
            coil.compose.AsyncImage(remember(logo) { coil.request.ImageRequest.Builder(ctx).data(logo).size(16, 10)
                    .precision(coil.size.Precision.EXACT).crossfade(300).build() }, null,
                Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop, alpha = 0.9f,
                colorFilter = remember { androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(1.6f) }) },
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
                onSuccess = { logoOk = true }, onError = { src++ })
        }
        // sfeerbeeld van het live programma (TMDB, exacte titel); pas na een tel in beeld, daarna onthouden
        val title = cur?.title
        var bg by remember(title) { mutableStateOf(title?.let { vm.programBackdropCached(it) }) }
        LaunchedEffect(title) { if (title != null && bg == null) {
            androidx.compose.runtime.snapshotFlow { vm.heavyBusy }.first { !it }   // pas na het laden van playlist en gids
            delay(1200); bg = vm.programBackdrop(title) } }
        bg?.let { url ->
            val ctx = androidx.compose.ui.platform.LocalContext.current
            coil.compose.AsyncImage(remember(url) { coil.request.ImageRequest.Builder(ctx).data(url).size(480, 172).crossfade(400).build() }, null,
                Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        }
        Box(Modifier.fillMaxSize().background(Color(0x990B0B0F)))
        Row(Modifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(ch.logo, ch.name, Modifier.size(width = 56.dp, height = 36.dp), plate = false)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val sh = androidx.compose.ui.graphics.Shadow(Color(0xE6000000), Offset(0f, 2f), 10f)
                androidx.tv.material3.Text("${ch.number} · ${shortName(ch.name)}", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = Kijk.Caption, fontWeight = Kijk.Semibold, color = Color.White, shadow = sh))
                androidx.tv.material3.Text(cur?.title ?: "Geen gidsinformatie", Modifier.padding(top = 2.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = Kijk.Caption, color = Color(0xFFE5E5EA), shadow = sh))
                if (cur != null) ProgressBar(cur.progress(vm.now), Modifier.fillMaxWidth().padding(top = 6.dp), focused = false, height = 3.dp)
            }
        }
    }
}

private fun greeting(now: Long): String = when (Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)) {
    in 6..11 -> "Goedemorgen"
    in 12..17 -> "Goedemiddag"
    in 18..23 -> "Goedenavond"
    else -> "Goedenacht"
}

private fun dateLabel(now: Long) = SimpleDateFormat("EEEE d MMMM", NL).format(now)

private fun dayShort(date: String): String = try {
    SimpleDateFormat("EEE", NL).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)!!).trimEnd('.')
} catch (_: Exception) { "" }

// ---------------------------------------------------------------- weer

/** Balk bovenin Thuis (variant B): panoramafoto per seizoen en dagdeel (artwork van Tim) over de volle breedte,
 *  groet, tijd en datum links; rechts het weer op een zachte vervaging naar donker. */
@Composable
private fun GreetingBar(vm: AppViewModel, frame: MutableLongState, modifier: Modifier) {
    val shape = RoundedCornerShape(20.dp)
    val weatherFrom = 0.45f   // deel van de breedte waar het weer begint
    Box(modifier.height(118.dp).clip(shape)
        .background(Color(0xFF0A1224))
        .border(1.dp, Color(0x665A96FF), shape)) {
        // panorama over de hele balk; het mooiste deel staat links in de foto's
        androidx.compose.foundation.Image(backdropBitmap(greetingPhoto(vm.now)), null, Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop, alignment = Alignment.CenterStart)
        // links een vleugje donker achter de groet, rechts een zachte vervaging zodat het weer leesbaar blijft
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            0f to Color(0x59050B1A), 0.30f to Color.Transparent,
            weatherFrom - 0.13f to Color.Transparent, weatherFrom + 0.05f to Color(0x8C060E22), 1f to Color(0xC4060E22))))
        // groet, tijd en datum, met slagschaduw
        val shadow = androidx.compose.ui.graphics.Shadow(Color(0xF2000000), Offset(0f, 3f), 18f)   // stevig, voor leesbaarheid op lichte foto's
        Column(Modifier.padding(start = 22.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            androidx.tv.material3.Text(greeting(vm.now), maxLines = 1,
                style = TextStyle(fontSize = 30.sp, fontWeight = Kijk.Bold, color = Color.White, shadow = shadow))
            androidx.tv.material3.Text(Format.time(vm.now), Modifier.padding(top = 1.dp), maxLines = 1,
                style = TextStyle(fontSize = 28.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, color = Color.White, shadow = shadow))
            // datum op een eigen regel: links, op het donkere deel van de foto
            androidx.tv.material3.Text(dateLabel(vm.now), maxLines = 1,
                style = TextStyle(fontSize = 17.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = Color.White, shadow = shadow))
        }
        // weer
        val w = vm.weather
        if (w != null) Row(Modifier.fillMaxHeight().fillMaxWidth(1f - weatherFrom).align(Alignment.CenterEnd).padding(start = 10.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            AnimatedSky(w.sky, !w.isDay, frame, Modifier.size(78.dp))
            Spacer(Modifier.width(8.dp))
            Column {
                Label("${w.temp}°", size = 40.sp, weight = androidx.compose.ui.text.font.FontWeight.Medium, color = Color.White, maxLines = 1)
                Label(w.text, size = 14.sp, weight = Kijk.Semibold, color = Color.White, maxLines = 1)
                Label("Nuenen", size = 12.sp, color = Color(0xFF9FB0CF), maxLines = 1)
            }
            Spacer(Modifier.width(16.dp))
            Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 18.dp).background(Color(0x2EFFFFFF)))
            Spacer(Modifier.width(10.dp))
            WeekStrip(w.days, Modifier.weight(1f))
        }
    }
}

/**
 * Huidig weer, rustig geanimeerd (leest alleen de gedeelde frameklok tijdens het tekenen, geen extra recompositie):
 * zon draait langzaam met ademende gloed, wolken zweven, onweer flitst af en toe, maan gloeit zacht.
 */
@Composable
private fun AnimatedSky(sky: nl.kijk.tv.data.Sky, night: Boolean, frame: MutableLongState, modifier: Modifier) {
    val sun = sky == nl.kijk.tv.data.Sky.Clear && !night
    val moon = sky == nl.kijk.tv.data.Sky.Clear && night
    val storm = sky == nl.kijk.tv.data.Sky.Storm
    val rain = sky == nl.kijk.tv.data.Sky.Rain || storm
    val snow = sky == nl.kijk.tv.data.Sky.Snow
    val fog = sky == nl.kijk.tv.data.Sky.Fog
    val glowC = when { sun -> Color(0xFFFFB627); moon -> Color(0xFFFFE08A); storm -> Color(0xFFFFE066); else -> Color(0xFF8FB8FF) }
    fun flashAt(t: Float) = if (storm) { val ph = t % 4.5f; if (ph < 0.12f || ph in 0.25f..0.33f) 1f else 0f } else 0f
    // neerslag en mist: gewone wolk (kleiner en hoger) met zelf getekende regen, sneeuw, bliksem of nevel eronder
    val lifted = rain || snow || fog
    Box(modifier.drawBehind {
        val t = frame.longValue / 1e9f
        val pulse = 0.5f + 0.5f * sin(t * 1.3f)
        val flash = flashAt(t)
        val a = (if (sun || moon) 0.18f + 0.16f * pulse else 0.08f + 0.05f * pulse) + 0.45f * flash
        drawCircle(Brush.radialGradient(listOf(glowC.copy(alpha = a), Color.Transparent), center = center, radius = size.minDimension * 0.62f),
            radius = size.minDimension * 0.62f)
        val w = size.width; val h = size.height
        // sterren rond de maan: elk in eigen ritme twinkelen
        if (moon) for (i in 0 until 9) {
            val x = rnd(i, 1) * w * 1.3f - w * 0.15f; val y = rnd(i, 2) * h * 1.1f - h * 0.05f
            if ((x - w / 2) * (x - w / 2) + (y - h / 2) * (y - h / 2) < w * w * 0.12f) continue   // niet achter de maan
            val tw = 0.25f + 0.75f * kotlin.math.abs(sin(t * (0.8f + rnd(i, 3)) + i * 1.7f))
            drawCircle(Color(0xFFFFF3D6).copy(alpha = tw), radius = (1f + rnd(i, 4) * 1.2f) * density, center = Offset(x, y))
        }
        // regen (onweer: harder en schuiner) valt onder de wolk vandaan
        if (rain) {
            val n = if (storm) 16 else 12; val speed = if (storm) 1.5f else 1f; val slant = if (storm) 0.16f else 0.08f
            val drift = sin(t * 0.6f) * 3f * density
            for (i in 0 until n) {
                val p = (rnd(i, 1) + t * speed * (0.55f + 0.45f * rnd(i, 2))) % 1f
                val x = w * (0.28f + 0.44f * rnd(i, 3)) + drift - p * w * slant
                val y = h * (0.52f + 0.5f * p)
                val len = h * 0.09f
                drawLine(Color(0xFF8FC2FF).copy(alpha = 0.9f * (1f - p)), Offset(x, y), Offset(x - len * slant * 2.5f, y + len),
                    strokeWidth = 1.6f * density, cap = StrokeCap.Round)
            }
        }
        // bliksem: alleen tijdens de flits, schiet onder de wolk vandaan
        if (flash > 0f) {
            val bolt = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.54f, h * 0.48f); lineTo(w * 0.40f, h * 0.74f); lineTo(w * 0.50f, h * 0.74f)
                lineTo(w * 0.42f, h * 0.98f); lineTo(w * 0.64f, h * 0.66f); lineTo(w * 0.53f, h * 0.66f); lineTo(w * 0.62f, h * 0.48f); close()
            }
            drawPath(bolt, Color(0xFFFFD34D))
        }
        // sneeuw dwarrelt zigzaggend en langzaam
        if (snow) for (i in 0 until 12) {
            val p = (rnd(i, 1) + t * 0.16f * (0.6f + 0.4f * rnd(i, 2))) % 1f
            val x = w * (0.25f + 0.5f * rnd(i, 3)) + sin(t * 1.5f + i * 2.1f) * 4f * density
            val y = h * (0.52f + 0.5f * p)
            drawCircle(Color.White.copy(alpha = 0.95f * (1f - p * 0.8f)), radius = (1.4f + rnd(i, 4) * 1.2f) * density, center = Offset(x, y))
        }
    }.drawWithContent {
        drawContent()
        // mist: nevelbanen schuiven horizontaal door het icoon
        if (fog) {
            val t = frame.longValue / 1e9f
            val w = size.width; val h = size.height
            for (i in 0 until 3) {
                val x = (((t * (0.07f + i * 0.03f) + i * 0.37f) % 1f) * 1.6f - 0.8f) * w
                val y = h * (0.50f + i * 0.14f)
                drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(x, y), Size(w * 0.75f, h * 0.07f), CornerRadius(h * 0.035f))
            }
        }
    }, contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(if (lifted) nl.kijk.tv.R.drawable.weer_cloudy else skyIcon(sky, night)), null,
            colorFilter = if (storm) androidx.compose.ui.graphics.ColorFilter.lighting(Color(0xFF9EA4B0), Color.Black) else null,   // onweerswolk donkerder
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val t = frame.longValue / 1e9f
                if (lifted) { scaleX = 0.78f; scaleY = 0.78f }
                val lift = if (lifted) -size.height * 0.17f else 0f
                translationY = lift
                when {
                    sun -> rotationZ = (t * 6f) % 360f
                    moon -> { val s = 1f + 0.025f * sin(t * 1.3f); scaleX = s; scaleY = s }
                    storm -> { translationX = sin(t * 0.6f) * 3f * density + flashAt(t) * sin(t * 90f) * 2f * density }
                    fog -> translationY = lift + sin(t * 0.8f) * 1.5f * density
                    // wolken drijven zijwaarts in plaats van op en neer
                    else -> { translationX = sin(t * (if (rain || snow) 0.6f else 0.45f)) * 3.5f * density; translationY = lift + sin(t * 0.9f) * 0.8f * density }
                }
            })
    }
}

/** Vaste pseudo-willekeur per deeltje (geen objecten per frame). */
private fun rnd(i: Int, k: Int): Float { val v = sin(i * 12.9898f + k * 78.233f) * 43758.547f; return v - kotlin.math.floor(v) }

/** Meteorologische seizoenen × dagdeel (zelfde grenzen als de groet). */
private fun greetingPhoto(now: Long): Int {
    val c = Calendar.getInstance().apply { timeInMillis = now }
    val season = when (c.get(Calendar.MONTH)) { in 2..4 -> 0; in 5..7 -> 1; in 8..10 -> 2; else -> 3 }
    val part = when (c.get(Calendar.HOUR_OF_DAY)) { in 6..11 -> 0; in 12..17 -> 1; in 18..23 -> 2; else -> 3 }
    return listOf(
        listOf(nl.kijk.tv.R.drawable.groet_lente_ochtend, nl.kijk.tv.R.drawable.groet_lente_middag, nl.kijk.tv.R.drawable.groet_lente_avond, nl.kijk.tv.R.drawable.groet_lente_nacht),
        listOf(nl.kijk.tv.R.drawable.groet_zomer_ochtend, nl.kijk.tv.R.drawable.groet_zomer_middag, nl.kijk.tv.R.drawable.groet_zomer_avond, nl.kijk.tv.R.drawable.groet_zomer_nacht),
        listOf(nl.kijk.tv.R.drawable.groet_herfst_ochtend, nl.kijk.tv.R.drawable.groet_herfst_middag, nl.kijk.tv.R.drawable.groet_herfst_avond, nl.kijk.tv.R.drawable.groet_herfst_nacht),
        listOf(nl.kijk.tv.R.drawable.groet_winter_ochtend, nl.kijk.tv.R.drawable.groet_winter_middag, nl.kijk.tv.R.drawable.groet_winter_avond, nl.kijk.tv.R.drawable.groet_winter_nacht),
    )[season][part]
}

/** Weericoon (artwork van Tim); 's nachts maan in plaats van zon. */
private fun skyIcon(sky: nl.kijk.tv.data.Sky, night: Boolean): Int = when (sky) {
    nl.kijk.tv.data.Sky.Clear -> if (night) nl.kijk.tv.R.drawable.weer_moon else nl.kijk.tv.R.drawable.weer_sun
    nl.kijk.tv.data.Sky.Partly -> if (night) nl.kijk.tv.R.drawable.weer_moon_cloud else nl.kijk.tv.R.drawable.weer_partly_cloudy
    nl.kijk.tv.data.Sky.Cloudy -> nl.kijk.tv.R.drawable.weer_cloudy
    nl.kijk.tv.data.Sky.Fog -> nl.kijk.tv.R.drawable.weer_fog
    nl.kijk.tv.data.Sky.Rain -> nl.kijk.tv.R.drawable.weer_rain
    nl.kijk.tv.data.Sky.Snow -> nl.kijk.tv.R.drawable.weer_snow
    nl.kijk.tv.data.Sky.Storm -> nl.kijk.tv.R.drawable.weer_thunderstorm
}

private val HiOrange = Color(0xFFF5C14A)
private val LoBlue = Color(0xFF3D7BFF)

/** Week: per dag dag + icoon, daaronder een gele lijn (hoog) en blauwe lijn (laag) met de getallen. */
@Composable
private fun WeekStrip(days: List<nl.kijk.tv.data.WeatherDay>, modifier: Modifier) {
    if (days.isEmpty()) return
    val n = days.size
    val tm = rememberTextMeasurer()
    val hiStyle = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    val loStyle = TextStyle(color = Color(0xFF9FB0CF), fontSize = 12.sp)
    val hiL = remember(days) { days.map { tm.measure("${it.max}°", hiStyle) } }
    val loL = remember(days) { days.map { tm.measure("${it.min}°", loStyle) } }
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            days.forEach { d ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Label(dayShort(d.date), size = 13.sp, weight = Kijk.Semibold, color = Color.White, maxLines = 1)
                    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(skyIcon(d.sky, false)), null, Modifier.size(28.dp))
                }
            }
        }
        Canvas(Modifier.fillMaxWidth().height(60.dp)) {
            val maxT = days.maxOf { it.max }; val minT = days.minOf { it.min }
            val span = (maxT - minT).coerceAtLeast(1)
            val top = 17.dp.toPx(); val bottom = size.height - 17.dp.toPx()
            fun y(t: Int) = bottom - (t - minT).toFloat() / span * (bottom - top)
            fun x(i: Int) = (i + 0.5f) * size.width / n
            for ((vals, col) in listOf(days.map { it.max } to HiOrange, days.map { it.min } to LoBlue)) {
                val p = Path()
                vals.forEachIndexed { i, t -> if (i == 0) p.moveTo(x(i), y(t)) else p.lineTo(x(i), y(t)) }
                drawPath(p, col, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                vals.forEachIndexed { i, t -> drawCircle(col, 3.5.dp.toPx(), Offset(x(i), y(t))) }
            }
            days.forEachIndexed { i, d ->
                val h = hiL[i]; val l = loL[i]
                drawText(h, topLeft = Offset(x(i) - h.size.width / 2f, y(d.max) - h.size.height - 2.dp.toPx()))
                drawText(l, topLeft = Offset(x(i) - l.size.width / 2f, y(d.min) + 3.dp.toPx()))
            }
        }
    }
}

private val SunYellow = Color(0xFFFFD60A)
private val CloudLight = Color(0xFFE5E5EA)
private val CloudGrey = Color(0xFF8E8E93)
private val DropBlue = Color(0xFF0A84FF)

private fun DrawScope.cloud(cx: Float, cy: Float, w: Float, c: Color) {
    val h = w * 0.34f
    drawRoundRect(c, Offset(cx - w / 2, cy - h / 2), Size(w, h), CornerRadius(h / 2))
    drawCircle(c, w * 0.22f, Offset(cx - w * 0.16f, cy - h * 0.45f))
    drawCircle(c, w * 0.28f, Offset(cx + w * 0.1f, cy - h * 0.6f))
}

private fun DrawScope.sun(cx: Float, cy: Float, r: Float, t: Float, animate: Boolean) {
    rotate(if (animate) t * 15f else 0f, Offset(cx, cy)) {
        for (i in 0 until 8) {
            val a = i * PI.toFloat() / 4
            drawLine(SunYellow, Offset(cx + cos(a) * r * 1.35f, cy + sin(a) * r * 1.35f), Offset(cx + cos(a) * r * 1.85f, cy + sin(a) * r * 1.85f), r * 0.28f, StrokeCap.Round)
        }
    }
    drawCircle(SunYellow, r, Offset(cx, cy))
}

private fun DrawScope.moon(cx: Float, cy: Float, r: Float) {
    val p = Path().apply {
        op(Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(cx, cy), r)) },
            Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(cx + r * 0.55f, cy - r * 0.35f), r * 0.85f)) }, PathOperation.Difference)
    }
    drawPath(p, Color(0xFFF2F2F7))
}

/** Weericoon; met `animate` bewegen zon, wolken, regen, sneeuw, bliksem, mist en sterren. */
private fun DrawScope.drawSky(sky: Sky, night: Boolean, t: Float, animate: Boolean) {
    val w = size.width; val h = size.height; val m = minOf(w, h)
    val drift = if (animate) sin(t * 0.9f) * w * 0.03f else 0f
    fun precip(snow: Boolean) {
        val n = 5
        for (i in 0 until n) {
            val x0 = w * (0.3f + 0.1f * i)
            val ph = if (animate) ((t / (if (snow) 2.6f else 1.1f) + i * 0.23f) % 1f) else 0.4f
            val y = h * 0.62f + ph * h * 0.32f
            val a = if (animate) sin(ph * PI.toFloat()) else 1f
            if (snow) drawCircle(Color.White, m * 0.035f, Offset(x0 + sin(ph * 6f) * m * 0.03f, y), alpha = a)
            else drawLine(DropBlue, Offset(x0, y), Offset(x0 - m * 0.03f, y + m * 0.09f), m * 0.04f, StrokeCap.Round, alpha = a)
        }
    }
    when (sky) {
        Sky.Clear -> if (night) {
            moon(w * 0.5f, h * 0.48f, m * 0.3f)
            listOf(0.15f to 0.2f, 0.85f to 0.25f, 0.2f to 0.75f, 0.8f to 0.8f).forEachIndexed { i, (x, y) ->
                val a = if (animate) 0.25f + 0.75f * (0.5f + 0.5f * sin(t * 2.4f + i * 1.7f)) else 0.8f
                drawCircle(Color.White, m * 0.025f, Offset(w * x, h * y), alpha = a)
            }
        } else sun(w * 0.5f, h * 0.5f, m * 0.22f, t, animate)
        Sky.Partly -> {
            if (night) moon(w * 0.38f, h * 0.36f, m * 0.2f) else sun(w * 0.38f, h * 0.36f, m * 0.15f, t, animate)
            cloud(w * 0.56f + drift, h * 0.62f, w * 0.6f, CloudLight)
        }
        Sky.Cloudy -> {
            cloud(w * 0.42f - drift, h * 0.42f, w * 0.5f, CloudGrey)
            cloud(w * 0.56f + drift, h * 0.6f, w * 0.62f, CloudLight)
        }
        Sky.Fog -> {
            cloud(w * 0.5f + drift, h * 0.38f, w * 0.6f, CloudGrey)
            for (i in 0 until 3) {
                val dx = if (animate) sin(t * 0.8f + i) * w * 0.05f else 0f
                drawLine(CloudLight, Offset(w * 0.18f + dx, h * (0.66f + 0.12f * i)), Offset(w * 0.82f + dx, h * (0.66f + 0.12f * i)), m * 0.05f, StrokeCap.Round, alpha = 0.8f)
            }
        }
        Sky.Rain -> { cloud(w * 0.5f + drift, h * 0.4f, w * 0.7f, Color(0xFFD1D1D6)); precip(false) }
        Sky.Snow -> { cloud(w * 0.5f + drift, h * 0.4f, w * 0.7f, Color(0xFFF2F2F7)); precip(true) }
        Sky.Storm -> {
            cloud(w * 0.5f + drift, h * 0.4f, w * 0.7f, CloudGrey); precip(false)
            val flash = if (animate) { val p = t % 4.5f; if (p in 3.9f..4.15f) 1f else 0f } else 1f
            if (flash > 0f) {
                val b = Path().apply {
                    moveTo(w * 0.52f, h * 0.5f); lineTo(w * 0.42f, h * 0.72f); lineTo(w * 0.5f, h * 0.72f)
                    lineTo(w * 0.45f, h * 0.95f); lineTo(w * 0.62f, h * 0.66f); lineTo(w * 0.53f, h * 0.66f); lineTo(w * 0.58f, h * 0.5f); close()
                }
                drawPath(b, SunYellow, alpha = flash)
            }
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
    val style = TextStyle(color = Orbit.Text, fontSize = 14.sp)
    val layouts = remember(news) { news.headlines.map { tm.measure(it, style) } }
    // zonder lezen-registratie: anders bouwt de lichtkrant zich elk frame opnieuw op
    val start = remember(news) { androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { frame.longValue } }
    Row(
        // strook loopt door tot de onderrand, maar de tekst staat iets hoger: valt ook op tv's met overscan (Xiaomi) niet weg
        Modifier.fillMaxWidth().background(Color(0xFF0A121B)).drawTopLine().padding(bottom = 14.dp).height(34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // logo van de NOS uit de nieuwsfeed zelf; lukt dat niet, dan de tekst
        Box(Modifier.padding(start = 28.dp)) {
            // NOS-logo (zelf aangeleverd bestand, meegeleverd in de app)
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(nl.kijk.tv.R.drawable.nos_logo), "NOS",
                Modifier.height(18.dp), contentScale = androidx.compose.ui.layout.ContentScale.FillHeight)
        }
        Spacer(Modifier.width(12.dp))
        // scheidingsteken: een blauwe pipe in HIRU-blauw
        val pipe = remember { tm.measure("|", TextStyle(color = Orbit.Blue, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) }
        Canvas(Modifier.weight(1f).fillMaxHeight().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val gap = 18.dp.toPx(); val eyeW = pipe.size.width.toFloat()
            val item = layouts.map { it.size.width + gap * 2 + eyeW }
            val total = item.sum()
            if (total <= 0f) return@Canvas
            val t = ((frame.longValue - start).coerceAtLeast(0L)) / 1e9f
            val off = (t * 45.dp.toPx()) % total
            var x = -off
            var i = 0
            while (x < size.width) {
                val k = i % layouts.size
                val tl = layouts[k]
                if (x + item[k] > 0f) {
                    drawText(tl, topLeft = Offset(x + gap, (size.height - tl.size.height) / 2))
                    drawText(pipe, topLeft = Offset(x + gap * 2 + tl.size.width, (size.height - pipe.size.height) / 2))
                }
                x += item[k]; i++
            }
            // zachte randen
            val fade = 28.dp.toPx()
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = fade), size = Size(fade, size.height), blendMode = BlendMode.DstIn)
            drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade, endX = size.width), topLeft = Offset(size.width - fade, 0f), size = Size(fade, size.height), blendMode = BlendMode.DstIn)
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
                    Label("LIVE", size = 11.sp, weight = Kijk.Bold, color = Color.White)
                }
                Spacer(Modifier.width(8.dp))
                Label(if (channel != null) "Nu op $channel" else "Nu bezig", size = 13.sp, weight = Kijk.Semibold, color = Color.White, maxLines = 1)
                if (channel != null) Label(" · OK om te kijken", size = 13.sp, color = Color(0xFFC7C7CC), maxLines = 1)
            } else {
                Canvas(Modifier.size(16.dp)) {
                    val st = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(accent, size.minDimension / 2 - st.width / 2, style = st)
                    val c = Offset(size.width / 2, size.height / 2)
                    drawLine(accent, c, Offset(c.x, size.height * 0.24f), st.width, StrokeCap.Round)
                    drawLine(accent, c, Offset(size.width * 0.72f, c.y), st.width, StrokeCap.Round)
                }
                Spacer(Modifier.width(8.dp))
                Label(countdown, size = 13.sp, weight = Kijk.Semibold, color = accent, maxLines = 1)
                if (channel != null) Label(" · op $channel", Modifier.weight(1f, fill = false), size = 13.sp, color = Color(0xFFC7C7CC), maxLines = 1)
                if (reminder) Label("  🔔", size = 13.sp)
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
private val backdropCache = HashMap<Int, androidx.compose.ui.graphics.ImageBitmap>()
@Composable
internal fun backdropBitmap(res: Int, alpha: Boolean = false): androidx.compose.ui.graphics.ImageBitmap {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return remember(res) {
        backdropCache.getOrPut(res) {
            // achtergronden zuinig in 16 bits; plaatjes met doorzichtigheid (batterij, logo) in 32 bits
            android.graphics.BitmapFactory.decodeResource(ctx.resources, res, android.graphics.BitmapFactory.Options().apply {
                inPreferredConfig = if (alpha) android.graphics.Bitmap.Config.ARGB_8888 else android.graphics.Bitmap.Config.RGB_565 }).asImageBitmap()
        }
    }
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
    androidx.compose.foundation.Image(backdropBitmap(res), null, Modifier.fillMaxSize(),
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
                    Box(Modifier.background(F1Red, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 2.dp)) { Label("F1", size = 15.sp, weight = Kijk.Bold, color = Color.White) }
                }
                Spacer(Modifier.width(8.dp))
                Label(w.name.removeSuffix(" Grand Prix").let { if (it != w.name) "GP $it" else it }, size = 16.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
            }
            Label("${w.circuit.removeSuffix(" Circuit").removeSuffix(" International")} · ronde ${w.round}/${w.rounds}", Modifier.padding(top = 1.dp, bottom = 4.dp), size = 12.sp, color = Grey, maxLines = 1)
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
                            Label(s.name.replace("Vrije training", "VT").replace("Sprintkwalificatie", "Sprint-kwal."), Modifier.weight(1f), size = 12.sp, weight = if (isNext) Kijk.Bold else null, color = c, maxLines = 1)
                            Label(dayTime(s.start), size = 12.sp, weight = if (isNext) Kijk.Bold else null, color = c)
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
                Label(t.competition, Modifier.weight(1f), size = 16.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
                if (round > 0) Label("ronde $round", size = 12.sp, color = Grey)
            }
            Row(Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 1.dp, start = 8.dp, end = 8.dp)) {
                Label("#", Modifier.width(20.dp), size = 11.sp, color = Grey); Spacer(Modifier.width(24.dp))
                Label("Club", Modifier.weight(1f), size = 11.sp, color = Grey)
                Label("W", Modifier.width(24.dp), size = 11.sp, color = Grey, align = androidx.compose.ui.text.style.TextAlign.End)
                Label("Ptn", Modifier.width(30.dp), size = 11.sp, color = Grey, align = androidx.compose.ui.text.style.TextAlign.End)
            }
            shown.forEach { r ->
                Box(Modifier.fillMaxWidth().padding(bottom = 1.dp).height(19.dp)) {
                    // balkje achter de rij
                    Box(Modifier.fillMaxWidth(r.points.toFloat() / max).fillMaxHeight()
                        .background(if (r.isPsv) PsvRed.copy(alpha = 0.32f) else Color(0x12FFFFFF), RoundedCornerShape(6.dp)))
                    Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label("${r.rank}", Modifier.width(20.dp), size = 12.sp, weight = if (r.isPsv) Kijk.Bold else null, color = if (r.isPsv) Color.White else Grey)
                        Box(Modifier.size(16.dp)) { LogoOr(r.logo, Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().background(Color(0x22FFFFFF), RoundedCornerShape(50))) } }
                        Spacer(Modifier.width(6.dp))
                        Label(r.team, Modifier.weight(1f), size = 12.sp, weight = if (r.isPsv) Kijk.Bold else null, color = Color.White, maxLines = 1)
                        Label("${r.played}", Modifier.width(24.dp), size = 12.sp, color = Color(0xFFC7C7CC), align = androidx.compose.ui.text.style.TextAlign.End)
                        Label("${r.points}", Modifier.width(30.dp), size = 12.sp, weight = Kijk.Bold, color = Color.White, align = androidx.compose.ui.text.style.TextAlign.End)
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
                                size = 13.sp, weight = Kijk.Semibold, color = PsvRed, maxLines = 1)
                            Label(" op ${other.team}", size = 13.sp, color = Color(0xFFC7C7CC), maxLines = 1)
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
                Label(m.competition, size = 16.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
            }
            val live = vm.liveScore?.takeIf { it.state != "pre" && vm.psvMatch?.eventId == m.eventId }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TeamBadge(m.home, m.homeLogo, Modifier.weight(1f))
                if (live != null) Label("${live.home} – ${live.away}", size = 30.sp, weight = Kijk.Bold, color = Color.White)
                else Label("–", size = 20.sp, weight = Kijk.Bold, color = Color(0xFFC7C7CC))
                TeamBadge(m.away, m.awayLogo, Modifier.weight(1f))
            }
            if (live != null) LiveLine(live, Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp))
            else Label(dayDateTime(m.start), Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp), size = 16.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
            Label(listOfNotNull(m.venue, if (m.psvHome) "Thuis" else "Uit").joinToString(" · "), Modifier.align(Alignment.CenterHorizontally), size = 12.sp, color = Grey, maxLines = 1)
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
            Label("LIVE", size = 13.sp, weight = Kijk.Bold, color = Color(0xFFFF453A))
            Spacer(Modifier.width(6.dp))
        }
        Label(text, size = 16.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
    }
}

@Composable
private fun TeamBadge(name: String, logo: String?, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            LogoOr(logo, Modifier.fillMaxSize()) { Box(Modifier.size(36.dp).background(Color(0x22FFFFFF), RoundedCornerShape(50))) }
        }
        Label(name, Modifier.padding(top = 3.dp), size = 13.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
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
