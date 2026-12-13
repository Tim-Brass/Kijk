package nl.kijk.tv.data

import android.content.Context
import android.view.Choreographer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Prestatiemeter (standaard uit, alleen deze tv). Telt per scherm hoe vaak de app een beeldje te laat is:
 * meet de tijd tussen twee beeldsignalen van het scherm. Is de app ergens mee bezig, dan komt het volgende
 * signaal te laat en dat is precies wat je als hapering ziet. Uitkomst: http://<tv>:8080/perf?code=<koppelcode>.
 * Kost vrijwel niets: één klein getal per beeldje, geen tekenwerk.
 */
object PerfMeter {
    /** Naam van het scherm dat nu in beeld is (gezet door de schermen zelf). */
    @Volatile var screen: String = "Opstarten"

    var enabled by mutableStateOf(false); private set

    private class Stat { var ms = 0.0; var frames = 0L; var slow = 0L; var bad = 0L; var worst = 0.0 }
    private val stats = LinkedHashMap<String, Stat>()
    private var since = 0L
    private var last = 0L
    private var prefs: android.content.SharedPreferences? = null

    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(t: Long) {
            if (!enabled) { last = 0L; return }
            if (last != 0L) record((t - last) / 1_000_000.0)
            last = t
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun record(dt: Double) {
        if (dt <= 0 || dt > 3_000) return          // app op de achtergrond of tv in slaap: niet meetellen
        synchronized(stats) {
            val s = stats.getOrPut(screen) { Stat() }
            s.ms += dt; s.frames++
            if (dt > 34) s.slow++                    // meer dan 2 beeldjes te laat: zichtbaar haperen
            if (dt > 100) s.bad++                    // duidelijke stilstand
            if (dt > s.worst) s.worst = dt
        }
    }

    fun init(ctx: Context) {
        if (prefs != null) return
        prefs = ctx.applicationContext.getSharedPreferences("perf", Context.MODE_PRIVATE)
        if (prefs?.getBoolean("on", false) == true) setEnabled(ctx, true)
    }

    /** Aan/uit (moet vanaf de hoofdthread). */
    fun setEnabled(ctx: Context, on: Boolean) {
        init(ctx)
        prefs?.edit()?.putBoolean("on", on)?.apply()
        if (on == enabled) return
        enabled = on
        if (on) { reset(); last = 0L; Choreographer.getInstance().postFrameCallback(callback) }
    }

    fun reset() { synchronized(stats) { stats.clear(); since = System.currentTimeMillis() } }

    /** Leesbaar rapport, slechtste scherm bovenaan. */
    fun report(): String = synchronized(stats) {
        if (!enabled && stats.isEmpty()) return "Prestatiemeting staat uit. Zet hem aan in Instellingen › App › Prestatiemeting."
        val sb = StringBuilder()
        val mins = (System.currentTimeMillis() - since) / 60_000.0
        sb.append("Prestatiemeting · ").append(if (enabled) "aan" else "uit")
            .append(" · loopt ").append("%.0f".format(mins)).append(" min\n")
        sb.append("Hapering = beeldje meer dan 34 ms te laat · stilstand = meer dan 100 ms\n\n")
        sb.append(String.format("%-34s %8s %10s %10s %10s %9s\n", "Scherm", "tijd", "haperingen", "per min", "stilstand", "langste"))
        stats.entries.sortedByDescending { (_, s) -> if (s.ms > 0) s.slow / (s.ms / 60_000.0) else 0.0 }.forEach { (name, s) ->
            val perMin = if (s.ms > 0) s.slow / (s.ms / 60_000.0) else 0.0
            sb.append(String.format("%-34s %7.1fm %10d %10.1f %10d %7.0fms\n",
                name.take(34), s.ms / 60_000.0, s.slow, perMin, s.bad, s.worst))
        }
        if (stats.isEmpty()) sb.append("(nog geen metingen)\n")
        sb.append("\nOpnieuw beginnen: voeg &reset=1 toe aan dit adres.")
        sb.toString()
    }
}
