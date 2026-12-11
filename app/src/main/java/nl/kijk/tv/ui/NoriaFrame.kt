package nl.kijk.tv.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * NORIA-tegelkaders (ontwerp/noria/tile_frames, SVG als bouwtekening), in code getekend op de echte tegelmaat:
 * zo blijven ze scherp en worden tegels met een andere verhouding nooit scheef uitgerekt.
 * Maten in bronpixels van het ontwerp × [K] (0,5 dp per bronpixel, zoals de 480×270-tegel op 240×135 dp).
 * Het kader ligt óver de inhoud, tekent ook buiten de tegel (gloed) en heeft zelf geen focus of klik.
 */
enum class TileFrame { COMPASS, LEATHER, MAP_CORNERS }

private val K = 0.5.dp

private val MetalStops = arrayOf(0f to Color(0xFF8D6130), 0.16f to Color(0xFFD5AD6C), 0.4f to Color(0xFF583C20),
    0.64f to Color(0xFF362719), 0.86f to Color(0xFF9D713D), 1f to Color(0xFFD8AB65))
private val LeatherStops = arrayOf(0f to Color(0xFF48301E), 0.35f to Color(0xFF23180F), 0.75f to Color(0xFF15110E), 1f to Color(0xFF51321A))
private val OrnamentStops = arrayOf(0f to Color(0xFFE5B773), 0.25f to Color(0xFF8F5A2D), 0.65f to Color(0xFF41291A), 1f to Color(0xFFC89B55))
private val StudStops = arrayOf(0f to Color(0xFFF8D593), 0.35f to Color(0xFFB37B38), 0.75f to Color(0xFF563316), 1f to Color(0xFF20150C))

/** Kader als overlay over de inhoud. [corner] = hoekradius van de tegel zelf. */
fun Modifier.noriaFrame(style: TileFrame, corner: Dp, focused: Boolean = false, active: Boolean = false, enabled: Boolean = true): Modifier =
    this.drawWithContent {
        drawContent()
        drawNoriaFrame(style, corner.toPx(), focused && enabled, active && enabled, enabled)
    }

fun DrawScope.drawNoriaFrame(style: TileFrame, cornerPx: Float, focused: Boolean, active: Boolean, enabled: Boolean) {
    val k = K.toPx()
    val w = size.width; val h = size.height
    // afgeronde rechthoek op afstand o (bronpixels; negatief = buiten de inhoud), straal meegroeiend
    fun rr(o: Float, color: Color? = null, brush: Brush? = null, stroke: Float, alpha: Float = 1f) {
        val d = o * k
        val r = (cornerPx - d).coerceAtLeast(0f)
        val path = Path().apply { addRoundRect(RoundRect(d, d, w - d, h - d, CornerRadius(r))) }
        if (brush != null) drawPath(path, brush, alpha = alpha, style = Stroke(stroke * k))
        else drawPath(path, color!!, alpha = alpha, style = Stroke(stroke * k))
    }
    val metal = Brush.linearGradient(*MetalStops, start = Offset(0f, 0f), end = Offset(w * 0.85f, h))
    val dim = if (enabled) 1f else 0.45f

    // zachte schaduw rondom
    for ((sw, a) in listOf(12f to 0.05f, 8f to 0.09f, 5f to 0.12f)) rr(-1f, Color(0xFF080604), stroke = sw, alpha = a)
    // vooraf "ingebakken" warme focusgloed (geen tweede rand bovenop)
    if (focused) for ((sw, a) in listOf(39f to 0.018f, 33f to 0.026f, 27f to 0.042f, 22f to 0.06f, 17f to 0.085f, 13f to 0.11f, 9f to 0.17f, 6f to 0.24f))
        rr(-3f, Color(0xFFFF940E), stroke = sw, alpha = a)

    when (style) {
        TileFrame.COMPASS -> {
            rr(0f, Color(0xFF21160E), stroke = 6f, alpha = 0.98f * dim)
            rr(-1f, brush = metal, stroke = 3.2f, alpha = dim)
            rr(1.7f, Color(0xFFE0B97E), stroke = 0.7f, alpha = 0.52f * dim)
            rr(-3f, Color(0xFF140E09), stroke = 0.8f, alpha = 0.8f)
            corners(k, cornerPx) { compassCorner(it) }
        }
        TileFrame.LEATHER -> {
            rr(0f, Color(0xFF1A1009), stroke = 13f, alpha = 0.9f)
            rr(0f, brush = Brush.verticalGradient(*LeatherStops), stroke = 10f, alpha = 0.98f)
            rr(-5f, brush = metal, stroke = 1.7f, alpha = dim)
            rr(4f, brush = metal, stroke = 1.35f, alpha = 0.8f * dim)
            rr(1f, Color(0xFFD6A261), stroke = 0.6f, alpha = 0.38f * dim)
            corners(k, cornerPx) { leatherCorner(it) }
        }
        TileFrame.MAP_CORNERS -> {
            rr(0f, Color(0xFF291B11), stroke = 4f, alpha = 0.8f)
            rr(-1f, brush = metal, stroke = 2f, alpha = 0.95f * dim)
            corners(k, cornerPx) { mapCorner(it) }
        }
    }
    if (focused) {
        rr(-3f, Color(0xFF9F5010), stroke = 3.7f, alpha = 0.85f)
        rr(-3f, Color(0xFFFFB84F), stroke = 2.4f, alpha = 0.95f)
        rr(-3f, Color(0xFFFFE9BC), stroke = 1.25f)
    }
    // actief (lamp aan e.d.): korte goudlijn met ruitje onderaan; geen voortgangsbalk
    if (active) {
        val cx = w / 2; val y = h + 1f * k
        val half = minOf(52f * k, w * 0.2f)
        drawLine(Color(0xFF24150A), Offset(cx - half, y), Offset(cx + half, y), 5f * k, StrokeCap.Round)
        drawLine(Color(0xFFE8BD70), Offset(cx - half, y), Offset(cx + half, y), 2.7f * k, StrokeCap.Round)
        val d = Path().apply { moveTo(cx, y - 4 * k); lineTo(cx + 4 * k, y); lineTo(cx, y + 4 * k); lineTo(cx - 4 * k, y); close() }
        drawPath(d, Color(0xFFF3D28B)); drawPath(d, Color(0xFF75481F), style = Stroke(0.6f * k))
    }
}

/** Tekent een hoekornament in alle vier de hoeken (gespiegeld), in bronpixels vanaf de contenthoek; meegeschaald met de hoekradius. */
private fun DrawScope.corners(k: Float, cornerPx: Float, draw: DrawScope.(Float) -> Unit) {
    val w = size.width; val h = size.height
    val f = (cornerPx / (18f * k)).coerceIn(0.8f, 1.9f)
    for ((x, y, sx, sy) in listOf(floatArrayOf(0f, 0f, 1f, 1f), floatArrayOf(w, 0f, -1f, 1f), floatArrayOf(0f, h, 1f, -1f), floatArrayOf(w, h, -1f, -1f)))
        translate(x, y) { scale(sx * k * f, sy * k * f, pivot = Offset.Zero) { draw(k) } }
}

private fun DrawScope.stud(cx: Float, cy: Float, r: Float, edge: Color, sw: Float) {
    drawCircle(Brush.radialGradient(*StudStops, center = Offset(cx - r * 0.4f, cy - r * 0.52f), radius = r * 1.6f), r, Offset(cx, cy))
    drawCircle(edge, r, Offset(cx, cy), style = Stroke(sw))
}

private fun DrawScope.compassCorner(@Suppress("UNUSED_PARAMETER") k: Float) {
    drawPath(Path().apply { moveTo(1f, 30f); lineTo(1f, 18f); quadraticTo(1f, 1f, 18f, 1f); lineTo(30f, 1f) }, Color(0xFFE5B77A), alpha = 0.82f, style = Stroke(1.1f))
    drawPath(Path().apply { moveTo(5f, 25f); lineTo(5f, 18f); quadraticTo(5f, 5f, 18f, 5f); lineTo(25f, 5f) }, Color(0xFFA5753F), alpha = 0.8f, style = Stroke(0.75f))
    stud(7f, 7f, 2.3f, Color(0xFF392314), 0.65f)
}

private fun DrawScope.leatherCorner(@Suppress("UNUSED_PARAMETER") k: Float) {
    val p = Path().apply {
        moveTo(-4f, 26f); lineTo(-4f, 18f); quadraticTo(-4f, -4f, 18f, -4f); lineTo(26f, -4f); lineTo(22f, 3f); lineTo(18f, 3f)
        quadraticTo(3f, 3f, 3f, 18f); lineTo(3f, 22f); close()
    }
    drawPath(p, Brush.linearGradient(*OrnamentStops, start = Offset(-4f, -4f), end = Offset(26f, 26f)), style = Fill)
    drawPath(p, Color(0xFF9C6F3C), style = Stroke(0.8f))
    stud(5f, 5f, 3.1f, Color(0xFF3D2514), 0.55f)
}

private fun DrawScope.mapCorner(@Suppress("UNUSED_PARAMETER") k: Float) {
    val p = Path().apply {
        moveTo(-1f, 38f); lineTo(-1f, 18f); quadraticTo(-1f, -1f, 18f, -1f); lineTo(41f, -1f); lineTo(32f, 6f)
        quadraticTo(25f, 11f, 18f, 12f); quadraticTo(12f, 12f, 12f, 18f); quadraticTo(11f, 25f, 6f, 32f); close()
    }
    drawPath(p, Brush.linearGradient(*OrnamentStops, start = Offset(-1f, -1f), end = Offset(41f, 38f)), style = Fill)
    drawPath(p, Color(0xFFB68A51), style = Stroke(1.1f))
    drawPath(Path().apply { moveTo(3f, 30f); lineTo(3f, 18f); quadraticTo(3f, 3f, 18f, 3f); lineTo(31f, 3f); moveTo(8f, 22f); quadraticTo(9f, 9f, 22f, 8f) },
        Color(0xFFE3B871), alpha = 0.8f, style = Stroke(0.65f))
    stud(10f, 10f, 3.4f, Color(0xFF48301A), 0.6f)
}

/** Sportachtergrond per kaarttype: NORIA-collectie, anders de bestaande Hamon-afbeelding. */
fun sportArt(kind: String, competition: String = "", hamon: Int): Int {
    if (!Look.noria) return hamon
    val cl = "champions" in competition.lowercase()
    return when (kind) {
        "f1" -> nl.kijk.tv.R.drawable.noria_sport_f1
        "table" -> if (cl) nl.kijk.tv.R.drawable.noria_sport_champions_league else nl.kijk.tv.R.drawable.noria_sport_eredivisie
        "oranje" -> nl.kijk.tv.R.drawable.noria_sport_nederlands_elftal
        "psv" -> if (cl) nl.kijk.tv.R.drawable.noria_sport_champions_league else nl.kijk.tv.R.drawable.noria_sport_psv
        "emk" -> nl.kijk.tv.R.drawable.noria_sport_emk
        else -> hamon
    }
}
