package com.temzit.maajim

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Saved(val packId: String, val entryId: Long, val headword: String, val packTitle: String, val ts: Long)

/** Favorites and history, kept only on this device. */
class UserDb(ctx: Context) : SQLiteOpenHelper(ctx, "user.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE fav(pack_id TEXT, entry_id INTEGER, headword TEXT, pack_title TEXT, ts INTEGER, PRIMARY KEY(pack_id, entry_id))")
        db.execSQL("CREATE TABLE hist(pack_id TEXT, entry_id INTEGER, headword TEXT, pack_title TEXT, ts INTEGER, PRIMARY KEY(pack_id, entry_id))")
        db.execSQL("CREATE TABLE queries(q TEXT PRIMARY KEY, ts INTEGER)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}

    private fun list(table: String): List<Saved> = readableDatabase.rawQuery("SELECT pack_id, entry_id, headword, pack_title, ts FROM $table ORDER BY ts DESC LIMIT 500", null).use { c ->
        buildList { while (c.moveToNext()) add(Saved(c.getString(0), c.getLong(1), c.getString(2), c.getString(3), c.getLong(4))) }
    }
    private fun put(table: String, s: Saved) {
        writableDatabase.insertWithOnConflict(table, null, ContentValues().apply {
            put("pack_id", s.packId); put("entry_id", s.entryId); put("headword", s.headword); put("pack_title", s.packTitle); put("ts", s.ts)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun favorites() = list("fav")
    fun history() = list("hist")
    fun isFavorite(p: String, id: Long) = readableDatabase.rawQuery("SELECT 1 FROM fav WHERE pack_id=? AND entry_id=?", arrayOf(p, id.toString())).use { it.moveToFirst() }
    fun setFavorite(s: Saved, on: Boolean) {
        if (on) put("fav", s) else writableDatabase.delete("fav", "pack_id=? AND entry_id=?", arrayOf(s.packId, s.entryId.toString()))
    }
    fun addHistory(s: Saved) = put("hist", s)
    fun removeHistory(p: String, id: Long) { writableDatabase.delete("hist", "pack_id=? AND entry_id=?", arrayOf(p, id.toString())) }
    fun clearHistory() { writableDatabase.delete("hist", null, null); writableDatabase.delete("queries", null, null) }
    fun addQuery(q: String) {
        writableDatabase.insertWithOnConflict("queries", null, ContentValues().apply { put("q", q); put("ts", System.currentTimeMillis()) }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun queries(): List<String> = readableDatabase.rawQuery("SELECT q FROM queries ORDER BY ts DESC LIMIT 50", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
}
