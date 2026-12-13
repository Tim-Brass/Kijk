@file:OptIn(ExperimentalTvMaterial3Api::class)

package nl.kijk.tv.ui

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.kijk.tv.AppViewModel
import nl.kijk.tv.BuildConfig
import nl.kijk.tv.Format
import nl.kijk.tv.Nav
import nl.kijk.tv.Screen
import nl.kijk.tv.data.Channel
import nl.kijk.tv.data.EpgHit
import nl.kijk.tv.data.Playable
import nl.kijk.tv.data.Store
import nl.kijk.tv.data.SubResult
import nl.kijk.tv.data.SubsQuery
import nl.kijk.tv.data.VodCategory
import nl.kijk.tv.phone.PhoneServer

private val PL_POLICIES = listOf("start" to "Bij elke start", "daily" to "1× per dag", "weekly" to "1× per week", "manual" to "Alleen handmatig")
private val EPG_POLICIES = listOf("start" to "Bij elke start", "twice" to "2× per dag", "daily" to "1× per dag", "manual" to "Alleen handmatig")
private val SUB_LANGS = listOf("nl" to "Nederlands", "en" to "Engels", "auto" to "Automatisch (nl, dan en)", "off" to "Uit")
private val SUB_SIZES = listOf("Klein", "Normaal", "Groot", "Extra groot")
private val SUB_BGS = listOf("Omlijnd", "Zwarte balk", "Half doorzichtig")
private val OFFSETS = listOf(0, 30, 60, 90, 120, -120, -90, -60, -30)

private fun <T> next(list: List<T>, cur: T) = list[(list.indexOf(cur) + 1).mod(list.size)]

/** Gratis Nederlandse XMLTV-gids (epgshare01), als aanvulling op de eigen gids. */
const val EPGSHARE_NL = "https://epgshare01.online/epgshare01/epg_ripper_NL1.xml.gz"

private val SETTING_CATS = listOf(
    "Bron en playlist", "Zenders en gids", "Films en series", "Ondertitels en geluid",
    "Kinderslot", "Synchroniseren", "Kijkgeschiedenis", "Huis (Homey)", "Sport", "Meldingen", "Over de app",
)

/** Instellingen: links de categorieën, rechts wat erbij hoort (zoals op een Apple TV). */
@Composable
fun SettingsTab(vm: AppViewModel, nav: Nav) {
    val s = vm.store
    var tick by remember { mutableStateOf(0) }   // forceert opnieuw tekenen na een wijziging in Store
    fun changed() { tick++ }
    var cat by rememberSaveable { mutableStateOf(0) }
    // categorie pas wisselen als je even stilstaat: snel langs de lijst bewegen bouwt niet elke categorie op
    var pending by remember { mutableStateOf(cat) }
    LaunchedEffect(pending) { if (pending != cat) { delay(140); cat = pending } }
    // zware tellingen buiten de UI-thread, één keer per wijziging
    val epgStats by androidx.compose.runtime.produceState<String?>(null, vm.epgBusy, vm.dataVersion, tick) {
        value = runCatching { withContext(Dispatchers.IO) { vm.epgStatsText() } }.getOrNull() ?: ""
    }
    // netwerkadres opvragen is traag (alle netwerkkaarten langs): op de achtergrond
    val address by androidx.compose.runtime.produceState<String?>(null, tick) {
        value = runCatching { withContext(Dispatchers.IO) { PhoneServer.address() } }.getOrNull() ?: "-"
    }
    val counts by androidx.compose.runtime.produceState<Pair<Int, Int>?>(null, vm.dataVersion, vm.favorites, tick) {
        value = runCatching { withContext(Dispatchers.Default) { vm.guideCounts() } }.getOrNull()
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        // ---- categorieën
        LazyColumn(Modifier.width(240.dp).fillMaxHeight().dividerRight(), verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            items(SETTING_CATS.size) { i ->
                SideItem(SETTING_CATS[i], selected = pending == i, onFocus = { pending = i }) { pending = i; cat = i }
            }
        }
        Spacer(Modifier.width(36.dp))
        // ---- instellingen van de gekozen categorie
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            item { Label(SETTING_CATS[cat], Modifier.padding(start = 4.dp, bottom = 8.dp), size = Kijk.Title, weight = Kijk.Bold) }
            when (cat) {
                0 -> {
                    item { tick.hashCode(); SettingRow("Instellen via telefoon of laptop", when (val a = address) { null -> "…"; "-" -> "Niet beschikbaar (geen netwerk)"; else -> "$a · code ${PhoneServer.code}" }) { nav.push(Screen.Setup) } }
                    item { tick.hashCode(); SettingRow("Playlist", s.playlistUrl.let { u -> nl.kijk.tv.data.Xtream.fromPlaylistUrl(u)?.let { "Xtream · ${it.host}" } ?: u.take(60) }) { nav.push(Screen.Setup) } }
                    item { tick.hashCode(); SettingRow("Gids-link", s.epgUrl.ifBlank { "Uit de playlist" }.take(80)) { nav.push(Screen.Setup) } }
                    item {
                        tick.hashCode()
                        val x = s.epgExtraUrl
                        SettingRow("Extra gids-link", when {
                            x.isBlank() -> "Uit · OK = gratis Nederlandse gids (epgshare01) gebruiken om ontbrekende zenders aan te vullen"
                            x == EPGSHARE_NL -> "Aan (epgshare01 NL) · " + (if (vm.epgBusy) "bezig…" else vm.epgExtraText()) + " · OK = uit"
                            else -> "Aan (eigen link) · " + (if (vm.epgBusy) "bezig…" else vm.epgExtraText()) + " · OK = uit"
                        }) { s.epgExtraUrl = if (x.isBlank()) EPGSHARE_NL else ""; changed(); vm.refreshEpg() }
                    }
                    item { tick.hashCode(); SettingRow("Streamformaat (alleen deze tv)", if (s.liveHls) "In stukjes (HLS): stabieler als je aanbieder het heeft; werkt het niet, dan valt hij terug" else "Doorlopend: zoals altijd") { s.liveHls = !s.liveHls; changed() } }
                    item { tick.hashCode(); SettingRow("Playlist vernieuwen", PL_POLICIES.first { it.first == s.refreshPlaylist }.second) { s.refreshPlaylist = next(PL_POLICIES.map { it.first }, s.refreshPlaylist); changed() } }
                    item { tick.hashCode(); SettingRow("Gids vernieuwen", EPG_POLICIES.firstOrNull { it.first == s.refreshEpg }?.second ?: "") { s.refreshEpg = next(EPG_POLICIES.map { it.first }, s.refreshEpg); changed() } }
                    item { tick.hashCode(); SettingRow("Playlist nu vernieuwen", if (s.playlistUpdated > 0) "Bijgewerkt ${Format.dayTime(s.playlistUpdated)}" else "") { vm.load(forcePlaylist = true) } }
                    item { tick.hashCode(); SettingRow("Gids nu bijwerken", if (vm.epgBusy) "Bezig…" else epgStats ?: "…") { vm.refreshEpg() } }
                    item { SettingRow("Laadtijden laatste keer", vm.loadTimes.ifBlank { "Nog niet gemeten: zie na de volgende download of gidsupdate" }) { } }
                }
                1 -> {
                    item { tick.hashCode(); SettingRow("Zendergroepen", "${vm.groups.size} van ${vm.allGroups.size} zichtbaar") { nav.push(Screen.Groups("live")) } }
                    item { tick.hashCode(); SettingRow("Verzorgde zenderlogo's", if (vm.store.niceLogos) "Aan · vaste set logo's in één stijl (OK = uit)" else "Uit · logo's van de aanbieder (OK = aan)") {
                        vm.store.niceLogos = !vm.store.niceLogos; nl.kijk.tv.data.TvLogos.enabled = vm.store.niceLogos; changed() } }
                    item { tick.hashCode(); val noEpg = counts?.first?.toString() ?: "…"
                        SettingRow("Gids: zenders zonder gidsinformatie verbergen", if (s.guideHideNoEpg) "Aan · $noEpg zenders verborgen (favorieten blijven) · OK = uit" else "Uit · OK = aan") {
                            s.guideHideNoEpg = !s.guideHideNoEpg; vm.bumpData(); changed() } }
                    item { tick.hashCode(); val merged = counts?.second?.toString() ?: "…"
                        SettingRow("Dubbele zenders samenvoegen (Gids en Live)", if (s.guideMerge) "Aan · $merged dubbele verborgen; kwaliteit kies je met pijl rechts in Live of in de speler · OK = uit" else "Uit · OK = aan") {
                            s.guideMerge = !s.guideMerge; vm.bumpData(); changed() } }
                    item { tick.hashCode(); SettingRow("Zendernamen opschonen", if (s.cleanNames) "Aan · \"NL: NPO 1 FHD\" wordt \"NPO 1\" · OK = uit" else "Uit · OK = aan") {
                        s.cleanNames = !s.cleanNames; nl.kijk.tv.data.ChannelNames.enabled = s.cleanNames; vm.bumpData(); changed() } }
                    item { tick.hashCode(); SettingRow("Gids koppelen per zender", "${s.epgLinks.size} handmatig gekoppeld") { nav.push(Screen.EpgChannels) } }
                    item { tick.hashCode(); SettingRow("Tijdverschuiving gids", if (vm.epgOffsetMinutes == 0) "Geen" else "%+d min".format(vm.epgOffsetMinutes)) { vm.setEpgOffset(next(OFFSETS, vm.epgOffsetMinutes)) } }
                }
                2 -> {
                    item { tick.hashCode(); SettingRow("Filmcategorieën", if (vm.hiddenMovieCats.isEmpty()) "Alles zichtbaar" else "${vm.hiddenMovieCats.size} verborgen") { nav.push(Screen.Groups("movie")) } }
                    item { tick.hashCode(); SettingRow("Seriecategorieën", if (vm.hiddenShowCats.isEmpty()) "Alles zichtbaar" else "${vm.hiddenShowCats.size} verborgen") { nav.push(Screen.Groups("show")) } }
                }
                3 -> {
                    val st = vm.subStyle
                    item { tick.hashCode(); SettingRow("Taal", SUB_LANGS.first { it.first == st.language }.second) { vm.updateSubStyle(st.copy(language = next(SUB_LANGS.map { it.first }, st.language))) } }
                    item { tick.hashCode(); SettingRow("Grootte", SUB_SIZES[st.size]) { vm.updateSubStyle(st.copy(size = (st.size + 1) % 4)) } }
                    item { tick.hashCode(); SettingRow("Achtergrond", SUB_BGS[st.background]) { vm.updateSubStyle(st.copy(background = (st.background + 1) % 3)) } }
                    item { tick.hashCode(); SettingRow("Positie", if (st.position == 1) "Hoger" else "Laag") { vm.updateSubStyle(st.copy(position = 1 - st.position)) } }
                    item { tick.hashCode(); SettingRow("Automatisch zoeken bij OpenSubtitles", if (s.autoSubs) "Aan, als de film geen eigen ondertitels heeft" else "Uit") { s.autoSubs = !s.autoSubs; changed() } }
                    item { tick.hashCode(); SettingRow("OpenSubtitles-account", if (vm.subs.configured) "Ingesteld" + (if (s.osUser.isNotBlank()) " · ${s.osUser}" else "") else "Niet ingesteld") { nav.push(Screen.OsConfig) } }
                    item { tick.hashCode(); SettingRow("Dolby- en DTS-geluid omzetten", if (s.softAudio) "Aan: de app zet het om, werkt altijd" else "Uit: doorgeven aan tv of soundbar") { s.softAudio = !s.softAudio; changed() } }
                }
                4 -> {
                    item { tick.hashCode(); SettingRow("Kinderslot op volwassen groepen", if (vm.lockOn) "Aan" else "Uit") {
                        if (vm.lockOn) nav.askPin(vm, sub = "Voer je pincode in om het kinderslot uit te zetten.") { vm.setLock(false) } else vm.setLock(true)
                    } }
                    item { tick.hashCode(); SettingRow("Pincode wijzigen", if (s.pinHash.isEmpty()) "Standaard (0000)" else "Eigen code") {
                        nav.askPin(vm, "Huidige pincode", "Voer je huidige pincode in.") {
                            nav.push(Screen.Pin("Nieuwe pincode", "Kies 4 cijfers.", { true }) { code ->
                                nav.pop()
                                if (code != null) nav.push(Screen.Pin("Herhaal pincode", "Voer de nieuwe code nog een keer in.", { it == code }) { c2 ->
                                    nav.pop(); if (c2 != null) { s.pinHash = Store.hashPin(c2); changed() }
                                })
                            })
                        }
                    } }
                    if (vm.unlocked) item { tick.hashCode(); SettingRow("Opnieuw vergrendelen", "Nu ontgrendeld") { vm.relock() } }
                }
                5 -> {
                    item {
                        vm.githubVersion.hashCode()
                        val gh = vm.github
                        SettingRow("Synchroniseren via GitHub",
                            if (gh.connected) "Ingelogd als ${gh.login}" + (if (gh.lastSync > 0) " · bijgewerkt ${Format.time(gh.lastSync)}" else "") + (vm.githubStatus?.takeIf { it.startsWith("Fout") }?.let { " · $it" } ?: "")
                            else "Favorieten, voortgang en instellingen delen met je andere tv's") { nav.push(Screen.GitHub) }
                    }
                    if (vm.github.connected) item { vm.githubVersion.hashCode(); SettingRow("Nu synchroniseren", vm.githubStatus ?: "Gaat vanzelf bij openen en verlaten van Kijk") { vm.githubSyncNow() } }
                    if (vm.sync.paired) item { vm.peersVersion.hashCode(); SettingRow("Oude wifi-koppeling verwijderen", "Niet meer nodig nu GitHub het delen doet") {
                        nav.confirm("Wifi-koppeling verwijderen?", "Synchroniseren via GitHub blijft gewoon werken.", yes = "Verwijderen") { vm.unpair() }
                    } }
                }
                6 -> {
                    listOf("live" to "Laatst bekeken zenders wissen", "movie" to "Films: voortgang wissen", "show" to "Series: voortgang wissen", "all" to "Alles wissen").forEach { (k, t) ->
                        item { tick.hashCode(); SettingRow(t, "") { nav.confirm(t, "Dit kan niet ongedaan worden gemaakt.") { vm.clearHistory(k); changed() } } }
                    }
                }
                7 -> {
                    item { tick.hashCode()
                        SettingRow("Homey", when {
                            !vm.github.connected -> "Deze tv is niet met GitHub verbonden (zie Synchroniseren). Daar komt de sleutel vandaan."
                            !vm.homeyReady -> "Geen sleutel gevonden. " + vm.github.keysStatus.ifEmpty { "kijk-sleutels.json nog niet gelezen." } + " · OK = opnieuw ophalen"
                            vm.hyError != null -> "Niet bereikbaar: ${vm.hyError}"
                            vm.hyDevices.isEmpty() -> "Zoeken… (OK om opnieuw te proberen)"
                            else -> "Verbonden · ${vm.hyDevices.size} apparaten · ${vm.homey.base.removePrefix("http://")}"
                        }) { if (vm.homeyReady) { vm.homey.forgetFailure(); vm.refreshHomey(force = true, meta = true) } else vm.githubSyncNow() }
                    }
                    fun pick(t: String, slot: String, cur: String?) {
                        item { SettingRow(t, (if (vm.hyChoice(slot).isEmpty()) "Automatisch: " else "") + (cur ?: "niets gevonden")) { nav.push(Screen.HomeyPick(slot)) } }
                    }
                    pick("Thermostaat", "thermo", vm.hyThermostat?.name)
                    pick("Airco 1", "airco1", vm.hyAirco1?.name)
                    pick("Airco 2", "airco2", vm.hyAirco2?.name)
                    pick("Flow: terug naar programma", "resume", vm.hyResume?.name)
                    pick("Afval-app", "afval", vm.hyAfval?.name)
                    pick("Deurbel", "bell", vm.hyBell?.name)
                    pick("Flow: nieuwe snapshot", "snap", vm.hySnapFlow?.name)
                    item { tick.hashCode(); val o = vm.hyOffset
                        SettingRow("Temperatuur-offset (thermostaat)", (if (o > 0) "+" else "") + String.format(java.util.Locale("nl"), "%.1f°", o) + " · alleen wat de tv toont; OK = volgende stap") { vm.hyNextOffset(); changed() } }
                    item { SettingRow("Ruimtes verbergen", vm.hyHidden.joinToString(", ").ifEmpty { "Geen" }) { nav.push(Screen.HomeyPick("hide")) } }
                    item { SettingRow("Melding bij aanbellen", "Homey-flow: Als er wordt aangebeld → HTTP GET http://${address?.takeIf { it != "-" } ?: "<tv>:8080"}/homey/deurbel") { } }
                }
                8 -> {
                    item { Label("Jeugdvoetbal", Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp), size = Kijk.Caption, weight = Kijk.Semibold, color = Kijk.Secondary) }
                    item {
                        var teams by remember { mutableStateOf(vm.store.jeugdTeams) }
                        Field("Teams (met komma's ertussen; JO9-1 en O9-1 mag allebei)", teams,
                            { teams = it; vm.store.jeugdTeams = it }, placeholder = nl.kijk.tv.data.Jeugd.DEFAULT_TEAMS, onDone = { vm.syncYouth(force = true) })
                    }
                    item {
                        var url by remember { mutableStateOf(vm.store.jeugdUrl) }
                        Field("Programmapagina van de club", url, { url = it; vm.store.jeugdUrl = it },
                            placeholder = nl.kijk.tv.data.Jeugd.DEFAULT_URL, keyboard = androidx.compose.ui.text.input.KeyboardType.Uri, onDone = { vm.syncYouth(force = true) })
                    }
                    item {
                        val y = vm.youth
                        val info = when {
                            vm.youthBusy -> "Bezig met bijwerken…"
                            y == null -> "Nog niet bijgewerkt · OK = nu bijwerken"
                            else -> "${y.matches.size} wedstrijden van jouw teams" + (y.synced.takeIf { it > 0 }?.let { " · bijgewerkt " + Format.time(it) } ?: "") +
                                (y.error?.let { " · ✕ $it" } ?: "") + " · OK = nu bijwerken"
                        }
                        SettingRow("Jeugdvoetbal bijwerken", info) { vm.syncYouth(force = true) }
                    }
                    item { Label("Tv-zenders voor sport", Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp), size = Kijk.Caption, weight = Kijk.Semibold, color = Kijk.Secondary) }
                    item { tick.hashCode(); SettingRow("Zender voor Formule 1", vm.store.sportF1Channel.let { k -> vm.allChannels.firstOrNull { it.key == k }?.name?.let { shortName(it) } ?: "Geen: alleen zoeken in de gids" }) { nav.push(Screen.SportChannel(false)) } }
                    item { tick.hashCode(); SettingRow("Zender voor voetbal (PSV en Oranje)", vm.store.sportFootballChannel.let { k -> vm.allChannels.firstOrNull { it.key == k }?.name?.let { shortName(it) } ?: "Geen: alleen zoeken in de gids" }) { nav.push(Screen.SportChannel(true)) } }
                }
                9 -> {
                    fun onOff(on: Boolean, what: String) = (if (on) "Aan" else "Uit") + " · $what"
                    fun toggle(title: String, on: Boolean, what: String, test: (() -> Unit)? = null, set: (Boolean) -> Unit) =
                        item { tick.hashCode(); SettingRow(title, onOff(on, what) + (if (test != null) " · lang indrukken = testen" else ""), onLongClick = test) { set(!on); changed() } }
                    fun header(t: String) = item { Label(t, Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp), size = Kijk.Caption, weight = Kijk.Semibold, color = Kijk.Secondary) }

                    header("Sport")
                    toggle("Goal PSV", s.alertGoalPsv, "melding rechtsboven, ook bij een tegengoal") { s.alertGoalPsv = it }
                    toggle("Goal Oranje", s.alertGoalOranje, "melding rechtsboven, ook bij een tegengoal") { s.alertGoalOranje = it }
                    toggle("Start F1-sessie", s.alertF1, "melding rechtsboven bij training, kwalificatie, sprint en race") { s.alertF1 = it }

                    val philips = vm.ambiPaired || android.os.Build.MANUFACTURER.lowercase().let { "philips" in it || "tpv" in it } ||
                        android.os.Build.BRAND.lowercase().contains("philips")
                    if (philips) {
                        header("Ambilight")
                        item { tick.hashCode(); vm.ambiStatus.hashCode(); SettingRow("Koppeling met de tv",
                            vm.ambiStatus?.takeIf { it.startsWith("✕") || !vm.ambiPaired } ?: if (vm.ambiPaired) "Gekoppeld · OK = ontkoppelen" else "Niet gekoppeld · OK = koppelen") {
                            if (vm.ambiPaired) vm.ambiUnpair()
                            else vm.ambiPairStart {
                                nav.push(Screen.Pin("Pincode van de tv", "Voer de 4 cijfers in die de tv nu in beeld toont.", { true }) { pin ->
                                    nav.pop(); if (pin != null) vm.ambiPairFinish(pin)
                                })
                            }
                        } }
                        if (vm.ambiPaired) {
                            toggle("Bij een goal van PSV", s.ambiPsv, "rood-wit knipperen", { vm.ambiFlash(nl.kijk.tv.data.Ambilight.PSV) }) { s.ambiPsv = it }
                            toggle("Bij een goal van Oranje", s.ambiOranje, "draaiende vlag oranje-rood-wit-blauw", { vm.ambiOranje() }) { s.ambiOranje = it }
                            toggle("Bij de start van F1", s.ambiF1, "rood lichtje rijdt rond de tv", { vm.ambiF1() }) { s.ambiF1 = it }
                        }
                    }

                    header("Nood")
                    toggle("NL-Alert", s.alertNl, "rode balk bij een NL-Alert voor de omgeving Nuenen") { s.alertNl = it }
                    toggle("AMBER Alert", s.alertAmber, "rode balk bij een landelijke AMBER Alert") { s.alertAmber = it }

                    header("Thuis")
                    toggle("Deurbel in beeld", s.alertBell, "beeld van de deurbel als er wordt aangebeld") { s.alertBell = it }
                }
                else -> {
                    item {
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        SettingRow("App bijwerken", vm.updateStatus ?: "Versie ${BuildConfig.VERSION_NAME} · OK om te controleren op een nieuwe versie") {
                            if (vm.update != null) vm.installUpdate(ctx) else vm.checkUpdate(manual = true)
                        }
                    }
                    item { SettingRow("Testversies ontvangen (alleen deze tv)", if (vm.betaUpdates) "Aan · je krijgt ook proefversies · OK = uit" else "Uit · alleen gewone versies · OK = aan") { vm.setBeta(!vm.betaUpdates) } }
                    item {
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        val on = nl.kijk.tv.data.PerfMeter.enabled
                        val url = address?.takeIf { it != "-" }?.let { "$it/perf?code=${PhoneServer.code}" } ?: "/perf"
                        SettingRow("Prestatiemeting (alleen deze tv)", if (on) "Aan · uitkomst op je telefoon of laptop: $url · OK = uit" else "Uit · meet waar de app hapert · OK = aan") {
                            nl.kijk.tv.data.PerfMeter.setEnabled(ctx, !on)
                        }
                    }
                    item { tick.hashCode(); SettingRow("App", "Versie ${BuildConfig.VERSION_NAME} · ${vm.allChannels.size} zenders") { } }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- groepen en categorieën

@Composable
fun GroupsScreen(vm: AppViewModel, nav: Nav, kind: String) {
    BackHandler { nav.pop() }
    var cats by remember { mutableStateOf<List<VodCategory>?>(null) }
    var q by remember { mutableStateOf("") }
    LaunchedEffect(kind) {
        cats = when (kind) {
            "live" -> vm.allGroups.map { VodCategory(it, it) }
            "movie" -> try { vm.movieCategories() } catch (_: Exception) { emptyList() }
            else -> try { vm.showCategories() } catch (_: Exception) { emptyList() }
        }
    }
    val hidden = when (kind) { "live" -> vm.hidden; "movie" -> vm.hiddenMovieCats; else -> vm.hiddenShowCats }
    fun set(v: Set<String>) = when (kind) { "live" -> vm.updateHiddenGroups(v); "movie" -> vm.updateHiddenMovieCats(v); else -> vm.updateHiddenShowCats(v) }
    val title = when (kind) { "live" -> "Zendergroepen"; "movie" -> "Filmcategorieën"; else -> "Seriecategorieën" }
    val all = cats ?: emptyList()
    val shown = all.filter { q.isBlank() || q.trim().lowercase() in it.name.lowercase() }

    Column(Modifier.fillMaxSize().background(Kijk.Background).padding(horizontal = Kijk.SafeH + 40.dp, vertical = Kijk.SafeV)) {
        Label(title, size = Kijk.LargeTitle, weight = Kijk.Bold)
        Label("${all.count { it.id !in hidden }} van ${all.size} zichtbaar. Verborgen groepen verdwijnen uit Live, de gids en het zoeken.", size = Kijk.Caption, color = Kijk.Secondary)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("", q, { q = it }, placeholder = "Zoeken…", modifier = Modifier.width(360.dp), last = true)
            PillButton("Alles aan") { set(hidden - shown.map { it.id }.toSet()) }
            PillButton("Alles uit") { set(hidden + shown.map { it.id }) }
        }
        if (cats == null) { EmptyState("Laden…"); return@Column }
        val perGroup = remember(vm.allChannels) { vm.allChannels.groupingBy { it.group }.eachCount() }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            items(shown) { c ->
                val on = c.id !in hidden
                FocusCard(onClick = { set(if (on) hidden + c.id else hidden - c.id) }, modifier = Modifier.fillMaxWidth(), focusedScale = 1.01f) { f ->
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label(if (on) "☑" else "☐", Modifier.width(32.dp), size = Kijk.Headline, color = if (on) Orbit.Blue else secondary(f))
                        Label((if (vm.isLocked(c.name)) "🔒 " else "") + c.name, Modifier.weight(1f), weight = Kijk.Medium)
                        if (kind == "live") Label("${perGroup[c.id] ?: 0} zenders", size = Kijk.Caption, color = secondary(f))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- gids koppelen

@Composable
fun EpgChannelsScreen(vm: AppViewModel, nav: Nav) {
    var q by remember { mutableStateOf("") }
    var onlyMissing by remember { mutableStateOf(false) }
    val links = vm.store.epgLinks
    val shown = remember(q, onlyMissing, vm.dataVersion, vm.epgMatch) {
        vm.channels.filter { (q.isBlank() || q.trim().lowercase() in it.name.lowercase()) && (!onlyMissing || it.key !in vm.epgMatch) }.take(400)
    }
    Column(Modifier.fillMaxSize().background(Kijk.Background).padding(horizontal = Kijk.SafeH + 40.dp, vertical = Kijk.SafeV)) {
        Label("Gids koppelen", size = Kijk.LargeTitle, weight = Kijk.Bold)
        Label("Kies een zender om zelf de juiste gids te kiezen. Onder elke zender: de echte naam uit je playlist en met welke zenders hij is samengevoegd (▶ = speelt bij OK).", size = Kijk.Caption, color = Kijk.Secondary, maxLines = 2)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("", q, { q = it }, placeholder = "Zender zoeken…", modifier = Modifier.width(360.dp), last = true)
            PillButton("Alleen zonder gids", selected = onlyMissing) { onlyMissing = !onlyMissing }
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            items(shown) { ch ->
                FocusCard(onClick = { nav.push(Screen.EpgLink(ch)) }, modifier = Modifier.fillMaxWidth(), focusedScale = 1.01f) { f ->
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ChannelLogo(ch.logo, ch.name, Modifier.size(52.dp, 32.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Label(shortName(ch.name) + vm.variantLabel(ch).let { if (it.isEmpty()) "" else " · $it" }, weight = Kijk.Medium)
                            // diagnose: echte naam uit de playlist en met welke zenders hij is samengevoegd (▶ = speelt bij OK)
                            Label("${ch.number} · ${ch.name}", size = Kijk.Caption, color = secondary(f), maxLines = 1)
                            Label(vm.variantInfo(ch), size = Kijk.Caption, color = secondary(f), maxLines = 2)
                        }
                        val cid = vm.epgMatch[ch.key]
                        Label(when { links[ch.name] == "" -> "✎ geen gids"; links.containsKey(ch.name) -> "✎ $cid"; cid != null -> "✓ $cid"; else -> "Geen gids" }, Modifier.width(300.dp), size = Kijk.Caption,
                            color = if (cid == null) Kijk.Live else secondary(f))
                    }
                }
            }
        }
    }
}

@Composable
fun EpgLinkScreen(vm: AppViewModel, nav: Nav, channel: Channel) {
    var q by remember { mutableStateOf(shortName(channel.name).replace(Regex("""\b(4K|UHD|FHD|HD|SD|HEVC)\b""", RegexOption.IGNORE_CASE), "").trim()) }
    var hits by remember { mutableStateOf<List<EpgHit>?>(null) }
    LaunchedEffect(q) { delay(350); hits = if (q.trim().length < 2) emptyList() else vm.epgSearch(q) }
    val linked = vm.store.epgLinks[channel.name]
    Column(Modifier.fillMaxSize().background(Kijk.Background).padding(horizontal = Kijk.SafeH + 40.dp, vertical = Kijk.SafeV)) {
        Label("Gids voor ${channel.name}", size = Kijk.LargeTitle, weight = Kijk.Bold)
        Label(if (linked == "") "Nu gekoppeld: geen gids (handmatig)" else "Nu gekoppeld: ${vm.epgMatch[channel.key] ?: "niets"}${if (linked != null) " (handmatig)" else " (automatisch)"}", size = Kijk.Caption, color = Kijk.Secondary)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("", q, { q = it }, placeholder = "Gidsnaam zoeken…", modifier = Modifier.width(360.dp), last = true)
            if (linked != null) PillButton("Weer automatisch") { vm.linkEpg(channel.name, null); nav.pop() }
            if (linked != "") PillButton("Geen gids") { vm.linkEpg(channel.name, ""); nav.pop() }
        }
        val h = hits
        when {
            h == null -> EmptyState("Zoeken…")
            h.isEmpty() -> EmptyState("Niet in je gids gevonden", "Probeer een deel van de naam. Staat de zender er ook dan niet tussen, dan zit hij niet in je gidsbestand.")
            else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                items(h) { hit ->
                    FocusCard(onClick = { vm.linkEpg(channel.name, hit.cid); nav.pop() }, modifier = Modifier.fillMaxWidth(), focusedScale = 1.01f) { f ->
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 9.dp)) {
                            Row {
                                Label(hit.names.firstOrNull() ?: hit.cid, Modifier.weight(1f), size = Kijk.Headline, weight = Kijk.Semibold)
                                Label("${hit.count} programma's", size = Kijk.Caption, color = secondary(f))
                            }
                            Label("${hit.cid}${if (hit.names.size > 1) " · " + hit.names.drop(1).joinToString(", ") else ""}", size = Kijk.Caption, color = secondary(f))
                            hit.now?.let { Label("Nu: $it", size = Kijk.Caption, color = secondary(f)) }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- OpenSubtitles

@Composable
fun OsConfigScreen(vm: AppViewModel, nav: Nav) {
    val s = vm.store
    var key by remember { mutableStateOf(s.osKey) }
    var user by remember { mutableStateOf(s.osUser) }
    var pass by remember { mutableStateOf(s.osPass) }
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun save() { s.osKey = key.trim().replace(Regex("""\s"""), ""); s.osUser = user.trim(); s.osPass = pass }
    Column(Modifier.fillMaxSize().background(Kijk.Background).padding(horizontal = Kijk.SafeH + 120.dp, vertical = Kijk.SafeV + 10.dp)) {
        Label("OpenSubtitles", size = Kijk.LargeTitle, weight = Kijk.Bold)
        Label("Lange sleutels typ je makkelijker via je telefoon: Instellingen › Instellen via telefoon (${PhoneServer.address() ?: "geen netwerk"}).", size = Kijk.Caption, color = Kijk.Secondary, maxLines = 2)
        Spacer(Modifier.height(14.dp))
        Field("API-sleutel (Consumer)", key, { key = it }, placeholder = "Van opensubtitles.com › API consumers")
        Field("Gebruikersnaam", user, { user = it }, placeholder = "Geen e-mailadres")
        Field("Wachtwoord", pass, { pass = it }, secret = true, last = true, keyboard = KeyboardType.Password)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton("Opslaan en testen") {
                save(); result = "Testen…"
                scope.launch { result = withContext(Dispatchers.IO) { vm.subs.test() } }
            }
            PillButton("Klaar") { save(); nav.pop() }
        }
        result?.let { Label(it, Modifier.padding(top = 14.dp), size = Kijk.Body, color = if (it.startsWith("✕")) Kijk.Live else Color.White, maxLines = 3) }
    }
}

@Composable
fun SubSearchScreen(vm: AppViewModel, item: Playable, onClose: () -> Unit, onPick: (Long) -> Unit) {
    val base = vm.subStyle.language.takeIf { it == "nl" || it == "en" } ?: "nl"
    var lang by remember { mutableStateOf(base) }
    var q by remember { mutableStateOf(item.subs?.query ?: item.title) }
    var results by remember { mutableStateOf<List<SubResult>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(lang, q) {
        delay(300); results = null; error = null
        val query = (item.subs ?: SubsQuery()).let { if (q != (it.query ?: item.title)) SubsQuery(query = q, season = it.season, episode = it.episode) else it.copy(query = it.query ?: item.title) }
        results = try { withContext(Dispatchers.IO) { vm.subs.search(query, lang).filter { it.fileId > 0 }.distinctBy { it.fileId } } } catch (e: Exception) { error = e.message ?: e.javaClass.simpleName; emptyList() }
    }
    BackHandler { onClose() }
    Column(Modifier.fillMaxSize().background(Kijk.Background).padding(horizontal = Kijk.SafeH + 40.dp, vertical = Kijk.SafeV)) {
        Label("Ondertitels zoeken", size = Kijk.LargeTitle, weight = Kijk.Bold)
        Label(listOfNotNull(item.title, item.subtitle).joinToString(" · ") + (vm.subs.remaining?.let { " · nog $it downloads vandaag" } ?: ""), size = Kijk.Caption, color = Kijk.Secondary)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("", q, { q = it }, modifier = Modifier.width(380.dp), last = true)
            listOf("nl" to "Nederlands", "en" to "Engels").forEach { (c, n) -> SmallPill(n, selected = lang == c) { lang = c } }
        }
        val r = results
        when {
            !vm.subs.configured -> EmptyState("OpenSubtitles is niet ingesteld", "Vul je API-sleutel in bij Instellingen › OpenSubtitles-account.")
            r == null -> EmptyState("Zoeken…")
            r.isEmpty() -> EmptyState(if (error != null) "Zoeken mislukt" else "Geen ondertitels gevonden", error ?: "Probeer een andere taal of pas de zoekterm aan.")
            else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                items(r, key = { "f" + it.fileId }) { s ->
                    FocusCard(onClick = { onClose(); onPick(s.fileId) }, modifier = Modifier.fillMaxWidth(), focusedScale = 1.01f) { f ->
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label(s.release, Modifier.weight(1f), weight = Kijk.Medium, maxLines = 2)
                            Label(listOfNotNull(if (s.cached) "✓ gedownload" else null, if (s.hearingImpaired) "SDH" else null, if (s.ai) "AI-vertaald" else null, "${s.downloads}×").joinToString(" · "),
                                size = Kijk.Caption, color = secondary(f))
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- pincode en bevestigen

@Composable
fun PinScreen(screen: Screen.Pin) {
    var code by remember(screen) { mutableStateOf("") }
    var wrong by remember(screen) { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(screen) { delay(60); runCatching { first.requestFocus() } }
    fun press(d: Char) {
        if (code.length >= 4) return
        code += d; wrong = false
        if (code.length == 4) { if (screen.check(code)) screen.onResult(code) else { wrong = true; code = "" } }
    }
    Box(Modifier.fillMaxSize().background(Kijk.Background).onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val d = digitOf(e) ?: return@onPreviewKeyEvent false
        press(d); true
    }, contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(min = 420.dp, max = 760.dp).background(Orbit.Surface, RoundedCornerShape(Orbit.Radius * 2))
            .border(1.dp, Orbit.Border, RoundedCornerShape(Orbit.Radius * 2)).padding(horizontal = 40.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Label(screen.title, size = Kijk.LargeTitle, weight = Kijk.Bold)
            Label(if (wrong) "Onjuiste code, probeer het opnieuw." else screen.sub, size = Kijk.Body, color = if (wrong) Kijk.Live else Kijk.Secondary)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(4) { i -> Box(Modifier.size(18.dp).background(if (i < code.length) Orbit.Focus else Orbit.Border, RoundedCornerShape(50))) }
            }
            Spacer(Modifier.height(22.dp))
            listOf("123", "456", "789", "⌫0").forEachIndexed { r, row ->
                Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (r == 3 && row.length == 2) Spacer(Modifier.width(0.dp))
                    row.forEachIndexed { i, ch ->
                        FocusCard(onClick = { if (ch == '⌫') code = code.dropLast(1) else press(ch) },
                            modifier = Modifier.size(76.dp, 56.dp).then(if (r == 0 && i == 0) Modifier.focusRequester(first) else Modifier),
                            focusedScale = 1.08f) { Label(ch.toString(), Modifier.align(Alignment.Center), size = Kijk.Title, weight = Kijk.Semibold) }
                    }
                }
            }
            Label("Je kunt ook de cijfertoetsen van de afstandsbediening gebruiken.", size = Kijk.Caption, color = Kijk.Secondary)
        }
    }
}

@Composable
fun ConfirmScreen(screen: Screen.Confirm) {
    val no = remember { FocusRequester() }
    LaunchedEffect(screen) { delay(60); runCatching { no.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Kijk.Background), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(min = 420.dp, max = 760.dp).background(Orbit.Surface, RoundedCornerShape(Orbit.Radius * 2))
            .border(1.dp, Orbit.Border, RoundedCornerShape(Orbit.Radius * 2)).padding(horizontal = 40.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Label(screen.title, size = Kijk.LargeTitle, weight = Kijk.Bold)
            Spacer(Modifier.height(8.dp))
            Label(screen.text, size = Kijk.Body, color = Kijk.Secondary, maxLines = 3)
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PillButton("Annuleren", Modifier.focusRequester(no)) { screen.onResult(false) }
                PillButton(screen.yes) { screen.onResult(true) }
            }
        }
    }
}

// ---------------------------------------------------------------- koppelen met een andere tv

@Composable
fun SyncPairScreen(vm: AppViewModel, nav: Nav) {
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1500); tick++ } }   // gevonden apparaten verversen
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val found = remember(tick) { vm.sync.found() }
    var scanning by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {   // ook zelf het netwerk afzoeken, voor routers die mDNS niet doorgeven
        withContext(Dispatchers.IO) { vm.sync.scanSubnet() }
        scanning = false
    }
    Row(Modifier.fillMaxSize().background(Kijk.Background).padding(horizontal = Kijk.SafeH + 20.dp, vertical = Kijk.SafeV)) {
        Column(Modifier.weight(1f)) {
            Label("Koppelen met een andere tv", size = Kijk.LargeTitle, weight = Kijk.Bold)
            Label("Kies hiernaast welke kant zijn instellingen houdt: deze tv neemt alles over van de andere, of stuurt alles daarheen. Daarna blijven ze vanzelf gelijk.",
                size = Kijk.Body, color = Kijk.Secondary, maxLines = 3)
            Spacer(Modifier.height(14.dp))
            Section("GEVONDEN IN JE NETWERK")
            if (found.isEmpty()) Label(if (scanning) "Zoeken in je netwerk…" else "Niets gevonden. Staat de app open op de andere tv, in hetzelfde wifi-netwerk? Je kunt ook hiernaast het adres invullen.",
                Modifier.padding(6.dp), size = Kijk.Body, color = Kijk.Secondary, maxLines = 2)
            else if (scanning) Label("Nog meer zoeken…", Modifier.padding(6.dp), size = Kijk.Caption, color = Kijk.Secondary)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                items(found) { f ->
                    FocusCard(onClick = { address = f.address }, selected = address == f.address, modifier = Modifier.fillMaxWidth(), focusedScale = 1.01f) { foc ->
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label("📺  " + f.name, Modifier.weight(1f), size = Kijk.Headline, weight = Kijk.Semibold)
                            Label(f.address + if (vm.sync.peers.containsKey(f.id)) " · gekoppeld" else "", size = Kijk.Caption, color = secondary(foc))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(40.dp))
        Column(Modifier.width(380.dp)) {
            Spacer(Modifier.height(60.dp))
            Field("Adres van de andere tv", address, { address = it }, "192.168.1.239:8080", KeyboardType.Uri)
            Field("Code op de andere tv", code, { code = it.filter { c -> c.isDigit() }.take(6) }, "Instellingen › Instellen via telefoon", KeyboardType.Number, last = true)
            Spacer(Modifier.height(8.dp))
            Label("Welke instellingen wil je houden?", size = Kijk.Body, weight = Kijk.Semibold)
            Spacer(Modifier.height(6.dp))
            PillButton("Overnemen van die tv") { if (address.isNotBlank() && code.length == 6) vm.pairWith(address, code, takeOver = true) }
            Spacer(Modifier.height(8.dp))
            PillButton("Instellingen van déze tv daarheen sturen") { if (address.isNotBlank() && code.length == 6) vm.pairWith(address, code, takeOver = false) }
            Spacer(Modifier.height(10.dp))
            Label(vm.syncStatus ?: "De code staat op de andere tv bij Instellingen › Instellen via telefoon of laptop.", size = Kijk.Body,
                color = if (vm.syncStatus?.startsWith("Koppelen mislukt") == true) Kijk.Live else Kijk.Secondary, maxLines = 3)
            Spacer(Modifier.height(18.dp))
            Label("Deze tv: ${vm.sync.deviceName} · ${PhoneServer.address() ?: "geen netwerk"} · code ${PhoneServer.code}", size = Kijk.Caption, color = Kijk.Secondary, maxLines = 2)
        }
    }
}


/** Inloggen bij GitHub (device flow) en de status van het delen. */
@Composable
fun GitHubSyncScreen(vm: AppViewModel, nav: Nav) {
    vm.githubVersion.hashCode()
    val gh = vm.github
    val code = vm.githubCode
    val first = remember { FocusRequester() }
    LaunchedEffect(gh.connected, code == null) { delay(80); runCatching { first.requestFocus() } }
    Row(Modifier.fillMaxSize().background(Kijk.Background).padding(horizontal = Kijk.SafeH + 20.dp, vertical = Kijk.SafeV)) {
        Column(Modifier.weight(1f)) {
            Label("Synchroniseren via GitHub", size = Kijk.LargeTitle, weight = Kijk.Bold)
            Spacer(Modifier.height(6.dp))
            Label("Je favorieten, kijkvoortgang, herinneringen en instellingen worden bewaard in je privé repository '${nl.kijk.tv.data.GitHubSync.REPO_NAME}'. " +
                "Elke tv met Kijk die is ingelogd, blijft zo vanzelf gelijk.", size = Kijk.Body, color = Kijk.Secondary, maxLines = 4)
            Spacer(Modifier.height(24.dp))
            when {
                gh.connected -> {
                    Label("Ingelogd als ${gh.login}", size = Kijk.Headline, weight = Kijk.Semibold)
                    Label(if (gh.lastSync > 0) "Laatst bijgewerkt om ${Format.time(gh.lastSync)}" else "Nog niet gesynchroniseerd", Modifier.padding(top = 4.dp), size = Kijk.Body, color = Kijk.Secondary)
                    vm.githubStatus?.let { Label(it, Modifier.padding(top = 4.dp), size = Kijk.Body, color = if (it.startsWith("Fout")) Kijk.Live else Kijk.Secondary, maxLines = 2) }
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PillButton("Nu synchroniseren", Modifier.focusRequester(first)) { vm.githubSyncNow() }
                        PillButton("Afmelden") { nav.confirm("Afmelden bij GitHub?", "Deze tv deelt dan niets meer. Je instellingen blijven op deze tv staan.", yes = "Afmelden") { vm.githubSignOut() } }
                    }
                }
                code != null -> {
                    Label("1. Scan de QR-code of ga op je telefoon naar", size = Kijk.Body, color = Kijk.Secondary)
                    Label(code.uri.removePrefix("https://"), size = Kijk.Headline, weight = Kijk.Semibold)
                    Spacer(Modifier.height(14.dp))
                    Label("2. Vul deze code in", size = Kijk.Body, color = Kijk.Secondary)
                    Label(code.userCode, size = 34.5.sp, weight = Kijk.Bold, color = Color.White)
                    Spacer(Modifier.height(14.dp))
                    Label("3. Kies 'Authorize'. Deze tv gaat dan vanzelf verder.", size = Kijk.Body, color = Kijk.Secondary)
                    Spacer(Modifier.height(20.dp))
                    PillButton("Annuleren", Modifier.focusRequester(first)) { vm.cancelGitHubLogin() }
                }
                else -> {
                    vm.githubStatus?.let { Label(it, Modifier.padding(bottom = 12.dp), size = Kijk.Body, color = if ("mislukt" in it || "verlopen" in it) Kijk.Live else Kijk.Secondary, maxLines = 2) }
                    PillButton("Inloggen met GitHub", Modifier.focusRequester(first)) { vm.startGitHubLogin() }
                }
            }
        }
        if (code != null && !gh.connected) {
            Spacer(Modifier.width(40.dp))
            Column(Modifier.width(300.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(60.dp))
                Box(Modifier.background(Color.White, RoundedCornerShape(16.dp)).padding(14.dp)) { QrCode(code.uri, Modifier.size(240.dp)) }
                Label("Werkt tot ${Format.time(code.expiresAt)}", Modifier.padding(top = 10.dp), size = Kijk.Caption, color = Kijk.Secondary)
            }
        }
    }
}


/** Vaste reservezender voor de sporttegels kiezen (gebruikt als de gids niets vindt). */
@Composable
fun SportChannelScreen(vm: AppViewModel, nav: Nav, football: Boolean) {
    var q by remember { mutableStateOf("") }
    val current = if (football) vm.store.sportFootballChannel else vm.store.sportF1Channel
    val shown = remember(q, vm.dataVersion) {
        val all = vm.channels.filter { q.isBlank() || q.trim().lowercase() in it.name.lowercase() }
        (all.filter { it.key in vm.favorites } + all.filter { it.key !in vm.favorites }).take(400)
    }
    Column(Modifier.fillMaxSize().background(Kijk.Background).padding(horizontal = Kijk.SafeH + 40.dp, vertical = Kijk.SafeV)) {
        Label(if (football) "Zender voor voetbal" else "Zender voor Formule 1", size = Kijk.LargeTitle, weight = Kijk.Bold)
        Label("Kijk zoekt eerst in de gids. Vindt hij daar niets, dan gebruikt hij deze zender voor de sporttegel op Thuis.", size = Kijk.Caption, color = Kijk.Secondary, maxLines = 2)
        Spacer(Modifier.height(10.dp))
        Field("", q, { q = it }, placeholder = "Zender zoeken…", modifier = Modifier.width(360.dp), last = true)
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            item {
                FocusCard(onClick = { vm.setSportChannel(football, ""); nav.pop() }, modifier = Modifier.fillMaxWidth(), selected = current.isEmpty(), focusedScale = 1.01f) { _ ->
                    Label("Geen: alleen zoeken in de gids", Modifier.padding(horizontal = 14.dp, vertical = 12.dp), weight = Kijk.Medium)
                }
            }
            items(shown) { ch ->
                FocusCard(onClick = { vm.setSportChannel(football, ch.key); nav.pop() }, modifier = Modifier.fillMaxWidth(), selected = ch.key == current, focusedScale = 1.01f) { _ ->
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ChannelLogo(ch.logo, ch.name, Modifier.size(52.dp, 32.dp))
                        Spacer(Modifier.width(12.dp))
                        Label(shortName(ch.name) + vm.variantLabel(ch).let { if (it.isEmpty()) "" else " · $it" }, Modifier.weight(1f), weight = Kijk.Medium)
                        if (ch.key in vm.favorites) Label("★", color = Orbit.Blue)
                    }
                }
            }
        }
    }
}
