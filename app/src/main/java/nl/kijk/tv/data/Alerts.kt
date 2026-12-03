package nl.kijk.tv.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.sqrt

/** Noodmelding: NL-Alert (voor de eigen omgeving) of AMBER Alert (landelijk). */
data class Emergency(
    val id: String, val kind: String, val title: String, val message: String,
    val image: String? = null, val more: String? = null, val start: Long = 0,
)

/**
 * Haalt actuele noodmeldingen op.
 * - NL-Alert: het endpoint achter de actuele berichten op nl-alert.nl (alleen meldingen rond [lat]/[lon]).
 * - AMBER Alert: de open API van Burgernet (alleen AMBER, niveau 10, landelijk).
 */
object Alerts {
    private const val NL_ALERT = "https://api.public-warning.app/api/v1/providers/nl-alert/alerts"
    private const val AMBER = "https://services.burgernet.nl/landactiehost/api/v1/alerts"
    private const val NEAR_KM = 10.0

    fun nlAlert(lat: Double, lon: Double, now: Long = System.currentTimeMillis()): List<Emergency> {
        val body = get(NL_ALERT) ?: return emptyList()
        val arr = runCatching { JSONObject(body).optJSONArray("data") }.getOrNull() ?: runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Emergency>()
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            val start = time(a.optString("start_at")) ?: continue
            val stop = time(a.optString("stop_at"))
            if (start > now + 60_000) continue
            if (stop != null && stop < now) continue                       // afgelopen
            if (stop == null && now - start > 12 * 3_600_000L) continue     // geen eindtijd: alleen de eerste 12 uur
            val areas = a.optJSONArray("area") ?: continue
            val near = (0 until areas.length()).any { k -> areas.optString(k).let { s -> polygon(s).let { p -> p.isNotEmpty() && near(p, lat, lon) } } }
            if (!near) continue
            val msg = a.optString("message").takeIf { it.isNotBlank() && it != "null" }
                ?: a.optJSONArray("info")?.optJSONObject(0)?.optString("description")?.takeIf { it.isNotBlank() }
                ?: continue
            out += Emergency("nl:" + a.optString("id", start.toString()), "nl", "NL-Alert", msg.trim(), start = start,
                more = "Meer informatie: nl-alert.nl")
        }
        return out
    }

    /** Actieve AMBER Alerts; ingetrokken meldingen (Type = Cancel) en tests vallen weg. */
    fun amber(): List<Emergency> {
        val body = get(AMBER) ?: return emptyList()
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        val byAlert = LinkedHashMap<String, JSONObject>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { byAlert[it.optString("AlertId")] = it }   // laatste bericht per melding telt
        return byAlert.values.mapNotNull { a ->
            if (a.optString("State") != "Actual" || a.optString("Type") == "Cancel" || a.optString("AlertLevel") != "10") return@mapNotNull null
            val m = a.optJSONObject("Message") ?: return@mapNotNull null
            val sent = a.optString("Sent").toLongOrNull()?.let { if (it < 100_000_000_000L) it * 1000 else it } ?: 0L
            val kind = m.optString("DescriptionExt").takeIf { it.isNotBlank() && it != "null" } ?: "Vermist"
            Emergency("amber:" + a.optString("AlertId"), "amber", "AMBER Alert · $kind kind: ${m.optString("Title")}",
                m.optString("Description").trim(),
                image = m.optJSONObject("Media")?.optString("SmallImage")?.takeIf { it.startsWith("http") }
                    ?: m.optJSONObject("Media")?.optString("Image")?.takeIf { it.startsWith("http") },
                more = "Meer informatie: politie.nl/amberalert", start = sent)
        }
    }

    /** "lat,lon lat,lon …" (volgorde wordt gecontroleerd: in Nederland is de breedtegraad > 50). */
    private fun polygon(s: String): List<Pair<Double, Double>> = s.trim().split(Regex("\\s+")).mapNotNull { t ->
        val p = t.split(",").mapNotNull { it.trim().toDoubleOrNull() }
        if (p.size < 2) null else if (p[0] < p[1]) p[1] to p[0] else p[0] to p[1]
    }

    /** Binnen het gebied, of binnen NEAR_KM van een hoekpunt. */
    private fun near(poly: List<Pair<Double, Double>>, lat: Double, lon: Double): Boolean {
        if (poly.size >= 3 && inside(poly, lat, lon)) return true
        val k = cos(Math.toRadians(lat))
        return poly.any { (a, b) -> val dy = (a - lat) * 111.0; val dx = (b - lon) * 111.0 * k; sqrt(dx * dx + dy * dy) <= NEAR_KM }
    }

    private fun inside(poly: List<Pair<Double, Double>>, lat: Double, lon: Double): Boolean {
        var c = false; var j = poly.size - 1
        for (i in poly.indices) {
            val (yi, xi) = poly[i]; val (yj, xj) = poly[j]
            if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) c = !c
            j = i
        }
        return c
    }

    private fun time(s: String?): Long? {
        if (s.isNullOrBlank() || s == "null") return null
        val t = s.trim().replace(Regex("\\.\\d+"), "")   // fracties van seconden weg (3 of 6 cijfers)
        for (f in listOf("yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm:ss")) {
            runCatching { SimpleDateFormat(f, Locale.US).apply { if (!f.contains('X')) timeZone = TimeZone.getTimeZone("Europe/Amsterdam") }.parse(t)?.time }.getOrNull()?.let { return it }
        }
        return null
    }

    private fun get(url: String): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "Kijk-TV/1.0 (Android TV)")
        c.setRequestProperty("Accept", "application/json")
        try { if (c.responseCode == 200) c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } else null } finally { c.disconnect() }
    }.getOrNull()
}
