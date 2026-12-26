package com.temzit.maajim

/** Arabic text normalization. Must stay identical to tools/norm.py (checked by NormalizerTest). */
object Normalizer {
    private val AUG = "اويتمنسلهء".toSet()

    private fun isDiac(c: Char) =
        c in '\u0610'..'\u061a' || c in '\u064b'..'\u065f' || c == '\u0670' ||
            c in '\u06d6'..'\u06dc' || c in '\u06df'..'\u06e8' || c in '\u06ea'..'\u06ed' || c == '\u0640'

    private fun mapChar(c: Char): Char = when (c) {
        'أ', 'إ', 'آ', 'ٱ' -> 'ا'
        'ى' -> 'ي'
        'ة' -> 'ه'
        'ؤ' -> 'و'
        'ئ' -> 'ي'
        in '٠'..'٩' -> '0' + (c - '٠')
        in '۰'..'۹' -> '0' + (c - '۰')
        else -> c
    }

    fun plain(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) if (!isDiac(c)) sb.append(c)
        return sb.toString()
    }

    fun norm(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) if (!isDiac(c)) sb.append(mapChar(c))
        return sb.toString()
    }

    /** Normalized text plus, for each normalized index, the index in the original string. */
    fun normWithMap(s: String): Pair<String, IntArray> {
        val sb = StringBuilder(s.length)
        val map = IntArray(s.length)
        for ((i, c) in s.withIndex()) if (!isDiac(c)) { map[sb.length] = i; sb.append(mapChar(c)) }
        return sb.toString() to map
    }

    fun stripAl(w: String) = if (w.startsWith("ال") && w.length >= 4) w.substring(2) else w

    /** The letters a word is recognised by: normalized, the article off, a doubled letter once.
     *  «الأبُّ» and «أبب» are the same word by these letters, and so are «الصِّفْرِدُ» and «صفرد». */
    fun skeleton(w: String): String {
        var t = norm(w).filter { it in '\u0621'..'\u064A' }
        if (t.startsWith("ال") && t.length >= 4) t = t.substring(2)
        val sb = StringBuilder(t.length)
        for (c in t) if (sb.isEmpty() || sb.last() != c) sb.append(c)
        return sb.toString()
    }

    /** Where the headword is written in the opening of an entry, as a character range in [p], or null.
     *  A book may index an entry under the bare root while printing the word in another shape («أبب»
     *  opens «الأبُّ: المَرْعى»، «صفرد» opens «الصِّفْرِدُ: طائِرٌ»، «جعد» opens «شَعْرٌ جَعْدٌ»). The
     *  word is still the word, so it is found by its letters rather than by the order of the line.
     *
     *  Two limits keep it from bolding a word that merely happens to come early: only the first
     *  [WORDS] words of the opening are looked at, and the letters have to agree exactly - no
     *  similarity, no shared root, no threshold. A one-letter skeleton is refused, because that is
     *  a letter, not a word. */
    fun headwordSpan(p: String, headword: String): IntRange? {
        val nh = norm(headword)
        if (nh.isNotEmpty()) {
            val (n, map) = normWithMap(p)
            if (n.startsWith(nh)) return 0..(map[nh.length - 1])
        }
        val target = skeleton(headword)
        if (target.length < 2) return null
        var seen = 0
        for (m in WORD.findAll(p)) {
            if (seen++ >= WORDS) break
            if (skeleton(m.value) == target) return m.range
            // الكلمة قد تُطبع مشتقّةً من المادة: «الرَوْضَةُ» عن «روض»، «المِشْوَذُ» عن «شوذ». تُقبل
            // إذا كان جذعُها - بعد «ال» ونزع حروف الزيادة من طرفيه - هو المادة نفسها بلا حرف مقحم.
            if (norm(m.value).startsWith("ال") && stemIsHeadword(m.value, target)) return m.range
        }
        return null
    }

    /** حروف تُزاد في أول الكلمة وآخرها: ا و ي ت س ن م في الأول، ومثلها مع الهاء والتاء المربوطة في الآخر. */
    private val PREFIX = setOf('ا', 'و', 'ي', 'ت', 'س', 'ن', 'م')
    private val SUFFIX = setOf('ا', 'و', 'ي', 'ت', 'ه', 'ن', 'م', 'ة')

    /** جذع الكلمة يساوي المادة بحروفها المتصلة، وما حوله زيادةٌ من الطرفين فقط. */
    private fun stemIsHeadword(word: String, target: String): Boolean {
        if (target.length < 2) return false
        val w = skeleton(word)
        if (w.length < target.length) return false
        for (i in 0..(w.length - target.length)) {
            for (j in (i + target.length)..w.length) {
                if (w.substring(i, j) != target) continue
                if (w.substring(0, i).all { it in PREFIX } && w.substring(j).all { it in SUFFIX }) return true
            }
        }
        return false
    }

    /** A word as the page writes it: its letters and the marks that belong to them. */
    private val WORD = Regex("[\u0621-\u065F\u0670\u06D6-\u06ED]+")

    private const val WORDS = 5

    private fun combos(n: Int, k: Int): List<IntArray> {
        val out = ArrayList<IntArray>()
        fun rec(start: Int, cur: IntArray, d: Int) {
            if (d == k) { out.add(cur.copyOf()); return }
            for (i in start until n) { cur[d] = i; rec(i + 1, cur, d + 1) }
        }
        rec(0, IntArray(k), 0)
        return out
    }

    /** Candidate 3/4-letter roots for a word. */
    fun rootCandidates(word: String): List<String> {
        val w0 = plain(word).trimEnd('ة', 'ً', 'ٌ', 'ٍ')
        var w = stripAl(norm(w0)).filter { it in '\u0621'..'\u064a' }
        val out = LinkedHashSet<String>()
        var n = w.length
        if (n == 3) out.add(w)
        if (n == 2) out.add(w + w[1])
        if (n > 8) { w = w.substring(0, 8); n = 8 }
        for (len in 3..4) {
            if (n <= len) continue
            for (idx in combos(n, len)) {
                val keep = idx.toSet()
                if ((0 until n).filter { it !in keep }.all { w[it] in AUG }) out.add(String(CharArray(len) { w[idx[it]] }))
            }
        }
        if (n > 2) for (idx in combos(n, 2)) {
            val keep = idx.toSet()
            if ((0 until n).filter { it !in keep }.all { w[it] in AUG }) out.add("" + w[idx[0]] + w[idx[1]] + w[idx[1]])
        }
        if (n == 4) out.add(w)
        return out.toList()
    }
}
