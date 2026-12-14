package com.temzit.maajim

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shāhid (citation) recognition inside an entry body, for لسان العرب.
 *
 * It runs at display time on the stored body string: nothing is rewritten, nothing is added to the
 * pack, and removing this file plus its two call sites returns the entry screen to plain text.
 * The editor's apparatus - the [[...]] notes - is never scanned and never styled.
 *
 * Recognised: the Quran quote, the hadith, the verse line, the proverb. The readings are left alone.
 * The Quran quote keeps ابن منظور's own wording: no surah, no ayah number, no substitution.
 */
object Citations {

    enum class Kind { PROSE, QURAN, HADITH, PROVERB, POETRY }

    data class Verse(val sadr: String, val ajuz: String)

    data class Block(
        val kind: Kind,
        val text: String = "",
        val label: String = "",
        val verses: List<Verse> = emptyList(),
        val poet: String = "",
    )

    /** Hemistich separator in the printed book: صدر ... عجز */
    private const val HEMI = " ... "

    // Openers, written against the normalized text (no tashkeel, أ/إ/آ→ا, ى→ي, ة→ه).
    private val QURAN = Regex(
        "(?:و?منه قوله(?: تعالي| عز وجل)?|و?قوله تعالي|و?قوله عز وجل|و?قوله عز اسمه" +
            "|و?في التنزيل(?: العزيز| الكريم| الحكيم)?|و?قال الله(?: تعالي| عز وجل)?|و?قال تعالي)\\s*:"
    )
    private val HADITH = Regex(
        "(?:و?في حديث [^:؛]{1,40}|و?في الحديث|و?حديث [^:؛]{1,40}|و?قال رسول الله|عن النبي)\\s*:"
    )
    private val PROVERB = Regex("(?:و?في المثل|و?في الامثال|و?تقول العرب|و?قولهم)\\s*:")
    /** "قَالَ الأَفوه:" / "وأَنشد لرِبْعِيّ الدُّبَيري:" closing a line, the verse following it. */
    private val POET_TAIL = Regex("(?:و?قال|و?انشد|و?انشدني)\\s+([^:؛]{2,60}):\\s*$")
    private val VERB_TAIL = Regex("^(?:يصف|يمدح|يهجو|يذم|يرثي|يعاتب|يذكر|يقول|ينشد|يرجز)")

    private val STOPS = listOf("؛", ".", " اي ", " قال ", " وقال ", " الي ", " *", "* ")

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

    private fun slice(text: String, map: IntArray, s: Int, e: Int): String {
        if (s < 0 || e <= s || s >= map.size) return ""
        val oe = (map[(e - 1).coerceAtMost(map.size - 1)] + 1).coerceAtMost(text.length)
        val os = map[s].coerceIn(0, text.length)
        return if (os < oe) text.substring(os, oe) else ""
    }

    private fun clean(s: String) = s.trim().trim(',', '،', '.', '؛', ':', ' ')

    private fun firstStop(norm: String, from: Int): Int {
        val flat = norm.replace('\n', ' ')
        var best = flat.length
        for (s in STOPS) {
            val i = flat.indexOf(s, from)
            if (i in from until best) best = i
        }
        return best
    }

    /** Poet named at the end of the line that introduces a verse, or null. */
    private fun poetOf(line: String): String? {
        val (norm, map) = Normalizer.normWithMap(line)
        val m = POET_TAIL.find(norm) ?: return null
        val g = m.groups[1] ?: return null
        val name = clean(slice(line, map, g.range.first, g.range.last + 1))
        val plain = Normalizer.norm(name)
        if (plain == "الشاعر" || plain == "شاعر") return "شاعر مجهول"
        if (plain == "الراجز" || plain == "راجز") return "راجز"
        if (VERB_TAIL.containsMatchIn(plain)) {
            var prev: String? = null
            for (mm in Regex("(?:و?قال)\\s+([^:؛]{2,40}):").findAll(norm)) {
                if (mm.range.first >= m.range.first) break
                val g2 = mm.groups[1] ?: continue
                prev = clean(slice(line, map, g2.range.first, g2.range.last + 1))
            }
            return prev ?: "شاعر مجهول"
        }
        return name.ifBlank { null }
    }

    private fun isVerse(line: String): Boolean {
        val idx = line.indexOf(HEMI)
        if (idx < 0) return false
        if (inNote(noteRanges(line), idx)) return false
        return line.substring(0, idx).trim().isNotEmpty() && line.substring(idx + HEMI.length).trim().isNotEmpty()
    }

    private fun verseOf(line: String): Verse {
        val idx = line.indexOf(HEMI)
        return Verse(clean(line.substring(0, idx)), clean(line.substring(idx + HEMI.length)))
    }

    /** A run of prose lines split into prose and the citations found in it. */
    private fun scanText(text: String): List<Block> {
        val (norm, map) = Normalizer.normWithMap(text)
        val notes = noteRanges(text)
        val hits = ArrayList<Triple<Int, Int, Kind>>()
        for (m in QURAN.findAll(norm)) if (!inNote(notes, map[m.range.first])) hits.add(Triple(m.range.first, m.range.last + 1, Kind.QURAN))
        for (m in HADITH.findAll(norm)) if (!inNote(notes, map[m.range.first])) hits.add(Triple(m.range.first, m.range.last + 1, Kind.HADITH))
        for (m in PROVERB.findAll(norm)) if (!inNote(notes, map[m.range.first])) hits.add(Triple(m.range.first, m.range.last + 1, Kind.PROVERB))
        if (hits.isEmpty()) return listOf(Block(Kind.PROSE, text = text))
        hits.sortBy { it.first }
        val out = ArrayList<Block>()
        var cursor = 0
        for ((hs, he, kind) in hits) {
            if (hs < cursor) continue
            val stop = firstStop(norm, he)
            if (stop <= he) continue
            if (hs > cursor) {
                val before = slice(text, map, cursor, hs)
                if (before.isNotBlank()) out.add(Block(Kind.PROSE, text = before))
            }
            val label = clean(slice(text, map, hs, he))
            val quote = clean(slice(text, map, he, stop))
            if (quote.isNotEmpty()) out.add(Block(kind, text = quote, label = label))
            cursor = stop
        }
        if (cursor < norm.length) {
            val rest = slice(text, map, cursor, norm.length).trimStart(' ', '\n', '؛', '.', '،', ':')
            if (rest.isNotBlank()) out.add(Block(Kind.PROSE, text = rest))
        }
        return out
    }

    fun parseBody(body: String): List<Block> {
        val lines = body.split('\n').map { it.trim() }
        val out = ArrayList<Block>()
        var poet = ""
        var run = ArrayList<String>()
        fun flush() {
            if (run.isEmpty()) return
            out.addAll(scanText(run.joinToString("\n")))
            run = ArrayList()
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.isEmpty()) { i++; continue }
            if (isVerse(line)) {
                flush()
                val verses = ArrayList<Verse>()
                var last = ""
                while (i < lines.size && isVerse(lines[i])) {
                    verses.add(verseOf(lines[i]))
                    if (last.isEmpty() && i > 0) poetOf(lines[i - 1])?.let { last = it }
                    i++
                }
                if (last.isNotEmpty()) poet = last
                out.add(Block(Kind.POETRY, verses = verses, poet = poet.ifEmpty { "شاعر مجهول" }))
                continue
            }
            run.add(line)
            i++
        }
        flush()
        return out
    }
}

/** Quranic shāhid: gold side frame, mushaf face, the opener kept as a small label above the words. */
@Composable
fun QuranBlock(text: AnnotatedString, label: String, size: TextUnit, lineHeight: TextUnit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (dark) Color(0xFF1C1A14) else Color(0xFFFCF7EC),
        modifier = Modifier.fillMaxWidth().testTag("cite_quran"),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(Gold))
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)) {
                if (label.isNotEmpty()) {
                    Text(label, fontFamily = NaskhFamily, fontSize = 11.sp, color = Gold)
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    text, fontFamily = NaskhFamily, fontSize = (size.value * 1.06f).sp,
                    lineHeight = (lineHeight.value * 1.1f).sp, textAlign = TextAlign.Justify,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** Prophetic shāhid: muted emerald card with a حديث badge. */
@Composable
fun HadithBlock(text: AnnotatedString, label: String, fam: FontFamily, size: TextUnit, lineHeight: TextUnit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bg = if (dark) Color(0xFF16241D) else Color(0xFFE9F1EA)
    val line = if (dark) Color(0xFF3D5B4B) else Color(0xFFA9C4B1)
    val ink = if (dark) Color(0xFF9FD3B4) else Color(0xFF2F6B4F)
    Surface(
        shape = RoundedCornerShape(14.dp), color = bg, border = BorderStroke(1.dp, line),
        modifier = Modifier.fillMaxWidth().testTag("cite_hadith"),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(8.dp), color = ink) {
                    Text(
                        "حديث", fontFamily = NaskhFamily, fontSize = 11.sp,
                        color = if (dark) Color(0xFF10221A) else Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (label.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(label, fontFamily = NaskhFamily, fontSize = 11.sp, color = ink)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text, fontFamily = fam, fontSize = size, lineHeight = lineHeight,
                textAlign = TextAlign.Justify, color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Poetic shāhid: صدر and عجز side by side, the poet's name beneath. */
@Composable
fun PoetryBlock(block: Citations.Block, fam: FontFamily, size: TextUnit, lineHeight: TextUnit, terms: List<String>, hl: Color) {
    Surface(
        shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().testTag("cite_poetry"),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            block.verses.forEachIndexed { i, v ->
                if (i > 0) Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        highlight(v.sadr, terms, hl), fontFamily = fam, fontSize = size, lineHeight = lineHeight,
                        textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.width(1.dp).height(18.dp).background(Gold.copy(alpha = 0.55f)))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        highlight(v.ajuz, terms, hl), fontFamily = fam, fontSize = size, lineHeight = lineHeight,
                        textAlign = TextAlign.Start, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                block.poet, fontFamily = NaskhFamily, fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Proverbial shāhid: a thin gold outline and a مثل mark, lighter than the other three. */
@Composable
fun ProverbBlock(text: AnnotatedString, label: String, fam: FontFamily, size: TextUnit, lineHeight: TextUnit) {
    Surface(
        shape = RoundedCornerShape(12.dp), color = Color.Transparent,
        border = BorderStroke(1.dp, Gold.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().testTag("cite_proverb"),
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("مثل", fontFamily = NaskhFamily, fontSize = 11.sp, color = Gold)
                if (label.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(label, fontFamily = NaskhFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text, fontFamily = fam, fontSize = size, lineHeight = lineHeight,
                textAlign = TextAlign.Justify, color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
