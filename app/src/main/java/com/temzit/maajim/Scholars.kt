package com.temzit.maajim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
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

    /** Every name the book hands a report to, whether or not he confirmed it. A quotation still ends
     *  at an attribution even when the name itself stays plain on the page, so the citation stop rule
     *  reads this list and not the one we are allowed to mark. */
    val attributionNames = listOf(
        "الازهري", "ابو اسحاق", "ابو اسحق", "الفراء", "سيبويه", "سيبوبه", "الزجاج", "ابن بري",
        "اللحياني", "ابن سيده", "ابن الاعرابي", "ابو حنيفه", "الاصمعي", "الاصعمي", "ابو زيد",
        "الجوهري", "ابو منصور", "ابن الاثير", "المبرد", "ابن بزرج", "ابو الهيثم", "ابو عبيده",
        "ابو العباس", "ابو عبيد", "ابن شميل", "ابن دريد", "ابن جني", "ابن السكيت", "الكسائي",
        "ابن كيسان", "الاخفش", "السيرافي", "الفارسي", "ابو عمرو", "ابن قتيبه", "الخطابي", "الحربي",
        "عطاء", "كثير", "الحسن", "الليث", "ثعلب", "كراع", "شمر", "الخليل", "النضر", "يعقوب",
        "ابو بكر", "ابو سعيد",
    )

    // The fifteen names he confirmed against معجم المؤلفين. Nothing else is marked: the other
    // thirty-four he left blank, and his silence is the answer. Every one of these is also an
    // ordinary Arabic word or a name shared by several men, so the position rule still decides
    // each occurrence.
    val everywhere = emptyList<String>()

    val attributionOnly = listOf(
        "ابو حنيفه", "الاصمعي", "الاصعمي", "ابو زيد", "ابن السكيت", "الاخفش", "السيرافي",
        "الخطابي", "الحربي", "ثعلب", "شمر", "اللحياني", "ابن شميل", "ابن كيسان", "كراع",
    )

    /** What hands a report to a man, so a name right after it is a name. */
    private val reports = setOf(
        "قال", "وقال", "قاله", "وقاله", "عن", "وعن", "روي", "وروي", "روى", "وروى", "رواه", "ورواه",
        "يروي", "حدث", "حدثنا", "وحدثنا", "اخبر", "اخبرنا", "ذكر", "وذكر", "ذكره", "وذكره", "حكي",
        "وحكي", "حكاه", "وحكاه", "سمع", "سمعت", "نقل", "حدثني", "اخبرني", "صحف", "وصحف", "فسر",
        "وفسر", "جعله", "اختيار", "واختيار", "اختار", "واختار", "غير", "وغير", "خالفه", "وافقه",
        "تابعه", "زاد", "وزاد", "اسقط", "انشد", "وانشد", "مثل", "ومثل", "قرا", "وقرا", "قالوا", "يقول",
    )

    /** Verbs whose subject is the man: "حمل الخليل الواحد"، "أنكر أبو سعيد"، "أقرأه أبو سعيد".
     *  His ruling on the review sheet marked these as names: the evidence sits after the name. */
    private val subjects = setOf(
        "حمل", "وحمل", "انكر", "وانكر", "اقرا", "اقراه", "واستعاره", "استعار", "استعاره", "ذهب",
        "وذهب", "انطلق", "فانطلق", "امر", "امره", "راي", "وراي", "يفيد", "تفيد", "كان", "فان",
        "وكان", "وهم", "توهم", "راه", "وراه", "ابي", "وابي",
    )

    /** Prepositions: a word after one of these is being talked about, not quoted from. */
    private val preps = setOf(
        "من", "ب", "ل", "في", "علي", "الي", "مع", "عند", "بعد", "قبل", "كل", "هذا", "ذلك", "اي",
        "لولا", "يصير", "اليه", "فيه", "منه", "به", "له",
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

    private fun words(s: String): List<String> =
        s.split(' ', '\n', '\t').map { w -> w.filter { it in '\u0621'..'\u064A' } }.filter { it.isNotEmpty() }

    /** The word that owns the colon right before the name, when there is one: «ويقال: شمر عن ساقه». */
    private fun colonGovernor(norm: String, start: Int): String {
        var j = start - 1
        while (j >= 0 && norm[j] == ' ') j--
        if (j < 0 || norm[j] != ':') return ""
        var k = j - 1
        while (k >= 0 && norm[k] == ' ') k--
        var m = k
        while (m >= 0 && norm[m] in '\u0621'..'\u064A') m--
        return norm.substring(m + 1, k + 1)
    }

    /** Is this occurrence the man or the ordinary word? The sheet he ruled on set the shape: a name
     *  stands where the book hands a report to it, or where it is the subject of a reporting verb;
     *  the same string after a preposition is the common noun. A doubtful occurrence stays plain. */
    private fun attributed(norm: String, start: Int, end: Int): Boolean {
        val before = words(norm.substring(0, start))
        val after = words(if (end < norm.length) norm.substring(end) else "")
        val prev = before.lastOrNull() ?: ""
        val nxt = after.firstOrNull() ?: ""
        if (start == 0) return false    // the head of the entry is the lemma, the word itself
        // «ويقال: شمر عن ساقه» is the book showing how the word is used, not citing the man
        val gov = colonGovernor(norm, start).removePrefix("و")
        if (gov in setOf("يقال", "يقول", "قالوا")) return false
        if (nxt == "بن" || nxt == "ابن") return true
        if (prev in reports) return true
        if (prev in subjects) return true
        if (nxt in subjects || nxt in reports) return true
        // "عطاء: كذا" - the book names the man, then gives his words
        val afterChar = if (end < norm.length) norm[end] else ' '
        if (afterChar == ':') return true
        if (prev in preps) return false
        return false
    }

    /** Ranges of scholar names, as indices into the original string.
     *
     *  [decided] is the pack's own answer: name -> the ordinals of its occurrences that the build
     *  found to be the man. When the pack carries it, it is the only authority, because the same
     *  decision has to come out the same on every phone. A pack built before the scholar index has
     *  no table, and then the word lists and the attribution rule still run. */
    fun spans(text: String, decided: Map<String, Set<Int>>? = null): List<IntRange> {
        val (norm, map) = Normalizer.normWithMap(text)
        if (norm.isEmpty()) return emptyList()
        val notes = noteRanges(text)
        val out = ArrayList<IntRange>()
        val plan: List<Triple<String, Set<Int>?, Boolean>> =
            if (decided != null) decided.map { Triple(it.key, it.value, false) }
            else everywhere.map { Triple(it, null, false) } + attributionOnly.map { Triple(it, null, true) }
        for ((name, ords, onlyAttributed) in plan) {
            val rx = Regex("(?<![\\u0621-\\u064A])" + Regex.escape(name) + "(?![\\u0621-\\u064A])")
            var ord = 0
            for (m in rx.findAll(norm)) {
                val thisOrd = ord++
                if (ords != null && thisOrd !in ords) continue
                if (ords == null && onlyAttributed && !attributed(norm, m.range.first, m.range.last + 1)) continue
                val st = map[m.range.first]
                val en = map[m.range.last] + 1
                if (inNote(notes, st)) continue
                if (st < en && en <= text.length) out.add(st..(en - 1))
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
/**
 * The two ornate Quranic brackets, in the order the app's Quran card already uses: the bidi mirroring
 * of an RTL paragraph puts the opening bracket at the ayah's right end and the closing one at its left.
 */
private const val OPEN_AYAH = "\uFD3F"
private const val CLOSE_AYAH = "\uFD3E"

/** The band behind a marked ayah. The brackets and the mushaf face do not depend on it. */
private var AyahBand = true

@Composable
fun ScholarText(
    text: String,
    spans: List<IntRange>? = null,
    /** مواضع الآيات في هذه الفقرة: تُوسم في السطر نفسه بخلفية خفيفة، لكل آية وسمها. */
    ayahs: List<IntRange> = emptyList(),
    terms: List<String>,
    hl: Color,
    headword: String?,
    leadColor: Color,
    fam: FontFamily,
    size: TextUnit,
    lineHeight: TextUnit,
    tag: String? = null,
    /** التصفح المستمر: الكلمة الأولى (المادة) تُفتح بلمسة، وما عداها يمرّ إلى الصفحة. */
    headwordClick: (() -> Unit)? = null,
) {
    // the caller resolves the names against the whole entry, because the pack's answer is per entry
    // while this draws one paragraph of it; a paragraph with nothing in it gets no work at all
    val marks = remember(text, spans) { spans ?: Scholars.spans(text) }
    // اللون يُقرأ خارج remember: MaterialTheme لا يُنادى من داخل تعبير غير @Composable
    val ayahBg = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)
    // الآيات في هذه الفقرة، مرتّبة ولا متداخلة: الوسم يُوضع على موضعها في السطر نفسه
    val ayat = remember(text, ayahs) {
        ayahs.filter { it.first >= 0 && it.last >= it.first && it.last < text.length }.sortedBy { it.first }
    }
    // القوسان يُدخلان حرفين في السطر، فما بعدهما يزحف موضعين؛ هذا يحوّل موضعًا في المتن إلى موضعه
    // في السطر المرسوم، لتعمل الخطوط الذهبية تحت أسماء الأعلام في مكانها
    // علامات الاقتباس التي طبعها الكتاب ملاصقةً للآية - «{ }» و«( )» ومعكوسهما - لا تُرسم: الآية
    // تُرسم بقوسيها المزخرفين وحدهما. تُحذف من النص المرسوم، وتُحسب في المواضع حتى لا تنزاح الخطوط.
    val drop = remember(text, ayat) {
        val d = HashSet<Int>()
        for (a in ayat) {
            // العلامة قد تفصلها عن الآية مسافةٌ: «وفي التنزيل) والحبُّ…» - تُنزع العلامة وتبقى المسافة
            var i = a.first - 1
            while (i >= 0 && (Citations.isQuoteMark(text[i]) || text[i] == ' ')) {
                if (Citations.isQuoteMark(text[i])) d.add(i)
                i--
            }
            var j = a.last + 1
            while (j < text.length && (Citations.isQuoteMark(text[j]) || text[j] == ' ')) {
                if (Citations.isQuoteMark(text[j])) d.add(j)
                j++
            }
        }
        d
    }
    // كم علامةً محذوفةً قبل كل موضع: يلزم لتحويل موضعٍ في المتن إلى موضعه في السطر المرسوم
    val droppedBefore = remember(text, drop) {
        val arr = IntArray(text.length + 1)
        var c = 0
        for (k in text.indices) { arr[k] = c; if (k in drop) c++ }
        arr[text.length] = c
        arr
    }
    fun laid(i: Int): Int {
        val k = i.coerceIn(0, text.length)
        var s = -droppedBefore[k]
        for (a in ayat) {
            if (a.last < k) s += 2 else if (a.first < k) s += 1
        }
        return k + s
    }
    val ann = remember(text, terms, headword, ayat, ayahBg) {
        val base = highlight(text, terms, hl)
        val withHead = if (headword != null) leadHeadword(text, headword, base, leadColor) else base
        buildAnnotatedString {
            // الآية تبقى في السطر بين قوسين مزخرفين وبخط المصحف، لا ببطاقة تُخرجها من الفقرة.
            // الترتيب المنطقي هو ترتيب المصحف: القوس الفاتح أولًا ثم الآية ثم القوس الخاتم،
            // والاتجاه RTL يضعهما في طرفي الآية، وإن امتدت الآية سطرين فتحا وأغلقا في طرفيها.
            // يُلحق المدى محذوفًا لعلاماته، فلا يظهر في السطر إلا ما طبعه الكتاب من كلام
            fun emitRange(from: Int, to: Int) {
                var seg = from
                var k = from
                while (k < to) {
                    if (k in drop) {
                        if (k > seg) append(withHead.subSequence(seg, k))
                        seg = k + 1
                    }
                    k++
                }
                if (to > seg) append(withHead.subSequence(seg, to))
            }
            var at = 0
            for (a in ayat) {
                if (a.first < at) continue
                emitRange(at, a.first)
                withStyle(SpanStyle(fontFamily = QuranFamily)) {
                    append(OPEN_AYAH)
                    append(withHead.subSequence(a.first, a.last + 1))
                    append(CLOSE_AYAH)
                }
                at = a.last + 1
            }
            emitRange(at, text.length)
            for (r in marks) {
                addStyle(
                    SpanStyle(color = Gold, fontWeight = FontWeight.Medium),
                    laid(r.first).coerceIn(0, length),
                    laid(r.last + 1).coerceIn(0, length),
                )
            }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Box(Modifier.fillMaxWidth()) {
        // وسم الآية شريط خلف الحروف بزوايا مستديرة قليلًا: يُرسم قبل النص فلا يحجب حرفًا، ولكل
        // سطر شريطه المستقل، فإذا امتدت الآية سطرين استدار طرف كل سطر على حدة
        Canvas(Modifier.matchParentSize()) {
            val lr = layout ?: return@Canvas
            if (!AyahBand) return@Canvas
            val r = 6.dp.toPx()
            // لا زيادة في الطول: الشريط يبدأ عند القوس الفاتح وينتهي عند الخاتم، لا يتجاوزهما
            val padX = 0f
            val padY = 1.5.dp.toPx()
            for (a in ayat) {
                var lineTop = Float.NaN
                var left = 0f; var right = 0f; var bottom = 0f
                fun band() {
                    if (lineTop.isNaN()) return
                    drawRoundRect(
                        ayahBg,
                        topLeft = Offset(left - padX, lineTop - padY),
                        size = androidx.compose.ui.geometry.Size(right - left + padX * 2, bottom - lineTop + padY * 2),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                    )
                }
                // من القوس الفاتح إلى القوس الخاتم: القوسان داخل الشريط، والآية كلها بينهما
                val from = (laid(a.first) - 1).coerceAtLeast(0)
                val to = (laid(a.last) + 1).coerceAtMost(lr.layoutInput.text.length - 1)
                for (i in from..to) {
                    if (i < 0 || i >= lr.layoutInput.text.length) break
                    val b = lr.getBoundingBox(i)
                    if (b.top != lineTop) {
                        band()
                        lineTop = b.top; left = b.left; right = b.right; bottom = b.bottom
                    } else {
                        left = minOf(left, b.left); right = maxOf(right, b.right); bottom = maxOf(bottom, b.bottom)
                    }
                }
                band()
            }
        }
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
            for (r in marks) {
                var lineTop = Float.NaN
                var left = 0f; var right = 0f; var bottom = 0f
                for (i0 in r) {
                    val i = laid(i0)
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
        // المادة تُفتح بلمسة على كلمتها وحدها: الهدف شفاف فوق حروفها، فلا يتغيّر شيء في الرسم، واللمسة
        // المطوّلة عليه لا تفعل شيئاً (وجود onLongPress يمنع أن تُقرأ لمسةً عادية)
        val open = headwordClick
        val hwEnd = remember(text, headword) {
            val nh = Normalizer.norm(headword ?: "")
            val (n, map) = Normalizer.normWithMap(text)
            if (nh.isNotEmpty() && n.startsWith(nh)) map[nh.length - 1] + 1 else {
                // ست وستون مادة لا يبدأ متنها بكلمتها (تبدأ بحاشية أو بجملة): الكلمة الأولى هي مدخلها
                val first = n.indexOfFirst { it in '\u0621'..'\u064A' }
                if (first < 0) 0 else {
                    var e = first
                    while (e + 1 < n.length && n[e + 1] in '\u0621'..'\u064A') e++
                    map[e] + 1
                }
            }
        }
        val lr = layout
        if (open != null && hwEnd > 0 && lr != null) {
            val box = remember(lr, hwEnd) {
                var l = Float.MAX_VALUE; var t = Float.MAX_VALUE
                var rt = -Float.MAX_VALUE; var bt = -Float.MAX_VALUE
                var any = false
                for (i in 0 until hwEnd.coerceAtMost(lr.layoutInput.text.length)) {
                    val bb = lr.getBoundingBox(i)
                    any = true
                    l = minOf(l, bb.left); t = minOf(t, bb.top)
                    rt = maxOf(rt, bb.right); bt = maxOf(bt, bb.bottom)
                }
                if (any) androidx.compose.ui.geometry.Rect(l, t, rt, bt) else null
            }
            if (box != null && box.width > 0f) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                Box(
                    Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(box.left.toInt(), box.top.toInt()) }
                        .size(with(density) { box.width.toDp() }, with(density) { box.height.toDp() })
                        .pointerInput(hwEnd, text) {
                            detectTapGestures(onTap = { open() }, onLongPress = { })
                        }
                        .testTag("headword_open"),
                )
            }
        }
    }
}
