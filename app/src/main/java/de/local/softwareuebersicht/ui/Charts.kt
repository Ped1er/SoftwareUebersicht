package de.local.softwareuebersicht.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.local.softwareuebersicht.CostItem
import de.local.softwareuebersicht.core.*
import kotlin.math.max
import kotlin.math.roundToLong

/** Kreisdiagramm: die 5 größten Einträge, der Rest als „Sonstige (n)“. */
@Composable
fun Pie(items: List<CostItem>, c: String, onAll: () -> Unit) {
    val total = items.sumOf { it.v }; val rest = items.drop(5)
    val segs = items.take(5).mapIndexed { k, i -> Triple(i.name, i.v, PALETTE[k]) } +
        if (rest.isEmpty()) emptyList() else listOf(Triple("Sonstige (${rest.size})", rest.sumOf { it.v }, REST_COLOR))
    val ring = @Composable {
        Box(Modifier.padding(vertical = 8.dp).size(if (bigFont) 190.dp else 128.dp).semantics { contentDescription = "Kreisdiagramm $c, gesamt ${money(total, c)}" }, Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 26.dp.toPx(); var a = -90f; val gap = if (segs.size > 1) 2.5f else 0f
                segs.forEach { (_, v, col) ->
                    val sweep = (v / total * 360).toFloat()
                    drawArc(col, a + gap / 2, max(sweep - gap, .6f), false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
                    a += sweep
                }
            }
            Text(money(total, c), Modifier.width(if (bigFont) 130.dp else 74.dp), fontWeight = FontWeight.SemiBold, maxLines = 1,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(5.sp, 13.sp, .5.sp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
    val legend: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            segs.forEachIndexed { k, (n, v, col) ->
                val all = k == 5
                Row(
                    if (all) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Alle anzeigen", onClick = onAll).heightIn(min = 36.dp) else Modifier.padding(vertical = 3.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(col))
                    Text(n, Modifier.weight(1f), if (all) cs.primary else cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, style = ty.bodyMedium)
                    Text(money(v, c), color = cs.onSurfaceVariant, style = ty.bodySmall, maxLines = 1)
                    if (all) Icn("chev", size = 16.dp, tint = cs.primary)
                }
            }
        }
    }
    Seg(true, true) {
        if (bigFont) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { ring(); legend(Modifier.fillMaxWidth()) }
        else { ring(); legend(Modifier.weight(1f)) }
    }
}

/** Stufenlinie; beide Währungen im selben Diagramm, ohne Umrechnung. */
@Composable
fun LineChart(ser: Series, label: String) {
    val pts = ser.values.flatten()
    if (pts.isEmpty()) return
    val from = pts.minOf { it.first }; val to = maxOf(pts.maxOf { it.first }, addDate(from, 30, "d"))
    val top = pts.maxOf { it.second }.let { if (it > 0) it else 1.0 }; val span = daysBetween(from, to).toFloat()
    val colors = mapOf("EUR" to cs.primary, "USD" to USD_COLOR); val grid = cs.outlineVariant
    Seg(true, true) {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(true) { contentDescription = label }) {
            Tiny(numDe(top))
            Canvas(Modifier.fillMaxWidth().height(110.dp).padding(vertical = 4.dp)) {
                val h = size.height; val pad = 2.dp.toPx()
                fun y(v: Double) = pad + (h - 2 * pad) * (1 - (v / top).toFloat())
                drawLine(grid, Offset(0f, y(top)), Offset(size.width, y(top))); drawLine(grid, Offset(0f, y(0.0)), Offset(size.width, y(0.0)))
                ser.forEach { (c, l) ->
                    val p = Path()
                    l.forEachIndexed { i, (d, v) ->
                        val x = daysBetween(from, d) / span * size.width
                        if (i == 0) p.moveTo(x, y(v)) else { p.lineTo(x, y(l[i - 1].second)); p.lineTo(x, y(v)) }
                    }
                    drawPath(p, colors.getValue(c), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            Tiny("0")
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Tiny(deDate(from)); Tiny(deDate(to)) }
            Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(16.dp)) {
                ser.keys.forEach { c ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(CircleShape).background(colors.getValue(c))); Tiny(c) }
                }
            }
        }
    }
}
@Composable private fun Tiny(t: String) = Text(t, color = cs.onSurfaceVariant, style = ty.labelMedium, maxLines = 1, softWrap = false)
private fun numDe(v: Double) = String.format(java.util.Locale.GERMANY, "%,.2f", v)

/** Ein Balken je Jahr; Jahre ohne Ausgaben bleiben leer. */
@Composable
fun Bars(m: Map<Int, Double>, c: String) {
    val years = (m.keys.min()..m.keys.max()).toList(); val top = m.values.max().let { if (it > 0) it else 1.0 }
    val color = if (c == "EUR") cs.primary else USD_COLOR; val many = years.size > if (bigFont) 4 else 8
    Seg(true, true) {
        Row(Modifier.fillMaxWidth().height(170.dp).padding(vertical = 8.dp)) {
            years.forEach { y ->
                val v = m[y] ?: 0.0
                Column(Modifier.weight(1f).fillMaxHeight().semantics(true) { contentDescription = "$y: ${money(v, c)}" }, Arrangement.Bottom, Alignment.CenterHorizontally) {
                    if (!many) Tiny(v.roundToLong().toString())
                    if (v > 0) Box(Modifier.padding(top = 4.dp).weight(max((v / top).toFloat(), .02f), false).fillMaxHeight().widthIn(max = 40.dp).fillMaxWidth(.62f).clip(RoundedCornerShape(8.dp)).background(color))
                    Spacer(Modifier.height(4.dp).then(if (v < top) Modifier.weight(max(1f - (v / top).toFloat(), .001f), false) else Modifier))
                    Tiny(if (many) "’%02d".format(y % 100) else y.toString())
                }
            }
        }
    }
}
