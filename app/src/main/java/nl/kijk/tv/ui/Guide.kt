@file:OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package nl.kijk.tv.ui

import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.runtime.key
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.delay
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import nl.kijk.tv.AppViewModel
import nl.kijk.tv.Format
import nl.kijk.tv.Nav
import nl.kijk.tv.Screen
import nl.kijk.tv.data.Channel
import nl.kijk.tv.data.EpgRepository.Companion.DAY
import nl.kijk.tv.data.EpgRepository.Companion.HOUR
import nl.kijk.tv.data.EpgRepository.Companion.MINUTE
import nl.kijk.tv.data.Playable
import nl.kijk.tv.data.Programme

private const val WINDOW = 2 * HOUR
private const val STEP = 30 * MINUTE
private const val BUCKET = 6 * HOUR
private val CHAN_W = 184.dp
private val ROW_H = 58.dp

fun catchupPlayable(vm: AppViewModel, ch: Channel, p: Programme, offsetMs: Long = 0L) = Playable(
    key = "c:${ch.key}:${p.start}", title = p.title, subtitle = "${shortName(ch.name)} · ${Format.dayTime(p.start)}",
    url = vm.catchupUrl(ch, p.start + offsetMs, maxOf(p.stop, p.start + offsetMs + MINUTE)),
    catchupChannel = ch, catchupProgramme = p, offsetMs = offsetMs,
)

private fun halfHour(t: Long) = t - t % STEP

/** Kleur per soort programma (uit de gids). */
fun genreColor(g: String?): Color? = when (g) {
    "news" -> Color(0xFF378ADD); "sport" -> Color(0xFF6FB02E); "film" -> Color(0xFF8B83E6); "kids" -> Color(0xFFEF9F27); else -> null
}

/**
 * Gids als raster, zoals bij Ziggo/KPN: zenders onder elkaar, programma's in de tijd naast elkaar.
 * Links/rechts aan de rand schuift het tijdvenster per half uur; terugkijken gaat via OK op een afgelopen programma.
 */
@Composable
fun GuideGrid(
    vm: AppViewModel, nav: Nav, hs: HomeState,
    focusChannel: Channel? = null,                       // gids over een zender: daarheen scrollen
    autoFocus: Boolean = true,                           // ... en de selectie er meteen op zetten
    onPlay: ((List<Channel>, Int) -> Unit)? = null,      // zender kiezen zonder de speler te verlaten
    onMenu: (() -> Unit)? = null,                        // gids over de zender: knop terug naar het menu
    onBeforeCatchup: (() -> Unit)? = null,               // bestaande stream afsluiten voordat terugkijken start
) {
    var favOnly by remember { mutableStateOf(vm.store.guideFav) }
    var archOnly by remember { mutableStateOf(vm.store.guideArch) }
    var winStart by remember { mutableLongStateOf(halfHour(System.currentTimeMillis())) }
    var sel by remember { mutableStateOf<Pair<Channel, Programme?>?>(null) }
    // "Alleen favorieten": al je favorieten, uit elke groep (zoals de favorietenlijst in Live), niet alleen die in de gekozen groep
    val base = remember(vm.dataVersion, hs.group, vm.favorites, vm.unlocked, favOnly) { vm.list(if (favOnly) nl.kijk.tv.GROUP_FAV else hs.group) }
    val list = remember(base, favOnly, archOnly, vm.favorites, vm.epgMatch, vm.store.guideHideNoEpg, vm.store.guideMerge) {
        vm.guideList(base.filter { (!favOnly || it.key in vm.favorites) && (!archOnly || vm.archiveDaysOf(it) > 0) }, favOnly)
    }
    val state = rememberLazyListState()
    val nowFocus = remember { FocusRequester() }
    var autoKey by remember { mutableStateOf(if (autoFocus) focusChannel?.key else null) }
    LaunchedEffect(list) {
        if (focusChannel == null) return@LaunchedEffect
        val i = list.indexOfFirst { it.key == focusChannel.key }
        if (i >= 0) state.scrollToItem((i - 2).coerceAtLeast(0))
        else if (autoFocus) { autoKey = null; delay(150); runCatching { nowFocus.requestFocus() } }
    }
    val maxBack = remember(list) { (list.maxOfOrNull { it.archiveDays } ?: 0).coerceAtLeast(1) * DAY }
    /** Tijdvenster zo zetten dat tijdstip t goed in beeld is. */
    fun show(t: Long): Boolean {
        if (t >= winStart && t < winStart + WINDOW - 15 * MINUTE) return true
        val n = if (t < winStart) halfHour(t) else halfHour(t) - STEP
        val now = System.currentTimeMillis()
        if (n < halfHour(now - maxBack) || n > now + 7 * DAY) return false
        winStart = n; return true
    }
    fun shift(by: Long): Boolean {
        val now = System.currentTimeMillis()
        val n = winStart + by
        if (n < halfHour(now - maxBack) || n > now + 7 * DAY) return false
        winStart = n; return true
    }
    // terug naar het menu: gids weer bovenaan
    LaunchedEffect(hs.guideTop) { if (hs.guideTop > 0) state.scrollToItem(0) }
    LaunchedEffect(hs.jump) {
        val j = hs.jump ?: return@LaunchedEffect
        val i = list.indexOfFirst { it.key == j.key }
        if (i >= 0) { winStart = halfHour(System.currentTimeMillis()); state.scrollToItem(i) }
        hs.jump = null
    }

    Column(Modifier.fillMaxSize()) {
        // ---- details van het gefocuste programma
        Box(Modifier.fillMaxWidth().height(74.dp)) {
            val s = sel
            if (s != null) Column {
                val p = s.second
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (p != null && p.isLive(vm.now)) { LiveBadge(); Spacer(Modifier.width(8.dp)) }
                    Label(p?.title ?: shortName(s.first.name), size = Kijk.Title, weight = Kijk.Bold, color = Color.White)
                }
                TickLabel(vm, { t -> if (p == null) "${vm.shownNumber(s.first)} · ${s.first.name}" else listOfNotNull(
                    "${Format.dayLabel(p.start, vm.now)} ${Format.range(p.start, p.stop)}", shortName(s.first.name),
                    when {
                        p.isLive(t) -> Format.minutesLeft(p.stop, t)
                        vm.canCatchup(s.first, p) -> "↺ OK om terug te kijken"
                        p.start > vm.now && onPlay != null -> "OK = naar deze zender · OK lang = herinnering" + if (vm.hasReminder(s.first, p)) " (staat aan 🔔)" else ""
                        p.start > vm.now -> if (vm.hasReminder(s.first, p)) "🔔 Herinnering staat aan · OK = uitzetten" else "OK = herinnering zetten"
                        else -> null
                    },
                ).joinToString("  ·  ") }, size = Kijk.Caption)
                p?.desc?.let { Label(it, size = Kijk.Caption, color = Orbit.Secondary, maxLines = 2) }
            } else Label("Kies een programma met de pijltjestoetsen", Modifier.align(Alignment.CenterStart), color = Kijk.Secondary)
        }
        // ---- werkbalk
        Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp).baseline(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
            onMenu?.let { m -> LineText("⌂ Menu", size = Kijk.Caption) { m() } }
            LineText("Nu", Modifier.focusRequester(nowFocus), size = Kijk.Caption) { winStart = halfHour(System.currentTimeMillis()) }
            LineText("◀ Eerder", size = Kijk.Caption) { shift(-WINDOW) }
            LineText("Later ▶", size = Kijk.Caption) { shift(WINDOW) }
            Label("${groupLabel(hs.group)} · ${Format.dayLabel(winStart, vm.now)}", Modifier.padding(start = 8.dp, bottom = 13.dp), size = Kijk.Caption, color = Kijk.Secondary)
            Spacer(Modifier.weight(1f))
            LineToggle("Alleen favorieten", favOnly) { favOnly = !favOnly; vm.store.guideFav = favOnly }
            LineToggle("Alleen terugkijken", archOnly) { archOnly = !archOnly; vm.store.guideArch = archOnly }
        }
        if (list.isEmpty()) {
            EmptyState("Geen zenders", if (favOnly) "Je hebt nog geen favorieten. Houd OK ingedrukt op een zender om hem favoriet te maken." else if (archOnly) "Geen zenders met terugkijken in deze groep." else "Kies een andere groep onder Live.")
            return@Column
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val timeW = maxWidth - CHAN_W - 8.dp
            val perMin = timeW / (WINDOW / MINUTE).toFloat()
            Column {
                // ---- tijdlijn
                Box(Modifier.fillMaxWidth().height(22.dp)) {
                    for (i in 0 until (WINDOW / STEP).toInt()) {
                        Label(Format.time(winStart + i * STEP), Modifier.offset(x = CHAN_W + 8.dp + perMin * (i * STEP / MINUTE).toFloat()), size = Kijk.Caption, color = Kijk.Secondary)
                    }
                    // rood labeltje "LIVE" boven de nu-lijn (schuift mee met de snelle klok, alleen in de layout-fase)
                    if (vm.now in winStart until winStart + WINDOW) Box(
                        Modifier.offset {
                            val x = CHAN_W + 8.dp + perMin * ((vm.tick - winStart) / MINUTE).toFloat()
                            androidx.compose.ui.unit.IntOffset((x - 18.dp).roundToPx(), 0)
                        }.width(36.dp).align(Alignment.BottomStart).background(Orbit.Live, RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Label("LIVE", size = Kijk.Caption, weight = Kijk.Bold, color = Color.White) }
                }
                Box(Modifier.fillMaxSize()) {
                    // per hele zender scrollen: nooit een halve rij bovenin
                    val rowPitch = with(androidx.compose.ui.platform.LocalDensity.current) { (ROW_H + 6.dp).toPx() }
                    val snap = remember(rowPitch) { RowSnapSpec(rowPitch) }
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides snap) {
                    LazyColumn(state = state, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        itemsIndexed(list, key = { _, ch -> ch.key }) { i, ch ->
                            GuideRow(vm, ch, winStart, perMin,
                                onFocus = { sel = ch to it },
                                onShift = { dir -> shift(dir * STEP) }, onShow = { t -> show(t) },
                                onPlayLive = { if (onPlay != null) onPlay(list, i) else nav.push(Screen.Live(list, i)) },
                                autoFocus = autoKey == ch.key, onAutoFocused = { autoKey = null }, overlay = onPlay != null,
                                onCatchup = { p -> onBeforeCatchup?.invoke(); nav.push(Screen.Vod(listOf(catchupPlayable(vm, ch, p)), 0, 0L, null)) },
                            )
                        }
                    }
                    }
                    // nu-lijn
                    // dun en rood (zelfde kleur als het LIVE-labeltje); positie uit de snelle klok, gelezen in de layout-fase
                    if (vm.now in winStart until winStart + WINDOW) {
                        Box(Modifier.offset {
                            val x = CHAN_W + 8.dp + perMin * ((vm.tick - winStart) / MINUTE).toFloat()
                            androidx.compose.ui.unit.IntOffset(x.roundToPx(), 0)
                        }.width(1.dp).fillMaxHeight().background(Orbit.Live))
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideRow(
    vm: AppViewModel, ch: Channel, winStart: Long, perMin: Dp,
    onFocus: (Programme?) -> Unit, onShift: (Int) -> Boolean, onShow: (Long) -> Boolean, onPlayLive: () -> Unit, onCatchup: (Programme) -> Unit,
    autoFocus: Boolean = false, onAutoFocused: () -> Unit = {},
    overlay: Boolean = false,   // gids over de zender: OK op een programma = naar die zender
) {
    // Links/rechts regelen we zelf: naar het vorige/volgende programma, en zo nodig schuift de gids mee.
    // (Automatisch zoeken van Android sprong soms uit de gids naar de tabbalk.)
    val reqs = remember { HashMap<Long, FocusRequester>() }
    var want by remember { mutableStateOf<Long?>(null) }
    val bucket = winStart - Math.floorMod(winStart, BUCKET)
    val needOld = winStart < System.currentTimeMillis() - HOUR   // alleen bij terugschuiven in de tijd
    val progs by produceState<List<Programme>?>(null, ch.key, bucket, vm.dataVersion, vm.epgOffsetMinutes, needOld) {
        val from = bucket - HOUR; val to = bucket + BUCKET + WINDOW + HOUR
        // 1. meteen de lokale gids (snel, geen netwerk)
        value = try { vm.programmes(ch, from, to, archive = false) } catch (_: Exception) { emptyList() }
        // 2. terugkijkgids alleen als het nodig is én de regel even in beeld blijft (langs scrollen = niets ophalen)
        if (needOld && vm.needsArchive(ch, winStart)) {
            delay(500)
            value = try { vm.programmes(ch, from, to, archive = true) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { value }
        }
    }
    val winEnd = winStart + WINDOW
    val chanFocus = remember { FocusRequester() }
    // gids geopend vanuit een zender: selectie op het programma dat nu loopt
    LaunchedEffect(autoFocus, progs) {
        val ps = progs ?: return@LaunchedEffect
        if (!autoFocus) return@LaunchedEffect
        val live = ps.firstOrNull { it.isLive(System.currentTimeMillis()) && it.stop > winStart && it.start < winEnd }
        if (live != null) want = live.start else { delay(80); runCatching { chanFocus.requestFocus() } }
        onAutoFocused()
    }
    Row(Modifier.fillMaxWidth().height(ROW_H)) {
        val playing = ch.key == LocalPlayingKey.current   // zender die nu speelt: vaste blauwe markering
        FocusCard(onClick = onPlayLive, onLongClick = { vm.toggleFavorite(ch) }, onFocus = { onFocus(null) }, selected = playing, modifier = Modifier.width(CHAN_W).fillMaxHeight().focusRequester(chanFocus), focusedScale = 1.02f, darkFocus = true) { _ ->
            Box(Modifier.fillMaxSize()) {
                // groot logo met de naam eronder, in hetzelfde vak; donker blijven met blauw randje bij selectie (zoals op Thuis)
                Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(vm.shownNumber(ch).toString(), Modifier.width(24.dp), size = 10.sp, color = Kijk.Secondary, maxLines = 1)   // 4 cijfers passen
                    Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        ChannelLogo(ch.logo, ch.name, Modifier.size(width = 108.dp, height = 32.dp), plate = false)
                        Row(Modifier.padding(top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label(shortName(ch.name), Modifier.weight(1f, fill = false), size = 10.sp, weight = Kijk.Semibold, maxLines = 1)
                            vm.archiveDaysOf(ch).takeIf { it > 0 }?.let { Label(" ↺${it}d", size = 10.sp, color = Orbit.Focus) }
                        }
                    }
                }
                // favoriet: sterretje rechtsboven in de hoek, de rest blijft staan
                if (ch.key in vm.favorites) Label("★", Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 6.dp), size = 10.sp, color = Orbit.Blue)
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val all = progs ?: emptyList()
            val inWin = all.filter { it.stop > winStart && it.start < winEnd }
            LaunchedEffect(want, inWin) {
                val target = want ?: return@LaunchedEffect
                repeat(20) {
                    val rq = reqs[target]
                    if (rq != null && runCatching { rq.requestFocus() }.isSuccess) { want = null; return@LaunchedEffect }
                    delay(25)
                }
                want = null
            }
            fun move(p: Programme, e: androidx.compose.ui.input.key.KeyEvent): Boolean {
                if (e.type != KeyEventType.KeyDown) return false
                return when (e.key) {
                    Key.DirectionRight -> {
                        // lang programma dat voorbij het venster loopt: de tijd per half uur verder schuiven, op hetzelfde programma blijven
                        if (p.stop > winEnd + MINUTE) { if (onShift(1)) want = p.start; return true }
                        val next = all.firstOrNull { it.start > p.start && it.start >= p.stop - MINUTE }
                        if (next != null && onShow(next.start)) want = next.start else onShift(1)
                        true
                    }
                    Key.DirectionLeft -> {
                        // lang programma dat vóór het venster begon: per half uur terug, op hetzelfde programma blijven
                        if (p.start < winStart - MINUTE) { if (onShift(-1)) want = p.start; return true }
                        val prev = all.lastOrNull { it.start < p.start && it.stop <= p.start + MINUTE }
                        when {
                            prev != null && onShow(maxOf(prev.start, prev.stop - STEP)) -> { want = prev.start; true }
                            p.start <= winStart -> { onShift(-1); true }
                            else -> false   // naar de zender links
                        }
                    }
                    else -> false
                }
            }
            if (progs != null && inWin.isEmpty()) {
                FocusCard(onClick = onPlayLive, onFocus = { onFocus(null) }, modifier = Modifier.fillMaxSize()
                    .onPreviewKeyEvent { e -> e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight && onShift(1).let { true } }, focusedScale = 1f) { f ->
                    Label(if (vm.hasEpg(ch)) "Geen programma-informatie" else "Geen gidsinformatie", Modifier.align(Alignment.CenterStart).padding(horizontal = 12.dp), size = Kijk.Caption, color = secondary(f))
                }
            }
            inWin.forEach { p -> key(p.start) {
                val a = maxOf(p.start, winStart); val b = minOf(p.stop, winEnd)
                val x = perMin * ((a - winStart) / MINUTE).toFloat()
                val w = (perMin * ((b - a) / MINUTE).toFloat() - 4.dp).coerceAtLeast(6.dp)
                val live = p.isLive(vm.now)
                val catchup = vm.canCatchup(ch, p)
                val past = p.stop <= vm.now
                // vaste breedte (ORBIT: focus = alleen de cyaan rand); te lange titels worden afgekapt, de volledige staat bovenin
                val shown = w
                FocusCard(
                    onClick = { when { live -> onPlayLive(); catchup -> onCatchup(p); past -> vm.notice = "Dit programma is niet terug te kijken"; overlay -> onPlayLive(); p.start > vm.now -> vm.toggleReminder(ch, p) } },
                    onLongClick = { if (p.start > vm.now) vm.toggleReminder(ch, p) },
                    onFocus = { onFocus(p) },
                    modifier = Modifier.offset(x = x).width(shown).fillMaxHeight()
                        .focusRequester(reqs.getOrPut(p.start) { FocusRequester() })
                        .onPreviewKeyEvent { e -> move(p, e) },
                    current = live, shape = RoundedCornerShape(Orbit.Radius), focusedScale = 1f,
                ) { f ->
                    // wat nog komt (rechts van de LIVE-lijn) een duidelijk lichter blauw vlak; bij focus blijft de focuskleur
                    if (!f && !past) Box(Modifier.matchParentSize().drawBehind {
                        val frac = if (p.start >= vm.tick) 0f else ((vm.tick - a).toFloat() / (b - a).coerceAtLeast(1L)).coerceIn(0f, 1f)
                        if (frac < 1f) drawRect(GUIDE_FUTURE, topLeft = androidx.compose.ui.geometry.Offset(size.width * frac, 0f), size = androidx.compose.ui.geometry.Size(size.width * (1f - frac), size.height))
                    })
                    // lopend programma: lichter vlak (selected) met onderin een rood lijntje voor het al uitgezonden deel
                    if (live) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).drawBehind { drawRect(Orbit.Blue, size = androidx.compose.ui.geometry.Size(size.width * p.progress(vm.tick).coerceIn(0f, 1f), size.height)) })
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (catchup) Label("↺ ", size = Kijk.Caption, color = Orbit.Focus, weight = Kijk.Bold)
                            if (vm.hasReminder(ch, p)) Label("🔔 ", size = Kijk.Caption)
                            Label(p.title, size = Kijk.Caption, weight = Kijk.Semibold, color = if (f) Color.Unspecified else if (past) GUIDE_PAST_TEXT else Color.White, maxLines = 1)
                        }
                        if (shown >= 70.dp) Label(Format.range(p.start, p.stop), size = 10.sp(), color = secondary(f))
                    }
                    // wat al voorbij is (links van de LIVE-lijn) een grijzer waas, ook bij terugkijkbare programma's (overal gelijk)
                    if (p.start < vm.now) Box(Modifier.matchParentSize().drawBehind {
                        val frac = ((vm.tick - a).toFloat() / (b - a).coerceAtLeast(1L)).coerceIn(0f, 1f)
                        if (frac > 0f) drawRect(GUIDE_PAST, size = androidx.compose.ui.geometry.Size(size.width * frac, size.height))
                    })
                }
            } }
        }
    }
}

/** Gids: wat nog komt lichter, wat geweest is donkerder grijs (variant B). */
private val GUIDE_FUTURE = Color(0xFF243B54)
private val GUIDE_PAST = Color(0x990E1216)
private val GUIDE_PAST_TEXT = Color(0xFF8E9AA6)

private fun Int.sp() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)

/**
 * Gids: per hele rij scrollen. Schuift alleen in veelvouden van één rij (rijhoogte + tussenruimte), net genoeg om de
 * gekozen zender helemaal in beeld te krijgen; zo blijft de bovenste rij altijd volledig zichtbaar.
 */
private class RowSnapSpec(private val pitch: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        offset < 0f -> -pitch * kotlin.math.ceil(-offset / pitch - 0.01f)                               // omhoog: hele rijen
        offset + size > containerSize -> pitch * kotlin.math.ceil((offset + size - containerSize) / pitch - 0.01f) // omlaag
        else -> 0f
    }
}
