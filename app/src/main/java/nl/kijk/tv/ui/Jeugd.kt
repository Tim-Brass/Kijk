package nl.kijk.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.verticalScroll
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

/** Eén tegel voor alle gevolgde teams (artwork van Tim met EMK-logo): per team de eerstvolgende wedstrijd. */
@Composable
fun YouthCard(vm: AppViewModel, teams: List<String>, modifier: Modifier, onClick: () -> Unit) {
    val now = vm.now
    val sh = androidx.compose.ui.graphics.Shadow(Color(0xF2000000), androidx.compose.ui.geometry.Offset(0f, 2f), 10f)
    FocusCard(onClick = onClick, modifier = modifier.height(186.dp), shape = RoundedCornerShape(16.dp), focusedScale = 1.04f, darkFocus = true, outline = EmkYellow) { _ ->
        androidx.compose.foundation.Image(backdropBitmap(nl.kijk.tv.R.drawable.jeugd_emk), null, Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.Center)
        Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 76.dp, top = 10.dp, bottom = 10.dp)) {   // rechts: logo uit de afbeelding vrij
            ShadowText("Jeugdvoetbal", 16.sp, Kijk.Bold, EmkYellow, sh)   // zelfde grootte als de koppen van de andere sportkaarten
            // teams naast elkaar in kolommen; per team korte regels zodat niets wordt afgekapt
            Row(Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                teams.take(2).forEach { team ->
                    val m = vm.youthNext(team)
                    Column(Modifier.weight(1f)) {
                        ShadowText(shortTeam(team) + (m?.let { if (it.ourHome) " · thuis" else " · uit" } ?: ""), 13.sp, Kijk.Bold, Color.White, sh)
                        if (m == null) {
                            ShadowText("Nog geen", 12.sp, null, Color(0xFFD1D1D6), sh, Modifier.padding(top = 4.dp))
                            ShadowText("wedstrijd gepland", 12.sp, null, Color(0xFFD1D1D6), sh)
                        } else {
                            ShadowText(hm(m.start), 26.sp, Kijk.Bold, if (m.cancelled) GreyJ else Color.White, sh)
                            ShadowText(shortDay(m.start, now), 12.sp, Kijk.Semibold, Color(0xFFE5E5EA), sh)
                            ShadowText(m.opponent, 12.sp, null, Color(0xFFD1D1D6), sh, Modifier.padding(top = 4.dp))
                            val (txt, col) = when {
                                m.cancelled -> "Afgelast" to Color(0xFFFF453A)
                                m.prevTime != null -> "was ${m.prevTime}" to Color(0xFFFF9F0A)
                                else -> shortCountdown(m.start, now) to EmkYellow
                            }
                            ShadowText(txt, 12.sp, Kijk.Semibold, col, sh)
                        }
                    }
                }
            }
            vm.youth?.takeIf { it.error != null }?.let { y ->
                ShadowText("Laatst bijgewerkt " + (y.synced.takeIf { it > 0 }?.let { hm(it) } ?: "–"), 11.sp, null, GreyJ, sh)
            }
        }
    }
}

/** "vandaag", "morgen" of "za 12 dec". */
private fun shortDay(t: Long, now: Long): String = dayLabel(t, now).let { l ->
    when { l.startsWith("Vandaag") -> "vandaag"; l.startsWith("Morgen") -> "morgen"; else -> l }
}
/** Op de dag zelf in uren en minuten, anders in dagen. */
private fun shortCountdown(start: Long, now: Long): String {
    val d = start - now
    if (d <= 0) return if (now < start + 90 * 60_000L) "nu bezig" else "gespeeld"
    val cs = Calendar.getInstance().apply { timeInMillis = start }; val cn = Calendar.getInstance().apply { timeInMillis = now }
    val days = ((startOfDay(cs) - startOfDay(cn)) / 86_400_000L).toInt()
    val m = d / 60_000; val h = m / 60
    return when {
        days >= 2 -> "over $days dagen"
        days == 1 -> "morgen"
        h >= 1 -> "over $h uur" + if (m % 60 > 0) " ${m % 60} min" else ""
        else -> "over ${m.coerceAtLeast(1)} min"
    }
}

@Composable
private fun ShadowText(t: String, size: androidx.compose.ui.unit.TextUnit, weight: androidx.compose.ui.text.font.FontWeight?, color: Color,
                       sh: androidx.compose.ui.graphics.Shadow, modifier: Modifier = Modifier) =
    androidx.tv.material3.Text(t, modifier, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        style = androidx.compose.ui.text.TextStyle(fontSize = size, fontWeight = weight, color = color, shadow = sh))

/** Detailvenster (OK op een tegel): komende wedstrijden, laatste uitslag en synchronisatie. */
@Composable
fun YouthDetail(vm: AppViewModel, teams: List<String>, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
        val now = vm.now
        val st = vm.youth
        Box(Modifier.fillMaxSize().background(Color(0xB3000000)).focusRequester(first).focusable(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 820.dp).fillMaxWidth(0.78f).verticalScroll(androidx.compose.foundation.rememberScrollState()).background(Color(0xF2121218), RoundedCornerShape(24.dp))
                .border(1.dp, EmkYellow.copy(alpha = 0.6f), RoundedCornerShape(24.dp)).padding(horizontal = 26.dp, vertical = 22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmkBadge(40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Label("Jeugdvoetbal", size = Kijk.Title, weight = Kijk.Bold, color = Color.White)
                        Label("Programma van de clubwebsite", size = 12.sp, color = GreyJ)
                    }
                    Label("Terug = sluiten", size = 12.sp, color = GreyJ)
                }
                teams.forEach { team ->
                    val up = vm.youthUpcoming(team, 3)
                    val last = vm.youthLast(team)
                    Label(team, Modifier.padding(top = 16.dp), size = Kijk.Headline, weight = Kijk.Bold, color = EmkYellow)
                    if (up.isEmpty()) Label("Nog geen wedstrijd gepland", Modifier.padding(top = 6.dp), size = Kijk.Body, color = Color(0xFFD1D1D6))
                    up.forEachIndexed { i, m -> MatchLine(m, now, highlight = i == 0) }
                    last?.let { l ->
                        Label("Laatst gespeeld: ${dayLabel(l.start, now)} · ${l.home} – ${l.away}" + (l.result?.let { "  ·  $it" } ?: ""),
                            Modifier.padding(top = 6.dp, start = 12.dp), size = 12.sp, color = GreyJ, maxLines = 1)
                    }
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
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)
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
