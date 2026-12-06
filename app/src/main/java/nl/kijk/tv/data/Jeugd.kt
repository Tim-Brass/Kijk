package nl.kijk.tv.data

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.File
import java.util.Calendar
import java.util.TimeZone

/** Eén jeugdwedstrijd van de clubwebsite. */
data class YouthMatch(
    val id: String,          // wedstrijdnummer
    val team: String,        // het gevolgde team zoals ingesteld (bv. "EMK JO9-1")
    val start: Long,         // aanvang (Europe/Amsterdam)
    val home: String, val away: String,
    val ourHome: Boolean,
    val type: String,
    val result: String?,     // "6 – 3" of null
    val cancelled: Boolean,
    val prevTime: String?,   // gewijzigde aanvangstijd: de oude tijd ("09:00"), anders null
) {
    val opponent get() = if (ourHome) away else home
}

/** Resultaat van een synchronisatie (of uit de cache). */
data class YouthState(val matches: List<YouthMatch>, val synced: Long, val error: String?)

/**
 * Programma van de eigen club van de openbare programmapagina (bv. https://www.vvemk.nl/programma-uitslagen/).
 * Geen sleutel, geen server: de app leest de HTML-tabel zelf, hooguit eens per uur, en respecteert robots.txt.
 */
class Jeugd(private val dir: File) {
    private val tz = TimeZone.getTimeZone("Europe/Amsterdam")
    private val cacheFile get() = File(dir, "jeugd.json")

    /** Laatst bekende gegevens (ook na een herstart), of null. */
    fun cached(): YouthState? = runCatching {
        val o = JSONObject(cacheFile.readText())
        val arr = o.getJSONArray("matches")
        YouthState((0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }, o.optLong("synced"), o.optString("error").ifBlank { null })
    }.getOrNull()

    /**
     * Haalt de pagina op en leest de wedstrijden van [teams]. Bij een fout blijven de laatst bekende gegevens staan,
     * met de foutmelding erbij. Draait op de achtergrond (aanroepen op IO).
     */
    fun sync(url: String, teams: List<String>, now: Long = System.currentTimeMillis()): YouthState {
        val old = cached()
        val err: String
        try {
            if (!robotsAllows(url)) {
                err = "De website staat automatisch uitlezen van deze pagina niet toe (robots.txt)"
            } else {
                val doc = Jsoup.connect(url).userAgent(UA).timeout(15_000).followRedirects(true).get()
                val all = parse(doc, now)
                if (all.isEmpty()) {
                    err = "Geen wedstrijdtabel gevonden op de pagina"
                } else {
                    val wanted = teams.map { canon(it) to it.trim() }.filter { it.first.isNotBlank() }
                    val prevTimes = old?.matches?.associate { it.id to time(it.start) }.orEmpty()
                    val mine = all.mapNotNull { r ->
                        val h = wanted.firstOrNull { it.first == canon(r.home) }
                        val a = wanted.firstOrNull { it.first == canon(r.away) }
                        val t = h ?: a ?: return@mapNotNull null
                        val was = prevTimes[r.id]?.takeIf { it != time(r.start) }
                            ?: old?.matches?.firstOrNull { it.id == r.id }?.prevTime   // eerder gezien als gewijzigd: blijft zichtbaar
                        YouthMatch(r.id, t.second, r.start, r.home, r.away, h != null, r.type, r.result, r.cancelled, was)
                    }.sortedBy { it.start }
                    val st = YouthState(mine, now, null)
                    save(st)
                    return st
                }
            }
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            return (old ?: YouthState(emptyList(), 0, null)).copy(error = "Website niet bereikbaar: $msg").also { save(it) }
        }
        return (old ?: YouthState(emptyList(), 0, null)).copy(error = err).also { save(it) }
    }

    // ------------------------------------------------------------------ parser
    private data class Row(val id: String, val start: Long, val type: String, val home: String, val away: String, val result: String?, val cancelled: Boolean)

    /** Elke wedstrijdregel krijgt de datum van de laatste datumregel erboven. */
    private fun parse(doc: Document, now: Long): List<Row> {
        val out = ArrayList<Row>()
        var day: IntArray? = null   // jaar, maand (0-11), dag
        // in documentvolgorde: datumregels kunnen een tabelregel zijn of een kopje/vette tekst boven de tabel
        for (el in doc.select("tr, h1, h2, h3, h4, h5, h6, p, strong, b")) {
            if (el.tagName() != "tr") {
                val t = clean(el.text()).lowercase()
                if (t.length < 40) DATE.find(t)?.let { m -> day = resolveDate(m.groupValues[2].toInt(), MONTHS.indexOf(m.groupValues[3]), m.groupValues[4].trim().toIntOrNull(), now) }
                continue
            }
            val tr = el
            val cells = tr.select("th, td").map { clean(it.text()) }
            val nonEmpty = cells.filter { it.isNotEmpty() }
            if (nonEmpty.isEmpty()) continue
            val dm = if (nonEmpty.size <= 2) DATE.find(nonEmpty.first().lowercase()) else null
            if (dm != null) { day = resolveDate(dm.groupValues[2].toInt(), MONTHS.indexOf(dm.groupValues[3]), dm.groupValues[4].trim().toIntOrNull(), now); continue }
            if (cells.size < 5) continue
            val tm = TIME.matchEntire(cells[0]) ?: continue   // kopregel (Aanvang …) of iets anders
            val id = cells[1].filter { it.isDigit() }
            if (id.isEmpty()) continue
            val d = day ?: continue
            val c = Calendar.getInstance(tz).apply {
                clear(); set(d[0], d[1], d[2], tm.groupValues[1].toInt(), tm.groupValues[2].toInt(), 0)
            }
            val rowText = cells.joinToString(" ").lowercase()
            val struck = tr.select("del, s, strike").isNotEmpty()
            val cls = (tr.className() + " " + tr.select("[class]").joinToString(" ") { it.className() }).lowercase()
            val cancelled = struck || CANCEL.containsMatchIn(rowText) || "cancel" in cls || "afgelast" in cls
            val result = cells.getOrNull(5)?.takeIf { RESULT.containsMatchIn(it) }?.replace(Regex("\\s*[-–]\\s*"), " – ")
            out += Row(id, c.timeInMillis, cells[2], cells[3], cells[4], result, cancelled)
        }
        return out
    }

    /** Datum zonder jaartal: het jaar dat het dichtst bij vandaag ligt (dus december → januari over de jaarwisseling goed). */
    private fun resolveDate(d: Int, m: Int, y: Int?, now: Long): IntArray? {
        if (m < 0) return null
        if (y != null) return intArrayOf(y, m, d)
        val today = Calendar.getInstance(tz).apply { timeInMillis = now }
        val base = today.get(Calendar.YEAR)
        val best = listOf(base - 1, base, base + 1).minByOrNull { yr ->
            val c = Calendar.getInstance(tz).apply { clear(); set(yr, m, d, 12, 0) }
            kotlin.math.abs(c.timeInMillis - now)
        } ?: base
        return intArrayOf(best, m, d)
    }

    // ------------------------------------------------------------------ robots.txt
    /** Respecteert robots.txt (User-agent: *). Eens per dag opgehaald; niet bereikbaar = toegestaan. */
    private fun robotsAllows(url: String): Boolean {
        val u = runCatching { java.net.URL(url) }.getOrNull() ?: return true
        val f = File(dir, "jeugd_robots.txt")
        val txt = if (f.exists() && System.currentTimeMillis() - f.lastModified() < 86_400_000L) f.readText() else
            runCatching { Jsoup.connect("${u.protocol}://${u.host}/robots.txt").userAgent(UA).timeout(10_000).ignoreContentType(true).execute()
                .let { if (it.statusCode() == 200) it.body() else "" } }.getOrDefault("").also { runCatching { f.writeText(it) } }
        var applies = false
        val rules = ArrayList<Pair<Boolean, String>>()
        for (raw in txt.lines()) {
            val line = raw.substringBefore('#').trim()
            val k = line.substringBefore(':').trim().lowercase(); val v = line.substringAfter(':', "").trim()
            when (k) {
                "user-agent" -> applies = v == "*" || v.lowercase().startsWith("kijk")
                "disallow" -> if (applies && v.isNotEmpty()) rules += false to v
                "allow" -> if (applies && v.isNotEmpty()) rules += true to v
            }
        }
        val path = u.path.ifEmpty { "/" }
        val hit = rules.filter { path.startsWith(it.second.trimEnd('*')) }.maxByOrNull { it.second.length } ?: return true
        return hit.first
    }

    // ------------------------------------------------------------------ cache
    private fun save(s: YouthState) = runCatching {
        val arr = JSONArray(); s.matches.forEach { arr.put(toJson(it)) }
        cacheFile.writeText(JSONObject().put("synced", s.synced).put("error", s.error ?: "").put("matches", arr).toString())
    }
    private fun toJson(m: YouthMatch) = JSONObject().put("id", m.id).put("team", m.team).put("start", m.start).put("home", m.home).put("away", m.away)
        .put("ourHome", m.ourHome).put("type", m.type).put("result", m.result ?: "").put("cancelled", m.cancelled).put("prevTime", m.prevTime ?: "")
    private fun fromJson(o: JSONObject) = YouthMatch(o.getString("id"), o.getString("team"), o.getLong("start"), o.getString("home"), o.getString("away"),
        o.getBoolean("ourHome"), o.optString("type"), o.optString("result").ifBlank { null }, o.optBoolean("cancelled"), o.optString("prevTime").ifBlank { null })

    private fun time(t: Long) = Calendar.getInstance(tz).apply { timeInMillis = t }.let { "%02d:%02d".format(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) }

    companion object {
        const val DEFAULT_URL = "https://www.vvemk.nl/programma-uitslagen/"
        const val DEFAULT_TEAMS = "EMK JO9-1, EMK JO11-2"
        private const val UA = "Kijk-TV/3 (persoonlijke tv-app; hooguit 1 keer per uur)"
        private val MONTHS = listOf("januari", "februari", "maart", "april", "mei", "juni", "juli", "augustus", "september", "oktober", "november", "december")
        private val DATE = Regex("""^(maandag|dinsdag|woensdag|donderdag|vrijdag|zaterdag|zondag)\s+(\d{1,2})\s+(januari|februari|maart|april|mei|juni|juli|augustus|september|oktober|november|december)(\s+\d{4})?""")
        private val TIME = Regex("""(\d{1,2})\s*[:;.]\s*(\d{2})""")   // ook "08;30" (tikfout op de site)
        private val RESULT = Regex("""\d+\s*[-–]\s*\d+""")
        private val CANCEL = Regex("""afgelast|geannuleerd|vervalt|vervallen|uitgesteld|niet door""")
        private fun clean(s: String) = s.replace(' ', ' ').replace(Regex("\\s+"), " ").trim()

        /** Exacte teamvergelijking; "JO9-1" en "O9-1" zijn hetzelfde team ("MO15" blijft "MO15"). */
        fun canon(s: String) = clean(s).uppercase().replace(Regex("""\bJO(\d)"""), "O$1")
        fun teams(setting: String) = setting.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    }
}
