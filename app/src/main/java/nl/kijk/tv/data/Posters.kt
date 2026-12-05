package nl.kijk.tv.data

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Ontbrekende posters van buiten halen:
 * - series: TVmaze (gratis, geen sleutel)
 * - films (en series als TVmaze niets vindt): TMDB, alleen als er een sleutel is (uit kijk-sleutels.json in de privé repo)
 * Resultaten (ook "niet gevonden") worden bewaard, zodat elke titel maar één keer wordt opgezocht.
 */
class Posters(dir: File, private val tmdbKey: () -> String) {
    private val file = File(dir, "posters.tsv")
    private val cache = ConcurrentHashMap<String, String>()
    private val sem = kotlinx.coroutines.sync.Semaphore(3)

    init {
        // regels: sleutel \t link \t tijd. Ouder dan 30 dagen vervalt: dan krijgt de aanbieder eerst weer een kans.
        // Bij het inlezen wordt het bestand meteen opgeschoond (dubbele en verlopen regels eruit).
        runCatching {
            if (file.exists()) {
                val now = System.currentTimeMillis()
                val times = HashMap<String, Long>()
                file.forEachLine { l ->
                    val c = l.split('\t')
                    if (c.size < 2 || c[0].isEmpty()) return@forEachLine
                    val t = c.getOrNull(2)?.toLongOrNull() ?: now
                    if (now - t > MAX_AGE) { cache.remove(c[0]); times.remove(c[0]); return@forEachLine }
                    cache[c[0]] = c[1]; times[c[0]] = t
                }
                synchronized(file) { file.bufferedWriter().use { w -> cache.forEach { (k, v) -> w.write("$k\t$v\t${times[k] ?: now}\n") } } }
            }
        }
    }

    fun cached(key: String): String? = cache[key]?.ifEmpty { null }
    fun known(key: String) = cache.containsKey(key)
    fun put(key: String, url: String) {
        if (cache[key] == url) return
        cache[key] = url
        runCatching { synchronized(file) { file.appendText("$key\t$url\t${System.currentTimeMillis()}\n") } }
    }

    suspend fun movie(id: String, name: String, year: String?, tmdbId: String?): String? = lookup("m:$id", needsKey = true) {
        val key = tmdbKey()
        if (key.isBlank()) return@lookup null
        val path = if (!tmdbId.isNullOrBlank()) tmdb(key, "movie/$tmdbId")?.optString("poster_path") else null
        (path?.takeIf { it.isNotBlank() && it != "null" } ?: tmdbSearch(key, "movie", name, year))?.let { "https://image.tmdb.org/t/p/w342$it" }
    }

    suspend fun show(id: String, name: String, year: String?): String? = lookup("s:$id", needsKey = false) {
        val (q, y) = clean(name, year)
        val tv = runCatching {
            val o = JSONObject(get("https://api.tvmaze.com/singlesearch/shows?q=" + enc(q)) ?: return@runCatching null)
            if (y != null && o.optString("premiered").take(4).let { it.isNotEmpty() && it != y }) null
            else o.optJSONObject("image")?.let { it.optString("original").ifEmpty { it.optString("medium") } }?.ifEmpty { null }
        }.getOrNull()
        tv ?: tmdbKey().takeIf { it.isNotBlank() }?.let { k -> tmdbSearch(k, "tv", name, year)?.let { "https://image.tmdb.org/t/p/w342$it" } }
    }

    /**
     * Omschrijving, trailer en cast/crew via TMDB, in één verzoek. Wordt onthouden (als één JSON-regel),
     * dus alleen de eerste keer dat je een titel opent wordt er iets opgehaald.
     */
    suspend fun extras(kind: String, id: String, name: String, year: String?, tmdbId: String?): TitleExtras? {
        val raw = lookup("d:$kind:$id", needsKey = true) {
            val key = tmdbKey()
            val tid = tmdbId?.takeIf { it.isNotBlank() && it != "0" } ?: tmdbFindId(key, kind, name, year) ?: return@lookup null
            val o = tmdb(key, "$kind/$tid", "append_to_response=videos,credits&include_video_language=nl,en,null") ?: return@lookup null
            var plot = o.optString("overview").takeIf { it.isNotBlank() && it != "null" }
            if (plot == null) plot = tmdb(key, "$kind/$tid", lang = "en-US")?.optString("overview")?.takeIf { it.isNotBlank() && it != "null" }
            val vids = o.optJSONObject("videos")?.optJSONArray("results")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
                .filter { it.optString("site") == "YouTube" && it.optString("key").isNotBlank() && it.optString("type") in setOf("Trailer", "Teaser") }
            val trailer = vids.maxByOrNull { v ->
                (if (v.optString("iso_639_1") == "nl") 100 else 0) + (if (v.optString("type") == "Trailer") 20 else 0) + (if (v.optBoolean("official")) 10 else 0)
            }?.optString("key")
            val people = org.json.JSONArray()
            fun add(n: String, r: String, ph: String?, d: Boolean) {
                if (n.isBlank() || (0 until people.length()).any { people.getJSONObject(it).optString("n") == n }) return
                people.put(JSONObject().put("n", n).put("r", r).put("p", ph ?: "").put("d", d))
            }
            val credits = o.optJSONObject("credits")
            if (kind == "movie") credits?.optJSONArray("crew")?.let { c ->
                for (i in 0 until c.length()) c.optJSONObject(i)?.takeIf { it.optString("job") == "Director" }?.let { add(it.optString("name"), "Regie", it.photo(), true) }
            } else o.optJSONArray("created_by")?.let { c ->
                for (i in 0 until minOf(c.length(), 2)) c.optJSONObject(i)?.let { add(it.optString("name"), "Bedenker", it.photo(), true) }
            }
            credits?.optJSONArray("cast")?.let { c ->
                for (i in 0 until minOf(c.length(), 12)) c.optJSONObject(i)?.let { add(it.optString("name"), it.optString("character").takeIf { r -> r != "null" }.orEmpty(), it.photo(), false) }
            }
            JSONObject().put("plot", plot ?: "").put("trailer", trailer ?: "").put("people", people).toString()
        } ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val a = o.optJSONArray("people")
            TitleExtras(o.optString("plot").ifBlank { null }, o.optString("trailer").ifBlank { null },
                (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map { Person(it.optString("n"), it.optString("r"), it.optString("p").ifBlank { null }, it.optBoolean("d")) })
        }.getOrNull()
    }

    private fun JSONObject.photo() = optString("profile_path").takeIf { it.isNotBlank() && it != "null" }?.let { "https://image.tmdb.org/t/p/w185$it" }

    private fun tmdbFindId(key: String, kind: String, name: String, year: String?): String? {
        val (q, y) = clean(name, year)
        val yp = if (y != null) (if (kind == "movie") "&year=$y" else "&first_air_date_year=$y") else ""
        val r = tmdb(key, "search/$kind", "query=" + enc(q) + yp)?.optJSONArray("results")?.optJSONObject(0) ?: return null
        return r.optLong("id").takeIf { it > 0 }?.toString()
    }

    /**
     * Sfeerbeeld (backdrop) bij een programma uit de gids: alleen bij een exacte titel-treffer op TMDB
     * (eerst series, dan films). Geen treffer → null (en dat wordt ook onthouden).
     */
    fun programBackdropCached(title: String): String? = cached("pb:" + progKey(title))
    suspend fun programBackdrop(title: String): String? {
        val k = progKey(title)
        if (k.length < 3) return null
        return lookup("pb:$k", needsKey = true) {
            val key = tmdbKey()
            val tries = linkedSetOf(progClean(title), progClean(title.substringBefore(":")), progClean(title.substringBefore(" - "))).filter { it.length >= 3 }
            for (q in tries) for (kind in listOf("tv", "movie")) {
                val res = tmdb(key, "search/$kind", "query=" + enc(q))?.optJSONArray("results") ?: continue
                for (i in 0 until minOf(res.length(), 8)) {
                    val o = res.optJSONObject(i) ?: continue
                    val names = if (kind == "tv") listOf(o.optString("name"), o.optString("original_name")) else listOf(o.optString("title"), o.optString("original_title"))
                    val bp = o.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" } ?: continue
                    if (names.any { progKey(it) == progKey(q) }) return@lookup "https://image.tmdb.org/t/p/w780$bp"
                }
            }
            null
        }
    }
    private fun progClean(t: String) = t.replace(Regex("""\([^)]*\)|\[[^\]]*\]"""), " ").replace(Regex("""\s+"""), " ").trim()
    private fun progKey(t: String) = progClean(t).lowercase().filter { it.isLetterOrDigit() }

    private suspend fun lookup(key: String, needsKey: Boolean, find: suspend () -> String?): String? {
        cache[key]?.let { return it.ifEmpty { null } }
        if (needsKey && tmdbKey().isBlank()) return null   // zonder sleutel niet als "niet gevonden" onthouden
        sem.acquire()
        try {
            cache[key]?.let { return it.ifEmpty { null } }
            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { find() }.getOrNull() }
            cache[key] = r ?: ""
            runCatching { synchronized(file) { file.appendText("$key\t${r ?: ""}\t${System.currentTimeMillis()}\n") } }
            return r
        } finally { sem.release() }
    }

    private fun tmdbSearch(key: String, kind: String, name: String, year: String?): String? {
        val (q, y) = clean(name, year)
        val yp = if (y != null) (if (kind == "movie") "&year=$y" else "&first_air_date_year=$y") else ""
        val o = tmdb(key, "search/$kind", "query=" + enc(q) + yp) ?: return null
        val res = o.optJSONArray("results") ?: return null
        for (i in 0 until minOf(res.length(), 5)) {
            val p = res.optJSONObject(i)?.optString("poster_path")
            if (!p.isNullOrBlank() && p != "null") return p
        }
        return null
    }

    private fun tmdb(key: String, path: String, query: String = "", lang: String = "nl-NL"): JSONObject? {
        val bearer = key.startsWith("eyJ")   // Read Access Token; anders de korte API Key
        val q = listOf(query, "language=$lang", if (!bearer) "api_key=" + enc(key) else "").filter { it.isNotEmpty() }.joinToString("&")
        val text = get("https://api.themoviedb.org/3/$path?$q", if (bearer) key else null) ?: return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    private fun get(url: String, bearer: String? = null): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", "Kijk-TV")
        if (bearer != null) c.setRequestProperty("Authorization", "Bearer $bearer")
        return try {
            if (c.responseCode != 200) null else c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    companion object {
        private const val MAX_AGE = 30L * 24 * 60 * 60 * 1000
        private val PREFIX = Regex("""^\s*(\|[^|]{1,6}\||\[[^\]]{1,12}\]|[A-Z0-9]{2,4}\s*[-:|]\s+)""")
        private val YEAR = Regex("""\((\d{4})\)""")
        private val TAIL = Regex("""\s*(\(\d{4}\)|\[[^\]]*\]|\b(4K|UHD|FHD|HD|SD|MULTI|NL|SUB)\b).*$""", RegexOption.IGNORE_CASE)

        /** Naam opschonen voor zoeken: landcodes/labels ervoor en jaar/kwaliteit erachter weg. */
        fun clean(name: String, year: String?): Pair<String, String?> {
            var n = name
            repeat(2) { n = n.replace(PREFIX, "") }
            val y = year?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) } ?: YEAR.findAll(name).lastOrNull()?.groupValues?.get(1)
            n = n.replace(TAIL, "").trim().ifEmpty { name }
            return n to y
        }
    }
}
