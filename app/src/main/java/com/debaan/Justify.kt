package com.debaan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Rata kanan-kiri ala kitab: tiap syatr dipanjangkan dengan tatwil (ـ) dan jarak kata
// sehingga semua baris dalam satu kolom sama panjang.

private const val TATWEEL = 'ـ'
private val NON_JOIN = "ءآأؤإادذرزوةىٱ".toSet()
private fun isLetter(c: Char) = c in 'ء'..'ي' || c == 'ٱ'
private fun isMark(c: Char) = c in 'ً'..'ٟ' || c == 'ٰ' || c in 'ۖ'..'ۭ'
private fun isAlef(c: Char) = c == 'ا' || c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ'

/** Posisi (indeks huruf berikutnya) tempat tatwil boleh disisipkan, urut dari tengah kata. */
private fun slotsOf(w: String): List<Int> {
    val out = mutableListOf<Int>()
    var i = 0
    while (i < w.length) {
        val c = w[i]
        if (isLetter(c)) {
            var j = i + 1
            while (j < w.length && isMark(w[j])) j++
            if (j < w.length && isLetter(w[j]) && c !in NON_JOIN && !(c == 'ل' && isAlef(w[j]))) out += j
            i = j
        } else i++
    }
    val mid = (out.size - 1) / 2f
    return out.sortedBy { kotlin.math.abs(out.indexOf(it) - mid) }
}

private fun withKashida(words: List<String>, count: Int): List<String> {
    if (count <= 0) return words
    val slots = words.map { slotsOf(it) }
    val usable = words.indices.filter { slots[it].isNotEmpty() }
    if (usable.isEmpty()) return words
    val extra = Array(words.size) { mutableMapOf<Int, Int>() }
    var left = count
    var round = 0
    while (left > 0 && round < 80) {
        for (wi in usable) {
            if (left == 0) break
            val sl = slots[wi]
            val pos = sl[round % sl.size]
            extra[wi][pos] = (extra[wi][pos] ?: 0) + 1
            left--
        }
        round++
    }
    return words.mapIndexed { wi, w ->
        if (extra[wi].isEmpty()) w else buildString {
            for (i in w.indices) {
                extra[wi][i]?.let { k -> repeat(k) { append(TATWEEL) } }
                append(w[i])
            }
        }
    }
}

private class JLine(val words: List<String>)
private class LItem(val r: JLine?, val l: JLine?, val a: String?, val b: String?)
private class Laid(val sizeSp: Float, val items: List<LItem>)

private fun lineStyle() = TextStyle(
    textDirection = TextDirection.Rtl,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/** Satu syatr: kata-kata diukur apa adanya (tanpa dipotong), lalu jaraknya dibagi rata sampai kedua tepi. */
@Composable
private fun JustLine(line: JLine, sizeSp: Float, font: FontFamily, minGapPx: Float, modifier: Modifier) {
    Layout(
        content = {
            line.words.forEach {
                Text(
                    it, fontSize = sizeSp.sp, lineHeight = (sizeSp * 1.9f).sp, fontFamily = font, color = Ink,
                    softWrap = false, maxLines = 1, overflow = TextOverflow.Visible, style = lineStyle(),
                )
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val ps = measurables.map { it.measure(Constraints()) }
        val w = constraints.maxWidth
        val h = (ps.maxOfOrNull { it.height } ?: 0)
        layout(w, h) {
            val n = ps.size
            val sum = ps.sumOf { it.width }
            val gap = if (n > 1) ((w - sum).toFloat() / (n - 1)).coerceAtLeast(minGapPx) else 0f
            if (n == 1) {
                ps[0].place((w - ps[0].width) / 2, 0)
            } else {
                var x = w.toFloat()
                ps.forEach { p ->
                    x -= p.width
                    p.place(x.toInt(), (h - p.height) / 2)
                    x -= gap
                }
            }
        }
    }
}

/** Sekelompok bait dua kolom (syatr kanan, syatr kiri) dengan tepi lurus di kedua sisi.
 *  Syatr yang terlalu panjang untuk satu kolom ditampilkan 2 baris (atas-bawah) dengan pemisah di tengah. */
@Composable
fun PairGroup(pairs: List<Pair<String, String>>, base: Float, font: FontFamily) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val midGap = 12.dp
        val colPx = with(density) { ((maxWidth - midGap) / 2).toPx() }
        val colDp = with(density) { colPx.toDp() }
        val minGap = 4f * density.density
        val laid = remember(pairs, base, colPx, font) {
            fun measureW(t: String, sp: Float): Float =
                measurer.measure(t, TextStyle(fontSize = sp.sp, fontFamily = font)).size.width.toFloat()
            fun words(t: String) = t.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            fun lineW(ws: List<String>, sp: Float): Float =
                ws.sumOf { measureW(it, sp).toDouble() }.toFloat() + (ws.size - 1).coerceAtLeast(0) * minGap
            val pw = pairs.map { words(it.first) to words(it.second) }
            val stacked = BooleanArray(pairs.size) { i ->
                val need = colPx / maxOf(lineW(pw[i].first, base), lineW(pw[i].second, base), 1f)
                need < 0.72f
            }
            val floor = 11f
            var sp = base
            fun worst(sp: Float): Float {
                var m = 0f
                pw.forEachIndexed { i, p -> if (!stacked[i]) m = maxOf(m, lineW(p.first, sp), lineW(p.second, sp)) }
                return m
            }
            if (stacked.any { !it }) {
                val first = worst(sp)
                if (first > colPx) sp = maxOf(floor, base * colPx / first * 0.99f)
                var guard = 0
                while (worst(sp) > colPx && sp > floor && guard < 30) { sp = maxOf(floor, sp * 0.97f); guard++ }
                if (worst(sp) > colPx) for (i in stacked.indices) stacked[i] = true
            }
            fun fit(ws: List<String>): JLine {
                val n = ws.size
                if (n == 1) return JLine(ws)
                val room = colPx - lineW(ws, sp)
                val limit = colPx - 0.1f * room - 1f
                var lo = 0
                var hi = n * 6
                while (lo < hi) {
                    val mid = (lo + hi + 1) / 2
                    if (lineW(withKashida(ws, mid), sp) <= limit) lo = mid else hi = mid - 1
                }
                return JLine(withKashida(ws, lo))
            }
            val items = pairs.mapIndexed { i, p ->
                if (stacked[i]) LItem(null, null, p.first.trim(), p.second.trim())
                else LItem(fit(pw[i].first), fit(pw[i].second), null, null)
            }
            Laid(sp, items)
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            laid.items.forEachIndexed { idx, it ->
                if (idx > 0) {
                    Box(
                        Modifier.align(Alignment.CenterHorizontally).width(40.dp).height(1.dp)
                            .background(Muted.copy(alpha = 0.4f)),
                    )
                }
                if (it.a != null && it.b != null) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        listOf(it.a, it.b).forEachIndexed { idx, t ->
                            if (idx == 1) {
                                Row(
                                    Modifier.fillMaxWidth(0.5f).padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.weight(1f).height(1.dp).background(Muted.copy(alpha = 0.4f)))
                                    Box(Modifier.padding(horizontal = 6.dp).size(6.dp).background(Gold, CircleShape))
                                    Box(Modifier.weight(1f).height(1.dp).background(Muted.copy(alpha = 0.4f)))
                                }
                            }
                            Text(
                                t, Modifier.fillMaxWidth(), fontSize = base.sp, lineHeight = (base * 1.9f).sp,
                                fontFamily = font, color = Ink, textAlign = TextAlign.Center, style = lineStyle(),
                            )
                        }
                    }
                } else if (it.r != null && it.l != null) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            JustLine(it.r, laid.sizeSp, font, minGap, Modifier.width(colDp))
                            JustLine(it.l, laid.sizeSp, font, minGap, Modifier.width(colDp))
                        }
                    }
                }
            }
        }
    }
}
