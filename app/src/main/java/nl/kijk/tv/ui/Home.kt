@file:OptIn(ExperimentalTvMaterial3Api::class)

package nl.kijk.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nl.kijk.tv.AppViewModel
import nl.kijk.tv.Format
import nl.kijk.tv.GROUP_ALL
import nl.kijk.tv.GROUP_ARCH
import nl.kijk.tv.GROUP_FAV
import nl.kijk.tv.GROUP_RECENT
import nl.kijk.tv.Nav
import nl.kijk.tv.Screen
import nl.kijk.tv.data.Channel

private val TABS = listOf("Thuis", "Live", "Gids", "Films", "Series", "Zoeken", "Instellingen")
const val TAB_HOME = 0
const val TAB_LIVE = 1
const val TAB_GUIDE = 2
const val TAB_FILMS = 3
const val TAB_SERIES = 4
const val TAB_SEARCH = 5
const val TAB_SETTINGS = 6
private val KEEP_TABS = setOf(0, 1, 2)   // Thuis, Live, Gids

/** Gedeelde keuze van de zendergroep (Live en Gids gebruiken dezelfde). */
class HomeState(tab: Int) {
    var tab by mutableIntStateOf(tab)
    var group by mutableStateOf(GROUP_ALL)
    var jump by mutableStateOf<Channel?>(null)   // zendernummer ingetypt: gids springt hierheen
    var guideTop by mutableStateOf(0)            // terug naar het menu: gids naar boven
    var backdrop by mutableStateOf<String?>(null) // achtergrondfoto bij Films/Series
    var heroAlpha by androidx.compose.runtime.mutableFloatStateOf(1f)   // Thuis: aarde-hero zichtbaar (vervaagt bij scrollen)
}

fun groupLabel(g: String) = when (g) {
    GROUP_ALL -> "Alle zenders"; GROUP_FAV -> "★ Favorieten"; GROUP_ARCH -> "↺ Terugkijken"; GROUP_RECENT -> "🕘 Laatst bekeken"; else -> g
}

/** Het menu als laag over een zender: Terug sluit hem, een zender kiezen wisselt in de speler. */
class HomeOverlay(val channel: Channel, val onPlay: (List<Channel>, Int) -> Unit, val onClose: () -> Unit, val onBeforeCatchup: (() -> Unit)? = null,
                  val onTab: ((Int) -> Unit)? = null)

/** Over een zender blijft de stream alleen in Live en Gids doorspelen; elders stopt hij (je aanbieder staat maar één stream toe). */
fun keepsLive(tab: Int) = tab == TAB_LIVE || tab == TAB_GUIDE

@Composable
fun HomeScreen(vm: AppViewModel, nav: Nav, overlay: HomeOverlay? = null, visible: Boolean = true) {
    // Kijk opent altijd op Thuis; het menu over een zender opent op het laatst gekozen tabblad (Thuis → Live)
    // onthouden (ook na een film of detailpagina): bij Terug kom je op hetzelfde tabblad en dezelfde groep terug
    val hs = androidx.compose.runtime.saveable.rememberSaveable(saver = androidx.compose.runtime.saveable.Saver<HomeState, List<Any>>(
        save = { listOf(it.tab, it.group) }, restore = { HomeState(it[0] as Int).apply { group = it[1] as String } },
    )) { HomeState(if (overlay == null) TAB_HOME else vm.store.lastTab.coerceIn(0, TABS.lastIndex).takeIf { it != TAB_HOME } ?: TAB_LIVE) }
    val tabFocus = remember { List(TABS.size) { FocusRequester() } }
    // Bewaar de LazyColumn/LazyRow scrollpositie per tab, ook wanneer het scherm uit compositie gaat.
    val tabStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var digits by remember { mutableStateOf("") }
    // over een zender: de gids pakt zelf de selectie (op de huidige zender)
    LaunchedEffect(visible) { if (visible) runCatching { tabFocus[hs.tab].requestFocus() } }
    LaunchedEffect(hs.tab) { overlay?.onTab?.invoke(hs.tab) }
    // prestatiemeter: welk tabblad staat in beeld
    LaunchedEffect(hs.tab, visible) {
        if (visible) nl.kijk.tv.data.PerfMeter.screen = (if (overlay != null) "Menu over zender · " else "") +
            (ORBIT_TABS.getOrNull(hs.tab)?.label ?: if (hs.tab == TAB_SEARCH) "Zoeken" else "Instellingen")
    }
    // na een focus-herstel (vangnet in MainActivity): selectie terug op de menubalk
    LaunchedEffect(nl.kijk.tv.FocusRescue.count) { if (visible && nl.kijk.tv.FocusRescue.count > 0) { kotlinx.coroutines.delay(50); runCatching { tabFocus[hs.tab].requestFocus() } } }
    // menu over een zender: alleen bij het openen pakt de gids de selectie; daarna blijft die op de tabbalk
    var guideGrabsFocus by remember { mutableStateOf(false) }
    fun pick(i: Int) { hs.tab = i; guideGrabsFocus = false; vm.store.lastTab = i }
    LaunchedEffect(digits) {
        if (digits.isEmpty()) return@LaunchedEffect
        delay(if (digits.length >= 4) 300 else 1500)
        val merged = vm.liveList(nl.kijk.tv.GROUP_ALL)
        val mi = merged.indexOfFirst { vm.shownNumber(it).toString() == digits }
        val (chs, idx) = if (mi >= 0) merged to mi else vm.channels to vm.channels.indexOfFirst { it.number.toString() == digits }
        digits = ""
        if (idx < 0) return@LaunchedEffect
        if (hs.tab == TAB_GUIDE) hs.jump = chs[idx] else if (overlay != null) overlay.onPlay(chs, idx) else nav.push(Screen.Live(chs, idx))
    }
    // Terug: eerst naar de tabbalk, dan naar Live, dan vragen of je wilt afsluiten.
    val activity = LocalContext.current as? android.app.Activity
    var tabsFocused by remember { mutableStateOf(false) }
    // tabblad gewisseld vanuit de inhoud (bv. Info in de hero): focus eerst naar de menubalk, nooit achterblijven in een verborgen tabblad
    LaunchedEffect(hs.tab) { if (visible && !tabsFocused) runCatching { tabFocus[hs.tab].requestFocus() } }
    var menuBarPx by remember { mutableStateOf(0) }   // hoogte van de menubalk, voor de achtergrond
    val ctx = LocalContext.current
    // na een herinnering-melding de selectie terugzetten
    var hadReminder by remember { mutableStateOf(false) }
    LaunchedEffect(vm.dueReminder) {
        if (vm.dueReminder != null) hadReminder = true
        else if (hadReminder) { hadReminder = false; if (visible) { delay(100); runCatching { tabFocus[hs.tab].requestFocus() } } }
    }
    BackHandler(enabled = visible) {
        when {
            // eerst altijd terug naar de menubalk, ook als het menu over een zender ligt
            !tabsFocused -> { if (hs.tab == TAB_GUIDE && overlay == null) hs.guideTop++; runCatching { tabFocus[hs.tab].requestFocus() } }
            overlay != null -> overlay.onClose()
            hs.tab != TAB_HOME -> { hs.tab = TAB_HOME; runCatching { tabFocus[TAB_HOME].requestFocus() } }
            else -> nav.confirm("Afsluiten?", "De app wordt helemaal gesloten. De volgende keer start hij opnieuw op.", yes = "Afsluiten") {
                quitApp(activity, vm)
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(if (overlay != null && keepsLive(hs.tab)) Color(0xD9050A10) else Orbit.Background)   // alleen Live/Gids doorzichtig over de zender; elders is de stream gestopt
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || hs.tab >= TAB_SEARCH) return@onPreviewKeyEvent false  // in zoeken/instellingen zijn cijfers tekst
                val d = digitOf(e) ?: return@onPreviewKeyEvent false
                digits = (digits + d).take(5); true
            },
    ) {
        // ORBIT: alle maten in pixels van het 1920×1080-ontwerp, omgerekend naar de echte schermbreedte
        val u = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp / 1920f
        // Thuis: één statische aarde-hero bovenin (ook achter de menubalk); vervaagt zodra je naar beneden scrolt
        if (hs.tab == TAB_HOME) Box(Modifier.fillMaxWidth().height(u * 720f).graphicsLayer { alpha = hs.heroAlpha }) {
            BackdropImage(nl.kijk.tv.R.drawable.orbit_hero, null, Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopEnd)
        }
        // Films/Series: grote achtergrondfoto van het gekozen item
        if (hs.tab == TAB_FILMS || hs.tab == TAB_SERIES) VodBackdrop(hs.backdrop)
        fun askQuit() = nav.confirm("Afsluiten?", "De app wordt helemaal gesloten. De volgende keer start hij opnieuw op.", yes = "Afsluiten") { quitApp(activity, vm) }
        Column(Modifier.fillMaxSize()) {
            // menubalk: logo links, tabbladen, rechts zoeken/instellingen/afsluiten en de klok. Wisselen pas bij OK.
            Row(Modifier.fillMaxWidth().height(u * OrbitNav.BAR_H).padding(start = u * OrbitNav.LOGO_X, end = u * 72f)
                .onFocusChanged { tabsFocused = it.hasFocus }, verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(nl.kijk.tv.R.drawable.orbit_play_mark), null,
                    Modifier.size(u * OrbitNav.LOGO))
                Spacer(Modifier.width(u * 60f))
                // tabbladen krijgen de ruimte die over is; zoeken, instellingen, afsluiten en de klok staan er altijd
                Row(Modifier.weight(1f).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                    ORBIT_TABS.forEachIndexed { i, t ->
                        OrbitNavPill(t.label, t.icon, active = hs.tab == i, u = u, modifier = Modifier.focusRequester(tabFocus[i])) { pick(i) }
                        Spacer(Modifier.width(u * OrbitNav.GAP))
                    }
                }
                val up = vm.update
                if (up != null) { SmallPill("Update ${nl.kijk.tv.Versions.name(up.build)}", selected = true) { vm.installUpdate(ctx) }; Spacer(Modifier.width(u * 18f)) }
                OrbitNavDivider(u)
                OrbitNavPill(null, nl.kijk.tv.R.drawable.orbit_ic_search, active = hs.tab == TAB_SEARCH, u = u, contentDescription = "Zoeken",
                    modifier = Modifier.focusRequester(tabFocus[TAB_SEARCH])) { pick(TAB_SEARCH) }
                Spacer(Modifier.width(u * 14f))
                OrbitNavPill(null, nl.kijk.tv.R.drawable.orbit_ic_settings, active = hs.tab == TAB_SETTINGS, u = u, contentDescription = "Instellingen",
                    modifier = Modifier.focusRequester(tabFocus[TAB_SETTINGS])) { pick(TAB_SETTINGS) }
                Spacer(Modifier.width(u * 14f))
                OrbitNavPill(null, nl.kijk.tv.R.drawable.orbit_ic_exit, active = false, u = u, contentDescription = "Afsluiten") { askQuit() }
                OrbitNavDivider(u)
                val fs = with(androidx.compose.ui.platform.LocalDensity.current) { (u * 34f).toSp() }
                ClockText(vm, size = fs, weight = Kijk.Semibold)
            }
            // Thuis: iets smallere zijmarges, zodat er meer op past
            val side = 28.dp   // op alle tabbladen dezelfde, iets smallere zijmarges als op Thuis
            Column(Modifier.weight(1f).padding(start = side, end = side, bottom = if (hs.tab == TAB_HOME) 6.dp else Kijk.SafeV)) {
            Spacer(Modifier.height(6.dp))
            Box(Modifier.weight(1f)) {
                // Thuis, Live en Gids blijven na het eerste bezoek opgebouwd (onzichtbaar); terugwisselen is dan direct
                val kept = remember { androidx.compose.runtime.mutableStateListOf<Int>() }
                if (hs.tab in KEEP_TABS && hs.tab !in kept) kept.add(hs.tab)
                (kept + hs.tab).distinct().forEach { t -> androidx.compose.runtime.key(t) {
                Box(Modifier.fillMaxSize().keptHidden(t != hs.tab)) {
                tabStateHolder.SaveableStateProvider(t) {
                    FadeIn(t) {
                    when (t) {
                        TAB_HOME -> HomeTab(vm, nav, hs, overlay?.onPlay)
                        TAB_LIVE -> androidx.compose.runtime.CompositionLocalProvider(LocalDarkFocus provides true, LocalPlayingKey provides overlay?.channel?.key) { LiveTab(vm, nav, hs, overlay?.onPlay) }
                        TAB_GUIDE -> androidx.compose.runtime.CompositionLocalProvider(LocalDarkFocus provides true, LocalPlayingKey provides overlay?.channel?.key) { GuideGrid(vm, nav, hs, focusChannel = overlay?.channel, autoFocus = guideGrabsFocus, onPlay = overlay?.onPlay, onBeforeCatchup = overlay?.onBeforeCatchup) }
                        TAB_FILMS -> VodTab(vm, nav, series = false, hs = hs)
                        TAB_SERIES -> VodTab(vm, nav, series = true, hs = hs)
                        TAB_SEARCH -> SearchTab(vm, nav)
                        else -> androidx.compose.runtime.CompositionLocalProvider(LocalDarkFocus provides true) { SettingsTab(vm, nav) }
                    }
                    }
                }
                }
                } }
            }
            }
        }
        NumberOverlay(digits, vm, Modifier.align(Alignment.TopEnd).padding(top = 70.dp, end = Kijk.SafeH))
        // voortgang en meldingen: klein zwevend labeltje linksboven, over alles heen (neemt geen ruimte in)
        MenuStatus(vm.progress, vm.error ?: vm.status, vm.error != null,
            Modifier.align(Alignment.TopStart).padding(top = 6.dp, start = 12.dp)
                .background(Orbit.Scrim, androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 5.dp))
    }
}

@Composable
private fun LiveTab(vm: AppViewModel, nav: Nav, hs: HomeState, onPlay: ((List<Channel>, Int) -> Unit)? = null) {
    if (vm.channels.isEmpty()) { EmptyState(if (vm.progress != null) "Zenders laden…" else "Nog geen zenders", vm.error ?: "Controleer je playlist bij Instellingen."); return }
    val special = listOfNotNull(GROUP_ALL, GROUP_FAV.takeIf { vm.favorites.isNotEmpty() }, GROUP_RECENT.takeIf { vm.recentChannels.isNotEmpty() },
        GROUP_ARCH.takeIf { vm.channels.any { it.archiveDays > 0 } })
    val all = special + vm.groups
    if (hs.group !in all) hs.group = GROUP_ALL
    val list = remember(vm.dataVersion, hs.group, vm.favorites, vm.recentChannels, vm.unlocked, vm.epgMatch) {
        vm.liveList(hs.group)
    }
    Row(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.width(200.dp).fillMaxHeight().dividerRight(), verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            items(all, key = { it }) { g ->
                val locked = vm.isLocked(g) && !vm.unlocked
                SideItem((if (locked) "🔒 " else "") + groupLabel(g), selected = hs.group == g, onFocus = { hs.group = g }) {
                    if (locked) nav.askPin(vm) { vm.unlock(); hs.group = g } else hs.group = g
                }
            }
        }
        Spacer(Modifier.width(20.dp))
        when {
            vm.isLocked(hs.group) && !vm.unlocked -> EmptyState("🔒 Vergrendeld", "Druk op OK op de groep om je pincode in te voeren.")
            list.isEmpty() -> EmptyState("Geen zenders", if (hs.group == GROUP_FAV) "Houd OK ingedrukt op een zender om hem bij je favorieten te zetten." else "")
            else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 10.dp)) {
                itemsIndexed(list, key = { _, ch -> ch.key }) { i, ch ->
                    val play: (List<Channel>) -> Unit = { l -> if (onPlay != null) onPlay(l, i) else nav.push(Screen.Live(l, i)) }
                    ChannelRow(vm, ch, onClick = { play(list) }, onLongClick = { vm.toggleFavorite(ch) })
                }
            }
        }
    }
}

@Composable
fun ChannelRow(vm: AppViewModel, ch: Channel, onClick: () -> Unit, onLongClick: (() -> Unit)? = null, compact: Boolean = false) {
    // Live toont weer één zenderkaart; kwaliteitskeuze blijft beschikbaar in het spelermenu (OK → OK).
    ChannelRowCard(vm, ch, onClick, onLongClick, compact, Modifier.fillMaxWidth(), showQuality = true)
}

@Composable
private fun ChannelRowCard(vm: AppViewModel, ch: Channel, onClick: () -> Unit, onLongClick: (() -> Unit)?, compact: Boolean, modifier: Modifier, showQuality: Boolean) {
    val nn = vm.nowNext(ch)
    val cur = nn.firstOrNull()?.takeIf { it.isLive(vm.now) }
    val next = if (cur != null) nn.getOrNull(1) else nn.firstOrNull()
    // de zender die nu speelt: vaste blauwe tint + rand (ORBIT "actief"), ook als de selectie elders staat
    val playing = ch.key == LocalPlayingKey.current
    FocusCard(onClick = onClick, onLongClick = onLongClick, modifier = modifier, darkFocus = true, selected = playing) { _ ->
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!compact) Label(vm.shownNumber(ch).toString(), Modifier.width(40.dp), color = Kijk.Secondary)
                // groot logo zonder grijs vak (zoals in de gids)
                ChannelLogo(ch.logo, ch.name, Modifier.size(width = 104.dp, height = 46.dp), plate = false)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(shortName(ch.name), Modifier.weight(1f, fill = false), size = Kijk.Headline, weight = Kijk.Semibold)
                        if (showQuality) vm.variantLabel(ch).takeIf { it.isNotEmpty() }?.let { Label("  · $it", size = Kijk.Caption, color = Kijk.Secondary) }
                        if (vm.archiveDaysOf(ch) > 0) Label("  ↺", color = Kijk.Accent, weight = Kijk.Bold)
                    }
                    if (cur != null) {
                        Label(cur.title, color = Orbit.Text)
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // voortgang van wat nu speelt: rood, zoals in de gids
                            LiveProgress({ cur.progress(vm.tick) }, Modifier.width(120.dp), height = 3.dp)
                            Spacer(Modifier.width(8.dp))
                            TickLabel(vm, { Format.minutesLeft(cur.stop, it) }, size = Kijk.Caption)
                        }
                    } else Label(if (vm.hasEpg(ch)) "Nu geen programma-informatie" else "Geen gidsinformatie", size = Kijk.Caption, color = Kijk.Secondary)
                }
                if (!compact && next != null) {
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.width(210.dp)) {
                        Label("Straks · ${Format.time(next.start)}", size = Kijk.Caption, color = Kijk.Secondary)
                        Label(next.title, color = Kijk.Secondary)
                    }
                }
            }
            // favoriet: sterretje rechtsboven in de hoek
            if (ch.key in vm.favorites) Label("★", Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 8.dp), size = 11.sp, color = Orbit.Blue)
        }
    }
}

/** Kijk echt afsluiten: scherm dicht, uit de recente apps, en het proces stoppen (geen stream of server meer op de achtergrond). */
fun quitApp(activity: android.app.Activity?, vm: nl.kijk.tv.AppViewModel) {
    activity ?: return
    if (vm.quitting) return
    vm.quitting = true   // eerst alles uit beeld (en uit de luidspreker): alleen nog "Tot ziens"
    kotlinx.coroutines.MainScope().launch {
        val t0 = System.currentTimeMillis()
        // ondertussen nog wegschrijven naar GitHub, maar nooit lang
        kotlinx.coroutines.withTimeoutOrNull(2_500) { vm.githubFlush() }
        delay((1_300 - (System.currentTimeMillis() - t0)).coerceAtLeast(0))
        activity.finishAndRemoveTask()
        @Suppress("DEPRECATION") activity.overridePendingTransition(0, 0)   // zonder animatie weg
        delay(300)
        android.os.Process.killProcess(android.os.Process.myPid())
    }
}

/** Afscheid bij het afsluiten. */
@Composable
fun GoodbyeScreen() {
    Box(Modifier.fillMaxSize().background(Orbit.Background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(nl.kijk.tv.R.drawable.orbit_play_mark), null,
                Modifier.size(120.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            Spacer(Modifier.height(18.dp))
            Label("Tot ziens", size = Kijk.LargeTitle, color = Orbit.Text)
        }
    }
}

