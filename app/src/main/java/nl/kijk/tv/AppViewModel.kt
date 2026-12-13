package nl.kijk.tv

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import nl.kijk.tv.data.Catchup
import nl.kijk.tv.data.Channel
import nl.kijk.tv.data.EpgHit
import nl.kijk.tv.data.EpgRepository
import nl.kijk.tv.data.EpgRepository.Companion.DAY
import nl.kijk.tv.data.EpgRepository.Companion.HOUR
import nl.kijk.tv.data.EpgRepository.Companion.MINUTE
import nl.kijk.tv.data.M3u
import nl.kijk.tv.data.M3uVodSource
import nl.kijk.tv.data.Movie
import nl.kijk.tv.data.MovieInfo
import nl.kijk.tv.data.Net
import nl.kijk.tv.data.OpenSubtitles
import nl.kijk.tv.data.Playlist
import nl.kijk.tv.data.Programme
import nl.kijk.tv.data.Recent
import nl.kijk.tv.data.Show
import nl.kijk.tv.data.ShowDetails
import nl.kijk.tv.data.Store
import nl.kijk.tv.data.SubStyle
import nl.kijk.tv.data.VodCategory
import nl.kijk.tv.data.VodSource
import nl.kijk.tv.data.Xtream
import nl.kijk.tv.data.HomeInfo
import nl.kijk.tv.data.News
import nl.kijk.tv.data.Weather
import nl.kijk.tv.data.HDevice
import nl.kijk.tv.data.HZone
import nl.kijk.tv.data.HVar
import nl.kijk.tv.data.HFlow
import org.json.JSONObject
import nl.kijk.tv.phone.PhoneServer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LoadProgress(val label: String, val done: Long = 0, val total: Long = 0)

/** Stap op het laadscherm: 0 wacht, 1 bezig, 2 klaar, 3 niet nodig, 4 mislukt. */
data class Step(val label: String, val state: Int = 0, val done: Long = 0, val total: Long = 0, val note: String? = null)
/** Waar een sportmoment te zien is. programme = null: alleen de vaste reservezender. */
data class SportTv(val channel: Channel, val programme: Programme?)

data class SearchResult(
    val channels: List<Channel>,
    val programmes: List<Pair<Channel, Programme>>,
    val movies: List<Movie>,
    val shows: List<Show>,
)

const val GROUP_ALL = "\u0000alle"
const val GROUP_FAV = "\u0000fav"
const val GROUP_ARCH = "\u0000arch"
const val GROUP_RECENT = "\u0000recent"

/** Het hart van de app: playlist, gids, terugkijken, films/series, keuzes. Zelfde werking als de webversie. */
/** Thuis (Nuenen), voor NL-Alerts in de eigen omgeving. */
private const val HOME_LAT = 51.4700
private const val HOME_LON = 5.5500

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    private val epg = EpgRepository(app)
    private val cacheFile = File(app.filesDir, "playlist.m3u")
    private val binFile = File(app.filesDir, "playlist.bin")
    /** Playlist inlezen: uit de snelle opslag als het M3U-bestand niet veranderd is, anders ontleden en opslaan. */
    private fun parsePlaylist(xt: Boolean): Playlist =
        nl.kijk.tv.data.PlaylistCache.read(binFile, cacheFile, xt)
            ?: cacheFile.useLines { M3u.parse(it, xt) }.also { nl.kijk.tv.data.PlaylistCache.write(binFile, cacheFile, xt, it) }
    val subs = OpenSubtitles(store, File(app.filesDir, "subs"))

    // ---- toestand voor de schermen
    var allChannels by mutableStateOf<List<Channel>>(emptyList()); private set
    var channels by mutableStateOf<List<Channel>>(emptyList()); private set
    var allGroups by mutableStateOf<List<String>>(emptyList()); private set
    var groups by mutableStateOf<List<String>>(emptyList()); private set
    var progress by mutableStateOf<LoadProgress?>(null); private set
    var status by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    var epgBusy by mutableStateOf(false); private set
    /** Playlist of gids wordt geladen/verwerkt: bijzaken (animatie, TMDB, jeugdvoetbal, meldingen) wachten dan even. */
    /** Menubalk-animatie loopt (eerste opening na het starten): zwaar achtergrondwerk wacht even. */
    var introBusy by mutableStateOf(false)
    val heavyBusy get() = !startupDone || introBusy || epgBusy || progress != null
    /** Hoe lang elke stap van de laatste download duurde (zichtbaar in Instellingen). */
    var loadTimes by mutableStateOf(getApplication<Application>().getSharedPreferences("kijk_device", 0).getString("loadTimes", "").orEmpty()); private set
    private val stepTimes = LinkedHashMap<String, Long>()
    private var stepName: String? = null; private var stepAt = 0L
    private fun timeStep(name: String?) {
        val t = System.currentTimeMillis()
        stepName?.let { stepTimes[it] = (stepTimes[it] ?: 0L) + (t - stepAt) }
        stepName = name; stepAt = t
        if (name == null && stepTimes.isNotEmpty()) {
            loadTimes = stepTimes.entries.joinToString(" · ") { (k, v) -> "$k ${"%.1f".format(java.util.Locale("nl"), v / 1000.0)} s" }
            runCatching { getApplication<Application>().getSharedPreferences("kijk_device", 0).edit().putString("loadTimes", loadTimes).apply() }
        }
    }
    /** Trage klok voor schermen: springt bij een programmawissel (of hooguit elke 2 minuten), niet elke 15 s. */
    var now by mutableLongStateOf(System.currentTimeMillis()); private set
    /** Snelle klok (elke 15 s): alleen voor klokjes, voortgangsbalken en "nog x min" (gelezen in kleine onderdelen). */
    var tick by mutableLongStateOf(System.currentTimeMillis()); private set
    private var nowSetAt = 0L
    var favorites by mutableStateOf(store.favorites); private set
    var hidden by mutableStateOf(store.hiddenGroups); private set
    var hiddenMovieCats by mutableStateOf(store.hiddenMovieCats); private set
    var hiddenShowCats by mutableStateOf(store.hiddenShowCats); private set
    var recentChannels by mutableStateOf(store.recentChannels); private set
    var subStyle by mutableStateOf(store.subStyle); private set
    var epgOffsetMinutes by mutableStateOf(store.epgOffsetMinutes); private set
    var unlocked by mutableStateOf(false); private set
    var lockOn by mutableStateOf(store.lockOn); private set
    var vod by mutableStateOf<VodSource?>(null); private set
    var epgMatch by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var dataVersion by mutableStateOf(0); private set   // verhoogd als zenders/gids veranderen
    private var nowNextUntil = 0L
    private var nowNextById by mutableStateOf<Map<String, List<Programme>>>(emptyMap())
    // Dezelfde XMLTV-koppeling wordt door HD/FHD/SD-zenders gedeeld: bereken de tijdverschuiving slechts één keer.
    private val shiftedNowNext = HashMap<String, List<Programme>>()
    private var playlistEpgUrl: String? = null
    private var serverOffset = 0L
    private val vodCache = HashMap<String, Any?>()
    // terugkijkgids per zender: veilig bij gelijktijdig gebruik, hooguit 40 in het geheugen, max 2 downloads tegelijk
    private val archCache = android.util.LruCache<String, Pair<Long, List<Programme>>>(40)
    private val archGate = kotlinx.coroutines.sync.Semaphore(2)
    private val guideProgrammeCache = android.util.LruCache<String, Pair<Long, List<Programme>>>(96)
    private val loadLock = Mutex()
    private var loadJob: Job? = null

    val xtream: Xtream? get() = Xtream.fromPlaylistUrl(store.playlistUrl)
    val configured get() = store.playlistUrl.isNotBlank()

    // ---- laadscherm bij het opstarten
    var startupDone by mutableStateOf(store.playlistUrl.isBlank()); private set
    var steps by mutableStateOf(listOf(Step("Playlist"), Step("Zenders"), Step("Terugkijken"), Step("Gids"), Step("Films en series"))); private set
    private fun step(i: Int, f: (Step) -> Step) { steps = steps.toMutableList().also { it[i] = f(it[i]) } }
    /** Alles is geladen: het laadscherm mag zijn "gereed"-moment tonen en daarna naar het menu. */
    var startupReady by mutableStateOf(false); private set
    fun finishStartup() { startupDone = true }

    // ---------------------------------------------------------------- delen met andere apparaten
    val sync = nl.kijk.tv.data.Sync(app)
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    var syncStatus by mutableStateOf<String?>(null); private set
    var peersVersion by mutableStateOf(0); private set
    /** Wat er nu speelt (sleutel + huidige positie), gezet door de spelers. */
    var playing: Pair<String, () -> Long>? = null
    /** Gezet als een ander apparaat het afspelen overneemt: de speler stopt dan. */
    var stoppedBy by mutableStateOf<String?>(null)

    private fun <T> onMain(block: () -> T): T? {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return block()
        val latch = java.util.concurrent.CountDownLatch(1); var out: T? = null
        mainHandler.post { try { out = block() } finally { latch.countDown() } }
        latch.await(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
        return out
    }

    private fun startSync() {
        nl.kijk.tv.data.TvLogos.enabled = store.niceLogos
        nl.kijk.tv.data.ChannelNames.enabled = store.cleanNames
        PhoneServer.doorbellHandler = { mainHandler.post { doorbellRang() } }
        PhoneServer.homeyDump = { homeyDump() }
        PhoneServer.syncHandler = { path, o, from ->
            sync.handle(path, o, from, PhoneServer.port,
                onChanged = { ch -> mainHandler.post { reloadFromStore(ch); if ("playlistUrl" in ch && configured) imports++; peersVersion++ } },
                onStop = { name -> onMain { stopForPeer(name) } })
        }
        viewModelScope.launch(Dispatchers.IO) {
            while (PhoneServer.port == 0) delay(1000)
            // koppelen via wifi is vervangen door GitHub: alleen nog voor een bestaande koppeling
            if (!sync.paired) return@launch
            sync.startDiscovery(PhoneServer.port)
            while (sync.paired) {
                if (sync.paired) {
                    val ch = try { sync.syncAll() } catch (_: Exception) { emptySet() }
                    withContext(Dispatchers.Main) { if (ch.isNotEmpty()) reloadFromStore(ch); peersVersion++ }
                }
                delay(12_000)
            }
        }
    }

    // ---------------------------------------------------------------- delen via GitHub
    val github = nl.kijk.tv.data.GitHubSync(app, sync)
    var githubCode by mutableStateOf<nl.kijk.tv.data.GitHubSync.DeviceCode?>(null); private set
    var githubStatus by mutableStateOf<String?>(null); private set
    var githubVersion by mutableStateOf(0); private set
    private var githubLoginJob: Job? = null
    private val githubMutex = Mutex()

    fun startGitHubLogin() {
        githubLoginJob?.cancel()
        githubStatus = "Code ophalen…"; githubCode = null
        githubLoginJob = viewModelScope.launch {
            try {
                val dc = withContext(Dispatchers.IO) { github.startLogin() }
                githubCode = dc; githubStatus = null
                var wait = dc.interval.coerceAtLeast(5) * 1000L
                while (System.currentTimeMillis() < dc.expiresAt) {
                    delay(wait)
                    val done = try { withContext(Dispatchers.IO) { github.poll(dc) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: java.net.SocketTimeoutException) { null }
                    if (done == true) {
                        githubCode = null; githubStatus = "Ingelogd als ${github.login}"; githubVersion++
                        githubSyncNow(); return@launch
                    }
                }
                githubCode = null; githubStatus = "De code is verlopen. Probeer het opnieuw."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { githubCode = null; githubStatus = "Inloggen mislukt: ${e.message ?: e.javaClass.simpleName}" }
        }
    }
    fun cancelGitHubLogin() { githubLoginJob?.cancel(); githubCode = null; githubStatus = null }
    fun githubSignOut() { github.signOut(); githubStatus = "Afgemeld"; githubVersion++ }

    fun githubSyncNow(quiet: Boolean = false) {
        if (!github.connected) return
        viewModelScope.launch {
            if (!githubMutex.tryLock()) return@launch
            try {
                if (!quiet) githubStatus = "Synchroniseren…"
                val ch = withContext(Dispatchers.IO) { github.syncOnce() }
                if (ch.isNotEmpty()) { reloadFromStore(ch); if ("playlistUrl" in ch && configured) imports++ }
                githubStatus = if (quiet) githubStatus?.takeIf { !it.startsWith("Fout") } else if (ch.isEmpty()) "Alles is gelijk" else "Bijgewerkt: ${ch.size} onderdelen"
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { githubStatus = "Fout: ${e.message ?: e.javaClass.simpleName}"
            } finally { githubMutex.unlock(); githubVersion++ }
        }
    }

    /** Voor het afsluiten: nog even wegschrijven (hooguit een paar seconden). */
    /** Kijk wordt afgesloten: alleen nog het afscheidsscherm, spelers zijn dan al gestopt. */
    var quitting by mutableStateOf(false)

    suspend fun githubFlush() {
        if (!github.connected) return
        kotlinx.coroutines.withTimeoutOrNull(6_000) { githubMutex.withLock { withContext(Dispatchers.IO) { runCatching { github.syncOnce() } } } }
    }

    private fun stopForPeer(name: String): Pair<String, Long>? {
        val p = playing ?: return null
        val r = p.first to (try { p.second() } catch (_: Exception) { 0L })
        playing = null
        stoppedBy = name
        return r
    }

    /** Vóór het afspelen: andere apparaten laten stoppen (je aanbieder staat één stream toe). */
    suspend fun claimPlayback(): List<Pair<String, Long>> =
        if (!sync.paired) emptyList() else withContext(Dispatchers.IO) { try { sync.claim() } catch (_: Exception) { emptyList() } }

    fun pairWith(address: String, code: String, takeOver: Boolean = true) {
        syncStatus = "Koppelen…"
        viewModelScope.launch {
            try {
                val (name, changed) = withContext(Dispatchers.IO) { sync.pair(address.trim().let { if (':' in it) it else "$it:8080" }, code.trim(), takeOver) }
                syncStatus = "Gekoppeld met $name"
                notice = if (takeOver) "✓ Gekoppeld met $name: instellingen overgenomen" else "✓ Gekoppeld met $name: instellingen daarheen gestuurd"
                reloadFromStore(changed + "playlistUrl")
                imports++
                peersVersion++
            } catch (e: Exception) {
                syncStatus = "Koppelen mislukt: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }
    fun unpair() { sync.unpair(); syncStatus = "Ontkoppeld"; peersVersion++ }
    fun syncNow() {
        syncStatus = "Synchroniseren…"
        viewModelScope.launch {
            val ch = withContext(Dispatchers.IO) { try { sync.syncAll() } catch (_: Exception) { emptySet() } }
            if (ch.isNotEmpty()) reloadFromStore(ch)
            syncStatus = if (ch.isEmpty()) "Alles is gelijk" else "Bijgewerkt: ${ch.size} onderdelen"
            peersVersion++
        }
    }

    /** Na ontvangen instellingen: schermstatus opnieuw uit de opslag lezen. */
    private fun reloadFromStore(changed: Set<String>) {
        favorites = store.favorites; hidden = store.hiddenGroups
        hiddenMovieCats = store.hiddenMovieCats; hiddenShowCats = store.hiddenShowCats
        subStyle = store.subStyle; epgOffsetMinutes = store.epgOffsetMinutes; lockOn = store.lockOn
        vodFavs = store.vodFavs; reminders = store.reminders
        if (("playlistUrl" in changed || "epgUrl" in changed) && store.playlistUrl.isNotBlank() && (allChannels.isEmpty() || "playlistUrl" in changed && store.playlistUrl != loadedUrl))
            saveSource(store.playlistUrl, store.epgUrl)
        else if ("epgLinks" in changed) viewModelScope.launch { epgMatch = withContext(Dispatchers.IO) { epg.match(allChannels, store.epgLinks) }; refreshNowNext(); dataVersion++ }
        applyHidden()
    }
    private var loadedUrl = store.playlistUrl
    private val offset get() = epgOffsetMinutes * MINUTE


    // ---------------------------------------------------------------- vernieuwen
    private fun day(t: Long) = if (t == 0L) "" else SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(t))

    fun playlistDue(startup: Boolean): Boolean {
        val last = store.playlistUpdated
        if (!cacheFile.exists() || last == 0L) return true
        return when (store.refreshPlaylist) {
            "start" -> startup
            "daily" -> day(last) != day(System.currentTimeMillis())
            "weekly" -> System.currentTimeMillis() - last > 7 * DAY
            else -> false
        }
    }

    fun epgDue(startup: Boolean): Boolean {
        val last = epg.updated()
        if (last == 0L) return true
        return when (store.refreshEpg) {
            "start" -> startup
            "twice" -> System.currentTimeMillis() - last > 12 * HOUR
            "daily" -> day(last) != day(System.currentTimeMillis())
            else -> false
        }
    }

    /**
     * Opstartwerk op threads met iets lagere prioriteit: het laden gaat net zo goed door, maar de openingsanimatie
     * krijgt voorrang op de processor (merkbaar op trage tv's zoals de Philips).
     */
    private val startupWork = java.util.concurrent.Executors.newFixedThreadPool(2) { r ->
        Thread({ runCatching { android.os.Process.setThreadPriority(5) }; r.run() }, "hiru-opstart")
    }.asCoroutineDispatcher()

    fun load(forcePlaylist: Boolean = false, forceEpg: Boolean = false, startup: Boolean = false) {
        loadJob = viewModelScope.launch {
            loadLock.withLock {
                error = null
                val xt = xtream
                // bij het opstarten met een opgeslagen playlist: meteen starten, vernieuwen gebeurt daarna op de achtergrond
                val due = forcePlaylist || playlistDue(startup)
                val background = due && !forcePlaylist && startup && cacheFile.exists()
                val download = due && !background
                var downloaded = false
                val pl: Playlist? = withContext(if (startup) startupWork else Dispatchers.IO) {
                    try {
                        stepTimes.clear()
                        if (download) {
                            timeStep("playlist downloaden")
                            step(0) { it.copy(state = 1, note = "Downloaden") }
                            progress = LoadProgress("Playlist downloaden")
                            val tmp = File(cacheFile.path + ".tmp")
                            Net.open(store.playlistUrl) { d, t -> progress = LoadProgress("Playlist downloaden", d, t); step(0) { it.copy(state = 1, done = d, total = t) } }.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                            tmp.renameTo(cacheFile); downloaded = true
                            store.playlistUpdated = System.currentTimeMillis()
                            step(0) { it.copy(state = 2, note = "Vernieuwd") }
                        } else { progress = LoadProgress("Opgeslagen playlist openen"); step(0) { it.copy(state = 2, note = "Opgeslagen versie van ${Format.dayTime(store.playlistUpdated)}") } }
                        progress = LoadProgress("Zenders verwerken")
                        timeStep("playlist verwerken")
                        step(1) { it.copy(state = 1) }
                        parsePlaylist(xt != null)
                    } catch (e: Exception) {
                        error = "Playlist laden mislukt: ${e.message ?: e.javaClass.simpleName}"
                        if (cacheFile.exists()) { error += " (opgeslagen versie gebruikt)"; parsePlaylist(xt != null) } else null
                    }
                }
                if (pl == null) { progress = null; step(0) { it.copy(state = 4, note = error) }; startupDone = true; return@withLock }
                step(1) { it.copy(state = 2, note = "${pl.channels.size} zenders") }
                // terugkijken (Xtream): alleen opnieuw vragen als de playlist vers is
                var chans = pl.channels
                if (xt != null) {
                    val (arch, off) = withContext(if (startup) startupWork else Dispatchers.IO) {
                        val cached = try { JSONObject(store.archiveJson) } catch (_: Exception) { JSONObject() }
                        if (!downloaded && cached.has("archive")) {
                            step(2) { it.copy(state = 2, note = "Opgeslagen") }
                            val a = cached.getJSONObject("archive"); a.keys().asSequence().associateWith { a.getInt(it) } to cached.optLong("offset")
                        } else try {
                            progress = LoadProgress("Terugkijk-informatie ophalen")
                            step(2) { it.copy(state = 1) }
                            val r = xt.archiveInfo()
                            step(2) { it.copy(state = 2, note = "${r.first.size} zenders met terugkijken") }
                            store.archiveJson = JSONObject().put("archive", JSONObject(r.first as Map<*, *>)).put("offset", r.second).toString()
                            r
                        } catch (_: Exception) { step(2) { it.copy(state = 4, note = "Niet gelukt") }; emptyMap<String, Int>() to 0L }
                    }
                    serverOffset = off
                    chans = chans.map { c -> c.streamId?.let { sid -> arch[sid] }?.let { c.copy(archiveDays = it) } ?: c.copy(archiveDays = if (c.catchup != null) c.archiveDays else 0) }
                }
                if (xt == null) step(2) { it.copy(state = if (pl.channels.any { c -> c.catchup != null }) 2 else 3) }
                playlistEpgUrl = pl.epgUrl
                // Zenders meteen tonen; de gids wordt daarna gekoppeld.
                allChannels = chans.distinctBy { it.key }   // zelfde stream twee keer (.ts/.m3u8): één sleutel, anders crasht de lijst
                allGroups = chans.map { it.group }.distinct()
                val newVod: VodSource? = xt ?: pl.vod.takeIf { it.isNotEmpty() }?.let { M3uVodSource(it) }
                if (newVod?.javaClass != vod?.javaClass || downloaded) { indexJob?.cancel(); vodIndexReady = false }
                vod = newVod; vodCache.clear(); archCache.evictAll()
                applyHidden()
                progress = LoadProgress("Zenders aan de gids koppelen")
                timeStep("zenders koppelen")
                epgMatch = try { withContext(if (startup) startupWork else Dispatchers.IO) { matchCached(chans, store.epgLinks) } } catch (e: Exception) { status = "Gids koppelen mislukt: ${e.message}"; emptyMap() }
                timeStep("zenders samenvoegen")
                prepareVariants()
                timeStep(null)
                dataVersion++
                progress = null
                refreshNowNext()
                warmFirstGuideRows()
                ensureVodIndex(force = downloaded && indexFile.exists() && System.currentTimeMillis() - indexFile.lastModified() > DAY)
                val epgAge = System.currentTimeMillis() - epg.updated()
                when {
                    forceEpg -> refreshEpgLocked()
                    !epgDue(startup) -> step(3) { it.copy(state = 2, note = epgStatsText()) }
                    // er is al een gids (niet te oud): meteen starten, nieuwe gids op de achtergrond ophalen
                    !startupDone && epg.updated() > 0L && epgAge < 2 * DAY -> {
                        step(3) { it.copy(state = 2, note = "Opgeslagen gids · wordt op de achtergrond bijgewerkt") }
                        refreshEpg()   // wacht op loadLock, dus start pas als het opstarten klaar is
                    }
                    else -> refreshEpgLocked()
                }
                // laadscherm: ook wachten op de zoeklijst van films en series
                if (!startupDone) {
                    if (vod == null) step(4) { it.copy(state = 3) }
                    else {
                        step(4) { it.copy(state = 1) }
                        indexJob?.join()
                        step(4) { it.copy(state = if (vodIndexReady) 2 else 4, note = if (vodIndexReady) "${movieIndex.size} films · ${showIndex.size} series" else vodIndexStatus) }
                    }
                    // het laadscherm (intro) bepaalt zelf wanneer het naar Thuis gaat (finishStartup)
                    startupReady = true
                }
                if (background) refreshPlaylistInBackground()
            }
        }
    }

    fun refreshEpg() { viewModelScope.launch { loadLock.withLock { refreshEpgLocked() } } }

    /** Zenders aan de gids koppelen, maar alleen opnieuw als gids, zenders of handmatige koppelingen veranderd zijn. */
    private fun matchCached(chans: List<Channel>, links: Map<String, String>): Map<String, String> {
        val f = File(getApplication<Application>().filesDir, "epg_match.tsv")
        var h = 17L
        for (c in chans) h = h * 31 + c.key.hashCode() * 7 + c.name.hashCode()
        val key = "${epg.built()}|${chans.size}|$h|${links.hashCode()}"
        runCatching {
            if (f.exists()) f.bufferedReader().use { r ->
                if (r.readLine() == "#$key") {
                    val m = HashMap<String, String>()
                    r.forEachLine { l -> val i = l.indexOf('\t'); if (i > 0) m[l.substring(0, i)] = l.substring(i + 1) }
                    return m
                }
            }
        }
        val m = epg.match(chans, links)
        runCatching {
            val tmp = File(f.path + ".tmp")
            tmp.bufferedWriter().use { w -> w.write("#$key\n"); m.forEach { (k, v) -> w.write("$k\t$v\n") } }
            tmp.renameTo(f)
        }
        return m
    }

    /** Nieuwe playlist downloaden terwijl je al kijkt; daarna ongemerkt overstappen (zelfde laadroute, zonder laadscherm). */
    private fun refreshPlaylistInBackground() {
        viewModelScope.launch {
            delay(5_000)
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val tmp = File(cacheFile.path + ".bg")
                    Net.open(store.playlistUrl) { _, _ -> }.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                    if (tmp.length() < 100) { tmp.delete(); false } else {
                        tmp.renameTo(cacheFile); store.playlistUpdated = System.currentTimeMillis(); true
                    }
                }.getOrDefault(false)
            }
            if (ok) load()   // playlist is nu vers: load() downloadt niet opnieuw, leest het nieuwe bestand in
        }
    }

    private suspend fun refreshEpgLocked() {
        val mainUrls = (store.epgUrl.ifBlank { playlistEpgUrl ?: xtream?.xmltvUrl() ?: "" }).split(',').map { it.trim() }.filter { it.startsWith("http") }
        // extra gids-link(s) achteraan: alleen om ontbrekende zenders aan te vullen
        val extraUrls = store.epgExtraUrl.split(',').map { it.trim() }.filter { it.startsWith("http") && it !in mainUrls }
        val urls = mainUrls + extraUrls
        if (urls.isEmpty()) { status = "Geen gids-link. Vul er een in bij Instellingen › Playlist."; step(3) { it.copy(state = 3, note = "Geen gids-link") }; return }
        epgBusy = true
        step(3) { it.copy(state = 1) }
        // eerst vragen of de gids op de server veranderd is; zo niet, dan downloaden en opbouwen overslaan
        val vsp = getApplication<Application>().getSharedPreferences("kijk_epg_http", android.content.Context.MODE_PRIVATE)
        val probes = if (epg.updated() > 0L) withContext(Dispatchers.IO) {
            urls.map { u -> runCatching { Net.probe(u, vsp.getString("e:$u", null), vsp.getString("m:$u", null)) }.getOrNull() }
        } else emptyList()
        if (probes.isNotEmpty() && probes.all { it != null && !it.first }) {
            withContext(Dispatchers.IO) { epg.touch() }
            epgBusy = false; status = null
            if (steps[3].state == 1) step(3) { it.copy(state = 2, note = epgStatsText()) }
            return
        }
        try {
            stepTimes.clear(); timeStep("gids downloaden")
            withContext(Dispatchers.IO) {
                var label = "Gids downloaden"
                epg.refresh(urls, extraFrom = mainUrls.size) { msg, d, t ->
                    if (msg != null && msg.trimEnd('…') != label) {
                        label = msg.trimEnd('…')
                        timeStep(label.lowercase().let { if ("download" in it) "gids downloaden" else if ("zoekindex" in it) "zoekindex" else if ("verwerk" in it || "inlez" in it) "gids verwerken" else it })
                    }
                    progress = if (d >= 0) LoadProgress(label, d, t) else LoadProgress(label, progress?.done ?: 0, progress?.total ?: 0)
                    step(3) { it.copy(state = 1, note = label, done = if (d >= 0) d else it.done, total = if (d >= 0) t else it.total) }
                }
            }
            status = null
            // validatoren onthouden voor de volgende keer
            vsp.edit().apply { urls.forEachIndexed { i, u -> val p = probes.getOrNull(i); putString("e:$u", p?.second); putString("m:$u", p?.third) } }.apply()
            if (probes.isEmpty()) withContext(Dispatchers.IO) {
                val fresh = urls.map { u -> runCatching { Net.probe(u, null, null) }.getOrNull() }
                vsp.edit().apply { urls.forEachIndexed { i, u -> putString("e:$u", fresh[i]?.second); putString("m:$u", fresh[i]?.third) } }.apply()
            }
        } catch (e: Exception) {
            status = "Gids bijwerken mislukt: ${e.message ?: e.javaClass.simpleName}"
            step(3) { it.copy(state = 4, note = status) }
        } finally { epgBusy = false; progress = null }
        timeStep("zenders koppelen")
        epgMatch = withContext(Dispatchers.IO) { matchCached(allChannels, store.epgLinks) }
        timeStep(null)
        prepareVariants()
        guideProgrammeCache.evictAll()
        refreshNowNext()
        warmFirstGuideRows()
        dataVersion++
        if (steps[3].state == 1) step(3) { it.copy(state = 2, note = epgStatsText()) }
    }

    private suspend fun refreshNowNext() {
        val at = System.currentTimeMillis() - offset
        val m = try { withContext(Dispatchers.IO) { epg.nowNext(at) } } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { nl.kijk.tv.data.ImageLog.add("nu/straks: ${e.message ?: e.javaClass.simpleName}"); return }   // nooit de app laten crashen
        if (m.isEmpty() && nowNextById.isNotEmpty()) return   // mislukt: oude nu/straks houden
        nowNextById = m
        // volgende verversing pas als er ergens een programma afloopt
        nowNextUntil = m.values.mapNotNull { it.firstOrNull()?.stop }.filter { it > at }.minOrNull() ?: (at + 5 * MINUTE)
        shiftedNowNext.clear()
    }

    // ---------------------------------------------------------------- zenders en groepen
    fun isLocked(name: String?) = lockOn && name != null && ADULT.containsMatchIn(name)
    /** Volwassen inhoud, los van het kinderslot (Thuis toont dit nooit, ook niet na de pincode). */
    fun isAdult(name: String?) = name != null && ADULT.containsMatchIn(name)

    private fun applyHidden() {
        channels = allChannels.filter { it.group !in hidden && (unlocked || !isLocked(it.group)) }
        groups = allGroups.filter { it !in hidden }
        dataVersion++
        recomputeNewest()
    }

    fun list(group: String): List<Channel> = when (group) {
        GROUP_ALL -> channels
        GROUP_FAV -> channels.filter { it.key in favorites }
        GROUP_ARCH -> channels.filter { archiveDaysOf(it) > 0 }
        GROUP_RECENT -> recentChannels.distinct().mapNotNull { k -> channels.firstOrNull { it.key == k } }
        else -> if (isLocked(group) && !unlocked) emptyList() else channels.filter { it.group == group }
    }

    // ---------------------------------------------------------------- Gids: opschonen
    private val nameNoise = Regex("(?i)^\\s*(nl|be|vl|ned)\\s*[:|\\-\\]]\\s*|\\[(nl|be)]|\\b(uhd|fhd|hd|sd|hq|4k|8k|hevc|h265|50fps|60fps|raw|backup|vip|multi)\\b|\\(.*?\\)")
    private val qualityFhd = Regex("\\bfhd\\b|1080")
    private val qualityHd = Regex("\\bhd\\b")
    private val quality4k = Regex("\\b(4k|uhd)\\b")
    private val qualitySd = Regex("\\bsd\\b")
    private val nonKeyChars = Regex("[^a-z0-9+]")
    fun normName(name: String) = nonKeyChars.replace(nameNoise.replace(name, " ").lowercase(), "")
    /** kwaliteitsvolgorde: FHD, HD, 4K, zonder label, SD, backup */
    private fun quality(ch: Channel): Int {
        val n = ch.name.lowercase()
        return when {
            "backup" in n || "back-up" in n -> 0
            qualityFhd.containsMatchIn(n) -> 40
            qualityHd.containsMatchIn(n) -> 30
            quality4k.containsMatchIn(n) -> 20
            qualitySd.containsMatchIn(n) -> 5
            else -> 10
        }
    }
    /** voorkeur: jouw keuze, dan favoriet, dan kwaliteit; bij gelijk het laagste nummer */
    private fun rank(ch: Channel, pick: Map<String, String>) =
        (if (pick[dupKey(ch)] == ch.key) 1000 else 0) + (if (ch.key in favorites) 100 else 0) + quality(ch)
    private val rankCmp get() = store.variantPick.let { p -> compareBy<Channel> { rank(it, p) }.thenByDescending { it.number } }

    /** Eén regel per zender: per groep de voorkeursvariant (binnen deze lijst). */
    fun mergeList(list: List<Channel>): List<Channel> {
        if (!store.guideMerge) return list
        val cmp = rankCmp
        val best = list.groupBy { dupKey(it) }.mapValues { (_, v) -> v.maxWith(cmp) }
        // de gekozen variant staat op de plek van de eerste (laagste) variant, bv. NPO 1 op 1
        val seen = HashSet<String>()
        return list.mapNotNull { val k = dupKey(it); if (seen.add(k)) best[k] else null }
    }

    /** Getoond nummer: een samengevoegde zender toont het laagste nummer van zijn groep (NPO 1 = 1). */
    fun shownNumber(ch: Channel): Int {
        val vs = variants(ch)
        if (vs.isEmpty() || vs.maxWith(rankCmp).key != ch.key) return ch.number
        return minOf(ch.number, vs.minOf { it.number })
    }

    /** Hergebruik de samengevoegde Live-zenderlijst zolang zenders en voorkeuren gelijk blijven. */
    private var liveListCacheVersion = -1
    private var liveListCacheFavorites: Set<String>? = null
    private var liveListCacheRecent: List<String>? = null
    private val liveListCache = HashMap<String, List<Channel>>()
    fun liveList(group: String): List<Channel> {
        if (liveListCacheVersion != dataVersion || liveListCacheFavorites !== favorites || liveListCacheRecent !== recentChannels) {
            liveListCache.clear()
            liveListCacheVersion = dataVersion
            liveListCacheFavorites = favorites
            liveListCacheRecent = recentChannels
        }
        return liveListCache.getOrPut(group) {
            val source = list(group)
            // favorieten en recent: precies wat jij gekozen hebt, niets samenvoegen (anders verdwijnt een favoriet
            // die op een andere zender lijkt, bv. NPO 1 Extra naast NPO 1)
            if (group == GROUP_RECENT || group == GROUP_FAV) source else mergeList(source)
        }
    }

    private var groupsFor: Pair<Any?, Any?>? = null
    private var varGroups: Map<String, List<Channel>> = emptyMap()
    private var dupKeys: Map<String, String> = emptyMap()
    private fun uncachedDupKey(ch: Channel, match: Map<String, String>) =
        match[ch.key]?.let { "e:$it" } ?: "n:" + normName(ch.name)

    /** Bouw de variantenindex vóór het eerste optiemenu, buiten de UI-thread. */
    private suspend fun prepareVariants() {
        val chans = allChannels
        val matches = epgMatch
        val (keys, groups) = withContext(Dispatchers.IO) {
            val f = File(getApplication<Application>().filesDir, "variants.bin")
            var h = 17L
            for (c in chans) h = h * 31 + c.key.hashCode() * 7 + c.name.hashCode() + c.number
            val stamp = "2|${chans.size}|$h|${matches.size}|${matches.hashCode()}"
            runCatching { readVariants(f, stamp, chans) }.getOrNull() ?: run {
                val keys = chans.associate { it.key to uncachedDupKey(it, matches) }
                val groups = chans.groupBy { keys.getValue(it.key) }.filterValues { it.size > 1 }
                    .mapValues { (_, v) -> v.sortedWith(compareByDescending<Channel> { quality(it) }.thenBy { it.number }) }
                runCatching { writeVariants(f, stamp, keys, groups) }
                keys to groups
            }
        }
        if (chans === allChannels && matches === epgMatch) {
            dupKeys = keys
            varGroups = groups
            groupsFor = chans to matches
        }
    }

    /** Samenvoegresultaat bewaren: zolang zenders en gidskoppeling gelijk blijven hoeft dat niet opnieuw berekend te worden. */
    private fun writeVariants(f: File, stamp: String, keys: Map<String, String>, groups: Map<String, List<Channel>>) {
        val tmp = File(f.path + ".tmp")
        java.io.DataOutputStream(java.io.BufferedOutputStream(tmp.outputStream(), 1 shl 16)).use { o ->
            o.writeUTF(stamp)
            o.writeInt(keys.size); keys.forEach { (k, v) -> o.writeUTF(k); o.writeUTF(v) }
            o.writeInt(groups.size); groups.forEach { (k, l) -> o.writeUTF(k); o.writeInt(l.size); l.forEach { o.writeUTF(it.key) } }
        }
        tmp.renameTo(f)
    }

    private fun readVariants(f: File, stamp: String, chans: List<Channel>): Pair<Map<String, String>, Map<String, List<Channel>>>? {
        if (!f.exists()) return null
        java.io.DataInputStream(java.io.BufferedInputStream(f.inputStream(), 1 shl 16)).use { r ->
            if (r.readUTF() != stamp) return null
            val n = r.readInt(); val keys = HashMap<String, String>(n * 2)
            repeat(n) { keys[r.readUTF()] = r.readUTF() }
            val byKey = chans.associateBy { it.key }
            val g = r.readInt(); val groups = LinkedHashMap<String, List<Channel>>(g * 2)
            repeat(g) { val k = r.readUTF(); val c = r.readInt(); groups[k] = List(c) { byKey[r.readUTF()] ?: return null } }
            if (chans.any { it.key !in keys }) return null
            return keys to groups
        }
    }

    private fun groupMap(): Map<String, List<Channel>> {
        if (groupsFor?.first !== allChannels || groupsFor?.second !== epgMatch) {
            // Alleen fallback wanneer de gids/playlist op de achtergrond gewijzigd is.
            dupKeys = allChannels.associate { it.key to uncachedDupKey(it, epgMatch) }
            varGroups = allChannels.groupBy { dupKeys.getValue(it.key) }.filterValues { it.size > 1 }
                .mapValues { (_, v) -> v.sortedWith(compareByDescending<Channel> { quality(it) }.thenBy { it.number }) }
            groupsFor = allChannels to epgMatch
        }
        return varGroups
    }
    /** Alle varianten van deze zender (beste kwaliteit eerst), leeg als er maar één is. */
    fun variants(ch: Channel): List<Channel> = if (!store.guideMerge) emptyList() else groupMap()[dupKey(ch)] ?: emptyList()
    /** Knoplabel: FHD/HD/SD/4K/Backup, anders "Standaard"; dubbel label krijgt het zendernummer erbij. */
    fun variantChip(ch: Channel, all: List<Channel>): String {
        val q = nl.kijk.tv.data.ChannelNames.quality(ch.name).ifEmpty { "Standaard" }
        return if (all.count { nl.kijk.tv.data.ChannelNames.quality(it.name).ifEmpty { "Standaard" } == q } > 1) "$q ${ch.number}" else q
    }
    /** Kwaliteit kiezen: onthouden voor deze zender. */
    fun pickVariant(ch: Channel) { store.variantPick = store.variantPick + (dupKey(ch) to ch.key); dataVersion++ }

    /** Varianten van dezelfde zender (zelfde gids-koppeling, anders zelfde schone naam). */
    private fun dupKey(ch: Channel) = if (groupsFor?.first === allChannels && groupsFor?.second === epgMatch)
        dupKeys[ch.key] ?: uncachedDupKey(ch, epgMatch) else uncachedDupKey(ch, epgMatch)

    fun bumpData() { dataVersion++ }

    /** Diagnose (Gids koppelen-scherm): met welke zenders deze is samengevoegd, en welke variant OK afspeelt. */
    fun variantInfo(ch: Channel): String {
        val vs = variants(ch)
        if (vs.isEmpty()) return "Niet samengevoegd"
        val plays = vs.maxWith(rankCmp)
        return "Samengevoegd (${vs.size}): " + vs.joinToString("  ·  ") { (if (it.key == plays.key) "▶ " else "") + "${it.number} ${it.name}" }
    }

    private var dupCountsFor: Pair<Any?, Any?>? = null
    private var dupCounts: Map<String, Int> = emptyMap()
    /** "FHD", "HD", ... alleen als er van deze zender meer varianten zijn; anders "" */
    fun variantLabel(ch: Channel): String {
        if (!store.cleanNames) return ""
        val k = allChannels to epgMatch
        if (dupCountsFor?.first !== k.first || dupCountsFor?.second !== k.second) {
            dupCounts = allChannels.groupingBy { dupKey(it) }.eachCount(); dupCountsFor = k
        }
        return if ((dupCounts[dupKey(ch)] ?: 0) > 1) nl.kijk.tv.data.ChannelNames.quality(ch.name).ifEmpty { "" } else ""
    }

    /** De zenderlijst voor de Gids, met de instellingen voor verbergen en samenvoegen. */
    fun guideList(list: List<Channel>, favOnly: Boolean = false): List<Channel> {
        var l = list
        if (store.guideHideNoEpg) l = l.filter { hasEpg(it) || it.key in favorites }
        return if (favOnly) l else mergeList(l)   // alleen favorieten: elke favoriet een eigen regel
    }
    /** (verborgen zonder gids, samengevoegd) voor de uitleg in Instellingen */
    fun guideCounts(): Pair<Int, Int> {
        val all = allChannels
        val noEpg = all.count { !hasEpg(it) && it.key !in favorites }
        val withEpg = all.filter { hasEpg(it) || it.key in favorites }
        val merged = withEpg.size - withEpg.map { dupKey(it) }.distinct().size
        return noEpg to merged
    }

    fun hasEpg(ch: Channel) = ch.key in epgMatch || (ch.archiveDays > 0 && ch.streamId != null && xtream != null)

    fun nowNext(ch: Channel): List<Programme> {
        val cid = epgMatch[ch.key] ?: return emptyList()
        val l = nowNextById[cid] ?: return emptyList()
        val shifted = shiftedNowNext.getOrPut(cid) {
            val delta = offset
            if (delta == 0L) l else l.map { it.copy(start = it.start + delta, stop = it.stop + delta) }
        }
        // Blijf verlopen programma's filteren met de actuele klok, ook tussen EPG-verversingen.
        return shifted.filter { it.stop > now }
    }

    /** Gids uit XMLTV, aangevuld met de terugkijkgids van de server voor oudere programma's. */
    /** Lokale gids (snel) en, alleen als archive = true en echt nodig, de terugkijkgids van de aanbieder erbij. */
    suspend fun programmes(ch: Channel, from: Long, to: Long, archive: Boolean = true): List<Programme> = withContext(Dispatchers.IO) {
        val cacheKey = "${ch.key}:${epgMatch[ch.key]}:${epgOffsetMinutes}:$from:$to:$archive"
        val cached = guideProgrammeCache.get(cacheKey)
        if (cached != null && System.currentTimeMillis() - cached.first < 3 * 60_000L) return@withContext cached.second
        val f = from - offset; val t = to - offset
        val cid = epgMatch[ch.key]
        var lst = if (cid != null) epg.programmes(cid, f, t) else emptyList()
        val xt = xtream
        if (archive && xt != null && ch.archiveDays > 0 && ch.streamId != null && f < System.currentTimeMillis()) {
            val earliest = lst.minOfOrNull { it.start } ?: cid?.let { epg.earliest(it) }
            if (earliest == null || f < earliest) {
                val older = archiveEpg(xt, ch.streamId).filter { it.stop > f && it.start < t && (earliest == null || it.stop <= earliest + 5 * MINUTE) }
                lst = EpgRepository.dedupe(older + lst)
            }
        }
        val result = lst.map { it.copy(start = it.start + offset, stop = it.stop + offset) }
        guideProgrammeCache.put(cacheKey, System.currentTimeMillis() to result)
        result
    }

    /** Verwarm alleen de eerste lokale gidsregels op IO; geen netwerkcalls of extra UI-werk. */
    private fun warmFirstGuideRows() {
        val matches = epgMatch
        val candidates = channels.asSequence()
            .filter { matches.containsKey(it.key) }
            .distinctBy { matches[it.key] }
            .take(12).map { it.key to matches.getValue(it.key) }.toList()
        val timeOffset = offset
        val minutesOffset = epgOffsetMinutes
        val start = System.currentTimeMillis().let { it - Math.floorMod(it, 30 * MINUTE) }
        val bucket = start - Math.floorMod(start, 6 * HOUR)
        val from = bucket - HOUR
        val to = bucket + 6 * HOUR + 2 * HOUR + HOUR
        viewModelScope.launch(Dispatchers.IO) {
            for ((key, cid) in candidates) {
                val cacheKey = "$key:$cid:$minutesOffset:$from:$to"
                if (guideProgrammeCache.get(cacheKey) != null) continue
                runCatching {
                    // Alleen opslaan wanneer het hele venster lokaal beschikbaar is.
                    // Anders moet de normale gidsfunctie terugkijkdata kunnen aanvullen.
                    if (epg.earliest(cid)?.let { it <= from - timeOffset } != true) return@runCatching
                    val result = epg.programmes(cid, from - timeOffset, to - timeOffset)
                        .map { it.copy(start = it.start + timeOffset, stop = it.stop + timeOffset) }
                    guideProgrammeCache.put(cacheKey, System.currentTimeMillis() to result)
                }
            }
        }
    }

    private suspend fun archiveEpg(xt: Xtream, sid: String): List<Programme> {
        archCache.get(sid)?.let { if (System.currentTimeMillis() - it.first < 30 * MINUTE) return it.second }
        return archGate.withPermit {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()   // regel al uit beeld: niet meer downloaden
            archCache.get(sid)?.let { if (System.currentTimeMillis() - it.first < 30 * MINUTE) return@withPermit it.second }
            val l = try { xt.archiveEpg(sid) } catch (e: Exception) { nl.kijk.tv.data.ImageLog.add("terugkijkgids $sid: ${e.message ?: e.javaClass.simpleName}"); emptyList() }
            archCache.put(sid, System.currentTimeMillis() to l)
            l
        }
    }
    /** Is de terugkijkgids nodig voor dit venster? Alleen als het venster vóór de lokale gids begint. */
    suspend fun needsArchive(ch: Channel, viewFrom: Long): Boolean = withContext(Dispatchers.IO) {
        if (xtream == null || ch.archiveDays <= 0 || ch.streamId == null) return@withContext false
        val t = viewFrom - offset
        if (t >= System.currentTimeMillis()) return@withContext false
        val earliest = epgMatch[ch.key]?.let { epg.earliest(it) } ?: return@withContext true
        t < earliest
    }

    fun canCatchup(ch: Channel, p: Programme, at: Long = now): Boolean { val d = archiveDaysOf(ch); return p.stop <= at && d > 0 && p.start > at - d * DAY }
    fun canRestart(ch: Channel, p: Programme, at: Long = now): Boolean { val d = archiveDaysOf(ch); return d > 0 && p.start <= at && p.start > at - d * DAY }

    private var archAltFor: Pair<Any?, Any?>? = null
    private var archAlt: Map<String, Channel> = emptyMap()
    private val plusShift = Regex("\\+\\s*\\d")
    /**
     * Stream om terug te kijken: de zender zelf, anders een andere stream van hetzelfde kanaal (zelfde gids-koppeling
     * of naam) die wel terugkijken heeft. Kanalen die later uitzenden (+1) worden nooit door elkaar gehaald.
     * Werkt los van de instelling "samenvoegen". Live blijft altijd de eigen stream.
     */
    fun archiveSource(ch: Channel): Channel? {
        if (ch.archiveDays > 0) return ch
        if (archAltFor?.first !== allChannels || archAltFor?.second !== epgMatch) {
            val m = HashMap<String, Channel>()
            groupMap().values.forEach { g ->
                g.filter { it.archiveDays == 0 }.forEach { c ->
                    val shifted = plusShift.containsMatchIn(c.name)
                    g.filter { it.archiveDays > 0 && plusShift.containsMatchIn(it.name) == shifted }
                        .maxByOrNull { it.archiveDays }?.let { m[c.key] = it }
                }
            }
            archAlt = m; archAltFor = allChannels to epgMatch
        }
        return archAlt[ch.key]
    }
    /** Dagen terugkijken voor dit kanaal (eigen stream of de vervanger). */
    fun archiveDaysOf(ch: Channel): Int = archiveSource(ch)?.archiveDays ?: 0

    fun catchupUrl(chIn: Channel, start: Long, stop: Long): String {
        val ch = archiveSource(chIn) ?: chIn   // terugkijken via de stream die het heeft
        val s = start - offset; val e = stop - offset
        val xt = xtream
        return if (xt != null && ch.streamId != null && ch.catchupSource == null)
            xt.timeshiftUrl(ch.streamId, s, ((e - s) / MINUTE + 1).toInt().coerceAtLeast(1), serverOffset)
        else Catchup.m3uUrl(ch, s, e)
    }

    var vodFavs by mutableStateOf(store.vodFavs); private set
    fun isFav(m: Movie) = vodFavs.any { it.kind == "movie" && it.id == m.id }
    fun isFav(s: Show) = vodFavs.any { it.kind == "show" && it.id == s.id }
    fun toggleFav(m: Movie) = toggleVod(Recent("movie", m.id, m.name, m.poster, m.categoryId, m.url))
    fun toggleFav(s: Show) { toggleVod(Recent("show", s.id, s.name, s.poster, s.categoryId, null)); if (isFav(s)) markSeen(s) }

    private fun showUpdated(s: Show): Long? = s.updated ?: showIndex.firstOrNull { it.id == s.id }?.updated
    /** Favoriete serie met een nieuwe aflevering sinds je hem voor het laatst opende. */
    fun isNew(s: Show): Boolean {
        if (!isFav(s)) return false
        val u = showUpdated(s) ?: return false
        val seen = store.seenShow(s.id)
        return seen in 1 until u
    }
    fun markSeen(s: Show) { showUpdated(s)?.let { store.setSeenShow(s.id, it) } }
    private fun baselineFavShows() {
        vodFavs.filter { it.kind == "show" && store.seenShow(it.id) == 0L }.forEach { r -> showIndex.firstOrNull { it.id == r.id }?.updated?.let { store.setSeenShow(r.id, it) } }
    }

    // ---- herinneringen
    var reminders by mutableStateOf(store.reminders); private set
    var dueReminder by mutableStateOf<nl.kijk.tv.data.Reminder?>(null); private set
    fun hasReminder(ch: Channel, p: Programme) = reminders.any { it.channelKey == ch.key && it.start == p.start }
    fun toggleReminder(ch: Channel, p: Programme) {
        reminders = if (hasReminder(ch, p)) reminders.filter { !(it.channelKey == ch.key && it.start == p.start) }
        else reminders + nl.kijk.tv.data.Reminder(ch.key, ch.name, p.start, p.stop, p.title)
        store.reminders = reminders
        notice = if (hasReminder(ch, p)) "🔔 Herinnering gezet: ${p.title} om ${Format.time(p.start)}" else "Herinnering verwijderd"
    }
    fun dismissReminder() { dueReminder = null }
    private fun checkReminders() {
        val t = System.currentTimeMillis()
        val due = reminders.firstOrNull { it.start - 30_000 <= t && t < it.stop }
        val keep = reminders.filter { it.stop > t && it != due }
        if (due != null && dueReminder == null) dueReminder = due
        if (keep.size != reminders.size) { reminders = keep; store.reminders = keep }
    }

    // ---- bijwerken vanuit de app (GitHub-releases)
    data class UpdateInfo(val build: Int, val url: String)
    var update by mutableStateOf<UpdateInfo?>(null); private set
    var updateStatus by mutableStateOf<String?>(null); private set
    private var updating = false
    /** Alleen op dit apparaat (niet gesynchroniseerd): ook testversies aanbieden. */
    private val devicePrefs = app.getSharedPreferences("kijk_device", 0)
    var betaUpdates by mutableStateOf(devicePrefs.getBoolean("beta", false)); private set
    fun setBeta(on: Boolean) { betaUpdates = on; devicePrefs.edit().putBoolean("beta", on).apply(); update = null; checkUpdate(manual = true) }
    fun checkUpdate(manual: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            if (manual) updateStatus = "Controleren…"
            try {
                // testversies (pre-releases) alleen als dit apparaat dat wil; "latest" slaat ze altijd over
                val j = if (betaUpdates) {
                    val a = org.json.JSONArray(Net.text("https://api.github.com/repos/Tim-Brass/Kijk/releases?per_page=100"))
                    (0 until a.length()).map { a.getJSONObject(it) }.filter { !it.optBoolean("draft") }
                        .maxByOrNull { it.optString("tag_name").removePrefix("build-").toIntOrNull() ?: 0 } ?: JSONObject()
                } else JSONObject(Net.text("https://api.github.com/repos/Tim-Brass/Kijk/releases/latest"))
                val n = j.optString("tag_name").removePrefix("build-").toIntOrNull() ?: 0
                val test = j.optBoolean("prerelease")
                val assets = j.optJSONArray("assets")
                val url = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk") }?.optString("browser_download_url")
                if (n > BuildConfig.VERSION_CODE && url != null) { update = UpdateInfo(n, url); updateStatus = "${if (test) "Testversie" else "Versie"} ${Versions.name(n)} staat klaar · OK om bij te werken" }
                else if (manual) updateStatus = "Je hebt de nieuwste versie (${BuildConfig.VERSION_NAME})"
            } catch (e: Exception) { if (manual) updateStatus = "Controleren mislukt: ${e.message ?: e.javaClass.simpleName}" }
        }
    }
    fun installUpdate(ctx: android.content.Context) {
        val u = update ?: return checkUpdate(manual = true)
        if (updating) return
        val pm = ctx.packageManager
        if (android.os.Build.VERSION.SDK_INT >= 26 && !pm.canRequestPackageInstalls()) {
            updateStatus = "Sta eerst toe dat deze app apps mag installeren, kies daarna opnieuw Bijwerken"
            notice = updateStatus
            try {
                ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + ctx.packageName))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) { notice = "Zet bij de tv-instellingen 'Onbekende apps installeren' aan voor deze app" }
            return
        }
        updating = true
        viewModelScope.launch {
            try {
                val f = withContext(Dispatchers.IO) {
                    val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
                    val out = File(dir, "Kijk.apk")
                    Net.open(u.url) { d, t -> updateStatus = if (t > 0) "Downloaden ${d * 100 / t}%" else "Downloaden…"; notice = updateStatus }
                        .use { input -> out.outputStream().use { input.copyTo(it) } }
                    out
                }
                updateStatus = "Installeren…"; notice = null
                val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                updateStatus = "Bijwerken mislukt: ${e.message ?: e.javaClass.simpleName}"; notice = "✕ $updateStatus"
            } finally { updating = false }
        }
    }
    private fun toggleVod(r: Recent) {
        val has = vodFavs.any { it.kind == r.kind && it.id == r.id }
        vodFavs = if (has) vodFavs.filter { !(it.kind == r.kind && it.id == r.id) } else listOf(r) + vodFavs
        store.vodFavs = vodFavs
    }
    fun favMovies(): List<Movie> = vodFavs.filter { it.kind == "movie" }.map { Movie(it.id, it.name, it.poster, it.categoryId, it.url ?: "", null, null) }
    fun favShows(): List<Show> = vodFavs.filter { it.kind == "show" }.map { r -> Show(r.id, r.name, r.poster, r.categoryId, null, null, null, showIndex.firstOrNull { it.id == r.id }?.updated) }

    fun toggleFavorite(ch: Channel) {
        favorites = if (ch.key in favorites) favorites - ch.key else favorites + ch.key
        store.favorites = favorites
    }

    fun watched(ch: Channel) {
        store.lastChannel = ch.key; store.addRecentChannel(ch.key); recentChannels = store.recentChannels
    }

    fun updateHiddenGroups(v: Set<String>) { hidden = v; store.hiddenGroups = v; applyHidden() }
    fun updateHiddenMovieCats(v: Set<String>) { hiddenMovieCats = v; store.hiddenMovieCats = v; recomputeNewest() }
    fun updateHiddenShowCats(v: Set<String>) { hiddenShowCats = v; store.hiddenShowCats = v; recomputeNewest() }

    fun unlock() { unlocked = true; applyHidden() }
    fun relock() { unlocked = false; applyHidden() }
    fun setLock(on: Boolean) { lockOn = on; store.lockOn = on; unlocked = false; applyHidden() }

    fun setEpgOffset(m: Int) { epgOffsetMinutes = m; store.epgOffsetMinutes = m; shiftedNowNext.clear(); dataVersion++; viewModelScope.launch { refreshNowNext() } }
    fun updateSubStyle(s: SubStyle) { subStyle = s; store.subStyle = s }

    suspend fun epgSearch(q: String): List<EpgHit> = withContext(Dispatchers.IO) { epg.search(q) }
    fun linkEpg(name: String, cid: String?) {
        store.epgLinks = if (cid == null) store.epgLinks - name else store.epgLinks + (name to cid)
        viewModelScope.launch { epgMatch = withContext(Dispatchers.IO) { epg.match(allChannels, store.epgLinks) }; refreshNowNext(); dataVersion++ }
    }
    private var statsCache: Pair<Long, nl.kijk.tv.data.EpgStats>? = null
    /** Uitleg bij de extra gids: hoeveel zenders erin staan en welke playlist-zenders hij aanvult. */
    fun epgExtraText(): String {
        val n = epg.extraCount() ?: return "nog niet geladen · kies Gids nu bijwerken"
        val rx = Regex("^x\\d+:")
        val used = allChannels.filter { c -> epgMatch[c.key]?.let { rx.containsMatchIn(it) } == true }
            .map { it.name.replace(Regex("(?i)\\b(fhd|uhd|hd|sd|4k)\\b"), "").trim() }.distinct()
        return "$n zenders in extra gids · " + if (used.isEmpty()) "vult niets aan (geen ontbrekende zender gevonden)"
            else "vult aan: " + used.take(4).joinToString(", ") + if (used.size > 4) " en ${used.size - 4} meer" else ""
    }

    fun epgStatsText(): String {
        // tellen in de gids-database is zwaar: alleen opnieuw na een gidsupdate
        val upd0 = epg.updated()
        val s = statsCache?.takeIf { it.first == upd0 && upd0 > 0 }?.second ?: epg.stats().also { statsCache = upd0 to it }
        if (s.programmes == 0) return "Nog geen gidsgegevens"
        val upd = epg.updated().takeIf { it > 0 }?.let { " · bijgewerkt ${Format.dayTime(it)}" } ?: ""
        val icons = epg.iconStats()?.let { (w, t, h) ->
            if (t == 0) "" else if (w == 0) " · afbeeldingen in gids: geen" else " · afbeeldingen in gids: ${w * 100 / t}%" + (if (h.isNotBlank()) " ($h)" else "")
        } ?: " · afbeeldingen in gids: telt bij volgende download"
        return "${s.programmes} programma's · ${channels.count { it.key in epgMatch }} van ${channels.size} zenders gekoppeld$upd$icons"
    }

    // ---------------------------------------------------------------- films en series
    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> cached(key: String, load: (VodSource) -> T): T? {
        val src = vod ?: return null
        if (vodCache.containsKey(key)) return vodCache[key] as T
        return withContext(Dispatchers.IO) { load(src) }.also { vodCache[key] = it }
    }
    suspend fun movieCategories(): List<VodCategory> = cached("mc") { it.movieCategories() } ?: emptyList()
    suspend fun movies(cat: String): List<Movie> = cached("m:$cat") { it.movies(cat) } ?: emptyList()
    suspend fun movieInfo(m: Movie): MovieInfo? = try { cached("mi:${m.id}") { it.movieInfo(m) } } catch (_: Exception) { null }
    suspend fun showCategories(): List<VodCategory> = cached("sc") { it.showCategories() } ?: emptyList()
    suspend fun shows(cat: String): List<Show> = cached("s:$cat") { it.shows(cat) } ?: emptyList()
    /** Sfeerbeeld voor een live programma (favorietenkaartjes); null = huidige achtergrond houden. */
    fun programBackdropCached(title: String) = posters.programBackdropCached(title)
    suspend fun programBackdrop(title: String) = posters.programBackdrop(title)

    /** Omschrijving, trailer en cast/crew van TMDB (alleen bij het openen van een titel; daarna onthouden). */
    suspend fun movieExtras(m: Movie, info: MovieInfo?): nl.kijk.tv.data.TitleExtras? =
        posters.extras("movie", m.id, m.name, info?.year ?: m.year, info?.tmdb)
    suspend fun showExtras(s: Show, d: ShowDetails?): nl.kijk.tv.data.TitleExtras? =
        posters.extras("tv", s.id, s.name, s.year, d?.tmdb)
    suspend fun showDetails(s: Show): ShowDetails? = cached("sd:${s.id}") { it.showDetails(s) }

    fun continueMovies(): List<Movie> = store.recent.filter { it.kind == "movie" && store.progress("m:" + it.id)?.resumable == true }
        .map { Movie(it.id, it.name, it.poster, it.categoryId, it.url ?: "", null, null) }
    fun continueShows(): List<Show> = store.recent.filter { it.kind == "show" && store.lastEpisodes.containsKey(it.id) }
        .map { Show(it.id, it.name, it.poster, it.categoryId, null, null, null) }
    fun addRecentMovie(m: Movie) = store.addRecent(Recent("movie", m.id, m.name, m.poster, m.categoryId, m.url))
    fun addRecentShow(s: Show) = store.addRecent(Recent("show", s.id, s.name, s.poster, s.categoryId, null))

    // ---------------------------------------------------------------- zoeken
    suspend fun search(q0: String): SearchResult {
        val q = q0.trim().lowercase()
        if (q.length < 2) return SearchResult(emptyList(), emptyList(), emptyList(), emptyList())
        fun rank(n: String) = n.lowercase().let { if (it.startsWith(q)) 0 else if (" $q" in it) 1 else 2 }
        val chans = channels.filter { q in it.name.lowercase() }.sortedBy { rank(it.name) }.take(40)
        val at = System.currentTimeMillis()
        val byCid = HashMap<String, MutableList<Channel>>()
        val visible = channels.associateBy { it.key }
        epgMatch.forEach { (k, cid) -> visible[k]?.let { byCid.getOrPut(cid) { ArrayList() } += it } }
        val progs = withContext(Dispatchers.IO) { epg.find(q0.trim(), at - 7 * DAY - offset, at + 2 * DAY - offset) }
            .flatMap { f -> (byCid[f.cid] ?: emptyList()).map { it to f.p.copy(start = f.p.start + offset, stop = f.p.stop + offset) } }
            .filter { (c, p) -> p.stop > at || canCatchup(c, p, at) }
            .sortedWith(compareBy({ (_, p) -> if (p.isLive(at)) 0 else if (p.start > at) 1 else 2 }, { (_, p) -> kotlin.math.abs(p.start - at) }))
            .take(60)
        return SearchResult(chans, progs, emptyList(), emptyList())
    }

    // ---- zoekindex voor films en series: één keer per dag ophalen en op de tv bewaren, zodat zoeken direct gaat
    var vodIndexReady by mutableStateOf(false); private set
    var vodIndexStatus by mutableStateOf<String?>(null); private set
    var movieIndex: List<Movie> = emptyList(); private set
    var showIndex: List<Show> = emptyList(); private set
    private var indexJob: kotlinx.coroutines.Job? = null
    private val indexFile get() = File(getApplication<Application>().filesDir, "vod_index.tsv")

    fun ensureVodIndex(force: Boolean = false) {
        val src = vod ?: return
        if (indexJob?.isActive == true || (vodIndexReady && !force)) return
        indexJob = viewModelScope.launch(Dispatchers.IO) {
            val f = indexFile
            val tag = "v3:" + store.playlistUrl.hashCode()
            try {
                val fresh = !force && f.exists() && System.currentTimeMillis() - f.lastModified() < DAY
                if (fresh && readIndex(f, tag) && movieIndex.isNotEmpty()) { vodIndexReady = true; baselineFavShows(); recomputeNewest(); refreshReleaseDates(); return@launch }
                vodIndexStatus = "Films ophalen voor zoeken…"
                step(4) { it.copy(note = "Films ophalen") }
                var m = runCatching { src.movies(null) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; emptyList() }
                // sommige servers geven de complete lijst niet in één keer: dan per categorie ophalen
                if (m.isEmpty()) {
                    val cats = runCatching { src.movieCategories() }.getOrDefault(emptyList())
                    val all = ArrayList<Movie>()
                    cats.forEachIndexed { i, c ->
                        vodIndexStatus = "Films ophalen voor zoeken (${i + 1}/${cats.size})…"
                        runCatching { src.movies(c.id) }.onSuccess { all += it }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    }
                    m = all
                }
                vodIndexStatus = "Series ophalen voor zoeken…"
                step(4) { it.copy(note = "Series ophalen") }
                val sh = src.shows(null)
                movieIndex = m; showIndex = sh.map { it.copy(plot = null) }
                vodIndexReady = true; vodIndexStatus = null
                baselineFavShows()
                writeIndex(f, tag)
                recomputeNewest()
                refreshReleaseDates()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Throwable) {
                if (f.exists() && readIndex(f, tag)) vodIndexReady = true   // oude index is beter dan niets
                vodIndexStatus = if (vodIndexReady) null else "Films en series zoeken lukt nu niet (${e.javaClass.simpleName})"
            }
        }
    }

    private fun clean(t: String?) = (t ?: "").replace('\t', ' ').replace('\n', ' ')
    private fun writeIndex(f: File, tag: String) {
        val tmp = File(f.path + ".tmp")
        tmp.bufferedWriter().use { w ->
            w.write("#$tag\n")
            movieIndex.forEach { w.write("m\t${clean(it.id)}\t${clean(it.name)}\t${clean(it.poster)}\t${clean(it.categoryId)}\t${clean(it.url)}\t${clean(it.year)}\t${it.added ?: ""}\n") }
            showIndex.forEach { w.write("s\t${clean(it.id)}\t${clean(it.name)}\t${clean(it.poster)}\t${clean(it.categoryId)}\t\t${clean(it.year)}\t${it.updated ?: ""}\t${clean(it.released)}\n") }
        }
        tmp.renameTo(f)
    }
    private fun readIndex(f: File, tag: String): Boolean = try {
        val m = ArrayList<Movie>(); val sh = ArrayList<Show>()
        var ok = false
        f.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.startsWith("#")) { ok = line.drop(1) == tag; if (!ok) break; continue }
                val c = line.split('\t')
                if (c.size < 7) continue
                val poster = c[3].ifEmpty { null }; val year = c[6].ifEmpty { null }
                if (c[0] == "m") m += Movie(c[1], c[2], poster, c[4], c[5], null, year, c.getOrNull(7)?.toLongOrNull())
                else sh += Show(c[1], c[2], poster, c[4], null, null, year, c.getOrNull(7)?.toLongOrNull(), c.getOrNull(8)?.ifEmpty { null })
            }
        }
        if (ok) { movieIndex = m; showIndex = sh }
        ok
    } catch (_: Exception) { false }

    // ---------------------------------------------------------------- sport op Thuis (F1 en PSV)
    private val sports = nl.kijk.tv.data.Sports(getApplication<Application>().filesDir)
    var f1 by mutableStateOf<nl.kijk.tv.data.F1Weekend?>(null); private set
    var psvMatch by mutableStateOf<nl.kijk.tv.data.Match?>(null); private set
    /** Live stand van psvMatch (alleen rond de wedstrijd ververst, elke minuut zolang Kijk in beeld is). */
    var liveScore by mutableStateOf<nl.kijk.tv.data.LiveScore?>(null); private set
    private var liveFor = ""
    private suspend fun pollLiveScore() {
        val m = psvMatch ?: return
        val now = System.currentTimeMillis()
        if (m.eventId != liveFor) { liveScore = null; liveFor = m.eventId }
        if (now < m.start - 5 * MINUTE || now > m.start + 150 * MINUTE) return   // alleen rond de wedstrijd
        if (liveScore?.state == "post") return                                     // afgelopen: niet meer vragen
        val prev = liveScore
        withContext(Dispatchers.IO) { runCatching { sports.liveScore(m) }.getOrNull() }?.let { liveScore = it; goalAlert(m, prev, it) }
    }

    /** Sportmelding rechtsboven (goal, F1-sessie); verdwijnt vanzelf. */
    data class SportAlert(val title: String, val line: String, val where: String?, val logo: String?, val at: Long = System.currentTimeMillis())
    var sportAlert by mutableStateOf<SportAlert?>(null)
    private fun goalAlert(m: nl.kijk.tv.data.Match, prev: nl.kijk.tv.data.LiveScore?, now: nl.kijk.tv.data.LiveScore) {
        if (prev == null || now.home + now.away <= prev.home + prev.away) return
        val oranje = m.team == "Oranje"
        val homeScored = now.home > prev.home
        val team = if (homeScored) m.home else m.away
        val mine = if (m.psvHome == homeScored) m.team else null      // het eigen team (PSV of Oranje) scoorde
        val min = now.clock.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        if (mine != null) { if (oranje) { if (store.ambiOranje) ambiOranje() } else if (store.ambiPsv) ambiFlash(nl.kijk.tv.data.Ambilight.PSV) }
        if (if (oranje) store.alertGoalOranje else store.alertGoalPsv) sportAlert = SportAlert(if (mine != null) "⚽  Goal $team!" else "⚽  Goal $team",
            "${m.home} ${now.home} – ${now.away} ${m.away}$min", psvTv?.channel?.name?.let { nl.kijk.tv.ui.shortName(it) },
            if (homeScored) m.homeLogo else m.awayLogo)
    }
    // ---------------------------------------------------------------- noodmeldingen (NL-Alert, AMBER Alert)
    /** Wordt getoond tot je op OK drukt; daarna onthouden als gelezen. */
    var emergency by mutableStateOf<nl.kijk.tv.data.Emergency?>(null); private set
    private var emergencyQueue: List<nl.kijk.tv.data.Emergency> = emptyList()
    private suspend fun checkEmergencies() {
        val useAmber = store.alertAmber; val useNl = store.alertNl
        if (!useAmber && !useNl) { emergency = null; emergencyQueue = emptyList(); return }
        val found = withContext(Dispatchers.IO) {
            (if (useAmber) runCatching { nl.kijk.tv.data.Alerts.amber() }.getOrDefault(emptyList()) else emptyList()) +
                (if (useNl) runCatching { nl.kijk.tv.data.Alerts.nlAlert(HOME_LAT, HOME_LON) }.getOrDefault(emptyList()) else emptyList())
        }
        val seen = store.emergencySeen
        emergencyQueue = found.filter { it.id !in seen }
        // ingetrokken of afgelopen terwijl hij nog in beeld stond: weghalen
        if (emergency != null && found.none { it.id == emergency?.id }) emergency = null
        if (emergency == null) emergency = emergencyQueue.firstOrNull()
    }
    fun dismissEmergency() {
        val e = emergency ?: return
        store.emergencySeen = store.emergencySeen + e.id
        emergencyQueue = emergencyQueue.filter { it.id != e.id }
        emergency = emergencyQueue.firstOrNull()
    }

    // ---------------------------------------------------------------- Ambilight bij een goal (alleen Philips)
    val ambi = nl.kijk.tv.data.Ambilight { listOfNotNull("127.0.0.1", nl.kijk.tv.phone.PhoneServer.address()?.substringBefore(':')).distinct() }
    var ambiStatus by mutableStateOf<String?>(null); private set
    var ambiPaired by mutableStateOf(false); private set
    private val ambiBusy = java.util.concurrent.atomic.AtomicBoolean(false)
    private fun ambiLoad() { ambi.user = devicePrefs.getString("ambiUser", "").orEmpty(); ambi.pass = devicePrefs.getString("ambiPass", "").orEmpty(); ambiPaired = ambi.paired }
    /** Stap 1; [onPin] wordt aangeroepen als de tv een pincode toont. */
    fun ambiPairStart(onPin: () -> Unit) {
        ambiStatus = "Verbinden met de tv…"
        viewModelScope.launch {
            val err = withContext(Dispatchers.IO) { ambi.pairRequest() }
            if (err == null) { ambiStatus = "Voer de pincode in die de tv toont"; onPin() } else ambiStatus = "✕ $err"
        }
    }
    fun ambiPairFinish(pin: String) {
        ambiStatus = "Koppelen…"
        viewModelScope.launch {
            val err = withContext(Dispatchers.IO) { ambi.pairGrant(pin) }
            if (err == null) {
                devicePrefs.edit().putString("ambiUser", ambi.user).putString("ambiPass", ambi.pass).apply()
                ambiPaired = true; ambiStatus = "Gekoppeld"; ambiFlash(nl.kijk.tv.data.Ambilight.PSV)
            } else ambiStatus = "✕ $err"
        }
    }
    fun ambiUnpair() { ambi.user = ""; ambi.pass = ""; devicePrefs.edit().remove("ambiUser").remove("ambiPass").apply(); ambiPaired = false; ambiStatus = null }
    fun ambiFlash(rgb: Triple<Int, Int, Int>) = ambiRun { ambi.flash(rgb) }
    /** Goal Oranje: draaiende vlag oranje-rood-wit-blauw. */
    fun ambiOranje() = ambiRun { ambi.flagLoop() }
    /** Start F1-sessie: rood lichtje dat rond de tv rijdt. */
    fun ambiF1() = ambiRun { ambi.raceLap() }
    private fun ambiRun(effect: () -> Boolean) {
        if (!ambi.paired || !ambiBusy.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!effect()) withContext(Dispatchers.Main) { ambiStatus = "✕ Ambilight reageert niet" }
            } finally { ambiBusy.set(false) }
        }
    }

    private val f1Told = HashSet<String>()
    private fun checkF1Start() {
        val w = f1 ?: return
        if (!store.alertF1 && !(store.ambiF1 && ambi.paired)) return
        val now = System.currentTimeMillis()
        w.sessions.firstOrNull { now >= it.start && now < it.start + 3 * MINUTE }?.let { s ->
            if (f1Told.add("${w.round}:${s.name}")) {
                if (store.ambiF1) ambiF1()
                if (store.alertF1) sportAlert = SportAlert("🏁  F1: ${s.name} begint", w.name, f1Tv?.channel?.name?.let { nl.kijk.tv.ui.shortName(it) }, nl.kijk.tv.data.Sports.F1_LOGO)
            }
        }
    }
    var eredivisie by mutableStateOf<nl.kijk.tv.data.Table?>(null); private set
    /** Waar het te zien is: zender + programma uit de gids (of alleen de vaste reservezender). */
    var f1Tv by mutableStateOf<SportTv?>(null); private set
    var psvTv by mutableStateOf<SportTv?>(null); private set
    private var sportWakeJob: Job? = null
    private var sportsAt = 0L
    private var sportsJob: Job? = null

    /** Hooguit eens per 3 uur ophalen (en direct na een afgelopen sessie/wedstrijd); op de achtergrond. */
    fun refreshSports() {
        if (sportsJob?.isActive == true) return
        val now = System.currentTimeMillis()
        val passed = (f1?.sessions?.lastOrNull()?.start ?: Long.MAX_VALUE) + 3 * HOUR < now || (psvMatch?.start ?: Long.MAX_VALUE) + 2 * HOUR < now
        if (now - sportsAt < 3 * HOUR && !passed) return   // niet tussendoor zoeken: dat gebeurt bij ophalen en op het begintijdstip
        sportsJob = viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { sports.f1() }.getOrNull()?.let { f1 = it }
                runCatching { sports.nextMatch() }.getOrNull()?.let { psvMatch = it }
                runCatching { sports.eredivisie() }.getOrNull()?.let { eredivisie = it }
            }
            sportsAt = System.currentTimeMillis()
            findSportOnTv()
        }
    }

    /** Zoek de eerstvolgende sessie/wedstrijd in de gids (of neem de vaste zender), zodat OK de zender kan aanzetten. */
    fun findSportOnTv() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            f1?.let { w ->
                val next = w.sessions.firstOrNull { it.start + 2 * HOUR > now }
                f1Tv = next?.let { s ->
                    findOnTv(listOf("formule 1", "formula 1", "grand prix", "f1"), s.start)?.let { SportTv(it.first, it.second) }
                        ?: channelByKey(store.sportF1Channel)?.let { SportTv(it, null) }
                }
            }
            psvMatch?.let { m ->
                psvTv = findOnTv(if (m.team == "PSV") listOf("psv") else listOf("nederland", "oranje"), m.start)?.let { SportTv(it.first, it.second) }
                    ?: channelByKey(store.sportFootballChannel)?.let { SportTv(it, null) }
            }
            scheduleSportWake()
        }
    }

    /** Op het begintijdstip van de volgende sessie/wedstrijd nog één keer in de gids kijken (niet tussendoor). */
    private fun scheduleSportWake() {
        sportWakeJob?.cancel()
        val now = System.currentTimeMillis()
        val next = (f1?.sessions.orEmpty().map { it.start } + listOfNotNull(psvMatch?.start)).filter { it > now }.minOrNull() ?: return
        sportWakeJob = viewModelScope.launch { delay(next - now + 30_000); findSportOnTv() }
    }

    private fun channelByKey(key: String): Channel? = key.takeIf { it.isNotEmpty() }?.let { k -> allChannels.firstOrNull { it.key == k } }

    /** Herinnering voor een sporttegel: met het programma uit de gids, of zelf gemaakt voor de vaste zender. */
    fun toggleSportReminder(tv: SportTv, start: Long, title: String) {
        val p = tv.programme
        if (p != null) { toggleReminder(tv.channel, p); return }
        val has = reminders.any { it.channelKey == tv.channel.key && it.start == start }
        reminders = if (has) reminders.filter { !(it.channelKey == tv.channel.key && it.start == start) }
        else reminders + nl.kijk.tv.data.Reminder(tv.channel.key, tv.channel.name, start, start + 2 * HOUR, title)
        store.reminders = reminders
        notice = if (!has) "🔔 Herinnering gezet: $title om ${Format.time(start)}" else "Herinnering verwijderd"
    }
    fun hasSportReminder(tv: SportTv?, start: Long) = tv != null && reminders.any { it.channelKey == tv.channel.key && it.start == (tv.programme?.start ?: start) }

    fun setSportChannel(football: Boolean, key: String) {
        if (football) store.sportFootballChannel = key else store.sportF1Channel = key
        findSportOnTv()
    }

    private suspend fun findOnTv(words: List<String>, start: Long): Pair<Channel, Programme>? {
        for (w in words) {
            val hit = runCatching { search(w).programmes }.getOrDefault(emptyList())
                .filter { (_, p) -> p.start <= start + 20 * MINUTE && p.stop > start }
                .minByOrNull { (_, p) -> kotlin.math.abs(p.start - start) }
            if (hit != null) return hit
        }
        return null
    }

    // ---------------------------------------------------------------- posters van buiten (TVmaze / TMDB)
    val posters = nl.kijk.tv.data.Posters(getApplication<Application>().filesDir) { github.tmdbKey }

    // ---------------------------------------------------------------- jeugdvoetbal (programmapagina van de club)
    private val jeugd = nl.kijk.tv.data.Jeugd(getApplication<Application>().filesDir)
    var youth by mutableStateOf<nl.kijk.tv.data.YouthState?>(null); private set
    var youthBusy by mutableStateOf(false); private set
    val youthTeams get() = nl.kijk.tv.data.Jeugd.teams(store.jeugdTeams)
    /** Hooguit eens per uur (of [force]); op de achtergrond, de laatst bekende gegevens blijven staan. */
    fun syncYouth(force: Boolean = false) {
        if (youthBusy) return
        val last = youth?.synced ?: 0
        if (!force && System.currentTimeMillis() - last < 3_600_000L && youth?.error == null) return
        if (!force && youth?.error != null && System.currentTimeMillis() - last < 3_600_000L && last > 0) return
        if (store.jeugdUrl.isBlank() || youthTeams.isEmpty()) return
        youthBusy = true
        viewModelScope.launch {
            val st = withContext(Dispatchers.IO) { jeugd.sync(store.jeugdUrl, youthTeams) }
            youth = st; youthBusy = false
        }
    }
    /** Eerstvolgende wedstrijd per gevolgd team (een wedstrijd telt tot 2 uur na de aanvang mee), of null. */
    fun youthNext(team: String): nl.kijk.tv.data.YouthMatch? =
        youth?.matches?.firstOrNull { it.team == team && it.start + 2 * 3_600_000L > now }
    fun youthUpcoming(team: String, n: Int = 4) = youth?.matches?.filter { it.team == team && it.start + 2 * 3_600_000L > now }?.take(n).orEmpty()
    fun youthLast(team: String) = youth?.matches?.lastOrNull { it.team == team && it.start + 2 * 3_600_000L <= now }

    /** Andere poster voor een film of serie waarvan het plaatje ontbreekt of niet laadt; null = niets gevonden. */
    suspend fun posterFallback(item: Any): String? {
        val key = posterKey(item) ?: return null
        posters.cached(key)?.let { return it }
        val r = when (item) {
            is Movie -> {
                val info = movieInfo(item)
                posters.movie(item.id, item.name, item.year ?: info?.year, info?.tmdb)
                    ?: info?.poster?.takeIf { it.isNotBlank() && it != item.poster }
            }
            is Show -> posters.show(item.id, item.name, item.released ?: item.year)
            else -> null
        }
        if (r != null) posters.put(key, r)   // onthouden: volgende keer meteen deze poster
        return r
    }
    /** Al eerder gevonden vervangende poster (direct, zonder internet), of null. */
    fun knownPoster(item: Any): String? = posterKey(item)?.let { posters.cached(it) }
    private fun posterKey(item: Any) = when (item) { is Movie -> "f:m:" + item.id; is Show -> "f:s:" + item.id; else -> null }

    // ---------------------------------------------------------------- datum van uitkomen (voor "Nieuwste" op Thuis)
    /** filmId → yyyy-MM-dd ("" = onbekend). Eén keer per dag aangevuld voor recente films; bewaard in een bestand. */
    private val releaseDates = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val releaseFile get() = File(getApplication<Application>().filesDir, "release_dates.tsv")
    var releaseVersion by mutableStateOf(0); private set
    private var releaseJob: Job? = null

    private fun refreshReleaseDates() {
        if (releaseJob?.isActive == true) return
        val src = vod ?: return
        releaseJob = viewModelScope.launch(Dispatchers.IO) {
            if (releaseDates.isEmpty() && releaseFile.exists()) runCatching {
                releaseFile.forEachLine { l -> val i = l.indexOf('\t'); if (i > 0) releaseDates[l.substring(0, i)] = l.substring(i + 1) }
                releaseVersion++
                recomputeNewest()
            }
            val sp = getApplication<Application>().getSharedPreferences("kijk_release", android.content.Context.MODE_PRIVATE)
            if (System.currentTimeMillis() - sp.getLong("last", 0L) < 20 * HOUR) return@launch
            // kandidaten: films van dit en vorig jaar + de laatst toegevoegde; alleen wat we nog niet weten
            val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            val recent = movieIndex.filter { (it.year?.take(4)?.toIntOrNull() ?: 0) >= thisYear - 1 } +
                movieIndex.sortedByDescending { it.added ?: 0L }.take(300)
            val todo = recent.distinctBy { it.id }.filter { !releaseDates.containsKey(it.id) }.take(400)
            val sem = kotlinx.coroutines.sync.Semaphore(3)   // rustig aan voor de server
            kotlinx.coroutines.coroutineScope {
                todo.forEach { m ->
                    launch {
                        sem.acquire()
                        try {
                            val d = runCatching { src.movieInfo(m)?.released }.getOrNull()?.takeIf { it.length >= 10 } ?: ""
                            releaseDates[m.id] = d
                            // meteen wegschrijven: na afsluiten gaat het de volgende keer verder waar het was
                            runCatching { synchronized(releaseFile) { releaseFile.appendText("${m.id}\t$d\n") } }
                        } finally { sem.release() }
                    }
                }
            }
            runCatching { releaseFile.bufferedWriter().use { w -> releaseDates.forEach { (k, v) -> w.write("$k\t$v\n") } } }
            sp.edit().putLong("last", System.currentTimeMillis()).apply()
            releaseVersion++
            recomputeNewest()
        }
    }

    /** "Nieuw binnen" op Thuis: laatst toegevoegde films en series (zonder verborgen/vergrendelde). */
    /** Nieuwste films en series voor Thuis: één keer berekend en bewaard; opnieuw na een nieuwe lijst, nieuwe datums of slot/verbergen. */
    var newest by mutableStateOf<List<Any>>(emptyList()); private set
    private var newestJob: Job? = null
    fun recomputeNewest() {
        if (!vodIndexReady) return
        newestJob?.cancel()
        newestJob = viewModelScope.launch { newest = runCatching { newestVod() }.getOrDefault(newest) }
    }

    suspend fun newestVod(limit: Int = 18): List<Any> {
        if (!vodIndexReady) return emptyList()
        val mCats = (try { movieCategories() } catch (_: Exception) { emptyList() }).associate { it.id to it.name }
        val sCats = (try { showCategories() } catch (_: Exception) { emptyList() }).associate { it.id to it.name }
        return withContext(Dispatchers.Default) {
            // Thuis: volwassen titels nooit, ook niet als het kinderslot open of uit staat
            val ms = movieIndex.filter { it.categoryId !in hiddenMovieCats && !isAdult(mCats[it.categoryId]) && !isAdult(it.name) }
            val ss = showIndex.filter { it.categoryId !in hiddenShowCats && !isAdult(sCats[it.categoryId]) && !isAdult(it.name) }
            // nieuwste qua uitkomen eerst: jaar van uitbrengen (uit de lijst of "(2025)" in de titel),
            // binnen hetzelfde jaar het laatst toegevoegd eerst. Jaren in de toekomst (foute gegevens) tellen niet.
            val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            val yearRx = Regex("""\((\d{4})\)""")
            fun yearOf(y: String?, name: String) = (y?.take(4)?.toIntOrNull() ?: yearRx.findAll(name).lastOrNull()?.groupValues?.get(1)?.toIntOrNull())
                ?.takeIf { it in 1900..thisYear } ?: 0
            // datum als getal yyyyMMdd; alleen een jaar bekend → midden in dat jaar
            fun dateKey(d: String?, year: Int): Int {
                val x = d?.takeIf { it.length >= 10 }?.let { (it.take(4) + it.substring(5, 7) + it.substring(8, 10)).toIntOrNull() }
                val today = thisYear * 10000 + 1231
                return x?.takeIf { it in 19000101..today } ?: if (year > 0) year * 10000 + 701 else 0
            }
            data class C(val date: Int, val added: Long, val item: Any)
            val all = ms.map { C(dateKey(releaseDates[it.id], yearOf(it.year, it.name)), it.added ?: 0L, it) } +
                ss.map { C(dateKey(it.released, yearOf(it.year, it.name)), it.updated ?: 0L, it) }
            all.sortedWith(compareByDescending<C> { it.date }.thenByDescending { it.added }).take(limit).map { it.item }
        }
    }

    // ---------------------------------------------------------------- Thuis: weer en nieuws
    var weather by mutableStateOf<Weather?>(null); private set
    var news by mutableStateOf<News?>(null); private set
    private var homeJob: Job? = null
    /** Weer en nieuws ophalen; hooguit eens per half uur. */
    // ---------------------------------------------------------------- Homey (rij "Huis" op Thuis)
    private val hyPrefs = getApplication<Application>().getSharedPreferences("kijk_homey", 0)
    val homey = nl.kijk.tv.data.Homey({ github.homeyIp }, { github.homeyKey },
        { hyPrefs.getString("ip", "") ?: "" }, { hyPrefs.edit().putString("ip", it).apply() })
    /** Er is een Homey-sleutel (wordt na elke GitHub-synchronisatie opnieuw bekeken). */
    val homeyReady: Boolean get() { githubVersion; return homey.configured }
    var hyDevices by mutableStateOf<List<HDevice>>(emptyList()); private set
    var hyZones by mutableStateOf<Map<String, HZone>>(emptyMap()); private set
    var hyVars by mutableStateOf<List<HVar>>(emptyList()); private set
    var hyFlows by mutableStateOf<List<HFlow>>(emptyList()); private set
    /** schakelaar-id → lampen die hij via je flows aanzet */
    var hySwitches by mutableStateOf<Map<String, Set<String>>>(emptyMap()); private set
    /** instellingen van de afval-app (Afval Herinnering 2.0 heeft geen apparaat; de ophaaldagen staan daar) */
    var hyAfvalSettings by mutableStateOf<org.json.JSONObject?>(null); private set
    var hyError by mutableStateOf<String?>(null); private set
    var hyAt by mutableStateOf(0L); private set
    var hySnapBusy by mutableStateOf(false); private set
    private var hySnapAt = 0L
    var bellAlert by mutableStateOf<Long?>(null)
    /** laatste beeld uit het live beeld (Ring ververst zijn snapshot alleen bij beweging/aanbellen) */
    var liveFrame by mutableStateOf<Pair<android.graphics.Bitmap, Long>?>(null)
    /** het deurbelbeeld zoals Homey het nu heeft (zelf opgehaald bij elke verversing) */
    var hySnap by mutableStateOf<Pair<android.graphics.Bitmap, Long>?>(null); private set
    private var hySnapBusyFetch = false

    private fun fetchBellImage() {
        val path = hyBell?.image ?: return
        if (hySnapBusyFetch) return
        hySnapBusyFetch = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Ring geeft bij een verzoek eerst zijn bewaarde (oude) beeld en maakt dan pas een nieuw:
                // daarom twee keer vragen, met even ertussen (zoals de verversknop in Homey)
                val first = homey.imageBytes(path)
                if (hySnap == null) showSnap(first)
                delay(20_000)
                val bytes = homey.imageBytes(path)
                showSnap(bytes)
            } catch (e: Exception) { nl.kijk.tv.data.ImageLog.add("Deurbelbeeld: ${e.message}") }
            finally { hySnapBusyFetch = false }
        }
    }

    private fun showSnap(bytes: ByteArray) {
                val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var sample = 1; while (o.outWidth / (sample * 2) >= 640) sample *= 2
                val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                if (bmp != null) hySnap = bmp to System.currentTimeMillis()
    }
    var hyRings by mutableStateOf(hyPrefs.getString("rings", "")!!.split(',').mapNotNull { it.toLongOrNull() }); private set
    private var hyMetaAt = 0L
    private var hyJob: Job? = null
    private var hyVer by mutableStateOf(0)

    /** Hooguit eens per minuut (of direct met [force]); alleen aangeroepen terwijl Thuis in beeld is. */
    /** Kijk in beeld? Zo niet: niet pollen (Homey, gids, playlist). Gezet door MainActivity. */
    var foreground = true
        set(v) { val back = v && !field; field = v; if (back) { val t = System.currentTimeMillis(); tick = t; now = t; nowSetAt = t; viewModelScope.launch { refreshNowNext() }; refreshHomey(); refreshHome() } }

    fun refreshHomey(force: Boolean = false, meta: Boolean = false) {
        if (!homey.configured) return
        if (!foreground && !force) return
        if (hyJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!force && !meta && now - hyAt < 55_000) return
        hyJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                if (meta || hyZones.isEmpty() || now - hyMetaAt > 30 * MINUTE) {
                    hyZones = homey.zones()
                    hyFlows = homey.flows()
                    hySwitches = runCatching { homey.switchTargets() }.getOrDefault(hySwitches)
                    homey.trashDays()?.let { hyAfvalSettings = it }
                    hyMetaAt = now
                }
                hyVars = runCatching { homey.variables() }.getOrDefault(hyVars)
                hyDevices = homey.devices()
                hyError = null
                // deurbelbeeld niet elke minuut (Ring maakt dan steeds een opname): bij openen, na aanbellen/OK, en eens per 10 min
                if (force || meta || hySnap == null || System.currentTimeMillis() - (hySnap?.second ?: 0L) > 10 * MINUTE) fetchBellImage()
            } catch (e: Exception) { hyError = e.message ?: e.javaClass.simpleName }
            hyAt = System.currentTimeMillis()
        }
    }

    private fun homeyDump(): String = buildString {
        appendLine("Kijk ziet in Homey (${homey.base}) · fout: ${hyError ?: "geen"}")
        appendLine()
        appendLine("== Apparaten (naam | zone | klasse | aan/uit | waarden) ==")
        hyDevices.sortedWith(compareBy({ hyZones[it.zone]?.name ?: "" }, { it.name })).forEach { d ->
            val caps = d.caps.values.joinToString(", ") { c -> "${c.id}=${c.value}" }
            appendLine("${d.name} | ${hyZones[d.zone]?.name ?: "?"} | ${d.cls} | ${d.bool("onoff") ?: "-"} | $caps" + (if (d.image != null) " | beeld ${d.image} @ ${if (d.imageAt > 0) java.util.Date(d.imageAt) else "tijd onbekend"}" else "") + (if (d.video != null) " | live" else ""))
        }
        appendLine()
        appendLine("== Ruimtes op de verlichtingskaart ==")
        hyRooms.forEach { r -> appendLine("${r.floor} / ${r.zone.name}: " + (if (r.switches.isNotEmpty()) "schakelaars ${r.switches.joinToString { "${it.name}=${it.bool("onoff")}" }} · " else "") +
            "lampen ${r.loose.joinToString { "${it.name}=${it.bool("onoff")}" }}") }
        appendLine()
        appendLine("== Schakelaars uit je flows ==")
        hySwitches.forEach { (sw, t) -> appendLine("${hyDevices.firstOrNull { it.id == sw }?.name ?: sw} → ${t.joinToString { id -> hyDevices.firstOrNull { it.id == id }?.name ?: id }}") }
        appendLine()
        appendLine("== Afval-app (com.trashchecker): ${hyAfvalSettings?.keys()?.asSequence()?.toList()?.joinToString() ?: "niet gelezen"}")
        appendLine(nl.kijk.tv.ui.afvalItems(this@AppViewModel).take(8).joinToString("\n") { "  ${it.type}: ${it.date?.let { d -> java.util.Date(d) } ?: it.text}" })
        appendLine()
        appendLine("== Flows ==")
        hyFlows.forEach { appendLine(it.name + if (it.advanced) " (geavanceerd)" else "") }
        appendLine()
        appendLine("== Variabelen ==")
        hyVars.forEach { appendLine("${it.name} (${it.type}) = ${it.value}") }
    }

    /** Weergave-offset voor de thermostaat (alleen in Kijk; Homey ziet de echte waarden). */
    val hyOffset: Double get() { hyVer; return store.homey("toffset").replace(',', '.').toDoubleOrNull() ?: 0.0 }
    fun hyNextOffset() {
        val steps = (-4..6).map { it * 0.5 }
        val i = steps.indexOfFirst { kotlin.math.abs(it - hyOffset) < 0.01 }
        hySetChoice("toffset", steps[(i + 1).mod(steps.size)].toString())
    }
    /** gemeten / ingestelde temperatuur van de thermostaat, met offset */
    fun hyShown(d: HDevice?, cap: String): Double? = d?.num(cap)?.let { it + hyOffset }

    /** Auto (Cupra) uit Homey-variabelen die je flow "Cupra ophalen" bijhoudt. */
    data class Car(val battery: Int?, val range: Int?, val target: Int?, val charging: Boolean, val plugged: Boolean, val updated: String?)
    private var lastCar: Car? = null
    /** Auto uit de Homey-variabelen. Ook "85" als tekst telt; is de waarde even weg, dan de laatst bekende stand. */
    val hyCar: Car? get() {
        fun v(vararg w: String) = hyVars.firstOrNull { x -> val n = x.name.lowercase(); "cupra" in n && w.all { it in n } }?.value
        fun num(vararg w: String): Int? = when (val x = v(*w)) {
            is Number -> Math.round(x.toDouble()).toInt()
            is String -> x.replace(",", ".").filter { it.isDigit() || it == '.' }.toDoubleOrNull()?.let { Math.round(it).toInt() }
            else -> null
        }
        fun yes(vararg w: String) = when (val x = v(*w)) { is Boolean -> x; is String -> x.trim().lowercase() in setOf("true", "ja", "1", "yes"); is Number -> x.toInt() != 0; else -> false }
        val bat = num("accu") ?: return lastCar
        return Car(bat, num("bereik"), num("doel"), yes("laadt"), yes("stekker"),
            (v("bijgewerkt") as? String)?.takeIf { it.isNotBlank() }).also { lastCar = it }
    }

    /** Rituals Perfume Genie uit Homey: herkend aan de naam of aan geur-/parfum-mogelijkheden; Kijk toont wat er is. */
    data class Rituals(val dev: HDevice, val on: Boolean?, val scent: String?, val level: Int?, val levelCap: String?, val fill: Int?, val fillText: String?)
    val hyRituals: Rituals? get() {
        val d = hyDevices.firstOrNull { d -> val n = d.name.lowercase(); "rituals" in n || "genie" in n ||
            d.caps.keys.any { k -> "fragrance" in k.lowercase() || "perfume" in k.lowercase() } } ?: return null
        fun cap(vararg w: String, not: String? = null) = d.caps.values.firstOrNull { c -> c.id != not && w.any { x -> x in c.id.lowercase() || x in c.title.lowercase() } }
        fun int(v: Any?) = when (v) { is Number -> Math.round(v.toDouble()).toInt(); is String -> v.filter { it.isDigit() }.take(3).toIntOrNull(); else -> null }
        val scent = (cap("fragrance", "scent", "geur", "parfum naam", "perfume_name")?.value as? String)?.takeIf { it.isNotBlank() }
        val lc = cap("intensity", "perfume_amount", "amount", "intensiteit", "strength")
        val fc = cap("fill", "cartridge", "vulling", "remaining", not = lc?.id)
        val fillText = (fc?.value as? String)?.takeIf { it.isNotBlank() }
        return Rituals(d, d.bool("onoff"), scent, int(lc?.value)?.coerceIn(0, 9), lc?.id, int(fc?.value)?.coerceIn(0, 100), fillText)
    }
    fun hyRitualsLevel(n: Int) {
        val r = hyRituals ?: return; val c = r.levelCap ?: return
        val v: Any = if (r.dev.caps[c]?.value is String) n.toString() else n
        patch(r.dev.id, c, v)
        hyDo("Intensiteit") { homey.setCapability(r.dev.id, c, v) }
    }

    // ---------------------------------------------------------------- energie (HomeWizard P1 via Homey)
    /** Meterstanden; [today]/[yesterday]/[week] rekent Kijk zelf uit met de stand aan het begin van elke dag. */
    data class Energy(val watt: Double?, val imp: Double?, val exp: Double?, val gas: Double?,
                      val today: DoubleArray?, val yesterday: DoubleArray?, val week: DoubleArray?, val weekFull: Boolean, val spark: List<Double>)
    private fun HDevice.capSum(vararg ids: String): Double? = ids.mapNotNull { num(it) }.takeIf { it.isNotEmpty() }?.sum()
    private fun meterPower() = hyDevices.firstOrNull { d -> d.num("measure_power") != null &&
        (d.caps.containsKey("meter_power") || d.caps.keys.any { it.startsWith("meter_power.consumed") }) &&
        ("p1" in d.name.lowercase() || "homewizard" in d.name.lowercase() || "meter" in d.name.lowercase() || d.caps.keys.any { it.startsWith("meter_power.consumed") }) }
        ?: hyDevices.firstOrNull { d -> d.num("measure_power") != null && d.caps.keys.any { it.startsWith("meter_power.consumed") } }
    private fun meterGas() = hyDevices.firstOrNull { it.num("meter_gas") != null }
    private fun readings(): DoubleArray? {
        val p = meterPower() ?: return null
        val imp = p.capSum("meter_power.consumed.t1", "meter_power.consumed.t2") ?: p.num("meter_power") ?: return null
        val exp = p.capSum("meter_power.produced.t1", "meter_power.produced.t2") ?: p.num("meter_power.returned") ?: 0.0
        val gas = meterGas()?.num("meter_gas") ?: Double.NaN
        return doubleArrayOf(imp, exp, gas)
    }
    private val sparkW = ArrayDeque<Pair<Long, Double>>()
    private fun dayKey(t: Long) = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(t))
    private fun snapshots(): org.json.JSONObject = runCatching { org.json.JSONObject(devicePrefs.getString("energySnap", "{}")!!) }.getOrDefault(org.json.JSONObject())
    /** Eerste stand van elke dag bewaren (laatste 15 dagen) + vermogen voor het lijntje (laatste uur). */
    private fun energyRecord() {
        val r = readings() ?: return
        val t = System.currentTimeMillis()
        meterPower()?.num("measure_power")?.let { w -> synchronized(sparkW) { sparkW.addLast(t to w); while (sparkW.isNotEmpty() && t - sparkW.first().first > 3_600_000L) sparkW.removeFirst() } }
        val o = snapshots(); val k = dayKey(t)
        if (!o.has(k)) {
            o.put(k, org.json.JSONArray(r.map { if (it.isNaN()) org.json.JSONObject.NULL else it }))
            val keys = o.keys().asSequence().toList().sorted()
            keys.dropLast(15).forEach { o.remove(it) }
            devicePrefs.edit().putString("energySnap", o.toString()).apply()
        }
    }
    /** Dagtotalen uit Homey Insights (vandaag, gisteren, week, lijntje laatste uur); hooguit om de 5 min opgehaald. */
    private class Ins(val today: DoubleArray, val yesterday: DoubleArray?, val week: DoubleArray?, val spark: List<Double>)
    private var ins by mutableStateOf<Ins?>(null)
    var insError by mutableStateOf<String?>(null); private set
    private var insAt = 0L
    private fun energyInsights() {
        insAt = System.currentTimeMillis()
        val p = meterPower() ?: return
        val g = meterGas()
        val impCaps = listOf("meter_power.consumed.t1", "meter_power.consumed.t2").filter { p.caps.containsKey(it) }.ifEmpty { listOf("meter_power") }
        val expCaps = listOf("meter_power.produced.t1", "meter_power.produced.t2").filter { p.caps.containsKey(it) }
            .ifEmpty { listOf("meter_power.returned").filter { p.caps.containsKey(it) } }
        try {
            fun series(dev: String, caps: List<String>, res: String) = caps.map { homey.insights(dev, it, res) }
            fun firstSum(s: List<List<Pair<Long, Double>>>) = s.mapNotNull { it.firstOrNull()?.second }.takeIf { it.size == s.size && s.isNotEmpty() }?.sum()
            fun lastSum(s: List<List<Pair<Long, Double>>>) = s.mapNotNull { it.lastOrNull()?.second }.takeIf { it.size == s.size && s.isNotEmpty() }?.sum()
            val cur = readings() ?: return
            fun startOf(res: String): DoubleArray? {
                val i = firstSum(series(p.id, impCaps, res)) ?: return null
                val e = if (expCaps.isEmpty()) 0.0 else firstSum(series(p.id, expCaps, res)) ?: 0.0
                val gs = g?.let { firstSum(series(it.id, listOf("meter_gas"), res)) } ?: Double.NaN
                return doubleArrayOf(i, e, gs)
            }
            fun diff(a: DoubleArray, b: DoubleArray) = DoubleArray(3) { k -> (a[k] - b[k]).coerceAtLeast(0.0) }
            val t0 = startOf("today") ?: return
            val y0 = runCatching { startOf("yesterday") }.getOrNull()
            val w0 = runCatching { startOf("thisWeek") }.getOrNull()
            val spark = runCatching { homey.insights(p.id, "measure_power", "lastHour").map { it.second } }.getOrDefault(emptyList())
            ins = Ins(diff(cur, t0), y0?.let { diff(t0, it) }, w0?.let { diff(cur, it) }, spark)
            insError = null
        } catch (e: Exception) {
            val m = e.message.orEmpty()
            insError = if ("403" in m || "401" in m || "Missing Scopes" in m || "scope" in m.lowercase())
                "Homey-sleutel mag Insights niet lezen (recht ‘Insights lezen’ aanzetten)" else "Insights niet bereikbaar"
        }
    }

    val hyEnergy: Energy? get() {
        val p = meterPower() ?: return null
        val r = readings() ?: return null
        val o = snapshots()
        fun snap(daysAgo: Int): DoubleArray? = o.optJSONArray(dayKey(now - daysAgo * 86_400_000L))?.let { a -> DoubleArray(3) { i -> a.optDouble(i, Double.NaN) } }
        fun diff(a: DoubleArray, b: DoubleArray) = DoubleArray(3) { i -> (a[i] - b[i]).coerceAtLeast(0.0) }
        val s0 = snap(0); val s1 = snap(1)
        // week = sinds maandag
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
        val sinceMon = (cal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
        val weekBase = (sinceMon downTo 0).firstNotNullOfOrNull { snap(it)?.let { s -> it to s } }
        val spark = synchronized(sparkW) { sparkW.map { it.second } }
        ins?.let { i ->   // Homey Insights: klopt meteen en is op beide tv's gelijk
            return Energy(p.num("measure_power"), r[0], r[1], r[2].takeIf { !it.isNaN() }, i.today, i.yesterday, i.week, i.week != null,
                i.spark.takeIf { it.size >= 3 } ?: spark)
        }
        return Energy(p.num("measure_power"), r[0], r[1], r[2].takeIf { !it.isNaN() },
            s0?.let { diff(r, it) }, if (s0 != null && s1 != null) diff(s0, s1) else null,
            weekBase?.let { diff(r, it.second) }, weekBase?.first == sinceMon, spark)
    }

    fun hyChoice(slot: String) = store.homey(slot)
    fun hySetChoice(slot: String, v: String) { store.setHomey(slot, v); hyVer++ }

    private fun hyDev(id: String) = if (id.isEmpty()) null else hyDevices.firstOrNull { it.id == id }
    private fun HDevice.has(vararg w: String) = name.lowercase().let { n -> w.any { it in n } }
    private val HDevice.isAirco get() = has("airco", "airconditioning", "warmtepomp") || cls == "airconditioning" || cls == "heatpump"
    private val tempDevs get() = hyDevices.filter { "target_temperature" in it.caps }

    val hyThermostat: HDevice? get() { hyVer
        return hyDev(store.homey("thermo")) ?: tempDevs.filter { !it.isAirco }.let { l -> l.firstOrNull { it.has("remeha", "thermostaat", "cv") } ?: l.firstOrNull() }
    }
    private val autoAircos get() = tempDevs.filter { it.isAirco && it.id != hyThermostat?.id }.sortedBy { if (it.has("zolder")) 1 else 0 }
    val hyAirco1: HDevice? get() { hyVer; return hyDev(store.homey("airco1")) ?: autoAircos.firstOrNull() }
    val hyAirco2: HDevice? get() { hyVer; return hyDev(store.homey("airco2")) ?: autoAircos.firstOrNull { it.id != hyAirco1?.id } }
    val hyComfort: HVar? get() { hyVer
        val id = store.homey("comfort")
        return hyVars.firstOrNull { it.id == id } ?: hyVars.firstOrNull { it.type == "number" && "comfort" in it.name.lowercase() }
    }
    val hyResume: HFlow? get() { hyVer
        val id = store.homey("resume")
        return hyFlows.firstOrNull { it.id == id } ?: hyFlows.firstOrNull { "terug naar programma" in it.name.lowercase() } ?: hyFlows.firstOrNull { "hervat" in it.name.lowercase() }
    }
    val hyAfval: HDevice? get() { hyVer
        return hyDev(store.homey("afval")) ?: hyDevices.firstOrNull { it.has("afval", "trash", "waste", "garbage", "vuilnis", "container") }
    }
    val hyBell: HDevice? get() { hyVer
        return hyDev(store.homey("bell")) ?: hyDevices.filter { it.image != null }.let { l -> l.firstOrNull { it.has("deurbel", "doorbell", "ring") } ?: l.firstOrNull { it.cls == "doorbell" } }
    }
    val hySnapFlow: HFlow? get() { hyVer
        val id = store.homey("snap")
        return hyFlows.firstOrNull { it.id == id } ?: hyFlows.firstOrNull { "snapshot" in it.name.lowercase() }
    }
    val hyHidden: Set<String> get() { hyVer
        return runCatching { org.json.JSONArray(store.homey("hide")).let { a -> (0 until a.length()).map { a.getString(it).lowercase() }.toSet() } }.getOrDefault(emptySet())
    }
    fun hyToggleHidden(zone: String) {
        val n = zone.lowercase(); val cur = hyHidden
        hySetChoice("hide", org.json.JSONArray((if (n in cur) cur - n else cur + n).toList()).toString())
    }

    /**
     * Een ruimte. Heeft hij schakelaars ([switches]) die alleen lampen in deze ruimte aansturen, dan bepalen díe of
     * het licht aan is en zet OK díe om (je eigen flows doen de rest). Lampen die zo'n schakelaar aanstuurt tellen
     * dan niet mee: die blijven soms "aan" om stroom te houden.
     */
    data class HRoom(val zone: HZone, val floor: String, val floorRank: Int, val lights: List<HDevice>, val switches: List<HDevice> = emptyList(), val loose: List<HDevice> = lights) {
        private val shown get() = switches + loose
        val on get() = shown.count { it.bool("onoff") == true }
        val total get() = shown.size
        val dimmable get() = lights.any { "dim" in it.caps }
        val dim get() = if (on == 0) null else lights.filter { it.bool("onoff") == true }.mapNotNull { it.num("dim") }.maxOrNull()
    }

    /** Lampen per ruimte, per verdieping (volgens de zones in Homey), zonder de verborgen ruimtes. */
    val hyRooms: List<HRoom> get() {
        val zones = hyZones; val hidden = hyHidden
        fun chain(id: String): List<HZone> { val out = mutableListOf<HZone>(); var z = zones[id]; var n = 0
            while (z != null && n++ < 12) { out += z; z = z.parent?.let { zones[it] } }; return out }
        val byId = hyDevices.associateBy { it.id }
        val switchIds = hySwitches.keys
        fun isSwitch(d: HDevice) = d.id in switchIds || d.name.lowercase().let { "wall switch" in it || "schakelaar" in it }
        // schakelaars die uitsluitend lampen in één ruimte aansturen, per ruimte
        val roomSwitches = hySwitches.mapNotNull { (sw, targets) ->
            val zs = targets.mapNotNull { byId[it]?.zone }.toSet()
            // alleen schakelaars die zelf in die ruimte hangen (dus niet bv. "Oppas")
            if (zs.size == 1 && byId[sw]?.zone == zs.first()) zs.first() to sw else null
        }.groupBy({ it.first }, { it.second })
        return hyDevices.filter { it.isLight && !isSwitch(it) }.groupBy { it.zone }.mapNotNull { (zid, lights) ->
            val ch = chain(zid); val zone = ch.firstOrNull() ?: return@mapNotNull null
            if (zone.name.lowercase() in hidden) return@mapNotNull null
            // verdieping = de zone direct onder "Huis" (de bovenste zone)
            val floor = if (ch.size >= 3) ch[ch.size - 2] else zone
            val f = floor.name.lowercase()
            val rank = when { listOf("begane", "beneden", "bg").any { it in f } -> 0; listOf("1e", "eerste").any { it in f } -> 1
                listOf("2e", "tweede", "zolder").any { it in f } -> 2; listOf("tuin", "buiten").any { it in f } -> 3; else -> 4 }
            val sws = roomSwitches[zid].orEmpty().mapNotNull { byId[it] }
            val driven = sws.flatMap { hySwitches[it.id].orEmpty() }.toSet()
            HRoom(zone, floor.name, rank, lights.sortedBy { it.name }, sws.sortedBy { it.name }, lights.filter { it.id !in driven }.sortedBy { it.name })
        }.sortedWith(compareBy({ it.floorRank }, { it.floor }, { it.zone.name }))
    }

    private fun patch(id: String, cap: String, v: Any) {
        hyDevices = hyDevices.map { d -> if (d.id != id) d else d.copy(caps = d.caps + (cap to (d.caps[cap]?.copy(value = v) ?: nl.kijk.tv.data.HCap(cap, cap, v, "", 0L)))) }
    }
    private fun hyDo(label: String, block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try { block() } catch (e: Exception) { notice = "✕ $label: ${e.message ?: "mislukt"}" }
            delay(1_500); refreshHomey(force = true)
        }
    }
    fun hyToggleRoom(r: HRoom) {
        val on = r.on == 0
        // met schakelaars: die omzetten (zoals de knop aan de muur); losse lampen zelf
        val targets = r.switches + r.loose
        targets.forEach { patch(it.id, "onoff", on) }
        hyDo("Licht") { targets.forEach { homey.setCapability(it.id, "onoff", on) } }
    }
    fun hyDimRoom(r: HRoom, delta: Double) {
        val ls = r.lights.filter { "dim" in it.caps && it.bool("onoff") == true }
        if (r.on == 0 || ls.isEmpty()) return
        val v = ((r.dim ?: 0.0) + delta).coerceIn(0.05, 1.0)
        ls.forEach { patch(it.id, "dim", v) }
        hyDo("Dimmen") { ls.forEach { homey.setCapability(it.id, "dim", v) } }
    }
    fun hyAllOff() {
        val ls = hyRooms.flatMap { it.switches + it.loose }.filter { it.bool("onoff") == true }
        ls.forEach { patch(it.id, "onoff", false) }
        hyDo("Licht") { ls.forEach { homey.setCapability(it.id, "onoff", false) } }
    }
    fun hyTarget(d: HDevice, delta: Double) {
        val v = Math.round(((d.num("target_temperature") ?: 20.0) + delta) * 2) / 2.0
        patch(d.id, "target_temperature", v)
        hyDo("Temperatuur") { homey.setCapability(d.id, "target_temperature", v) }
    }
    fun hyToggle(d: HDevice) {
        val on = d.bool("onoff") != true
        patch(d.id, "onoff", on)
        hyDo("Aan/uit") { homey.setCapability(d.id, "onoff", on) }
    }
    fun hyNextMode(d: HDevice) {
        val modes = listOf("heat", "cool", "auto")
        val cur = d.caps["thermostat_mode"]?.value as? String ?: return
        val next = modes[(modes.indexOf(cur) + 1).mod(modes.size)]
        patch(d.id, "thermostat_mode", next)
        hyDo("Modus") { homey.setCapability(d.id, "thermostat_mode", next) }
    }
    fun hyComfortBy(delta: Double) {
        val v = hyComfort ?: return
        val n = Math.round((((v.value as? Number)?.toDouble() ?: 20.0) + delta) * 2) / 2.0
        hyVars = hyVars.map { if (it.id == v.id) it.copy(value = n) else it }
        hyDo("Comfort") { homey.setVariable(v.id, n) }
    }
    fun hyResumeSchedule() {
        val f = hyResume ?: run { notice = "Geen flow \"Kijk – terug naar programma\" gevonden in Homey."; return }
        hyDo("Programma") { homey.trigger(f); notice = "Thermostaat terug naar programma" }
    }
    /** Nieuwe snapshot: start de snapshot-flow (als die er is) en haal daarna het beeld opnieuw op. */
    fun hySnapshot() {
        val now = System.currentTimeMillis()
        if (hySnapBusy || now - hySnapAt < 20_000) { notice = "Even wachten, net vernieuwd"; return }
        hySnapAt = now; hySnapBusy = true
        viewModelScope.launch(Dispatchers.IO) {
            try { hySnapFlow?.let { homey.trigger(it) } } catch (e: Exception) { notice = "✕ Snapshot: ${e.message ?: "mislukt"}" }
            delay(if (hySnapFlow != null) 5_000 else 300)
            hyJob?.join(); refreshHomey(force = true); hyJob?.join()
            hySnapBusy = false
        }
    }
    fun doorbellRang() {
        val now = System.currentTimeMillis()
        hyRings = (listOf(now) + hyRings).take(12)
        hyPrefs.edit().putString("rings", hyRings.joinToString(",")).apply()
        if (store.alertBell) bellAlert = now
        viewModelScope.launch { delay(3_500); refreshHomey(force = true); delay(6_000); refreshHomey(force = true) }
    }

    fun refreshHome() {
        if (!foreground) return   // weer/nieuws/sport niet op de achtergrond
        refreshSports()
        if (homeJob?.isActive == true) return
        val w = weather; val n = news
        val stale = 30 * MINUTE
        val t = System.currentTimeMillis()
        if (w != null && n != null && t - w.fetched < stale && t - n.fetched < stale) return
        homeJob = viewModelScope.launch(Dispatchers.IO) {
            if (w == null || t - w.fetched >= stale) runCatching { weather = HomeInfo.weather() }
        }
    }

    /** Films en series zoeken in de index; null = index nog niet klaar. */
    suspend fun searchVod(q0: String): Pair<List<Movie>, List<Show>>? {
        if (!vodIndexReady) { ensureVodIndex(); return null }
        val q = q0.trim().lowercase()
        if (q.length < 2) return emptyList<Movie>() to emptyList()
        fun rank(n: String) = n.lowercase().let { if (it.startsWith(q)) 0 else if (" $q" in it) 1 else 2 }
        val mCats = (try { movieCategories() } catch (_: Exception) { emptyList() }).associate { it.id to it.name }
        val sCats = (try { showCategories() } catch (_: Exception) { emptyList() }).associate { it.id to it.name }
        return withContext(Dispatchers.Default) {
            val movies = movieIndex.filter { q in it.name.lowercase() && it.categoryId !in hiddenMovieCats && (unlocked || (!isLocked(mCats[it.categoryId]) && !isLocked(it.name))) }
                .sortedBy { rank(it.name) }.take(60)
            val shows = showIndex.filter { q in it.name.lowercase() && it.categoryId !in hiddenShowCats && (unlocked || (!isLocked(sCats[it.categoryId]) && !isLocked(it.name))) }
                .sortedBy { rank(it.name) }.take(60)
            movies to shows
        }
    }

    // ---------------------------------------------------------------- bron en import
    fun saveSource(playlistUrl: String, epgUrl: String) {
        loadedUrl = playlistUrl
        store.playlistUrl = playlistUrl; store.epgUrl = epgUrl; store.playlistUpdated = 0L; store.archiveJson = "{}"
        allChannels = emptyList(); channels = emptyList(); cacheFile.delete()
        load(forcePlaylist = true, forceEpg = true)
    }

    /** Instellingen van de telefoon of de webversie overnemen. */
    /** Melding bovenin beeld (bijv. "instellingen ontvangen"); verdwijnt vanzelf. */
    var notice by mutableStateOf<String?>(null)
    /** Telt elke ontvangen set instellingen, zodat het scherm kan reageren. */
    var imports by mutableStateOf(0); private set

    fun importSettings(json: JSONObject) {
        val oldUrl = store.playlistUrl
        try { store.import(json) } catch (e: Exception) { notice = "✕ Instellingen ontvangen, maar niet te lezen: ${e.message}"; return }
        val what = listOfNotNull(
            "playlist".takeIf { json.has("playlist_url") }, "gids-link".takeIf { json.has("epg_url") && json.optString("epg_url").isNotBlank() },
            "favorieten".takeIf { json.has("favs") }, "OpenSubtitles".takeIf { json.has("os_key") || json.has("os_user") },
        )
        notice = "✓ Instellingen ontvangen" + if (what.isNotEmpty()) ": " + what.joinToString(", ") else ""
        imports++
        favorites = store.favorites; hidden = store.hiddenGroups; hiddenMovieCats = store.hiddenMovieCats; hiddenShowCats = store.hiddenShowCats
        subStyle = store.subStyle; epgOffsetMinutes = store.epgOffsetMinutes; lockOn = store.lockOn; unlocked = false
        if (store.playlistUrl.isNotBlank() && (store.playlistUrl != oldUrl || allChannels.isEmpty())) saveSource(store.playlistUrl, store.epgUrl)
        else if (allChannels.isNotEmpty()) { applyHidden(); viewModelScope.launch { epgMatch = withContext(Dispatchers.IO) { epg.match(allChannels, store.epgLinks) }; dataVersion++ } }
    }

    fun clearHistory(kind: String) { store.clearHistory(kind); recentChannels = store.recentChannels; dataVersion++ }

    companion object {
        val ADULT = Regex("""(adult|xxx|18\s*\+|\+\s*18|porn|erotic|erotiek|volwassen)""", RegexOption.IGNORE_CASE)
    }

    // Pas hier, ná alle velden: Kotlin initialiseert in volgorde, en de lussen hieronder gebruiken velden die
    // verderop in de klasse staan (anders crasht de app bij het opstarten).
    init {
        viewModelScope.launch { while (true) {
            val t = System.currentTimeMillis()
            tick = t
            // schermen alleen bijwerken als er echt iets wisselt: een programma eindigt, of na 2 minuten (sport, afval, deurbel)
            if (t >= nowNextUntil + offset || t - nowSetAt >= 120_000L) { now = t; nowSetAt = t }
            checkReminders(); delay(15_000)
        } }
        viewModelScope.launch { while (true) { delay(60_000); if (foreground && System.currentTimeMillis() - offset >= nowNextUntil) refreshNowNext() } }
        viewModelScope.launch { while (true) { if (foreground) { pollLiveScore(); checkF1Start() }; delay(60_000) } }
        ambiLoad()
        viewModelScope.launch { youth = withContext(Dispatchers.IO) { jeugd.cached() }
            while (true) { if (foreground && !heavyBusy) syncYouth(); delay(if (heavyBusy) 20_000L else 10 * 60_000L) } }
        viewModelScope.launch { delay(8_000); while (true) { if (foreground && !heavyBusy) { checkEmergencies(); delay(5 * 60_000L) } else delay(20_000L) } }
        viewModelScope.launch {
            while (true) {
                delay(30 * 60_000L)
                if (!configured || !foreground) continue
                if (playlistDue(false)) load() else if (epgDue(false)) refreshEpg()
            }
        }
        if (configured) load(startup = true)
        startSync()
    }
}
