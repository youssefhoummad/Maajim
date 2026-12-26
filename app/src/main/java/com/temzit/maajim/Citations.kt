package com.temzit.maajim

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow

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
        /** العبارة التي حملت البيت حين لم تشهد عليه المدوّنة: «وأنشد»، «قال ابن أحمر»، «من الطويل». */
        val origin: String = "",
        /** مواضع الآيات داخل نصّ الفقرة: الآية تبقى في السطر وتُوسم حيث وقعت، ولا تُرفع إلى بطاقة. */
        val ayahs: List<IntRange> = emptyList(),
        /** موضع نصّ الفقرة في متن المادة كما هو محفوظ في الحزمة، أو -1 حين لا يكون النصّ شريحة منه.
         *  الشاشة تعلّق وسوم الأعلام على الفقرة بهذا الموضع، فلا تُعاد مطابقة النصّ ولا تضيع الوسوم. */
        val srcStart: Int = -1,
        val srcEnd: Int = -1,
    )

    /** Hemistich separator in the printed book: صدر ... عجز. القاموس prints a run of asterisks
     *  instead, and its other asterisks are footnote marks, so three or more are the break. */
    // الصحاح والمقاييس والقاموس تفصل بين الصدر والعجز بفرجة عريضة ولا تضع علامة. الفرجة لا ترسم
    // بيتاً بنفسها: البناء لا يضع صفاً إلا إذا شهدت الدور على الشطرين، وهنا لا يُطابق إلا صف موجود.
    private val HEMI = Regex("""\s*(?:\.{3,}|\u2026|\*{3,}|  +)\s*""")
    /** سطر لا يحمل إلا النقط: بعض الكتب تضع الفاصل بين الشطرين في سطر وحده. */
    private val DOTS_ONLY = Regex("""[.\u2026\s]+""")

    // Openers, written against the normalized text (no tashkeel, أ/إ/آ→ا, ى→ي, ة→ه).
    /** ما بعد الصيغة: تُقبل بثلاث حالات كما تطبعها الكتب - بنقطتين، أو بقوسٍ حول الآية
     *  («وفي التنزيل العزيز {…}») بلا نقطتين، أو بكلماتٍ بين الصيغة والنقطتين («وفي التنزيل في
     *  قضية قوم عاد: فلما رأوه»). والكلمات الزائدة لا تعبر فاصلاً ولا قوساً، فلا تبتلع جملة. */
    private const val TAIL = "(?:\\s[^:؛.\\[\\]{}()\\n]{1,40})?\\s*(?::\\s*[)}{(]?|[)}{(])"
    private val QURAN = Regex(
        "(?:و?منه قوله(?: تعالي| عز وجل)?|و?قوله تعالي|و?قوله عز وجل|و?قوله عز اسمه" +
            "|و?في التن[زس]يل(?: العزيز| الكريم| الحكيم)?|و?قال الله(?: تعالي| عز وجل)?|و?قال تعالي" +
            "|و?قوله|و?قولها|و?قولهم" +
            // أفعال القراءة والاقتباس التي تطبعها الكتب: «وقرئ»، «قرأ بعض القراء»، «من قرأها»،
            // «يقال»، «فيقال»، «ذكر الله» - نفس قائمة البناء في tools/quran_context.py
            "|و?قرئ|و?قرأ|و?من قرأها|و?يقال|و?فيقال|و?ذكر الله|و?القرآن|و?في القرآن)" + TAIL
    )
    /** Weak openers: وفيه then a quote. Only used when the pack carries an index, which decides. */
    private val WEAK_QURAN = Regex("(?:و?فيه|و?وفيها|و?فيهما|و?فيه ايضا)" + TAIL)
    private val HADITH = Regex(
        "(?:و?في (?:ال)?حديث|و?(?:ال)?حديث|و?قال رسول الله|عن النبي)" + TAIL
    )
    private val PROVERB = Regex("(?:و?في المثل|و?في الامثال|و?تقول العرب|و?قولهم)\\s*:")
    /** "قَالَ الأَفوه:" / "وأَنشد لرِبْعِيّ الدُّبَيري:" closing a line, the verse following it. */
    private val POET_TAIL = Regex("(?:و?قال|و?انشد|و?انشدني)\\s+([^:؛]{2,60}):\\s*$")
    private val VERB_TAIL = Regex("^(?:يصف|يمدح|يهجو|يذم|يرثي|يعاتب|يذكر|يقول|ينشد|يرجز)")

    /** Where a quote ends. The book marks it itself: the asterisk after the ayah ("الم*"), the gloss
     *  أي, a full stop or a semicolon, or the next attribution. A bare asterisk counts because the
     *  printed book writes "الم*" with no space before it. */
    private val STOPS = listOf(
        "؛", ".", "*",
        // قوسٌ يُغلق الآية، وقوسٌ يفتح مرجعها [البقرة: 17]: كلاهما حدٌّ لنص الاقتباس
        "}", "[",
        " اي ", " يعني ",                    // the gloss
        " قال ", " وقال ", " قال:", " وقال:",  // an attribution, named or not
        " قيل", " وقيل",                     // "it was said" - commentary, not the book's text
        " قوله:", " وقوله:",                 // the next quote starts
        " قرا ",                            // a reading note (qira'a)
        " الي ",
    )

    /** The same marks, minus the ones a verse can contain: إلى and أي are ordinary words inside a
     *  hemistich ("فأَصْفِغيه فاك أَيَّ صَفْغِ", "إِذْ صَعِدَ الدَّهْر إِلى عِفْراتِه"), so a verse only
     *  ends at the asterisk, a full stop, a semicolon, an attribution or a new quote. */
    private val FORMULA_WORDS = setOf("قال", "وقال", "أنشد", "وأنشد", "قيل", "وقيل")

    /** أين ينتهي الشطر قبل أي صيغة نسبة: علامات الوقف وحدها. */
    private val HARD_STOPS = listOf("؛", ".", "*")

    private val VERSE_STOPS = listOf(
        "؛", ".", "*",
        " قال ", " وقال ", " قال:", " وقال:", " قيل", " وقيل",
        // صيغة تُنسب بعد البيت («قال ثعلب:»، «وأنشد الأصمعي:»): العجز ينتهي قبلها وهي نثر بعد البطاقة
        " أنشد ", " وأنشد ", " أنشد:", " وأنشد:",
        " قوله:", " وقوله:", " قرا ",
    )

    /** A verb that hands the floor to a named authority - "قال الأزهري", "وروى الأزهري عن" - is the
     *  end of the quote even when the sentence runs on. Only a verb followed by a name we know counts,
     *  so an ayah that happens to contain وذكر or قال is not cut. */
    private val ATTR: Regex by lazy {
        val names = Scholars.attributionNames.joinToString("|") { Regex.escape(it) }
        Regex("(?:و?قال|و?روي|و?حكي|و?ذكر|و?اخبر|و?انشد|و?سئل|و?اجاب|و?حدث|و?زعم)\\s+(?:$names)")
    }

    /** Inside a hemistich, once it is past the صدر's own length, a sentence that opens with a pronoun
     *  or a "so it is" gloss is the book talking again, not the verse: "... والإباء فهو آب وإباء ...". */
    private val VERSE_TAIL_START = Regex(
        "\\s(?:فهو|فهي|فهم|فهما|وهو|وهي|وهم|وهما|وهذا|وهذه|وذلك|فذلك|لأنه|لأن)\\s"
    )

    /** No end mark at all: stop the card here rather than run on into ابن منظور's commentary. */
    private const val MAX_QUOTE = 260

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

    /** An opener opens only where a word starts. «في الحديث» is not opened by the «حديث» inside
     *  «الحديث»: that match left «وفي ال» stranded in the prose and swallowed the words between. */
    private fun wordStart(norm: String, pos: Int): Boolean = pos <= 0 || norm[pos - 1] !in '\u0621'..'\u064a'

    private fun slice(text: String, map: IntArray, s: Int, e: Int): String {
        if (s < 0 || e <= s || s >= map.size) return ""
        val oe = (map[(e - 1).coerceAtMost(map.size - 1)] + 1).coerceAtMost(text.length)
        val os = map[s].coerceIn(0, text.length)
        return if (os < oe) text.substring(os, oe) else ""
    }

    private fun clean(s: String) = s.trim().trim(',', '،', '.', '؛', ':', ' ', '{', '}', '[', ']', '(', ')')

    /** الفواصل بعد صيغةٍ بعينها: القوس الذي فتح الاقتباس يحدّه نظيره، وأي ترتيب.
     *  «وفي التنزيل (إنا برآء منكم)» يُغلق على «)»، و«وفي التنزيل) فاعترفوا بذنبهم (» على «(».
     *  ولا يُجعل الهلال فاصلاً في كل موضع: لسان يضع أقواساً داخل الآية للتنبيه على رواية -
     *  «قال (الملا) الذين استكبروا (من قومه)» - فلو كان فاصلاً عاماً انقطعت الآية. */
    private fun stopsAfter(norm: String, he: Int): List<String> {
        val mark = if (he > 0) norm[he - 1] else ' '
        return when (mark) {
            '{' -> STOPS + "}"
            '(' -> STOPS + ")"
            ')' -> STOPS + "("
            else -> STOPS
        }
    }

    private fun firstStop(
        norm: String,
        rawFrom: Int,
        hardEnd: Int = Int.MAX_VALUE,
        stops: List<String> = STOPS,
    ): Int {
        val flat = norm.replace('\n', ' ')
        // فاصلٌ في آخر السطر يجعل نقطة البداية بعد آخر حرف، و Matcher.find يرفض ذلك؛
        // القصّ إلى طول النص يجعل الدالة تعيد النهاية بدل أن تُسقط الصفحة كلها
        val from = rawFrom.coerceIn(0, flat.length)
        var best = minOf(flat.length, hardEnd)
        for (s in stops) {
            val i = flat.indexOf(s, from)
            if (i in from until best) best = i
        }
        val attr = ATTR.find(flat, from)
        if (attr != null && attr.range.first in from until best) best = attr.range.first
        if (best - from > MAX_QUOTE) {
            val cut = flat.lastIndexOf(' ', from + MAX_QUOTE)
            if (cut > from) best = cut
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

    /** فاصل البيت: النقط المطبوعة إن وُجدت، والفرجة العريضة بديلاً عنها فقط حين لا نقط.
     *  فرجةٌ داخل الشطر لا تسبق النقط التي تقسم البيت فعلاً. */
    private val ELLIPSIS = Regex("""\s*(?:\.{3,}|\u2026|\*{3,})\s*""")
    private fun hemi(line: String): MatchResult? = ELLIPSIS.find(line) ?: HEMI.find(line)

    /** أنصاف الأبيات الموقوفة في هذه المادة، مفصولة كما تخزّنها الحزمة: «صدر | عجز». */
    private fun markedHalves(rows: Set<String>): Set<String> =
        rows.flatMap { row -> row.split('|').map { it.trim().split(Regex("\\s+")).joinToString(" ") } }
            .filter { it.isNotEmpty() }.toSet()

    /** سطر مطبوع نصفُ بيت: شطر واحد كما يطبعه الكتاب، لا فاصل فيه ولا نسبة، وهو - بعد التطبيع -
     *  نصفُ بيتٍ موقوفٍ بعينه. المطابقة تامة لا تقريبية: لا تشابه ولا عتبة. */
    private fun bareHalf(line: String, halves: Set<String>): Boolean {
        val t = line.trim()
        if (t.isEmpty() || t.contains("[[")) return false
        if (ELLIPSIS.containsMatchIn(t)) return false
        if (!okHalf(t)) return false
        val k = Normalizer.norm(t).split(Regex("\\s+")).joinToString(" ")
        return halves.contains(k)
    }

    /** سطر مطبوع على هيئة بيت لا تشهد عليه الحزمة: صدر، ثم فاصل النقط، ثم عجز.
     *  الشكل وحده هو الدليل، فالشروط ضيّقة حتى لا يبتلع النثر: فاصل نقط واحد لا غير، والشطران
     *  قصيران ولا نقطة فيهما ولا نقطتان في آخرهما (سطر حامل)، ولا حاشية محقّق. */
    private fun printedBayt(line: String): Boolean {
        val l = line.trim()
        if (l.isEmpty() || l.endsWith(":") || l.contains("[[")) return false
        if (ELLIPSIS.findAll(l).count() != 1) return false
        val m = ELLIPSIS.find(l) ?: return false
        // صيغة النسبة تُقطع قبل الفحص، فالعجز ينتهي قبلها ولا تدخل في البطاقة
        return okHalf(l.substring(0, m.range.first)) && okHalf(cutFormula(l.substring(m.range.last + 1)))
    }

    /** شطر مقبول: قصير، بلا وقف ولا نقطة، والنقطتان في الآخر سطر حامل.
     *  النقطتان داخل الشطر مقبولتان حين لا يتبعهما إلا ثلاث كلمات إلى آخره: قول الشاعر نفسه
     *  («فقالت له الفتاتان: قوما»)، ولا حاشية ابن منظور التي تمضي بعدها الكلام طويلاً. */
    private fun okHalf(h: String): Boolean {
        val t = h.trim()
        if (t.isEmpty() || t.contains("؛") || t.contains('.')) return false
        if (t.contains(':')) {
            val after = t.split(':').last().trim().split(Regex("\\s+")).filter { w -> w.any { it.isLetter() } }
            if (t.count { it == ':' } > 1 || after.size > 3) return false
        }
        val n = t.split(Regex("\\s+")).count { w -> w.any { it.isLetter() } }
        return n in 2..14
    }

    /** العجز ينتهي قبل صيغة النسبة: «قال ثعلب:»، «وقال»، «أنشد»، وما أشبهها، ثم اسم ونقطتان. */
    private fun cutFormula(ajuz: String): String {
        val words = ajuz.trim().split(Regex("\\s+")).toMutableList()
        for (i in words.indices) {
            val w = Normalizer.norm(words[i])
            if (w in FORMULA_WORDS) {
                val tail = words.subList(i, minOf(i + 4, words.size)).joinToString(" ")
                if (tail.contains(':')) return words.subList(0, i).joinToString(" ")
            }
        }
        return ajuz
    }

    private fun isVerse(line: String): Boolean {
        val m = hemi(line) ?: return false
        if (inNote(noteRanges(line), m.range.first)) return false
        return line.substring(0, m.range.first).trim().isNotEmpty() &&
            line.substring(m.range.last + 1).trim().isNotEmpty()
    }

    /** The two hemistichs of a verse line, and whatever the book puts after the عجز on that same line -
     *  commentary, an attribution, another citation. The verse card holds the verse; the rest goes back
     *  to the page as prose, because the same end rules apply here as to the Quran card. */
    private fun verseOf(line: String): Triple<Verse, String, String> {
        val m = hemi(line) ?: return Triple(Verse(clean(line), ""), "", "")
        val (norm, map) = Normalizer.normWithMap(line)
        val hm = hemi(norm)
        if (hm == null) return Triple(Verse(clean(line.substring(0, m.range.first)), clean(line.substring(m.range.last + 1))), "", "")
        val h = hm.range.first
        val start = hm.range.last + 1
        if (start >= norm.length) return Triple(Verse(clean(line.substring(0, m.range.first)), ""), "", "")
        // العجز كما طبعته الصفحة إلى علامة الوقف فقط، والعجز نفسه موقوفاً قبل صيغة النسبة؛
        // المطابق يجرّب التام أولاً فتبقى الصفوف التي تحمل الصيغة في نصها، ثم الموقوف
        var endFull = firstStop(norm, start, stops = HARD_STOPS)
        var end = firstStop(norm, start, stops = VERSE_STOPS)
        val past = start + (h * 8) / 10
        val gloss = if (maxOf(start + 1, past) <= norm.length) VERSE_TAIL_START.find(norm, maxOf(start + 1, past)) else null
        if (gloss != null) {
            if (gloss.range.first in start until end) end = gloss.range.first
            if (gloss.range.first in start until endFull) endFull = gloss.range.first
        }
        if (endFull < end) endFull = end
        val ajuz = clean(slice(line, map, start, end))
        val ajuzFull = clean(slice(line, map, start, endFull))
        val rest = if (end < norm.length) clean(slice(line, map, end, norm.length)) else ""
        return Triple(Verse(clean(line.substring(0, m.range.first)), ajuz), rest, ajuzFull)
    }

    /** A printed verse as the build verified it, plus the words the card does not hold. */
    private data class PoetryHit(
        val before: String, val sadr: String, val ajuz: String, val after: String,
        val origin: String = "",
    )

    /** The book glues its own prose to both ends of a verse, and the build matched the verse with that
     *  prose trimmed off. Try the same trims here so a verified verse is drawn as a card, and keep the
     *  trimmed words so they can go back to the page where they belong. */
    private fun poetryMatch(v: Verse, verified: Set<String>, origins: Map<String, String>? = null,
                            fullAjuz: String? = null): PoetryHit? {
        val tries = LinkedHashSet<String>()
        if (fullAjuz != null && fullAjuz.isNotBlank()) tries.add(fullAjuz)
        tries.add(v.ajuz)
        for (ajuzTry in tries) {
            val hit = poetryMatchOne(v, ajuzTry, verified, origins)
            if (hit != null) return hit
        }
        return null
    }

    private fun poetryMatchOne(v: Verse, ajuzTry: String, verified: Set<String>,
                               origins: Map<String, String>?): PoetryHit? {
        // a stored row keeps its two halves apart with a bar, for the card; the match is on the words
        val keys = verified.map { it.split(" | ").joinToString(" ") }.toSet()
        // a verse the corpus does not hold carries the phrase that carried it; the corpus's own does not
        val carriers = origins?.let { m -> m.entries.associate { it.key.split(" | ").joinToString(" ") to it.value } }
        val sWords = v.sadr.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val aWords = ajuzTry.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (sWords.isEmpty() || aWords.isEmpty()) return null
        // the book can run a whole clause of prose into the صدر before the verse starts, so the trim
        // has to reach as far as the build's window did
        for (i in 0..minOf(16, sWords.size - 1)) {
            val sadr = sWords.subList(i, sWords.size).joinToString(" ")
            val sk = key(sadr)
            if (sk.isEmpty()) continue
            for (k in 0..minOf(16, aWords.size - 1)) {
                val ajuz = aWords.subList(0, aWords.size - k).joinToString(" ")
                val ak = key(ajuz)
                if (ak.isEmpty()) continue
                if ("$sk $ak" in keys) {
                    return PoetryHit(
                        before = sWords.subList(0, i).joinToString(" "),
                        sadr = clean(sadr), ajuz = clean(ajuz),
                        after = aWords.subList(aWords.size - k, aWords.size).joinToString(" "),
                        origin = carriers?.get("$sk $ak") ?: "",
                    )
                }
            }
        }
        return null
    }

    /** Two pieces of the page meeting at a seam: the words the card did not hold, and the words the
     *  printed line put after the verse. Where they say the same thing, it is written once. */
    private fun seamJoin(a: String, b: String): String {
        if (a.isBlank()) return b
        if (b.isBlank()) return a
        val aw = a.trim().split(' ').filter { it.isNotEmpty() }
        val bw = b.trim().split(' ').filter { it.isNotEmpty() }
        // the row and the printed page write the same words with different vowels («مُنَقَّشا» against
        // «مُنَقَّشاً»), so a join of two words or more compares letters; a single word has to agree
        // exactly, or a word the book really repeats at the seam would be dropped
        var keep = 0
        for (n in minOf(aw.size, bw.size) downTo 1) {
            val same = if (n >= 2) aw.subList(aw.size - n, aw.size).map { key(it) } == bw.subList(0, n).map { key(it) }
                       else aw.last() == bw.first()
            if (same) { keep = n; break }
        }
        return (aw + bw.drop(keep)).joinToString(" ")
    }

    /** The words of [tail] that the card does not already hold. A card whose عجز ran past the printed
     *  break to the end of the verse carries the words that the print put after the break; writing them
     *  again beside the card would print the hemistich twice on the page. */
    private fun withoutCovered(card: String, tail: String): String {
        if (tail.isBlank()) return tail
        val cw = card.trim().split(' ').filter { it.isNotEmpty() }
        var tw = tail.trim().split(' ').filter { it.isNotEmpty() }
        // what the print repeated is the card's ending, not any word the card happens to contain: a
        // single word matched anywhere in the card threw away the book's own «وفي» before «الحديث»
        while (tw.isNotEmpty()) {
            var drop = 0
            for (n in minOf(tw.size, cw.size) downTo 1) {
                // the row and the printed page write the same words with different vowels («قُمَّس»
                // against «قُمَّسُ»), so a run of two words or more compares letters; a single word
                // has to agree exactly, or a word the book really repeats would be dropped
                val same = if (n >= 2) cw.subList(cw.size - n, cw.size).map { key(it) } == tw.take(n).map { key(it) }
                           else cw.last() == tw.first()
                if (same) { drop = n; break }
            }
            if (drop == 0) break
            tw = tw.drop(drop)
        }
        return tw.joinToString(" ")
    }

    /** A verse found in the entry body: where it sits, and its two halves. */
    data class Located(val start: Int, val end: Int, val sadr: String, val ajuz: String)

    /** A diacritic or a tatweel: it belongs to the letter before it, never to a stretch of its own. */
    private fun Char.isArabicMark(): Boolean =
        this in '\u064B'..'\u065F' || this == '\u0670' || this in '\u06D6'..'\u06ED' || this == '\u0640'

    /**
     * Where a book wraps a verse across its column, a line-by-line parse cannot see it. This finds the
     * verified verse in the whole body instead: the pack stores it letters only, so the same letters
     * are sought in the body's letters and the span is cut out where they stand.
     */
    fun locatePoetry(body: String, rows: Set<String>): List<Located> {
        if (rows.isEmpty() || body.isEmpty()) return emptyList()
        val (norm, map) = Normalizer.normWithMap(body)
        val key = StringBuilder()
        val at = ArrayList<Int>()
        for (i in norm.indices) {
            val c = norm[i]
            if (c == ' ') {
                if (key.isNotEmpty() && key.last() != ' ') { key.append(' '); at.add(map[i]) }
            } else if (c in '\u0621'..'\u064A') { key.append(c); at.add(map[i]) }
        }
        val k = key.toString()
        if (k.isEmpty()) return emptyList()
        val taken = ArrayList<IntRange>()
        val out = ArrayList<Located>()
        for (row in rows) {
            val parts = row.split(" | ")
            val want = parts.joinToString(" ").trim()
            if (want.isEmpty()) continue
            var pos = k.indexOf(want)
            while (pos >= 0) {
                val end = pos + want.length
                val before = pos == 0 || k[pos - 1] == ' '
                val after = end >= k.length || k[end] == ' '
                val clash = taken.any { pos < it.last + 1 && end > it.first }
                if (before && after && !clash) {
                    taken.add(pos until end)
                    // The pack stores the verse letters only, so the cut lands on the last letter and
                    // leaves that letter's own diacritic behind: a lone damma or fatha would open the
                    // prose that follows the card. The cut takes the mark with the letter it belongs to.
                    var a = at[pos]
                    var b = at[end - 1] + 1
                    while (a < body.length && body[a].isArabicMark()) a++
                    while (b < body.length && body[b].isArabicMark()) b++
                    // draw the book's own pointed text, split where the stored halves split
                    val orig = body.substring(a, b).trim()
                    val ws = orig.split(Regex("\\s+")).filter { it.isNotEmpty() }
                    val n = if (parts.size > 1) parts[0].split(" ").count { it.isNotEmpty() } else ws.size
                    val sadr = ws.take(n).joinToString(" ")
                    val ajuz = ws.drop(n).joinToString(" ")
                    out.add(Located(a, b, sadr, ajuz))
                    break
                }
                pos = k.indexOf(want, pos + 1)
            }
        }
        out.sortBy { it.start }
        return out
    }

    /** A verified span found inside a block of prose: where it sits and the row it answers to. */
    data class Found(val start: Int, val end: Int, val row: String)

    /**
     * Verified verses inside a run of prose that carries no opener of its own.
     *
     * «وقوله: أأنتم أعلم أم الله، أأنتم أنشأتم شجرتها» is two ayahs: the first follows the opener, the
     * second follows the first with nothing but a comma between them. Each one is a verse, so each one
     * is a card; the pack holds both, and the prose they were sitting in is split around them.
     */
    private fun locateVerses(text: String, rows: Set<String>): List<Found> {
        if (rows.isEmpty() || text.isEmpty()) return emptyList()
        val (norm, map) = Normalizer.normWithMap(text)
        val key = StringBuilder()
        val at = ArrayList<Int>()
        for (i in norm.indices) {
            val c = norm[i]
            if (c == ' ') {
                if (key.isNotEmpty() && key.last() != ' ') { key.append(' '); at.add(map[i]) }
            } else if (c in '\u0621'..'\u064A') { key.append(c); at.add(map[i]) }
        }
        val k = key.toString()
        if (k.isEmpty()) return emptyList()
        val taken = ArrayList<IntRange>()
        val out = ArrayList<Found>()
        for (row in rows) {
            val want = row.trim()
            // a one-word row is no evidence on its own: «الم» is a verse of the mushaf and also the
            // headword of the entry it sits in, and a card on those letters would be wrong
            if (want.count { it == ' ' } < 1) continue
            var pos = k.indexOf(want)
            while (pos >= 0) {
                val end = pos + want.length
                val before = pos == 0 || k[pos - 1] == ' '
                val after = end >= k.length || k[end] == ' '
                val clash = taken.any { pos < it.last + 1 && end > it.first }
                if (before && after && !clash) {
                    taken.add(pos until end)
                    out.add(Found(at[pos], at[end - 1] + 1, row))
                    break
                }
                pos = k.indexOf(want, pos + 1)
            }
        }
        out.sortBy { it.start }
        return out
    }

    /** Every verified ayah the opener scan did not reach is cut out of the prose and given its own
     *  card. What the pack verified is drawn; nothing else changes. */
    private fun promoteVerses(blocks: List<Block>, rows: Set<String>): List<Block> {
        if (rows.isEmpty()) return blocks
        val out = ArrayList<Block>()
        for (b in blocks) {
            if (b.kind != Kind.PROSE) { out.add(b); continue }
            val found = locateVerses(b.text, rows)
            if (found.isEmpty()) { out.add(b); continue }
            var cut = 0
            for (f in found) {
                if (f.start > cut) {
                    val before = b.text.substring(cut, f.start)
                    if (before.isNotBlank()) out.add(Block(Kind.PROSE, text = before))
                }
                out.add(Block(Kind.QURAN, text = withoutQuoteMarks(b.text.substring(f.start, f.end))))
                cut = f.end
            }
            if (cut < b.text.length) {
                val rest = b.text.substring(cut)
                if (rest.isNotBlank()) out.add(Block(Kind.PROSE, text = rest))
            }
        }
        return out
    }

    /** Letters only, so a quote matches however the book spaced or pointed it. */
    fun key(s: String): String = Normalizer.norm(s)
        .map { if (it == '\n' || it == '\t' || it == '\u00A0') ' ' else it }
        .filter { it in '\u0621'..'\u064A' || it == ' ' }
        .joinToString("")
        .replace(Regex(" +"), " ").trim()

    /** The longest indexed span this quote starts with, so the card holds the verse, not the gloss. */
    private fun longestVerified(quote: String, verified: Set<String>?): String? {
        if (verified == null) return null
        val k = key(quote)
        var best: String? = null
        for (row in verified) {
            // the row can be shorter than the span (the book ran its gloss on) or longer (one opener
            // covers a run of verses), so both directions count
            if (k == row || k.startsWith(row + " ") || row.startsWith(k + " "))
                if (best == null || row.length > best.length) best = row
        }
        return best
    }

    /** Where the first [words] words of the norm string end, never past [limit]. */
    private fun wordEnd(norm: String, from: Int, words: Int, limit: Int): Int {
        if (from >= limit) return from
        var i = from; var seen = 0; var inWord = false
        while (i < limit) {
            val space = norm[i] == ' ' || norm[i] == '\n'
            if (!space && !inWord) { seen++; inWord = true } else if (space) inWord = false
            if (seen > words) return i
            i++
        }
        return limit
    }

    /** Where a narration ends: past its honourifics and commas, up to the sentence that is no longer
     *  the report. «صلى الله عليه وسلم» and «رضي الله عنهما» stand inside the narration and never end
     *  it; a full stop ends it only when what follows is a new opener, an attribution or a gloss. */
    private val HONORIFIC = Regex(
        "(?:صلي الله عليه وسلم|صلي الله عليه واله وسلم|رضي الله عنهم|رضي الله عنهما|رضي الله عنها|" +
            "رضي الله عنه|عليهم السلام|عليه السلام|رحمهم الله|رحمه الله|عز وجل|جل وعلا|تعالي)")
    private val SAY = Regex("^(?:و|ف|ثم)?(?:قال|قالت|قالوا|يقول|قلت|فقال|يقولون)\\s*:")
    private val CONTINUE = setOf("و", "ثم", "ف", "حتي", "كان", "ان", "ما", "لا", "او", "رضي",
        "صلي", "عز", "ولا", "وما")

    private fun inHonorific(norm: String, pos: Int): Boolean {
        val from = maxOf(0, pos - 30)
        val to = minOf(norm.length, pos + 30)
        for (m in HONORIFIC.findAll(norm.substring(from, to)))
            if (from + m.range.first <= pos && pos < from + m.range.last + 1) return true
        return false
    }

    private fun narrationEnd(norm: String, from: Int, limit: Int): Int {
        var i = from
        while (i < limit) {
            val c = norm[i]
            if (c == '.' || c == '؛') {
                if (inHonorific(norm, i)) { i++; continue }
                var j = i + 1
                while (j < norm.length && norm[j] in " .؛،:\n") j++
                val rest = norm.substring(j, minOf(norm.length, j + 40))
                if (SAY.containsMatchIn(rest) || rest.substringBefore(' ') in CONTINUE) { i = j; continue }
                return i
            }
            i++
        }
        return limit
    }

    /** حرف التشكيل يخصّ الحرف الذي قبله: يُضمّ إلى الآية حتى يقع القوس الخاتم بعده، لا بين الحرف وحركته. */
    private fun isMark(c: Char) = c in '\u0610'..'\u061A' || c in '\u064B'..'\u065F' ||
        c == '\u0670' || c in '\u06D6'..'\u06ED'

    /** نهاية الآية بعد ما يلي آخر حرفها من حركات، فتُغلق بعدها. */
    /** علامة اقتباس طبعها الكتاب: قوس أو هلال أو معكوسهما، أو قوس مرجع. */
    private fun isQuoteMark(c: Char) = c == '{' || c == '}' || c == '(' || c == ')' || c == '[' || c == ']'

    /** ما يُرسم من الآية لا يحمل علامات الكتاب: تُرسم بأقواسها المزخرفة وحدها. تُنزع العلامات من
     *  طرفي المدى فقط، فما في داخل الآية يبقى - لسان يطبع «قال (الملا) الذين استكبروا (من قومه)»
     *  والقوسان هناك من نصّه لا من الاقتباس. */
    private fun trimQuoteMarks(text: CharSequence, from: Int, to: Int): IntRange {
        var a = from
        var b = to
        while (a < b && (isQuoteMark(text[a]) || text[a].isWhitespace())) a++
        while (b > a && (isQuoteMark(text[b - 1]) || text[b - 1].isWhitespace())) b--
        return a until b
    }

    /** النصّ المعروض لآية: بلا علامات الاقتباس في طرفيه. */
    private fun withoutQuoteMarks(s: String): String {
        val r = trimQuoteMarks(s, 0, s.length)
        return s.substring(r.first, r.last + 1)
    }

    private fun overMarks(text: CharSequence, to: Int): Int {
        var e = to - 1
        while (e + 1 < text.length && isMark(text[e + 1])) e++
        return e + 1
    }

    /** الآية لا تُرفع من السطر: تُدمج مع ما حولها في فقرة واحدة وتُوسم في موضعها، وعدّة آيات في فقرة
     *  واحدة تُوسم كلٌّ على حدة. بطاقات الحديث والمثل والشعر تبقى كما هي. */
    private fun inlineAyat(blocks: List<Block>, body: String? = null): List<Block> {
        if (blocks.none { it.kind == Kind.QURAN }) return blocks
        val out = ArrayList<Block>(blocks.size)
        var group = ArrayList<Block>()
        // الفقرة تُبنى من شريحة المتن نفسها حين عُرف موضع أطرافها، فيبقى نصّها موجوداً في المتن حرفياً
        // وتُعلَّق عليه وسوم الأعلام؛ وإلا عاد البناء القديم بلصق النصوص
        fun flush() {
            if (group.isEmpty()) return
            // أطراف الشريحة: أول قطعة لها موضع في المتن وآخرها، والفراغات التي لا نصّ لها تُتجاوز
            val first = group.firstOrNull { it.srcStart >= 0 && it.text.isNotEmpty() }
            val last = group.lastOrNull { it.srcStart >= 0 && it.text.isNotEmpty() }
            if (body != null && first != null && last != null && last.srcEnd > first.srcStart &&
                // كل قطعة لها موضع في المتن: قطعة بلا موضع (نصّها غير موجود حرفياً) لا تدخل الشريحة،
                // فكانت تختفي من الصفحة هي وما بينها. فإن غاب موضع واحدة بُني النصّ بالضمّ لا بالشريحة
                group.all { it.srcStart >= 0 && it.srcStart >= first.srcStart && it.srcEnd <= last.srcEnd }) {
                // شريحة المتن تبدأ من أول قطعة لها موضع، ووسمُ البطاقة («وفي التنزيل العزيز») يقع
                // قبلها فيسقط من الشريحة. فإن كان للقطعة الأولى وسمٌ يبدأ الشريحة من موضعه
                var sliceFrom = first.srcStart
                if (first.label.isNotEmpty()) {
                    val lp = body.lastIndexOf(first.label, first.srcStart)
                    if (lp >= 0 && first.srcStart - lp <= 60) sliceFrom = lp
                }
                val sliceText = body.substring(sliceFrom, last.srcEnd)
                val ranges = ArrayList<IntRange>()
                // موضع الآية يُقرأ من الشريحة نفسها، فلو خالف موضعُ القطعة نصَّها عُوّض بالبحث فيه
                for (g in group) if (g.kind == Kind.QURAN) {
                    var p = if (g.srcStart >= 0) g.srcStart - sliceFrom else -1
                    if (p < 0 || p + g.text.length > sliceText.length ||
                        sliceText.substring(p, p + g.text.length) != g.text) p = sliceText.indexOf(g.text)
                    if (p >= 0 && p + g.text.length <= sliceText.length)
                        ranges.add(trimQuoteMarks(sliceText, p, overMarks(sliceText, p + g.text.length)))
                }
                out.add(Block(Kind.PROSE, text = sliceText, ayahs = ranges,
                    srcStart = sliceFrom, srcEnd = last.srcEnd))
            } else {
                val s = StringBuilder()
                val ranges = ArrayList<IntRange>()
                for (g in group) {
                    when (g.kind) {
                        Kind.QURAN -> {
                            if (s.isNotEmpty() && !s.endsWith(" ")) s.append(' ')
                            if (g.label.isNotEmpty()) s.append(g.label).append(": ")
                            val start = s.length
                            s.append(g.text)
                            ranges.add(start until overMarks(s, s.length))
                        }
                        else -> {
                            if (s.isNotEmpty() && !s.endsWith(" ") && g.text.isNotEmpty()) s.append(' ')
                            s.append(g.text)
                        }
                    }
                }
                if (s.isNotEmpty()) out.add(Block(Kind.PROSE, text = s.toString(), ayahs = ranges))
            }
            group = ArrayList()
        }
        for (b in blocks) {
            when (b.kind) {
                Kind.PROSE, Kind.QURAN -> group.add(b)
                else -> { flush(); out.add(b) }
            }
        }
        flush()
        return out
    }

    /** يضع كل فقرة في متن المادة: موضعها الحقيقي إن وُجد نصّها فيه، وإلا -1. */
    private fun place(blocks: List<Block>, body: String): List<Block> {
        var cursor = 0
        return blocks.map { b ->
            if (b.kind == Kind.POETRY || b.text.isEmpty()) b else {
                val p = body.indexOf(b.text, cursor)
                if (p < 0) b else { cursor = p + b.text.length; b.copy(srcStart = p, srcEnd = p + b.text.length) }
            }
        }
    }

    /** A run of prose lines split into prose and the citations found in it. */
    private fun scanText(text: String, verified: Map<String, Set<String>>?): List<Block> {
        val (norm, map) = Normalizer.normWithMap(text)
        val notes = noteRanges(text)
        val hits = ArrayList<Triple<Int, Int, Kind>>()
        for (m in QURAN.findAll(norm)) if (!inNote(notes, map[m.range.first]) && wordStart(norm, m.range.first)) hits.add(Triple(m.range.first, m.range.last + 1, Kind.QURAN))
        // وفيه opens a quote as often as وفي التنزيل does. It is only a candidate: the entry's verified
        // index still decides whether anything is drawn.
        if (verified != null) {
            for (m in WEAK_QURAN.findAll(norm)) if (!inNote(notes, map[m.range.first]) && wordStart(norm, m.range.first)) hits.add(Triple(m.range.first, m.range.last + 1, Kind.QURAN))
        }
        for (m in HADITH.findAll(norm)) if (!inNote(notes, map[m.range.first]) && wordStart(norm, m.range.first)) hits.add(Triple(m.range.first, m.range.last + 1, Kind.HADITH))
        // a proverb has no corpus behind it, so it is prose for good once the build gates the page
        if (verified == null) {
            for (m in PROVERB.findAll(norm)) if (!inNote(notes, map[m.range.first]) && wordStart(norm, m.range.first)) hits.add(Triple(m.range.first, m.range.last + 1, Kind.PROVERB))
        }
        if (hits.isEmpty()) return listOf(Block(Kind.PROSE, text = text))
        hits.sortBy { it.first }
        val out = ArrayList<Block>()
        var cursor = 0
        // one opener covers a run: a verse that follows a verified verse with nothing but verse
        // between them belongs to the same quotation, so only the first card carries the label
        var inRun = false
        for (i in hits.indices) {
            val (hs, he, kind) = hits[i]
            if (hs < cursor) continue
            // the next opener is a hard wall: a quote never runs past the next citation
            val nextStart = if (i + 1 < hits.size) hits[i + 1].first else norm.length
            var stop = if (kind == Kind.HADITH) narrationEnd(norm, he, nextStart)
                       else firstStop(norm, he, nextStart, stopsAfter(norm, he))
            if (stop <= he) continue
            var quote = clean(slice(text, map, he, stop))
            if (verified != null) {
                // only what the build verified may be tagged, and only as far as it verified: the
                // rest of the span is the book's own commentary and stays on the page as prose
                val row = longestVerified(quote, verified[kind.name]) ?: continue
                // a run of verses runs past the first stop mark, so the limit opens up for it
                val limit = if (row.length > key(quote).length) minOf(norm.length, stop + 240) else stop
                stop = wordEnd(norm, he, row.count { it == ' ' } + 1, limit)
                quote = clean(slice(text, map, he, stop))
            }
            if (quote.isEmpty()) continue
            if (hs > cursor) {
                val before = slice(text, map, cursor, hs)
                if (before.isNotBlank()) {
                    out.add(Block(Kind.PROSE, text = before))
                    inRun = false       // prose between two verses ends the run
                }
            }
            val opener = clean(slice(text, map, hs, he))
            // في التتابع لا يحمل الوسم إلا البطاقة الأولى، ولكن كلمات الفاتحة كلام الكتاب: تبقى على
            // الصفحة نثراً قبل بطاقتها، فلا تسقط «وفي التنزيل العزيز» بين آيتين
            if (inRun && opener.isNotEmpty()) out.add(Block(Kind.PROSE, text = opener))
            val label = if (inRun) "" else opener
            out.add(Block(kind, text = if (kind == Kind.QURAN) withoutQuoteMarks(quote) else quote, label = label))
            cursor = stop
            inRun = true
        }
        if (cursor < norm.length) {
            val rest = slice(text, map, cursor, norm.length).trimStart(' ', '\n', '؛', '.', '،', ':')
            if (rest.isNotBlank()) out.add(Block(Kind.PROSE, text = rest))
        }
        return out
    }

    /**
     * [verified] is this entry's build-time index: the only spans the build could match against a real
     * corpus, letters only. With an index given, a candidate outside it gets no card and its words stay
     * prose, and poetry cards stay off until the diwans are indexed. Null keeps every kind, for the
     * tests that pin the boundary rules.
     */
    /** سطر لا يحمل إلا النقط فاصلٌ بين الشطرين، لا سطراً من النثر: يُضمّ إلى السطر قبله وبعده في
     *  سطر واحد كما لو طُبع الفاصل بينهما. ولا يُضمّ إلا إذا طابق الشطران صفاً في المعجم، فما لا
     *  يُطابق يبقى على سطوره كما طبعه الكتاب. */
    private fun joinLoneDots(lines: List<String>, verified: Map<String, Set<String>>?): List<String> {
        val rows = verified?.get("POETRY") ?: return lines
        if (rows.isEmpty()) return lines
        val out = ArrayList<String>(lines.size)
        var i = 0
        while (i < lines.size) {
            val l = lines[i]
            if (l.isNotEmpty() && DOTS_ONLY.matches(l) && out.isNotEmpty() && i + 1 < lines.size) {
                val prev = out[out.size - 1]
                val next = lines[i + 1]
                if (prev.isNotBlank() && next.isNotBlank() &&
                    poetryMatch(Verse(clean(prev), clean(next)), rows) != null) {
                    out[out.size - 1] = prev + " ... " + next
                    i += 2
                    continue
                }
            }
            out.add(l)
            i++
        }
        return out
    }

    fun parseBody(
        body: String,
        verified: Map<String, Set<String>>? = null,
        origins: Map<String, String>? = null,
    ): List<Block> {
        val rawLines = joinLoneDots(body.split('\n').map { it.trim() }, verified)
        // حاشية المحقّق تُلصق بآخر السطر («[[. في الصفحة السابقة: ...») فتُطيل الشطر وتمنع مطابقته.
        // تُقطع هنا للتحليل، وتُعاد إلى الصفحة نثراً بعد البطاقة، فلا يضيع من الكتاب شيء.
        val lines = rawLines.map { if (it.contains("[[")) it.substringBefore("[[").trim() else it }
        val notes = rawLines.map { if (it.contains("[[")) "[[" + it.substringAfter("[[") else "" }
        val out = ArrayList<Block>()
        // أنصاف الأبيات الموقوفة: سطرٌ مطبوع يساوي أحدها بعينه يرسم بطاقة، بالشهادة لا بالشكل
        val halves = if (verified == null) emptySet() else markedHalves(verified["POETRY"] ?: emptySet())
        fun verseLine(l: String): Boolean = isVerse(l) || bareHalf(l, halves)
        var poet = ""
        var run = ArrayList<String>()
        fun flush() {
            if (run.isEmpty()) return
            out.addAll(scanText(run.joinToString("\n"), verified))
            run = ArrayList()
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            // سطرٌ لا يحمل إلا حاشية المحقّق: نصّه يُقطع للتحليل فيبقى فارغاً. والحاشية من الكتاب،
            // فتُعاد إلى الصفحة نثراً في موضعها، وإلا سقط ما بين البطاقة والتي بعدها
            if (line.isEmpty()) { if (notes[i].isNotEmpty()) { run.add(notes[i]); flush() }; i++; continue }
            if ((verified == null || verified.containsKey("POETRY")) && verseLine(line)) {
                flush()
                val verses = ArrayList<Verse>()
                val rest = StringBuilder()
                var cardPoet = ""
                var cardOrigin = ""
                // بيتٌ رسمه الشكل لا الشهادة: البطاقة تُرسم، والشاعر يبقى فارغاً
                var unverified = false
                fun closeCard() {
                    if (verses.isEmpty()) return
                    val name = if (unverified) "" else cardPoet.ifEmpty { poet.ifEmpty { "شاعر مجهول" } }
                    out.add(Block(Kind.POETRY, verses = ArrayList(verses), poet = name, origin = cardOrigin))
                    verses.clear()
                    cardPoet = ""
                    cardOrigin = ""
                    unverified = false
                    // commentary that shared the verse's line is still the page's text, and may itself
                    // open a citation (وفي الحديث ...), so it goes back through the scanner
                    if (rest.isNotBlank()) { out.addAll(scanText(rest.toString(), verified)); rest.clear() }
                }
                while (i < lines.size && verseLine(lines[i])) {
                    // two verses only share a card when nothing but the verse sits between them
                    if (verses.isNotEmpty() && rest.isNotBlank()) closeCard()
                    val (v, tail, ajuzFull) = verseOf(lines[i])
                    val note = notes[i]
                    // a verse the build could not match in a diwan gets no card, unless the printed
                    // shape itself is a bayt: then it draws, with no poet and no origin, claiming nothing
                    val hit = if (verified == null) null else poetryMatch(v, verified["POETRY"] ?: emptySet(), origins, ajuzFull)
                    // نصف بيتٍ موقوف مطبوع وحده: البطاقة تشهد عليها الحزمة، فتُرسم بشطره وحده
                    if (verified != null && hit == null && !ELLIPSIS.containsMatchIn(lines[i]) &&
                        bareHalf(lines[i], halves)) {
                        if (verses.isNotEmpty() && rest.isNotBlank()) closeCard()
                        verses.add(Verse(clean(lines[i]), ""))
                        if (verses.size == 1 && i > 0) poetOf(lines[i - 1])?.let { cardPoet = it; poet = it }
                        if (note.isNotEmpty()) { if (rest.isNotEmpty()) rest.append(' '); rest.append(note) }
                        i++
                        continue
                    }
                    if (verified != null && hit == null) {
                        if (!printedBayt(lines[i])) {
                            // بلا بطاقة: السطر كما طبعه الكتاب، بحاشيته. ويُثبَّت في موضعه: البطاقة
                            // التي قبله تُغلق وتُكتب أولاً، ثم يُكتب هو، فلا يتقدّم عليه ما بعده
                            if (verses.isNotEmpty()) closeCard()
                            run.add(rawLines[i])
                            flush()
                            i++
                            continue
                        }
                        if (verses.isNotEmpty() && rest.isNotBlank()) closeCard()
                        val pm = ELLIPSIS.find(lines[i])
                        val sadrRaw = if (pm == null) lines[i] else lines[i].substring(0, pm.range.first)
                        val ajuzRaw = if (pm == null) "" else cutFormula(lines[i].substring(pm.range.last + 1))
                        verses.add(Verse(clean(sadrRaw), clean(ajuzRaw)))
                        unverified = true
                        // the formula that followed the verse stays prose on the same line
                        val after = if (pm == null) "" else lines[i].substring(pm.range.last + 1)
                        val formula = after.substring(cutFormula(after).length).trim()
                        if (formula.isNotEmpty()) { if (rest.isNotEmpty()) rest.append(' '); rest.append(formula) }
                        // حاشية المحقّق التي لُصقت بالبيت تُعاد إلى الصفحة بعده، فلا يضيع من الكتاب شيء
                        if (note.isNotEmpty()) { if (rest.isNotEmpty()) rest.append(' '); rest.append(note) }
                        i++
                        continue
                    }
                    val shown = if (hit != null) Verse(hit.sadr, hit.ajuz) else v
                    // the words the card does not hold are the book's prose and stay on the page in
                    // their place: before the card, or after it
                    if (hit != null && hit.before.isNotBlank()) {
                        if (verses.isNotEmpty()) closeCard()
                        run.add(hit.before)
                        flush()
                    }
                    if (verses.isEmpty() && i > 0) poetOf(lines[i - 1])?.let { cardPoet = it; poet = it }
                    if (cardOrigin.isEmpty() && !hit?.origin.isNullOrEmpty()) cardOrigin = hit!!.origin
                    verses.add(shown)
                    val cardText = (shown.sadr + " " + shown.ajuz).trim()
                    val afterCard = hit?.after ?: ""
                    val printedTail = withoutCovered(cardText, tail)
                    // what the pack's row carries past the verse and what the page prints past it are
                    // often the same words: the print ran on with the row's own text, so writing both
                    // prints it twice. When one starts with the other, the longer one is the page's.
                    val tailAll = when {
                        afterCard.isBlank() -> printedTail
                        printedTail.isBlank() -> afterCard
                        printedTail.startsWith(afterCard) -> printedTail
                        afterCard.startsWith(printedTail) -> afterCard
                        else -> seamJoin(afterCard, printedTail)
                    }
                    if (tailAll.isNotBlank()) { if (rest.isNotEmpty()) rest.append(' '); rest.append(tailAll) }
                    // the editor's note is printed at the end of the line, so it goes after the words
                    // the page puts before it: written first it moved «إلى أبي طلحة» behind «قوله …»
                    if (note.isNotEmpty()) { if (rest.isNotEmpty()) rest.append(' '); rest.append(note) }
                    i++
                }
                closeCard()
                continue
            }
            run.add(rawLines[i])          // سطر ليس شعراً: يبقى كما طبع، بحاشية محقّقه إن كانت
            i++
        }
        flush()
        // a verified ayah with no opener of its own - the second verse of a passage - is still a verse
        val verses = verified?.get("QURAN") ?: emptySet()
        // promoteVerses يرفع آيةً وقعت في النثر إلى بطاقة، والآية لا تكون بطاقة: يُعاد الدمج بعدها
        return inlineAyat(place(if (verses.isEmpty()) out else promoteVerses(out, verses), body), body)
    }
}

/** Small opener that sits above a citation card, as in the model he sent. */
@Composable
private fun CiteLabel(label: String, color: Color) {
    if (label.isEmpty()) return
    Text(
        label, fontFamily = NaskhFamily, fontSize = 12.sp, color = color,
        textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 6.dp),
    )
}

/** Quranic shāhid: cream card, gold bar down its right edge, the words between ﴿ ﴾ in the mushaf face. */
@Composable
fun QuranBlock(text: AnnotatedString, label: String, size: TextUnit, lineHeight: TextUnit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Column(Modifier.fillMaxWidth()) {
        CiteLabel(label, if (dark) Color(0xFFD8B979) else Color(0xFF9A7B3F))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (dark) Color(0xFF231E15) else Color(0xFFF8EFDD),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth().testTag("cite_quran"),
        ) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(6.dp).fillMaxHeight().background(if (dark) Color(0xFFD8B979) else Color(0xFFC9A227)))
                Box(Modifier.weight(1f).padding(horizontal = 18.dp, vertical = 18.dp)) {
                    Text(
                        "\uFD3F " + text.text + " \uFD3E",
                        fontFamily = QuranFamily, fontSize = (size.value * 1.20f).sp,
                        lineHeight = (size.value * 1.20f * QuranLineBox).sp, textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Prophetic shāhid: the same card shape in pale emerald with a deep emerald edge bar and a حديث badge. */
@Composable
fun HadithBlock(text: AnnotatedString, label: String, fam: FontFamily, size: TextUnit, lineHeight: TextUnit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bg = if (dark) Color(0xFF1A2620) else Color(0xFFEDF2EF)
    val bar = if (dark) Color(0xFF7FC0A0) else Color(0xFF1F5B41)
    val ink = if (dark) Color(0xFF9FD3B4) else Color(0xFF1F5B41)
    Column(Modifier.fillMaxWidth()) {
        CiteLabel(label, ink)
        Surface(
            shape = RoundedCornerShape(20.dp), color = bg, shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth().testTag("cite_hadith"),
        ) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(6.dp).fillMaxHeight().background(bar))
                Column(Modifier.weight(1f).padding(horizontal = 18.dp, vertical = 16.dp)) {
                    // No type badge: the emerald edge bar alone marks this as the hadith, so the card
                    // carries only the bar, the ground and the words in guillemets.
                    Text(
                        "\u00AB " + text.text + " \u00BB",
                        fontFamily = fam, fontSize = size, lineHeight = lineHeight,
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Poetic shāhid: the same card, صدر and عجز side by side. */
private const val SHOW_POET = false

@Composable
fun PoetryBlock(block: Citations.Block, fam: FontFamily, size: TextUnit, lineHeight: TextUnit, terms: List<String>, hl: Color) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val measurer = rememberTextMeasurer()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (dark) Color(0xFF1E2320) else Color(0xFFF3F1EA),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().testTag("cite_poetry"),
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            val gapPx = with(LocalDensity.current) { 28.dp.toPx() }
            val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
            Column {
                // البطاقة بيتٌ لا غير: لا سطر حامل فوقه. العبارة التي حملت البيت («قول الراجز»،
                // «أنشده الفرّاء»...) تبقى في المتن حيث طبعها الكتاب، ولا تنتقل إلى البطاقة.
                block.verses.forEachIndexed { i, v ->
                    if (i > 0) Spacer(Modifier.height(10.dp))
                    // A bayt is one line of print: the صدر to the right and the عجز to the left of it,
                    // on the same line, whenever the pair fits the card. Only a pair that does not fit
                    // drops to two lines, صدر right-aligned then عجز left-aligned.
                    val fits = remember(v.sadr, v.ajuz, size, lineHeight, fam, widthPx) {
                        val st = TextStyle(fontFamily = fam, fontSize = size, lineHeight = lineHeight)
                        measurer.measure(AnnotatedString(v.sadr), st).size.width +
                            measurer.measure(AnnotatedString(v.ajuz), st).size.width + gapPx <= widthPx
                    }
                    if (fits) {
                        Row(
                            Modifier.fillMaxWidth().testTag("poetry_line"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (rtl) {
                                Text(
                                    highlight(v.sadr, terms, hl), fontFamily = fam, fontSize = size,
                                    lineHeight = lineHeight, maxLines = 1, softWrap = false,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    highlight(v.ajuz, terms, hl), fontFamily = fam, fontSize = size,
                                    lineHeight = lineHeight, maxLines = 1, softWrap = false,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            } else {
                                Text(
                                    highlight(v.ajuz, terms, hl), fontFamily = fam, fontSize = size,
                                    lineHeight = lineHeight, maxLines = 1, softWrap = false,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    highlight(v.sadr, terms, hl), fontFamily = fam, fontSize = size,
                                    lineHeight = lineHeight, maxLines = 1, softWrap = false,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth().testTag("poetry_stack")) {
                            Text(
                                highlight(v.sadr, terms, hl), fontFamily = fam, fontSize = size, lineHeight = lineHeight,
                                textAlign = TextAlign.Start, color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                highlight(v.ajuz, terms, hl), fontFamily = fam, fontSize = size, lineHeight = lineHeight,
                                textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                // His word for now: the poet's name stays off the card. The data is still in the pack
                // and still read into Block.poet, so putting the label back is this one switch.
                if (SHOW_POET) Text(
                    block.poet, fontFamily = NaskhFamily, fontSize = 12.sp,
                    color = if (dark) Color(0xFFD8B979) else Color(0xFF9A7B3F),
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Proverbial shāhid: the same card, uncoloured, with a مثل mark. */
@Composable
fun ProverbBlock(text: AnnotatedString, label: String, fam: FontFamily, size: TextUnit, lineHeight: TextUnit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Column(Modifier.fillMaxWidth()) {
        CiteLabel(label, if (dark) Color(0xFFD8B979) else Color(0xFF9A7B3F))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (dark) Color(0xFF1B201D) else Color(0xFFF7F5EF),
            border = BorderStroke(1.dp, Gold.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth().testTag("cite_proverb"),
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text("مثل", fontFamily = NaskhFamily, fontSize = 11.sp, color = if (dark) Color(0xFFD8B979) else Color(0xFF9A7B3F))
                Spacer(Modifier.height(6.dp))
                Text(
                    text, fontFamily = fam, fontSize = size, lineHeight = lineHeight,
                    textAlign = TextAlign.Justify, color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
