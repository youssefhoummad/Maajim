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
