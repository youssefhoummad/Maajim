package com.temzit.maajim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * The scholars of the language that لسان العرب actually cites, mined from the pack itself and
 * matched as whole words in the normalized text. Names are written in their normalized form
 * (no tashkeel, أ/إ/آ→ا, ى→ي, ة→ه), including the book's own variant spellings.
 *
 * Two lists, because two different risks:
 *  - [everywhere]: the string cannot be anything but this person, so it is marked wherever it stands.
 *  - [attributionOnly]: the same string is also an ordinary Arabic word (عطاء a gift, كثير many,
 *    الليث a lion, ثعلب a fox, كراع a hoof), so it is marked only where the book attributes to it.
 *
 * Nothing below three attributions in the pack is listed, and an unknown name stays plain.
 */
object Scholars {

    val everywhere = listOf(
        "الازهري", "ابو اسحاق", "ابو اسحق", "الفراء", "سيبويه", "سيبوبه", "الزجاج", "ابن بري",
        "اللحياني", "ابن سيده", "ابن الاعرابي", "ابو حنيفه", "الاصمعي", "الاصعمي", "ابو زيد",
        "الجوهري", "ابو منصور", "ابن الاثير", "المبرد", "ابن بزرج", "ابو الهيثم", "ابو عبيده",
        "ابو العباس", "ابو عبيد", "ابن شميل", "ابن دريد", "ابن جني", "ابن السكيت", "الكسائي",
        "ابن كيسان", "الاخفش", "السيرافي", "الفارسي", "ابو عمرو", "ابن قتيبه", "الخطابي", "الحربي",
    )

    val attributionOnly = listOf(
        "عطاء", "كثير", "الحسن", "الليث", "ثعلب", "كراع", "شمر", "الخليل", "النضر", "يعقوب",
        "ابو بكر", "ابو سعيد",
    )

    /** What introduces an attribution in this book: "قال الأزهري:"، "عن الليث:"، "حكى ثعلب:". */
    private val verbs = listOf(
        "قال ", "وقال ", "عن ", "حكي ", "وحكي ", "روي ", "وروي ", "انشد ", "وانشد ",
        "اخبر ", "واخبر ", "ذكر ", "وذكر ", "زعم ", "وزعم ", "حدث ", "وحدث ",
        "سئل ", "وسئل ", "اجاب ", "واجاب ", "سمعت ",
    )

    private fun noteRanges(line: String): List<IntRange> {
        val out = ArrayList<IntRange>()
        var i = line.indexOf("[[")
        while (i >= 0) {
            val j = line.indexOf("]]", i + 2)
            if (j < 0) { out.add(i until line.length); break }
            out.add(i..(j + 1)); i = line.indexOf("[[", j + 2)
        }
        return out
    }

    private fun inNote(notes: List<IntRange>, pos: Int) = notes.any { pos >= it.first && pos <= it.last }

    private fun attributed(norm: String, start: Int, end: Int): Boolean {
        val before = norm.substring(0, start)
        if (verbs.any { before.endsWith(it) }) return true
        val after = if (end < norm.length) norm[end] else ' '
        val prev = if (start > 0) norm[start - 1] else ' '
        return after == ':' && (prev == ' ' || prev == '\n' || prev == '؛' || prev == '.' || prev == '،' || start == 0)
    }

    /** Ranges of scholar names, as indices into the original string. */
    fun spans(text: String): List<IntRange> {
        val (norm, map) = Normalizer.normWithMap(text)
        if (norm.isEmpty()) return emptyList()
        val notes = noteRanges(text)
        val out = ArrayList<IntRange>()
        for ((names, onlyAttributed) in listOf(everywhere to false, attributionOnly to true)) {
            for (name in names) {
                val rx = Regex("(?<![\\u0621-\\u064A])" + Regex.escape(name) + "(?![\\u0621-\\u064A])")
                for (m in rx.findAll(norm)) {
                    if (onlyAttributed && !attributed(norm, m.range.first, m.range.last + 1)) continue
                    val s = map[m.range.first]
                    val e = map[m.range.last] + 1
                    if (inNote(notes, s)) continue
                    if (s < e && e <= text.length) out.add(s..(e - 1))
                }
            }
        }
        out.sortBy { it.first }
        val merged = ArrayList<IntRange>()
        for (r in out) {
            val last = merged.lastOrNull()
            if (last != null && r.first <= last.last + 1) merged[merged.size - 1] = last.first..maxOf(last.last, r.last)
            else merged.add(r)
        }
        return merged
    }
}

/**
 * Entry prose with the scholars' names in gold and a dotted rule under them, drawn under each
 * line the name occupies so a wrapped name keeps its rule on both lines.
 */
@Composable
fun ScholarText(
    text: String,
    terms: List<String>,
    hl: Color,
    headword: String?,
    leadColor: Color,
    fam: FontFamily,
    size: TextUnit,
    lineHeight: TextUnit,
    tag: String? = null,
) {
    val spans = remember(text) { Scholars.spans(text) }
    val ann = remember(text, terms, headword) {
        val base = highlight(text, terms, hl)
        val withHead = if (headword != null) leadHeadword(text, headword, base, leadColor) else base
        buildAnnotatedString {
            append(withHead)
            for (r in spans) {
                addStyle(
                    SpanStyle(color = Gold, fontWeight = FontWeight.Medium),
                    r.first.coerceIn(0, text.length),
                    (r.last + 1).coerceIn(0, text.length),
                )
            }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Box(Modifier.fillMaxWidth()) {
        Text(
            ann, fontFamily = fam, fontSize = size, lineHeight = lineHeight, textAlign = TextAlign.Justify,
            color = MaterialTheme.colorScheme.onSurface, onTextLayout = { layout = it },
            modifier = Modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier),
        )
        Canvas(Modifier.matchParentSize()) {
            val lr = layout ?: return@Canvas
            val radius = 1.1.dp.toPx()
            fun dots(left: Float, right: Float, bottom: Float) {
                var x = left + radius
                while (x < right) {
                    drawCircle(Gold, radius, Offset(x, bottom - radius * 0.4f))
                    x += radius * 4.4f
                }
            }
            for (r in spans) {
                var lineTop = Float.NaN
                var left = 0f; var right = 0f; var bottom = 0f
                for (i in r) {
                    if (i < 0 || i >= lr.layoutInput.text.length) break
                    val b = lr.getBoundingBox(i)
                    if (b.top != lineTop) {
                        if (!lineTop.isNaN()) dots(left, right, bottom)
                        lineTop = b.top; left = b.left; right = b.right; bottom = b.bottom
                    } else {
                        left = minOf(left, b.left); right = maxOf(right, b.right); bottom = maxOf(bottom, b.bottom)
                    }
                }
                if (!lineTop.isNaN()) dots(left, right, bottom)
            }
        }
    }
}
