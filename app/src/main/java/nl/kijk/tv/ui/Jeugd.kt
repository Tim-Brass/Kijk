package nl.kijk.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import nl.kijk.tv.AppViewModel
import nl.kijk.tv.data.YouthMatch
import java.util.Calendar
import java.util.Locale

val EmkYellow = Color(0xFFFFD100)
private val GreyJ = Color(0xFF8E8E93)
private val DAYS = listOf("zo", "ma", "di", "wo", "do", "vr", "za")
private val MON = listOf("jan", "feb", "mrt", "apr", "mei", "jun", "jul", "aug", "sep", "okt", "nov", "dec")

private fun hm(t: Long) = Calendar.getInstance().apply { timeInMillis = t }.let { "%02d:%02d".format(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) }
private fun dayLabel(t: Long, now: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = t }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val diff = ((startOfDay(c) - startOfDay(today)) / 86_400_000L).toInt()
    val date = "${DAYS[c.get(Calendar.DAY_OF_WEEK) - 1]} ${c.get(Calendar.DAY_OF_MONTH)} ${MON[c.get(Calendar.MONTH)]}"
    return when (diff) { 0 -> "Vandaag · $date"; 1 -> "Morgen · $date"; else -> date }
}
private fun startOfDay(c: Calendar) = (c.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
private fun countdownJ(start: Long, now: Long): String {
    val d = start - now
    if (d <= 0) return if (now < start + 90 * 60_000L) "Nu bezig" else "Gespeeld"
    val m = d / 60_000; val h = m / 60; val days = h / 24
    return when {
        days >= 1 -> "over $days ${if (days == 1L) "dag" else "dagen"}" + if (h % 24 > 0) " ${h % 24} uur" else ""
        h >= 1 -> "over $h uur" + if (m % 60 > 0) " ${m % 60} min" else ""
        else -> "over ${m.coerceAtLeast(1)} min"
    }
}
/** "EMK JO9-1" → "JO9-1"; teamnamen van de site ("EMK O9-1") houden hun eigen vorm. */
private fun shortTeam(t: String) = t.trim().substringAfter(' ', t.trim())
/** Clubnaam zonder teamaanduiding: "DOSL O9-1JM" → "DOSL", "Nijnsel O11-1" → "Nijnsel". */
private fun clubOf(t: String) = t.trim().split(' ').takeWhile { !Regex("""^(J?M?O\d|VR|MO\d|JO\d|\d)""", RegexOption.IGNORE_CASE).containsMatchIn(it) }.joinToString(" ").ifEmpty { t.trim().substringBefore(' ') }

/** EMK-logo als Tim het aanlevert (drawable emk_logo); anders een geel-zwart rondje met "EMK". */
@Composable
private fun EmkBadge(size: androidx.compose.ui.unit.Dp) {
    val ctx = LocalContext.current
    val res = remember { ctx.resources.getIdentifier("emk_logo", "drawable", ctx.packageName) }
    if (res != 0) androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(res), "EMK", Modifier.size(size))
    else Box(Modifier.size(size).background(EmkYellow, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
        Label("EMK", size = (size.value * 0.3f).sp, weight = Kijk.Bold, color = Color.Black)
    }
}

/** Tegenstander: geen logo's op de clubsite, dus een rondje met de beginletters van de club. */
@Composable
private fun OpponentBadge(name: String, size: androidx.compose.ui.unit.Dp) {
    val club = clubOf(name)
    val ini = club.split(' ', '-').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }.uppercase().ifEmpty { "?" }
    Box(Modifier.size(size).background(Color(0xFF2A2E38), RoundedCornerShape(50)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
        Label(if (club.length <= 4) club.uppercase() else ini, size = (size.value * 0.28f).sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
    }
}

/** Compacte tegel per team: eerstvolgende wedstrijd, aanvang groot, thuis/uit, countdown, afgelasting. */
@Composable
fun YouthCard(vm: AppViewModel, team: String, modifier: Modifier, onClick: () -> Unit) {
    val m = vm.youthNext(team)
    val now = vm.now
    FocusCard(onClick = onClick, modifier = modifier.height(186.dp), shape = RoundedCornerShape(16.dp), focusedScale = 1.04f, darkFocus = true, outline = EmkYellow) { _ ->
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF1C1A10), Color(0xFF101114), Color(0xFF0B0C10)))))
        Box(Modifier.fillMaxWidth().height(4.dp).background(Brush.horizontalGradient(listOf(EmkYellow, Color.Black, EmkYellow, Color.Black, EmkYellow))))
        Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EmkBadge(26.dp)
                Spacer(Modifier.width(8.dp))
                Label(shortTeam(team), Modifier.weight(1f), size = 16.sp, weight = Kijk.Bold, color = Color.White, maxLines = 1)
                if (m != null) Label(if (m.ourHome) "Thuis" else "Uit", Modifier.background(if (m.ourHome) EmkYellow else Color(0xFF2A2E38), RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 1.dp), size = 12.sp, weight = Kijk.Semibold, color = if (m.ourHome) Color.Black else Color.White)
            }
            if (m == null) {
                Spacer(Modifier.weight(1f))
                Label("Nog geen wedstrijd gepland", Modifier.align(Alignment.CenterHorizontally), size = 15.sp, color = Color(0xFFD1D1D6))
                Spacer(Modifier.weight(1f))
            } else {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OpponentBadge(m.opponent, 30.dp)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Label("tegen", size = 11.sp, color = GreyJ)
                        Label(m.opponent, size = 14.sp, weight = Kijk.Semibold, color = Color.White, maxLines = 1)
                    }
                }
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
                    Label(hm(m.start), size = 32.sp, weight = Kijk.Bold, color = if (m.cancelled) GreyJ else Color.White)
                    Spacer(Modifier.width(10.dp))
                    Label(dayLabel(m.start, now), Modifier.padding(bottom = 6.dp), size = 13.sp, color = Color(0xFFD1D1D6), maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22FFFFFF)))
            val (txt, col) = when {
                m == null -> (vm.youth?.error?.let { "Laatst bijgewerkt " + (vm.youth?.synced?.takeIf { it > 0 }?.let { s -> hm(s) } ?: "–") } ?: "") to GreyJ
                m.cancelled -> "Afgelast" to Color(0xFFFF453A)
                m.prevTime != null -> "Nieuwe aanvangstijd (was ${m.prevTime}) · ${countdownJ(m.start, now)}" to Color(0xFFFF9F0A)
                else -> countdownJ(m.start, now).replaceFirstChar { it.uppercase() } to EmkYellow
            }
            Label(txt, Modifier.padding(top = 5.dp), size = 12.sp, color = col, maxLines = 1)
        }
    }
}

/** Detailvenster (OK op een tegel): komende wedstrijden, laatste uitslag en synchronisatie. */
@Composable
fun YouthDetail(vm: AppViewModel, team: String, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
        val now = vm.now
        val up = vm.youthUpcoming(team, 5)
        val last = vm.youthLast(team)
        val st = vm.youth
        Box(Modifier.fillMaxSize().background(Color(0xB3000000)).focusRequester(first).focusable(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth(0.72f).background(Color(0xF2121218), RoundedCornerShape(24.dp))
                .border(1.dp, EmkYellow.copy(alpha = 0.6f), RoundedCornerShape(24.dp)).padding(horizontal = 26.dp, vertical = 22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmkBadge(40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Label(team, size = Kijk.Title, weight = Kijk.Bold, color = Color.White)
                        Label("Programma van de clubwebsite", size = 12.sp, color = GreyJ)
                    }
                    Label("Terug = sluiten", size = 12.sp, color = GreyJ)
                }
                if (up.isEmpty()) Label("Nog geen wedstrijd gepland", Modifier.padding(top = 18.dp), size = Kijk.Body, color = Color(0xFFD1D1D6))
                up.forEachIndexed { i, m -> MatchLine(m, now, highlight = i == 0) }
                last?.let { l ->
                    Label("Laatst gespeeld", Modifier.padding(top = 16.dp, bottom = 4.dp), size = 12.sp, weight = Kijk.Semibold, color = GreyJ)
                    Label("${dayLabel(l.start, now)} · ${l.home} – ${l.away}" + (l.result?.let { "  ·  $it" } ?: ""), size = Kijk.Body, color = Color(0xFFD1D1D6), maxLines = 1)
                }
                val sync = st?.synced?.takeIf { it > 0 }?.let { s -> "Bijgewerkt ${dayLabel(s, now).lowercase(Locale("nl"))} om ${hm(s)}" } ?: "Nog niet bijgewerkt"
                Label(sync + (st?.error?.let { "  ·  $it" } ?: ""), Modifier.padding(top = 16.dp), size = 12.sp,
                    color = if (st?.error != null) Color(0xFFFF9F0A) else GreyJ, maxLines = 2)
            }
        }
    }
}

@Composable
private fun MatchLine(m: YouthMatch, now: Long, highlight: Boolean) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp)
        .background(if (highlight) Color(0x1AFFD100) else Color.Transparent, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(150.dp)) {
            Label(hm(m.start), size = 22.sp, weight = Kijk.Bold, color = if (m.cancelled) GreyJ else Color.White)
            Label(dayLabel(m.start, now), size = 12.sp, color = Color(0xFFD1D1D6), maxLines = 1)
        }
        OpponentBadge(m.opponent, 30.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Label("${m.home} – ${m.away}", size = Kijk.Body, weight = Kijk.Semibold, color = Color.White, maxLines = 1)
            Label(listOfNotNull(if (m.ourHome) "Thuis" else "Uit", m.type.takeIf { it.isNotBlank() }, "wedstrijd ${m.id}").joinToString(" · "),
                size = 12.sp, color = GreyJ, maxLines = 1)
        }
        when {
            m.cancelled -> Label("Afgelast", size = 13.sp, weight = Kijk.Bold, color = Color(0xFFFF453A))
            m.prevTime != null -> Label("was ${m.prevTime}", size = 13.sp, weight = Kijk.Semibold, color = Color(0xFFFF9F0A))
            else -> Label(countdownJ(m.start, now), size = 13.sp, color = EmkYellow)
        }
    }
}
