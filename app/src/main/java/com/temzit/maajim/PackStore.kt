package com.temzit.maajim

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

data class PackInfo(
    val id: String, val title: String, val author: String, val kind: String, val order: Int,
    val entries: Int, val licenseName: String, val licenseUrl: String, val sourceUrl: String,
    val note: String, val citation: String, val sizeBytes: Long,
)

/** Installed dictionary packs. A pack is a .maj file: a zip with pack.db (SQLite) and manifest.json. */
class PackStore(private val ctx: Context) {
    private companion object {
        /**
         * Bumped whenever the bundled packs change in a way an installed copy must pick up, and it
         * must equal the rev in the packs' own manifest: a build that ships new packs at a rev the app
         * still compares against the old number leaves the old packs on the phone, which is exactly how
         * 0.1.31 kept its citation index off his device.
         */
        const val BundledPackRev = 7
        /** Bundled up to 0.1.14, no longer shipped: كتاب العين, معجم الغني, جمهرة اللغة. */
        val DroppedPacks = listOf("ayn", "ghani", "jamhara")
    }

    private val dir = File(ctx.filesDir, "packs").apply { mkdirs() }
    private val open = HashMap<String, SQLiteDatabase>()

    @Synchronized
    fun list(): List<PackInfo> = (dir.listFiles { f -> f.extension == "json" } ?: emptyArray()).mapNotNull { f ->
        runCatching { parse(JSONObject(f.readText()), File(dir, f.nameWithoutExtension + ".db").length()) }.getOrNull()
    }.filter { File(dir, it.id + ".db").exists() }.sortedBy { it.order }

    private fun parse(j: JSONObject, size: Long): PackInfo {
        val lic = j.optJSONObject("license") ?: JSONObject()
        return PackInfo(
            j.getString("id"), j.getString("title"), j.optString("author"), j.optString("kind"), j.optInt("order", 99),
            j.optInt("entries"), lic.optString("name"), lic.optString("url"), lic.optString("source_url"),
            lic.optString("note"), j.optString("citation"), size,
        )
    }

    @Synchronized
    fun db(id: String): SQLiteDatabase? = open[id] ?: File(dir, "$id.db").takeIf { it.exists() }?.let {
        SQLiteDatabase.openDatabase(it.path, null, SQLiteDatabase.OPEN_READONLY).also { d -> open[id] = d }
    }

    /**
     * The verified citation spans for one entry, letters only. A pack built without the citation
     * index returns an empty set, and then nothing on the page is tagged.
     */
    @Synchronized
    fun citations(id: String, entryId: Long): Map<String, Set<String>> {
        val d = db(id) ?: return emptyMap()
        return runCatching {
            d.rawQuery("SELECT kind, text_norm FROM citation WHERE entry_id=?", arrayOf(entryId.toString())).use { c ->
                val m = HashMap<String, MutableSet<String>>()
                while (c.moveToNext()) m.getOrPut(c.getString(0)) { HashSet() }.add(c.getString(1))
                m as Map<String, Set<String>>
            }
        }.getOrDefault(emptyMap())
    }

    /**
     * The phrase that carried each context-only verse, per span: «وأنشد»، «قال ابن أحمر»، «من الطويل».
     * A pack whose build had no context layer returns an empty map, and then no card shows a label.
     */
    @Synchronized
    fun origins(id: String, entryId: Long): Map<String, String> {
        val d = db(id) ?: return emptyMap()
        return runCatching {
            d.rawQuery(
                "SELECT text_norm, source FROM citation WHERE entry_id=? AND source LIKE 'ctx|%'",
                arrayOf(entryId.toString()),
            ).use { c ->
                val m = HashMap<String, String>()
                while (c.moveToNext()) m[c.getString(0)] = c.getString(1).removePrefix("ctx|")
                m
            }
        }.getOrDefault(emptyMap())
    }

    /**
     * Which occurrences of which name are the man, decided by the build: name -> the ordinals of its
     * occurrences on this page that are the scholar rather than the ordinary word. A pack built
     * before the scholar index returns an empty map, and then the older word-list rule still runs.
     */
    /**
     * The whole body of one entry. Continuous browse keeps a short preview of each row so a page of
     * the book stays cheap to hold; the row asks for its full text once, when it comes on screen, so
     * an entry longer than the preview is still read to its last word instead of being cut.
     */
    @Synchronized
    fun body(id: String, entryId: Long): String? {
        val d = db(id) ?: return null
        return runCatching {
            d.rawQuery("SELECT body FROM entry WHERE id=?", arrayOf(entryId.toString())).use { c ->
                if (c.moveToFirst()) c.getString(0) ?: "" else null
            }
        }.getOrNull()
    }

    @Synchronized
    fun scholars(id: String, entryId: Long): Map<String, Set<Int>>? {
        val d = db(id) ?: return null
        return runCatching {
            d.rawQuery("SELECT name, ord FROM scholar WHERE entry_id=?", arrayOf(entryId.toString())).use { c ->
                val m = HashMap<String, MutableSet<Int>>()
                while (c.moveToNext()) m.getOrPut(c.getString(0)) { HashSet() }.add(c.getInt(1))
                m as Map<String, Set<Int>>
            }
        }.getOrNull()      // null when the pack has no scholar table, empty when this entry has none
    }

    @Synchronized
    fun install(input: InputStream): PackInfo {
        val tmp = File(dir, "install.tmp"); var manifest: String? = null; var haveDb = false
        ZipInputStream(input.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                when (e.name) {
                    "pack.db" -> { tmp.outputStream().use { z.copyTo(it) }; haveDb = true }
                    "manifest.json" -> manifest = z.readBytes().toString(Charsets.UTF_8)
                }
            }
        }
        if (!haveDb || manifest == null) { tmp.delete(); throw IllegalArgumentException("not a Maajim pack") }
        val j = JSONObject(manifest!!)
        require(j.optInt("format") == 1) { "unsupported pack format" }
        val id = j.getString("id"); require(id.matches(Regex("[a-z0-9_-]{1,40}")))
        open.remove(id)?.close()
        val target = File(dir, "$id.db"); target.delete()
        check(tmp.renameTo(target))
        File(dir, "$id.json").writeText(manifest!!)
        return parse(j, target.length())
    }

    private fun installedRev(id: String): Int =
        runCatching { JSONObject(File(dir, "$id.json").readText()).optInt("rev", 1) }.getOrDefault(1)

    @Synchronized
    fun delete(id: String) {
        open.remove(id)?.close(); File(dir, "$id.db").delete(); File(dir, "$id.json").delete()
    }

    /**
     * Packs an earlier build bundled and this one does not ship any more. Removed once, so an
     * in-place update drops them from the dictionary list. Favorites, history, queries and
     * preferences live in user.db and SharedPreferences and are left alone.
     */
    @Synchronized
    fun pruneDropped(): List<String> {
        val have = list().map { it.id }.toSet()
        val gone = DroppedPacks.filter { it in have }
        for (id in gone) delete(id)
        return gone
    }

    /** Installs packs bundled in assets/packs and any .maj found in the app's external files folder. Returns ids installed. */
    fun importAvailable(prefs: android.content.SharedPreferences): List<String> {
        val done = ArrayList<String>(); val have = list().map { it.id }.toSet()
        val declined = prefs.getStringSet("removed_packs", emptySet()) ?: emptySet()
        val names = runCatching { ctx.assets.list("packs")?.toList() }.getOrNull().orEmpty().filter { it.endsWith(".maj") }
        for (n in names) {
            val id = n.removeSuffix(".maj")
            if (id in declined) continue
            // a pack bundled at a newer rev replaces the installed one, so a build that changes the
            // pack (the citation index, say) reaches a phone that already has it. The rev lives here,
            // not in the asset: reading the manifest out of the .maj means decompressing the whole
            // pack database first, which is not worth doing on every launch.
            if (id in have && installedRev(id) >= BundledPackRev) continue
            runCatching { ctx.assets.open("packs/$n").use { install(it) } }
                .onSuccess { done.add(it.id); android.util.Log.i("PackImport", "asset install ok id=" + it.id + " rev=" + installedRev(it.id)) }
                .onFailure { android.util.Log.i("PackImport", "asset install FAILED " + it::class.java.name + ": " + it.message) }
        }
        val ext = ctx.getExternalFilesDir("packs")
        // TEST BRANCH ONLY: say what the folder walk sees and what the install returns, so a silent
        // failure on the phone can be read back instead of guessed at.
        val log = StringBuilder()
        log.append("ext=").append(ext?.absolutePath).append(" exists=").append(ext?.exists())
            .append(" canRead=").append(ext?.canRead()).append('\n')
        val found = ext?.listFiles().orEmpty()
        log.append("entries=").append(found.size).append('\n')
        for (x in found) log.append("  ").append(x.name).append(" size=").append(x.length())
            .append(" canRead=").append(x.canRead()).append('\n')
        for (f in ext?.listFiles { x -> x.extension == "maj" }.orEmpty()) {
            log.append("maj=").append(f.name).append(" size=").append(f.length()).append('\n')
            runCatching { f.inputStream().use { install(it) } }
                .onSuccess { log.append("install ok id=").append(it.id).append(" rev=").append(installedRev(it.id)).append('\n'); done.add(it.id) }
                .onFailure { log.append("install FAILED ").append(it::class.java.name).append(": ").append(it.message).append('\n') }
        }
        runCatching { File(ctx.filesDir, "import.log").writeText(log.toString()) }
        android.util.Log.i("PackImport", log.toString())
        return done
    }
}
