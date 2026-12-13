package nl.kijk.tv.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.util.Calendar
import java.util.TimeZone

private class EpgDb(ctx: Context) : SQLiteOpenHelper(ctx, "epg.db", null, 3) {
    override fun onConfigure(db: SQLiteDatabase) { db.enableWriteAheadLogging() }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE prog (cid TEXT NOT NULL, start INTEGER NOT NULL, stop INTEGER NOT NULL, title TEXT NOT NULL, descr TEXT, cat TEXT)")
        db.execSQL("CREATE INDEX prog_cid ON prog (cid, start)")
        db.execSQL("CREATE INDEX prog_stop ON prog (stop)")
        db.execSQL("CREATE TABLE chan (cid TEXT NOT NULL, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE disp (cid TEXT NOT NULL, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE meta (k TEXT PRIMARY KEY, v TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        listOf("prog", "chan", "disp", "meta").forEach { db.execSQL("DROP TABLE IF EXISTS $it") }
        onCreate(db)
    }
}

data class EpgStats(val programmes: Int, val epgChannels: Int)
data class EpgHit(val cid: String, val names: List<String>, val count: Int, val now: String?)
data class FoundProgramme(val cid: String, val p: Programme)

/**
 * Lokale XMLTV-gids. Zelfde werking als de webversie: streamend importeren, 8 dagen terug/vooruit bewaren,
 * koppelen op eigen keuze > tvg-id > naam met hetzelfde land, en dubbele programma's weglaten.
 */
class EpgRepository(ctx: Context) {
    private val db: SQLiteDatabase = EpgDb(ctx.applicationContext).writableDatabase

    /** Gids is nog actueel (niet veranderd op de server): alleen het tijdstip bijwerken. */
    fun touch() { db.execSQL("INSERT OR REPLACE INTO meta (k, v) VALUES ('updated', ?)", arrayOf(System.currentTimeMillis().toString())) }
    /** Wanneer de gids echt opnieuw is opgebouwd (niet bij touch). */
    fun built(): Long = db.rawQuery("SELECT v FROM meta WHERE k='built'", null).use { c -> if (c.moveToFirst()) c.getString(0).toLongOrNull() ?: 0 else 0 }.takeIf { it > 0 } ?: updated()
    fun updated(): Long = db.rawQuery("SELECT v FROM meta WHERE k='updated'", null).use { c -> if (c.moveToFirst()) c.getString(0).toLongOrNull() ?: 0 else 0 }

    /** @param progress (melding?, gedownloade bytes, totaal) */
    /**
     * @param extraFrom bronnen vanaf deze index zijn "extra": hun id's krijgen een voorvoegsel (x1:…), zodat ze nooit met
     *   de eigen gids botsen. Bij het koppelen gaat de eigen gids voor; de extra gids vult alleen zenders aan waarvoor
     *   de eigen gids niets (meer) heeft.
     */
    fun refresh(urls: List<String>, extraFrom: Int = urls.size, progress: (String?, Long, Long) -> Unit): Int {
        val now = System.currentTimeMillis()
        val keepFrom = now - 8 * DAY
        val keepUntil = now + 8 * DAY
        var count = 0
        var withIcon = 0; var hasIcon = false; var iconHost: String? = null
        val extraWithProg = HashSet<String>(); var hadExtra = false
        db.beginTransaction()
        try {
            // zoekindexen pas aan het einde in één keer opbouwen: per programma bijwerken is op tragere tv's veel duurder
            // (binnen de transactie: lukt het niet, dan blijven de oude gids en indexen gewoon staan)
            db.execSQL("DROP INDEX IF EXISTS prog_cid")
            db.execSQL("DROP INDEX IF EXISTS prog_stop")
            listOf("prog", "chan", "disp").forEach { db.delete(it, null, null) }
            val insProg = db.compileStatement("INSERT INTO prog (cid, start, stop, title, descr, cat) VALUES (?, ?, ?, ?, ?, ?)")
            val insChan = db.compileStatement("INSERT INTO chan (cid, name) VALUES (?, ?)")
            val insDisp = db.compileStatement("INSERT INTO disp (cid, name) VALUES (?, ?)")
            urls.forEachIndexed { i, url ->
                val extra = i >= extraFrom
                val pre = if (extra) "x$i:" else ""
                val keep = HashSet<String>()
                if (extra) hadExtra = true                      // extra bron: id's (met voorvoegsel) die we bewaren
                val pendNames = ArrayList<Pair<String, String>>() // extra bron: (genormaliseerd, ruw) van de huidige zender
                progress(if (urls.size > 1) "Gids ${i + 1} van ${urls.size} downloaden" else "Gids downloaden", 0, 0)
                Net.open(url) { done, total -> progress(null, done, total) }.use { input ->
                    val p = Xml.newPullParser()
                    p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                    p.setInput(input, null)
                    var chanId: String? = null
                    var pCid: String? = null
                    var pStart = 0L; var pStop = 0L
                    var title: String? = null; var desc: String? = null; var cat: String? = null
                    var ev = p.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        if (ev == XmlPullParser.START_TAG) {
                            when (p.name) {
                                "channel" -> {
                                    chanId = p.getAttributeValue(null, "id")?.let { pre + it }
                                    if (extra) pendNames.clear()
                                    else chanId?.let { id -> insChan.bindString(1, id); insChan.bindString(2, normalize(id)); insChan.executeInsert() }
                                }
                                "display-name" -> chanId?.let { id ->
                                    val raw = p.nextText().trim()
                                    if (raw.isNotEmpty()) {
                                        if (extra) pendNames += normalize(raw) to raw
                                        else {
                                            insChan.bindString(1, id); insChan.bindString(2, normalize(raw)); insChan.executeInsert()
                                            insDisp.bindString(1, id); insDisp.bindString(2, raw); insDisp.executeInsert()
                                        }
                                    }
                                }
                                "programme" -> {
                                    pCid = p.getAttributeValue(null, "channel")?.let { pre + it }?.takeIf { !extra || it in keep }
                                    if (extra && pCid != null) extraWithProg += pCid
                                    pStart = parseTime(p.getAttributeValue(null, "start")) ?: 0L
                                    pStop = parseTime(p.getAttributeValue(null, "stop")) ?: 0L
                                    title = null; desc = null; cat = null; hasIcon = false
                                }
                                // alleen tellen of de gids per programma een afbeelding meestuurt (nog niet opgeslagen)
                                "icon", "image" -> if (pCid != null && !hasIcon) {
                                    val src = p.getAttributeValue(null, "src") ?: runCatching { p.nextText().trim() }.getOrNull()
                                    if (!src.isNullOrBlank() && src.startsWith("http")) {
                                        hasIcon = true
                                        if (iconHost == null) iconHost = runCatching { java.net.URL(src).host }.getOrNull()
                                    }
                                }
                                "title" -> if (pCid != null && title == null) title = p.nextText().trim()
                                "desc" -> if (pCid != null && desc == null) desc = p.nextText().trim()
                                "category" -> if (pCid != null && cat == null) cat = p.nextText().trim().takeIf { it.isNotEmpty() }
                            }
                        } else if (ev == XmlPullParser.END_TAG) {
                            when (p.name) {
                                "channel" -> {
                                    // extra bron: alleen bewaren als de zender in de playlist staat en de eigen gids hem niet heeft
                                    val id = chanId
                                    if (extra && id != null && pendNames.isNotEmpty()) {
                                        keep += id
                                        pendNames.forEach { (n, raw) ->
                                            insChan.bindString(1, id); insChan.bindString(2, n); insChan.executeInsert()
                                            insDisp.bindString(1, id); insDisp.bindString(2, raw); insDisp.executeInsert()
                                        }
                                    }
                                    chanId = null
                                }
                                "programme" -> {
                                    val cid = pCid; val t = title
                                    if (pStop <= pStart) pStop = pStart + 30 * MINUTE
                                    if (cid != null && !t.isNullOrEmpty() && pStart > 0 && pStop > keepFrom && pStart < keepUntil) {
                                        insProg.bindString(1, cid); insProg.bindLong(2, pStart); insProg.bindLong(3, pStop); insProg.bindString(4, t)
                                        val d = desc; if (d.isNullOrBlank()) insProg.bindNull(5) else insProg.bindString(5, d)
                                        val g = genreOf(cat, t); if (g == null) insProg.bindNull(6) else insProg.bindString(6, g)
                                        insProg.executeInsert()
                                        if (hasIcon) withIcon++
                                        if (++count % 5000 == 0) progress("Gids verwerken… $count programma's", -1, -1)
                                    }
                                    pCid = null
                                }
                            }
                        }
                        ev = p.next()
                    }
                }
            }
            progress("Gids: zoekindex opbouwen", -1, -1)
            db.execSQL("CREATE INDEX IF NOT EXISTS prog_cid ON prog (cid, start)")
            db.execSQL("CREATE INDEX IF NOT EXISTS prog_stop ON prog (stop)")
            db.execSQL("INSERT OR REPLACE INTO meta (k, v) VALUES ('extra', ?)", arrayOf(if (!hadExtra) "" else extraWithProg.size.toString()))
            db.execSQL("INSERT OR REPLACE INTO meta (k, v) VALUES ('updated', ?)", arrayOf(now.toString()))
            db.execSQL("INSERT OR REPLACE INTO meta (k, v) VALUES ('built', ?)", arrayOf(now.toString()))
            db.execSQL("INSERT OR REPLACE INTO meta (k, v) VALUES ('icons', ?)", arrayOf("$withIcon|$count|${iconHost.orEmpty()}"))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return count
    }

    /** Hoeveel programma's bij de laatste download een afbeelding hadden: (met, totaal, host) of null als nog niet geteld. */
    fun iconStats(): Triple<Int, Int, String>? = db.rawQuery("SELECT v FROM meta WHERE k='icons'", null).use { c ->
        if (!c.moveToFirst()) null else c.getString(0).split('|').let { p -> Triple(p[0].toIntOrNull() ?: 0, p.getOrNull(1)?.toIntOrNull() ?: 0, p.getOrNull(2).orEmpty()) }
    }

    /** Aantal zenders met programma's uit de extra gids bij de laatste update, of null als er geen extra gids was. */
    fun extraCount(): Int? = runCatching { db.rawQuery("SELECT v FROM meta WHERE k = 'extra'", null).use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull()?.toIntOrNull()

    fun stats(): EpgStats {
        val progs = db.rawQuery("SELECT COUNT(*) FROM prog", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        val chans = db.rawQuery("SELECT COUNT(DISTINCT cid) FROM prog", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        return EpgStats(progs, chans)
    }

    private val dir = ctx.applicationContext.filesDir
    private class MatchIndex(
        val ids: HashSet<String>, val lower: HashMap<String, String>,
        val byName: HashMap<String, MutableList<String>>, val country: HashMap<String, String>,
    )
    @Volatile private var matchIdx: Pair<Long, MatchIndex>? = null

    /** Opzoeklijst voor het koppelen: één keer per gidsversie opbouwen en als bestand bewaren (scheelt seconden op trage tv's). */
    @Synchronized private fun matchIndex(): MatchIndex? {
        val b = built()
        matchIdx?.takeIf { it.first == b }?.let { return it.second }
        val f = java.io.File(dir, "epg_matchidx.bin")
        val idx = runCatching { readIndex(f, b) }.getOrNull() ?: buildIndex()?.also { i -> runCatching { writeIndex(f, b, i) } }
        if (idx != null) matchIdx = b to idx
        return idx
    }

    private fun buildIndex(): MatchIndex? {
        val ids = LinkedHashSet<String>()
        val lower = HashMap<String, String>()
        db.rawQuery("SELECT DISTINCT cid FROM prog", null).use { c -> while (c.moveToNext()) { val id = c.getString(0); ids += id; lower[id.lowercase()] = id } }
        if (ids.isEmpty()) return null
        val byName = HashMap<String, MutableList<String>>()
        db.rawQuery("SELECT cid, name FROM chan", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                if (id in ids) byName.getOrPut(c.getString(1)) { ArrayList(2) }.let { if (id !in it) it += id }
            }
        }
        val dispCountry = HashMap<String, String>()
        db.rawQuery("SELECT cid, name FROM disp", null).use { c -> while (c.moveToNext()) countryOf(c.getString(1))?.let { dispCountry.putIfAbsent(c.getString(0), it) } }
        val country = HashMap<String, String>()
        for (id in ids) (RX_CID_CC.find(id.lowercase())?.let { cc(it.groupValues[1]) } ?: dispCountry[id] ?: countryOf(id))?.let { country[id] = it }
        return MatchIndex(ids, lower, byName, country)
    }

    private fun writeIndex(f: java.io.File, built: Long, i: MatchIndex) {
        val tmp = java.io.File(f.path + ".tmp")
        java.io.DataOutputStream(java.io.BufferedOutputStream(tmp.outputStream(), 1 shl 16)).use { o ->
            o.writeInt(1); o.writeLong(built)
            o.writeInt(i.ids.size); i.ids.forEach { o.writeUTF(it) }
            o.writeInt(i.byName.size); i.byName.forEach { (n, l) -> o.writeUTF(n); o.writeInt(l.size); l.forEach { o.writeUTF(it) } }
            o.writeInt(i.country.size); i.country.forEach { (k, v) -> o.writeUTF(k); o.writeUTF(v) }
        }
        tmp.renameTo(f)
    }

    private fun readIndex(f: java.io.File, built: Long): MatchIndex? {
        if (!f.exists()) return null
        java.io.DataInputStream(java.io.BufferedInputStream(f.inputStream(), 1 shl 16)).use { r ->
            if (r.readInt() != 1 || r.readLong() != built) return null
            val n = r.readInt(); val ids = LinkedHashSet<String>(n * 2); val lower = HashMap<String, String>(n * 2)
            repeat(n) { val id = r.readUTF(); ids += id; lower[id.lowercase()] = id }
            val bn = r.readInt(); val byName = HashMap<String, MutableList<String>>(bn * 2)
            repeat(bn) { val k = r.readUTF(); val c = r.readInt(); byName[k] = ArrayList<String>(c).apply { repeat(c) { add(r.readUTF()) } } }
            val cn = r.readInt(); val country = HashMap<String, String>(cn * 2)
            repeat(cn) { country[r.readUTF()] = r.readUTF() }
            return MatchIndex(ids, lower, byName, country)
        }
    }

    /** Koppelt zenders aan de gids. Volgorde: eigen koppeling > tvg-id > naam (met hetzelfde land). */
    fun match(channels: List<Channel>, links: Map<String, String>): Map<String, String> {
        val idx = matchIndex() ?: return emptyMap()   // nog geen gids: niets te koppelen
        val ids = idx.ids
        val lower = idx.lower
        val byName = idx.byName
        fun cidCountry(cid: String): String? = idx.country[cid]

        val out = HashMap<String, String>()
        val norm = HashMap<String, String>()   // veel zenders delen dezelfde naam (HD/FHD/4K-varianten)
        fun isExtra(cid: String) = cid.length > 3 && cid[0] == 'x' && (cid[2] == ':' || cid[3] == ':') && cid.substring(1, cid.indexOf(':')).all { it.isDigit() }
        val hasExtra = ids.any { isExtra(it) }
        // zenders met programma's vanaf nu (eigen gids leeg/verouderd → extra gids mag aanvullen)
        val live = if (!hasExtra) emptySet() else HashSet<String>().also { set ->
            runCatching { db.rawQuery("SELECT DISTINCT cid FROM prog WHERE stop > ?", arrayOf(System.currentTimeMillis().toString())).use { c -> while (c.moveToNext()) set += c.getString(0) } }
        }
        fun byNameCached(name: String, want: String?): String? {
            val n = norm.getOrPut(name) { normalize(name) }
            val cands = (byName[n] ?: return null).let { l -> if (hasExtra) l.filter { !isExtra(it) }.ifEmpty { return null } else l }
            if (want != null) {
                cands.firstOrNull { cidCountry(it) == want }?.let { return it }
                return cands.firstOrNull { cidCountry(it) == null }
            }
            return cands.firstOrNull { cidCountry(it) == null } ?: cands.first()
        }
        for (ch in channels) {
            val link = links[ch.name]
            if (link != null) {
                if (link.isEmpty()) continue  // bewust geen gids
                if (link in ids) { out[ch.key] = link; continue }
                // gekozen gidszender bestaat niet meer: automatisch koppelen
            }
            val want = countryOf(ch.name) ?: countryOf(ch.group)
            val t = ch.tvgId
            var cid = t?.let { if (it in ids) it else lower[it.lowercase()] }
                ?: t?.let { byNameCached(it, want) }
                ?: byNameCached(ch.name, want)
                ?: ch.tvgName?.let { byNameCached(it, want) }
            // extra gids alleen als de eigen gids voor deze zender niets (meer) heeft
            if (hasExtra && (cid == null || cid !in live)) {
                val alt = listOfNotNull(ch.name, ch.tvgName, t).firstNotNullOfOrNull { nm ->
                    byName[norm.getOrPut(nm) { normalize(nm) }]?.filter { it in live && isExtra(it) }?.let { l ->
                        l.firstOrNull { want != null && cidCountry(it) == want } ?: l.firstOrNull()
                    }
                }
                if (alt != null) cid = alt
            }
            if (cid != null) out[ch.key] = cid
        }
        return out
    }

    fun nowNext(at: Long): Map<String, List<Programme>> {
        // kan mislukken als de gids net wordt bijgewerkt (cursorvenster ververst over gewijzigde data): één keer opnieuw, anders leeg
        return try { nowNextRaw(at) } catch (e: Exception) {
            ImageLog.add("Epg.nowNext: ${e.message ?: e.javaClass.simpleName}")
            try { Thread.sleep(300); nowNextRaw(at) } catch (_: Exception) { emptyMap() }
        }
    }

    private fun nowNextRaw(at: Long): Map<String, List<Programme>> {
        val raw = HashMap<String, MutableList<Programme>>()
        db.rawQuery(
            "SELECT cid, start, stop, title, substr(descr, 1, 1500), cat FROM prog WHERE stop > ? AND start < ? ORDER BY cid, start",
            arrayOf((at - 3 * HOUR).toString(), (at + 6 * HOUR).toString()),
        ).use { c -> while (c.moveToNext()) raw.getOrPut(c.getString(0)) { ArrayList() } += Programme(c.getLong(1), c.getLong(2), c.getString(3), c.getString(4), c.getString(5)) }
        return raw.mapValues { (_, l) -> dedupe(l).filter { it.stop > at }.take(2) }
    }

    fun programmes(cid: String, from: Long, to: Long): List<Programme> {
        val out = ArrayList<Programme>()
        db.rawQuery(
            "SELECT start, stop, title, substr(descr, 1, 1500), cat FROM prog WHERE cid = ? AND stop > ? AND start < ? ORDER BY start",
            arrayOf(cid, (from - 3 * HOUR).toString(), to.toString()),
        ).use { c -> while (c.moveToNext()) out += Programme(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getString(4)) }
        return dedupe(out)
    }

    fun earliest(cid: String): Long? =
        db.rawQuery("SELECT MIN(start) FROM prog WHERE cid = ?", arrayOf(cid)).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }

    /** Zoeken op programmatitel (voor het zoekscherm). */
    fun find(q: String, from: Long, to: Long, limit: Int = 400): List<FoundProgramme> {
        val out = ArrayList<FoundProgramme>()
        val seen = HashSet<String>()
        db.rawQuery(
            "SELECT cid, start, stop, title, substr(descr, 1, 1500), cat FROM prog WHERE title LIKE ? AND stop > ? AND start < ? ORDER BY start LIMIT ?",
            arrayOf("%$q%", from.toString(), to.toString(), limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                val k = c.getString(0) + "|" + c.getLong(1) / (5 * MINUTE) + "|" + c.getString(3).lowercase()
                if (seen.add(k)) out += FoundProgramme(c.getString(0), Programme(c.getLong(1), c.getLong(2), c.getString(3), c.getString(4), c.getString(5)))
            }
        }
        return out
    }

    /** Gidszenders zoeken voor handmatig koppelen. */
    fun search(q: String, limit: Int = 60): List<EpgHit> {
        // woord voor woord zoeken, ook zonder spaties ("Viaplay TV" vindt "ViaplayTV.nl" en "Viaplay TV NL");
        // niets gevonden: dan op het eerste/langste woord alleen ("Viaplay"), zodat je ziet wat er wél is
        val words = q.trim().lowercase().split(Regex("""[\s:|._-]+""")).filter { it.length >= 2 && it !in setOf("hd", "fhd", "uhd", "4k", "nl", "be") }
        if (words.isEmpty()) return emptyList()
        val cids = LinkedHashSet<String>()
        fun find(ws: List<String>) {
            val joined = "%" + ws.joinToString("") + "%"
            val nameWhere = ws.joinToString(" AND ") { "LOWER(name) LIKE ?" }
            val cidWhere = ws.joinToString(" AND ") { "LOWER(cid) LIKE ?" }
            val args = ws.map { "%$it%" }
            db.rawQuery("SELECT DISTINCT cid FROM disp WHERE ($nameWhere) OR REPLACE(LOWER(name), ' ', '') LIKE ? LIMIT $limit", (args + joined).toTypedArray()).use { c -> while (c.moveToNext()) cids += c.getString(0) }
            db.rawQuery("SELECT DISTINCT cid FROM chan WHERE ($cidWhere) OR LOWER(cid) LIKE ? LIMIT $limit", (args + joined).toTypedArray()).use { c -> while (c.moveToNext()) cids += c.getString(0) }
        }
        find(words)
        if (cids.isEmpty() && words.size > 1) find(listOf(words.maxBy { it.length }))
        val now = System.currentTimeMillis().toString()
        return cids.take(limit).map { cid ->
            val names = ArrayList<String>()
            db.rawQuery("SELECT DISTINCT name FROM disp WHERE cid = ? LIMIT 3", arrayOf(cid)).use { c -> while (c.moveToNext()) names += c.getString(0) }
            val n = db.rawQuery("SELECT COUNT(*) FROM prog WHERE cid = ?", arrayOf(cid)).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            val nowT = db.rawQuery("SELECT title FROM prog WHERE cid = ? AND start <= ? AND stop > ? LIMIT 1", arrayOf(cid, now, now)).use { c -> if (c.moveToFirst()) c.getString(0) else null }
            EpgHit(cid, names, n, nowT)
        }.sortedByDescending { it.count }
    }

    companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR

        private val COUNTRIES = setOf("nl", "be", "uk", "gb", "de", "fr", "us", "es", "it", "pt", "tr", "pl", "se", "no", "dk", "fi", "ch", "at",
            "ca", "au", "ie", "gr", "ro", "ru", "al", "ar", "in", "pk", "br", "mx", "hu", "cz", "sk", "hr", "rs", "bg", "ex")
        private val NOISE = setOf("hd", "fhd", "uhd", "sd", "4k", "8k", "hevc", "h264", "h265", "raw", "backup", "nl", "be", "vl", "tv",
            "uk", "gb", "de", "fr", "es", "pt", "tr", "pl", "se", "dk", "fi", "ch", "ca", "au", "ie", "gr", "ro", "ru")

        private fun cc(c: String): String? { val l = c.lowercase(); return if (l == "gb") "uk" else if (l in COUNTRIES) l else null }

        /** Land uit "NL: NPO 1", "NL | RTL 4", "NL 4K-Discovery", "|NL| …" of een id als "Discovery.nl". */
        // Eén keer compileren: matchen gebeurt voor tienduizenden zenders.
        private val RX_CID_CC = Regex("""\.([a-z]{2})$""")
        private val RX_PREFIX_CC = Regex("""^\W*([A-Za-z]{2})(?:\W|$)""")
        private val RX_SUFFIX_CC = Regex("""\.([A-Za-z]{2})$""")
        private val RX_BRACKETS = Regex("""[(\[{].*?[)\]}]""")
        private val RX_NAME_PREFIX = Regex("""^\s*[a-z]{2,3}\s*[:|]\s*""")
        private val RX_NEWS = Regex("""(?i)\b(journaal|nieuws|news)\b""")
        private val RX_SPLIT = Regex("""[^\p{L}\p{N}+]+""")

        /** Genre uit de XMLTV-categorie (of de titel): news, sport, film, kids of null. */
        fun genreOf(cat: String?, title: String?): String? {
            val c = (cat ?: "").lowercase()
            fun has(vararg w: String) = w.any { it in c }
            return when {
                has("news", "nieuws", "journaal", "actual", "nachrichten", "current affairs", "weather", "weer") -> "news"
                has("sport", "football", "soccer", "voetbal", "fußball", "tennis", "formula", "racing", "darts", "golf", "cycling", "wielren") -> "sport"
                has("kids", "child", "kinder", "jeugd", "animation", "anima", "cartoon", "family") -> "kids"
                has("movie", "film", "series", "serie", "drama", "comedy", "thriller", "crime", "sitcom", "sci-fi", "horror", "romance", "action") -> "film"
                c.isEmpty() && title != null && RX_NEWS.containsMatchIn(title) -> "news"
                else -> null
            }
        }

        fun countryOf(name: String?): String? {
            if (name.isNullOrBlank()) return null
            val s = name.trim()
            RX_PREFIX_CC.find(s)?.let { m -> cc(m.groupValues[1])?.let { return it } }
            return RX_SUFFIX_CC.find(s)?.let { cc(it.groupValues[1]) }
        }

        fun normalize(s: String): String {
            val noBrackets = s.lowercase().replace(RX_BRACKETS, " ")
            val noPrefix = noBrackets.replace(RX_NAME_PREFIX, " ")
            val tokens = noPrefix.split(RX_SPLIT).filter { it.isNotEmpty() && it !in NOISE }
            return tokens.joinToString("").ifEmpty { noPrefix.filter { it.isLetterOrDigit() } }
        }

        /** Dubbele/overlappende programma's uit de gids van de aanbieder weglaten. */
        fun dedupe(progs: List<Programme>): List<Programme> {
            val out = ArrayList<Programme>()
            for (p0 in progs.sortedWith(compareBy<Programme>({ it.start }, { -(it.desc?.length ?: 0) }))) {
                var p = p0
                val last = out.lastOrNull()
                if (last != null && p.start < last.stop - 2 * MINUTE) {
                    val same = last.title.trim().equals(p.title.trim(), ignoreCase = true)
                    if (same || p.stop <= last.stop + 2 * MINUTE) {
                        if (last.desc.isNullOrBlank() && !p.desc.isNullOrBlank()) out[out.lastIndex] = last.copy(desc = p.desc)
                        continue
                    }
                    p = p.copy(start = last.stop)
                }
                out += p
            }
            return out
        }

        /** XMLTV-tijd: "20261110200000 +0100" */
        /**
         * XMLTV-tijd ("20261207173000 +0100") → epoch-ms. Zonder Calendar of substrings: puur rekenen op de cijfers,
         * want dit gebeurt twee keer per programma (honderdduizenden keren per gids).
         */
        fun parseTime(s: String?): Long? {
            if (s == null || s.length < 12) return null
            fun d(i: Int): Int { val c = s[i]; return if (c in '0'..'9') c - '0' else -1 }
            fun n(i: Int, len: Int): Int { var v = 0; for (k in i until i + len) { val x = d(k); if (x < 0) return -1; v = v * 10 + x }; return v }
            val y = n(0, 4); val mo = n(4, 2); val da = n(6, 2); val h = n(8, 2); val mi = n(10, 2)
            if (y < 0 || mo !in 1..12 || da !in 1..31 || h < 0 || mi < 0) return null
            val sec = if (s.length >= 14 && d(12) >= 0 && d(13) >= 0) n(12, 2) else 0
            // dagen sinds 1970-01-01 (algoritme van Howard Hinnant, proleptisch Gregoriaans)
            val yy = if (mo <= 2) y - 1 else y
            val era = (if (yy >= 0) yy else yy - 399) / 400
            val yoe = yy - era * 400
            val doy = (153 * (mo + (if (mo > 2) -3 else 9)) + 2) / 5 + da - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            val days = era * 146097L + doe - 719468L
            var t = ((days * 24 + h) * 60 + mi) * 60_000L + sec * 1000L
            // tijdzone: eerste '+' of '-' na de tijd
            var k = 14.coerceAtMost(s.length)
            while (k < s.length && s[k] == ' ') k++
            if (k + 4 < s.length && (s[k] == '+' || s[k] == '-')) {
                val oh = n(k + 1, 2); val om = n(k + 3, 2)
                if (oh >= 0 && om >= 0) { val off = (oh * 60 + om) * MINUTE; t = if (s[k] == '+') t - off else t + off }
            }
            return t
        }
    }
}
