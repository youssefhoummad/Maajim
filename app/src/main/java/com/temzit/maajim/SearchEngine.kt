package com.temzit.maajim

import android.database.sqlite.SQLiteDatabase

enum class Level(val label: String) { EXACT("تطابق تام"), ORTHO("إملائي"), MORPH("صرفي"), ROOT("جذر") }

data class Hit(val packId: String, val packTitle: String, val entryId: Long, val headword: String, val snippet: String, val score: Int, val sub: String = "")

data class TopicGroup(val title: String, val count: Int)
data class BrowseRow(val id: Long, val headword: String, val body: String, val key: String, val section: String = "")

/** How much of a body continuous browse carries per row. A row longer than this is fetched whole by
 *  the page that draws it, so the book never shows half an entry. */
const val BROWSE_PREVIEW = 1400

/** What one continuous row draws: the preview until the whole entry has arrived, then the whole
 *  entry. The ellipsis belongs to the preview alone, so a cut body is never drawn as if that were
 *  where the entry ends. */
data class RowBody(val text: String, val truncated: Boolean)

fun rowBody(preview: String, full: String?): RowBody =
    if (full.isNullOrEmpty()) RowBody(preview, preview.length >= BROWSE_PREVIEW)
    else RowBody(full, false)
data class Section(val entryId: Long, val title: String, val path2: String, val snippet: String)

data class EntryDetail(
    val packId: String, val packTitle: String, val author: String, val entryId: Long, val headword: String,
    val body: String, val rootNorm: String, val citation: String,
    val path: String = "", val vol: Int = 0, val page: Int = 0,
)

object SearchEngine {
    private const val LIMIT = 60
    private const val SNIP = 150

    fun search(store: PackStore, packs: List<PackInfo>, q: String, level: Level, textMode: Boolean): List<Hit> {
        val qt = q.trim()
        if (qt.isEmpty()) return emptyList()
        val all = ArrayList<Hit>()
        for (p in packs) {
            val db = store.db(p.id) ?: continue
            val hits = LinkedHashMap<Long, Hit>()
            fun put(id: Long, hw: String, body: String, score: Int, at: Int = 0) {
                val old = hits[id]
                if (old == null || old.score < score) hits[id] = Hit(p.id, p.title, id, hw, snippet(body, at), score)
            }
            if (textMode) textSearch(db, qt, ::put) else wordSearch(db, qt, level, ::put)
            all.addAll(hits.values)
        }
        val order = packs.withIndex().associate { it.value.id to it.index }
        val sorted = all.sortedWith(compareByDescending<Hit> { it.score }.thenBy { order[it.packId] ?: 0 }).take(300)
        val kinds = packs.associate { it.id to it.kind }
        return sorted.map { h ->
            if (kinds[h.packId] != "thematic") h else {
                val db = store.db(h.packId)
                val sub = db?.rawQuery("SELECT path1, path2 FROM entry WHERE id = ?", arrayOf(h.entryId.toString()))?.use { c ->
                    if (c.moveToFirst()) listOf(c.getString(0), c.getString(1)).filter { !it.isNullOrBlank() }.joinToString(" › ") else ""
                } ?: ""
                h.copy(sub = sub)
            }
        }
    }

    /** المخصص is run-on prose, "[authority] word - meaning". The term table lists only the explained words;
     *  authority names (ابن دريد, أبو عبيد ...) are never terms. Returns (entryId, term, "authority: meaning"). */
    private fun termRows(db: SQLiteDatabase, qn: String): List<Triple<Long, String, String>> {
        val stem = Normalizer.stripAl(qn)
        val keys = listOf(qn, "ال$stem", stem).distinct()
        val out = ArrayList<Triple<Long, String, String>>()
        runCatching {
            db.rawQuery("SELECT entry_id, term, attr, gloss FROM term WHERE term_norm IN (${keys.joinToString(",") { "?" }}) LIMIT 40", keys.toTypedArray()).use { c ->
                while (c.moveToNext()) {
                    val who = c.getString(2).orEmpty()
                    out.add(Triple(c.getLong(0), c.getString(1), (if (who.isNotEmpty()) "قال $who: " else "") + c.getString(3)))
                }
            }
        }
        return out
    }

    private val LEAD_NAME = Regex("^(?:(?:ابن|أبو|أبي|أبا|صاحب)\\s+\\S+|سيبويه|الأصمعي|الفارسي|ثعلب|قطرب|الفراء|الكسائي|اللحياني)[،:\\s]+")
    /** A chapter snippet must not open with an authority's name as if it were the headword. */
    private fun stripLead(s: String) = LEAD_NAME.replace(s, "").ifBlank { s }

    private fun snippet(body: String, at: Int): String {
        val s = (at - 30).coerceAtLeast(0)
        val t = body.substring(s, (s + SNIP).coerceAtMost(body.length)).replace('\n', ' ')
        return (if (s > 0) "… " else "") + t + (if (s + SNIP < body.length) " …" else "")
    }

    /** Words from the installed word dictionaries that start like the query or share its root. Real headwords and word forms only. */
    fun suggest(store: PackStore, packs: List<PackInfo>, q: String): List<String> {
        val qn = Normalizer.norm(q).trim(); val qp = Normalizer.plain(q).trim()
        if (qn.length < 2) return emptyList()
        val out = LinkedHashSet<String>()
        for (p in packs) {
            if (p.kind == "thematic") continue
            val db = store.db(p.id) ?: continue
            runCatching {
                query(db, "SELECT DISTINCT e.hw_plain FROM entry e WHERE e.hw_norm >= ? AND e.hw_norm < ? ORDER BY length(e.hw_plain) LIMIT 8", arrayOf(qn, qn + "\uFFFF")) { out.add(it.getString(0)) }
                for (c in Normalizer.rootCandidates(q).take(3))
                    query(db, "SELECT DISTINCT e.hw_plain FROM entry e WHERE e.root_norm = ? ORDER BY length(e.hw_plain) LIMIT 8", arrayOf(c)) { out.add(it.getString(0)) }
            }
            if (out.size >= 30) break
        }
        out.remove(qp)
        return out.filter { it.length in 2..20 && !it.contains(' ') }.take(10)
    }

    private fun query(db: SQLiteDatabase, sql: String, args: Array<String>, f: (android.database.Cursor) -> Unit) {
        db.rawQuery(sql, args).use { c -> while (c.moveToNext()) f(c) }
    }

    private const val COLS = "e.id, e.headword, substr(e.body, 1, 400)"

    private fun wordSearch(db: SQLiteDatabase, q: String, level: Level, put: (Long, String, String, Int, Int) -> Unit) {
        val qp = Normalizer.plain(q).trim(); val qn = Normalizer.norm(q).trim(); val qc = qn.replace(" ", "")
        fun run(sql: String, arg: String, score: Int) = query(db, sql, arrayOf(arg)) { put(it.getLong(0), it.getString(1), it.getString(2), score, 0) }
        if (level != Level.ROOT) for ((id, term, gloss) in termRows(db, qn)) put(id, term, gloss, 98, 0)
        when (level) {
            Level.EXACT -> {
                run("SELECT $COLS FROM entry e WHERE e.hw_plain = ? LIMIT $LIMIT", qp, 100)
                run("SELECT $COLS FROM entry e WHERE e.hw_plain = ? LIMIT $LIMIT", "ال$qp", 90)
            }
            Level.ORTHO -> {
                run("SELECT $COLS FROM entry e WHERE e.hw_norm = ? LIMIT $LIMIT", qn, 100)
                run("SELECT $COLS FROM entry e WHERE e.hw_norm = ? LIMIT $LIMIT", "ال$qn", 95)
                run("SELECT $COLS FROM entry e WHERE e.hw_norm LIKE ? || '%' LIMIT $LIMIT", qn, 70)
                run("SELECT $COLS FROM form f JOIN entry e ON e.id = f.entry_id WHERE f.w_norm = ? LIMIT $LIMIT", qn, 60)
            }
            Level.MORPH -> {
                val stem = Normalizer.stripAl(qn)
                for (w in listOf(stem, qn, "ال$stem"))
                    run("SELECT $COLS FROM entry e WHERE e.hw_norm = ? LIMIT $LIMIT", w, 100)
                run("SELECT $COLS FROM form f JOIN entry e ON e.id = f.entry_id WHERE f.w_norm = ? LIMIT $LIMIT", stem, 85)
                for ((i, c) in Normalizer.rootCandidates(q).take(12).withIndex())
                    run("SELECT $COLS FROM entry e WHERE e.root_norm = ? LIMIT $LIMIT", c, 80 - i)
            }
            Level.ROOT -> {
                val cands = if (qc.length in 2..4 && !qc.startsWith("ال")) listOf(qc) + Normalizer.rootCandidates(q) else Normalizer.rootCandidates(q)
                for ((i, c) in cands.distinct().take(12).withIndex())
                    run("SELECT $COLS FROM entry e WHERE e.root_norm = ? LIMIT $LIMIT", c, 100 - i)
            }
        }
    }

    private fun textSearch(db: SQLiteDatabase, q: String, put: (Long, String, String, Int, Int) -> Unit) {
        val terms = Normalizer.norm(q).split(Regex("\\s+")).map { t -> t.filter { it.isLetterOrDigit() } }.filter { it.isNotEmpty() }
        if (terms.isEmpty()) return
        val match = terms.joinToString(" ") { "\"$it\"" }
        query(db, "SELECT e.id, e.headword, e.body FROM entry e WHERE e.id IN (SELECT docid FROM body_fts WHERE body_fts MATCH ? LIMIT $LIMIT)", arrayOf(match)) { c ->
            val body = c.getString(2); val (nb, map) = Normalizer.normWithMap(body)
            val i = nb.indexOf(terms[0]); val at = if (i >= 0) map[i] else 0
            put(c.getLong(0), c.getString(1), body, 50, at)
        }
    }

    /** Browse entries alphabetically by normalized headword. Keyset pagination on hw_norm. */
    fun browse(store: PackStore, packId: String, from: String?, inclusive: Boolean, limit: Int = 60): List<BrowseRow> {
        val db = store.db(packId) ?: return emptyList()
        val out = ArrayList<BrowseRow>()
        val sql = when {
            from == null -> "SELECT id, headword, substr(body, 1, $BROWSE_PREVIEW), hw_norm FROM entry ORDER BY hw_norm, id LIMIT ?"
            inclusive -> "SELECT id, headword, substr(body, 1, $BROWSE_PREVIEW), hw_norm FROM entry WHERE hw_norm >= ? ORDER BY hw_norm, id LIMIT ?"
            else -> "SELECT id, headword, substr(body, 1, $BROWSE_PREVIEW), hw_norm FROM entry WHERE hw_norm > ? ORDER BY hw_norm, id LIMIT ?"
        }
        val args = if (from == null) arrayOf(limit.toString()) else arrayOf(from, limit.toString())
        db.rawQuery(sql, args).use { c -> while (c.moveToNext()) out.add(BrowseRow(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getString(3) ?: "")) }
        return out
    }

    /** 1-based position of an entry in the book's own order (alpha packs: hw_norm,id; thematic: id). */
    fun browsePosition(store: PackStore, packId: String, id: Long, key: String, alpha: Boolean): Int {
        val db = store.db(packId) ?: return 0
        val sql = if (alpha) "SELECT COUNT(*) FROM entry WHERE hw_norm < ? OR (hw_norm = ? AND id < ?)" else "SELECT COUNT(*) FROM entry WHERE id < ?"
        val args = if (alpha) arrayOf(key, key, id.toString()) else arrayOf(id.toString())
        db.rawQuery(sql, args).use { c -> return if (c.moveToFirst()) c.getInt(0) + 1 else 0 }
    }

    /** Book (id) order chunk for thematic packs; key carries the section path so headings can be drawn. */
    fun browseById(store: PackStore, packId: String, fromId: Long, inclusive: Boolean, limit: Int = 40): List<BrowseRow> {
        val db = store.db(packId) ?: return emptyList()
        val out = ArrayList<BrowseRow>()
        db.rawQuery("SELECT id, headword, substr(body, 1, $BROWSE_PREVIEW), COALESCE(path1, ''), COALESCE(path2, '') FROM entry WHERE id ${if (inclusive) ">=" else ">"} ? ORDER BY id LIMIT ?", arrayOf(fromId.toString(), limit.toString())).use { c ->
            while (c.moveToNext()) out.add(BrowseRow(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getString(3) ?: "", c.getString(4) ?: ""))
        }
        return out
    }

    fun entry(store: PackStore, packs: List<PackInfo>, packId: String, id: Long): EntryDetail? {
        val p = packs.firstOrNull { it.id == packId } ?: return null; val db = store.db(packId) ?: return null
        db.rawQuery("SELECT headword, body, root_norm, path1, path2, vol, page FROM entry WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (!c.moveToFirst()) return null
            val path = listOf(c.getString(3), c.getString(4)).filter { !it.isNullOrBlank() }.joinToString(" › ")
            return EntryDetail(packId, p.title, p.author, id, c.getString(0), c.getString(1), c.getString(2) ?: "", p.citation, path, if (c.isNull(5)) 0 else c.getInt(5), if (c.isNull(6)) 0 else c.getInt(6))
        }
    }

    /** Next (delta > 0) or previous entry in the same pack. Word dictionaries walk in the dictionary's
     *  own alphabetical (hw_norm, id) order; thematic packs walk in book (id) order. */
    fun neighbor(store: PackStore, packId: String, id: Long, delta: Int, alpha: Boolean = false): Pair<Long, String>? {
        val db = store.db(packId) ?: return null
        if (!alpha) {
            val sql = if (delta > 0) "SELECT id, headword FROM entry WHERE id > ? ORDER BY id LIMIT 1" else "SELECT id, headword FROM entry WHERE id < ? ORDER BY id DESC LIMIT 1"
            return db.rawQuery(sql, arrayOf(id.toString())).use { c -> if (c.moveToFirst()) c.getLong(0) to (c.getString(1) ?: "") else null }
        }
        val cur = db.rawQuery("SELECT hw_norm FROM entry WHERE id = ?", arrayOf(id.toString())).use { c -> if (c.moveToFirst()) c.getString(0) ?: "" else return null }
        val sql = if (delta > 0) "SELECT id, headword FROM entry WHERE hw_norm > ? OR (hw_norm = ? AND id > ?) ORDER BY hw_norm, id LIMIT 1"
                  else "SELECT id, headword FROM entry WHERE hw_norm < ? OR (hw_norm = ? AND id < ?) ORDER BY hw_norm DESC, id DESC LIMIT 1"
        return db.rawQuery(sql, arrayOf(cur, cur, id.toString())).use { c -> if (c.moveToFirst()) c.getLong(0) to (c.getString(1) ?: "") else null }
    }

    /** Entries that share the root of this entry - at most one per pack, preferring the entry whose headword matches the opened one, else the shortest headword. */
    fun compare(store: PackStore, packs: List<PackInfo>, root: String, headword: String = ""): List<Hit> {
        if (root.isEmpty()) return emptyList()
        val hw = Normalizer.norm(headword)
        val out = ArrayList<Hit>()
        for (p in packs) {
            val db = store.db(p.id) ?: continue
            val cands = ArrayList<Hit>()
            query(db, "SELECT $COLS FROM entry e WHERE e.root_norm = ? LIMIT 5", arrayOf(root)) {
                cands.add(Hit(p.id, p.title, it.getLong(0), it.getString(1), snippet(it.getString(2), 0), 100))
            }
            cands.minByOrNull { if (hw.isNotEmpty() && Normalizer.norm(it.headword) == hw) 0 else Normalizer.norm(it.headword).length + 1 }?.let { out.add(it) }
        }
        return out
    }

    /** Other entries in the SAME pack sharing this entry's root - the derivatives panel on the entry page. */
    fun sameRoot(store: PackStore, packId: String, root: String, excludeId: Long, limit: Int = 40): List<Pair<Long, String>> {
        if (root.isEmpty()) return emptyList()
        val db = store.db(packId) ?: return emptyList()
        return db.rawQuery("SELECT id, headword FROM entry WHERE root_norm = ? AND id <> ? ORDER BY hw_norm, id LIMIT ?", arrayOf(root, excludeId.toString(), limit.toString())).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0) to (c.getString(1) ?: "")) }
        }
    }

    // ---- thematic browsing
    fun topics(store: PackStore, packId: String): List<TopicGroup> {
        val db = store.db(packId) ?: return emptyList()
        return db.rawQuery("SELECT path1, COUNT(*) FROM entry GROUP BY path1 ORDER BY MIN(id)", null).use { c -> buildList { while (c.moveToNext()) add(TopicGroup(c.getString(0) ?: "", c.getInt(1))) } }
    }

    fun sections(store: PackStore, packId: String, path1: String): List<Section> {
        val db = store.db(packId) ?: return emptyList()
        return db.rawQuery("SELECT id, headword, COALESCE(path2, ''), substr(body, 1, 160) FROM entry WHERE path1 = ? ORDER BY id", arrayOf(path1)).use { c ->
            buildList { while (c.moveToNext()) add(Section(c.getLong(0), c.getString(1), c.getString(2), snippet(c.getString(3), 0))) }
        }
    }

    /** Meaning search across thematic packs: section titles first, then text. */
    /** Thematic search: match each chapter's key terms (keyword table) and whole-word section titles.
     *  Full-text over the bodies runs only as a fallback when key terms find nothing. */
    fun meaning(store: PackStore, packs: List<PackInfo>, q: String): List<Hit> {
        val qn = Normalizer.norm(q).trim()
        if (qn.isEmpty()) return emptyList()
        val words = qn.split(Regex("\\s+")).map { Normalizer.stripAl(it) }.map { if (it.startsWith("و") && it.length >= 4) it.substring(1) else it }
            .filter { it.length >= 3 }.distinct()
        val titleHits = ArrayList<Hit>(); val seen = HashSet<String>()
        for (p in packs) {
            val db = store.db(p.id) ?: continue
            for ((id, term, gloss) in termRows(db, qn)) {
                val h = Hit(p.id, p.title, id, term, snippet(gloss, 0), 110)
                if (seen.add(h.packId + ":" + h.entryId)) titleHits.add(h)
            }
            val cond = words.joinToString(" OR ") { "(' ' || e.hw_norm || ' ') LIKE '% ' || ? || ' %' OR (' ' || e.hw_norm || ' ') LIKE '% ال' || ? || ' %'" }
            if (cond.isNotEmpty()) query(db, "SELECT $COLS FROM entry e WHERE $cond LIMIT 30", words.flatMap { listOf(it, it) }.toTypedArray()) {
                val h = Hit(p.id, p.title, it.getLong(0), it.getString(1), snippet(stripLead(it.getString(2)), 0), 100)
                if (seen.add(h.packId + ":" + h.entryId)) titleHits.add(h)
            }
            if (words.isNotEmpty()) try {
                val marks = words.joinToString(",") { "?" }
                query(db, "SELECT DISTINCT $COLS FROM keyword k JOIN entry e ON e.id = k.entry_id WHERE k.term_norm IN ($marks) LIMIT 30", words.toTypedArray()) {
                    val h = Hit(p.id, p.title, it.getLong(0), it.getString(1), snippet(stripLead(it.getString(2)), 0), 70)
                    if (seen.add(h.packId + ":" + h.entryId)) titleHits.add(h)
                }
            } catch (_: Exception) { }
        }
        // fallback: full-text only when no key term matched
        val text = if (titleHits.isEmpty()) search(store, packs, q, Level.ORTHO, true) else emptyList()
        val merged = (titleHits + text.filter { (it.packId + ":" + it.entryId) !in seen })
        return merged.map { h ->
            val db = store.db(h.packId)
            val sub = db?.rawQuery("SELECT path1, path2 FROM entry WHERE id = ?", arrayOf(h.entryId.toString()))?.use { c ->
                if (c.moveToFirst()) listOf(c.getString(0), c.getString(1)).filter { !it.isNullOrBlank() }.joinToString(" › ") else ""
            } ?: ""
            h.copy(sub = sub)
        }
    }
}
