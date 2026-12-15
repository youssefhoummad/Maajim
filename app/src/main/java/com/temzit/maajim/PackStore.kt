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

    private fun assetRev(asset: String): Int = runCatching {
        ctx.assets.open(asset).use { ins ->
            ZipInputStream(ins.buffered()).use { z ->
                var rev = 1
                while (true) {
                    val e = z.nextEntry ?: break
                    if (e.name == "manifest.json") { rev = JSONObject(z.readBytes().toString(Charsets.UTF_8)).optInt("rev", 1); break }
                }
                rev
            }
        }
    }.getOrDefault(1)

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
            // a pack whose bundled rev is newer than the installed one is replaced, so a build that
            // changes the pack (the citation index, say) reaches a phone that already has it
            if (id in have && assetRev("packs/$n") <= installedRev(id)) continue
            runCatching { ctx.assets.open("packs/$n").use { install(it) } }.onSuccess { done.add(it.id) }
        }
        val ext = ctx.getExternalFilesDir("packs")
        for (f in ext?.listFiles { x -> x.extension == "maj" }.orEmpty()) {
            runCatching { f.inputStream().use { install(it) } }.onSuccess { done.add(it.id) }
        }
        return done
    }
}
