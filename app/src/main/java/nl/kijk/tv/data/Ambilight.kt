package nl.kijk.tv.data

import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Ambilight van de Philips (JointSPACE API v6, https poort 1926, digest-authenticatie).
 * Kijk draait op de tv zelf, dus we praten met het eigen adres. Alleen voor deze lokale tv-API
 * wordt het zelfondertekende certificaat van de tv geaccepteerd.
 */
class Ambilight(private val hosts: () -> List<String>) {
    var user: String = ""; var pass: String = ""
    val paired get() = user.isNotBlank() && pass.isNotBlank()
    private var host: String? = null

    // ------------------------------------------------------------------ koppelen
    private var pendDevice: JSONObject? = null
    private var pendTs: String = ""

    /** Stap 1: de tv toont een pincode. Geeft een foutmelding terug, of null als het gelukt is. */
    fun pairRequest(): String? {
        val id = (1..16).map { "abcdefghijklmnopqrstuvwxyz0123456789"[SecureRandom().nextInt(36)] }.joinToString("")
        val device = JSONObject().put("device_name", "heliotrope").put("device_os", "Android").put("app_name", "Kijk")
            .put("type", "native").put("app_id", "nl.kijk.tv").put("id", id)
        val body = JSONObject().put("scope", org.json.JSONArray(listOf("read", "write", "control"))).put("device", device)
        for (h in hosts()) {
            val r = call(h, "POST", "pair/request", body.toString(), null, null) ?: continue
            val o = runCatching { JSONObject(r.second) }.getOrNull() ?: return "Onverwacht antwoord van de tv (${r.first})"
            if (o.optString("error_id") != "SUCCESS") return "De tv weigert het koppelen: ${o.optString("error_text", o.optString("error_id"))}"
            host = h
            device.put("auth_key", o.optString("auth_key"))
            pendDevice = device; pendTs = o.opt("timestamp")?.toString().orEmpty()
            user = ""; pass = ""
            return null
        }
        return "De Ambilight-bediening van deze tv is niet bereikbaar (geen Philips, of niet ondersteund)"
    }

    /** Stap 2: pincode van het scherm bevestigen. Geeft een foutmelding terug, of null als het gelukt is. */
    fun pairGrant(pin: String): String? {
        val device = pendDevice ?: return "Start eerst het koppelen"
        val h = host ?: return "Start eerst het koppelen"
        val id = device.getString("id"); val key = device.getString("auth_key")
        val auth = JSONObject().put("auth_AppId", "1").put("pin", pin).put("auth_timestamp", pendTs.toLongOrNull() ?: pendTs)
            .put("auth_signature", signature(pendTs + pin))
        val grantDevice = JSONObject(device.toString()).apply { remove("auth_key") }
        val body = JSONObject().put("auth", auth).put("device", grantDevice)
        val r = call(h, "POST", "pair/grant", body.toString(), id, key) ?: return "De tv reageert niet"
        if (r.first !in 200..299) return "Koppelen mislukt (code ${r.first}); klopt de pincode?"
        val ok = runCatching { JSONObject(r.second).optString("error_id") }.getOrNull()
        if (ok != null && ok.isNotBlank() && ok != "SUCCESS") return "Koppelen mislukt: $ok"
        user = id; pass = key; pendDevice = null
        return null
    }

    // ------------------------------------------------------------------ knipperen
    /** Knippert [rgb] en wit, en zet daarna alles terug zoals het was. Blokkeert ~4 s (aanroepen op IO). */
    fun flash(rgb: Triple<Int, Int, Int>, times: Int = 4): Boolean {
        if (!paired) return false
        val h = host ?: hosts().firstOrNull { call(it, "GET", "ambilight/power", null, user, pass)?.first == 200 }?.also { host = it } ?: return false
        val power = runCatching { JSONObject(call(h, "GET", "ambilight/power", null, user, pass)!!.second).optString("power") }.getOrNull()
        val mode = runCatching { JSONObject(call(h, "GET", "ambilight/mode", null, user, pass)!!.second).optString("current") }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: "internal"
        if (power.equals("Off", true)) post(h, "ambilight/power", """{"power":"On"}""")
        post(h, "ambilight/mode", """{"current":"manual"}""")
        try {
            repeat(times) {
                post(h, "ambilight/cached", """{"r":${rgb.first},"g":${rgb.second},"b":${rgb.third}}"""); Thread.sleep(480)
                post(h, "ambilight/cached", """{"r":255,"g":255,"b":255}"""); Thread.sleep(480)
            }
        } finally {
            post(h, "ambilight/mode", """{"current":"$mode"}""")
            if (power.equals("Off", true)) post(h, "ambilight/power", """{"power":"Off"}""")
        }
        return true
    }

    private fun post(h: String, path: String, body: String) = call(h, "POST", path, body, user, pass)

    // ------------------------------------------------------------------ http + digest
    /** (statuscode, body) of null als de tv niet bereikbaar is. */
    private fun call(h: String, method: String, path: String, body: String?, u: String?, p: String?): Pair<Int, String>? = runCatching {
        fun open(authz: String?): HttpsURLConnection {
            val c = URL("https://$h:1926/6/$path").openConnection() as HttpsURLConnection
            c.sslSocketFactory = TRUST_TV; c.hostnameVerifier = ANY_HOST
            c.connectTimeout = 2500; c.readTimeout = 4000; c.requestMethod = method
            c.setRequestProperty("Content-Type", "application/json")
            authz?.let { c.setRequestProperty("Authorization", it) }
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            return c
        }
        fun read(c: HttpURLConnection): Pair<Int, String> {
            val code = c.responseCode
            val txt = runCatching { (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull().orEmpty()
            return code to txt
        }
        var c = open(null)
        var res = read(c)
        if (res.first == 401 && u != null && p != null) {
            val chal = c.getHeaderField("WWW-Authenticate").orEmpty()
            c.disconnect()
            c = open(digest(chal, u, p, method, "/6/$path"))
            res = read(c)
        }
        c.disconnect()
        res
    }.getOrNull()

    private fun digest(chal: String, u: String, p: String, method: String, uri: String): String {
        fun v(k: String) = Regex("""$k="?([^",]*)"?""").find(chal)?.groupValues?.get(1).orEmpty()
        val realm = v("realm"); val nonce = v("nonce"); val qop = v("qop"); val opaque = v("opaque")
        fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
        val ha1 = md5("$u:$realm:$p"); val ha2 = md5("$method:$uri")
        val cnonce = (1..8).map { "0123456789abcdef"[SecureRandom().nextInt(16)] }.joinToString("")
        return if (qop.contains("auth")) {
            val resp = md5("$ha1:$nonce:00000001:$cnonce:auth:$ha2")
            """Digest username="$u", realm="$realm", nonce="$nonce", uri="$uri", qop=auth, nc=00000001, cnonce="$cnonce", response="$resp"""" +
                (if (opaque.isNotBlank()) """, opaque="$opaque"""" else "")
        } else {
            """Digest username="$u", realm="$realm", nonce="$nonce", uri="$uri", response="${md5("$ha1:$nonce:$ha2")}"""" +
                (if (opaque.isNotBlank()) """, opaque="$opaque"""" else "")
        }
    }

    /** Handtekening voor pair/grant: base64(hex(HMAC-SHA1(sleutel, timestamp + pin))), zoals de Philips-app. */
    private fun signature(toSign: String): String {
        val key = Base64.decode(SECRET, Base64.DEFAULT)
        val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(key, "HmacSHA1")) }
        val hex = mac.doFinal(toSign.toByteArray()).joinToString("") { "%02x".format(it) }
        return Base64.encodeToString(hex.toByteArray(), Base64.NO_WRAP)
    }

    companion object {
        /** Openbare app-sleutel van de Philips-koppeling (dezelfde als in open-source tools zoals pylips). */
        private const val SECRET = "JCqdN5AcnAHgJYseUn7ER5k3qgtemfUvMRghQpTfTZq7Cvv8EPQPqfz6dDxPQPSu4gKFPWkJGw32zyASgJkHwCjU"
        val PSV = Triple(255, 0, 0)
        val ORANJE = Triple(255, 95, 0)

        private val ANY_HOST = HostnameVerifier { _, _ -> true }
        /** Alleen gebruikt voor de eigen tv (127.0.0.1 / eigen netwerkadres): de tv heeft een zelfondertekend certificaat. */
        private val TRUST_TV: SSLSocketFactory by lazy {
            val tm = object : X509TrustManager {
                override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) {}
                override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            }
            SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(tm), SecureRandom()) }.socketFactory
        }
    }
}
