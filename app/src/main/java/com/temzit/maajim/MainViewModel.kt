package com.temzit.maajim

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { HOME, SEARCH, MEANINGS, FAVORITES, HISTORY, MORE, PACKS, ABOUT, PRIVACY, BROWSE }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val store = PackStore(app)
    val userDb = UserDb(app)
    private val prefs = app.getSharedPreferences("maajim", 0)

    var packs by mutableStateOf<List<PackInfo>>(emptyList()); private set
    var installing by mutableStateOf(true); private set
    var message by mutableStateOf<String?>(null)

    var tab by mutableStateOf(Tab.HOME)
    var query by mutableStateOf("")
    var level by mutableStateOf(Level.ORTHO)
    var textMode by mutableStateOf(false)
    var packFilter by mutableStateOf<Set<String>>(emptySet())
    var results by mutableStateOf<List<Hit>>(emptyList()); private set
    var searched by mutableStateOf(false); private set
    var searching by mutableStateOf(false); private set
    var suggestions by mutableStateOf<List<String>>(emptyList()); private set

    var mQuery by mutableStateOf("")
    var mResults by mutableStateOf<List<Hit>>(emptyList()); private set
    var mSearched by mutableStateOf(false); private set
    var mPack by mutableStateOf<String?>(null)
    var mGroups by mutableStateOf<List<TopicGroup>>(emptyList()); private set
    var mGroup by mutableStateOf<String?>(null)
    var mSections by mutableStateOf<List<Section>>(emptyList()); private set
    private var mJob: Job? = null

    var entry by mutableStateOf<EntryDetail?>(null); private set
    var entryFav by mutableStateOf(false); private set
    var compareHits by mutableStateOf<List<Hit>>(emptyList()); private set
    var sameRoot by mutableStateOf<List<Pair<Long, String>>>(emptyList()); private set
    var entryPrev by mutableStateOf<Pair<Long, String>?>(null); private set
    var entryNext by mutableStateOf<Pair<Long, String>?>(null); private set

    var favorites by mutableStateOf<List<Saved>>(emptyList()); private set
    var history by mutableStateOf<List<Saved>>(emptyList()); private set
    var recentQueries by mutableStateOf<List<String>>(emptyList()); private set

    var themeMode by mutableStateOf(prefs.getString("theme", "system")!!)
    var entrySize by mutableStateOf(prefs.getInt("entry_size", 17))
    var entryFont by mutableStateOf(normalizeEntryFont(prefs.getString("entry_font", "amiri")))
    var showTashkeel by mutableStateOf(prefs.getBoolean("tashkeel", true))
    var lineSpacing by mutableStateOf(prefs.getFloat("line_spacing", 1.95f))

    // The font the user picked from their own storage: copied into the app so it survives restarts.
    private val fontDir = java.io.File(app.filesDir, "fonts").apply { mkdirs() }
    private val customFontFile = java.io.File(fontDir, "custom_font")
    var customFontName by mutableStateOf(prefs.getString("custom_font_name", null))
    var customFont by mutableStateOf(loadCustomFont()); private set
    var fontMessage by mutableStateOf<String?>(null)

    private fun normalizeEntryFont(k: String?) = if (k == "system" || k == "custom") k!! else "amiri"

    private fun loadCustomFont(): FontFamily? =
        runCatching { if (customFontFile.length() > 0) FontFamily(Font(customFontFile)) else null }.getOrNull()

    /** Copy a font the user picked into app storage, check the platform can read it, and select it. */
    fun setCustomFont(uri: Uri) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = withContext(Dispatchers.IO) { displayName(uri) }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val tmp = java.io.File(fontDir, "incoming.tmp")
                    ctx.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                        ?: return@runCatching false
                    if (tmp.length() == 0L || tmp.length() > 40L * 1024 * 1024) { tmp.delete(); return@runCatching false }
                    android.graphics.Typeface.createFromFile(tmp)   // throws when it is not a font
                    if (customFontFile.exists()) customFontFile.delete()
                    tmp.renameTo(customFontFile) && customFontFile.length() > 0
                }.getOrDefault(false)
            }
            if (ok) {
                customFont = loadCustomFont()
                customFontName = name
                entryFont = "custom"
                prefs.edit().putString("custom_font_name", name).putString("entry_font", "custom").apply()
                fontMessage = "تم تطبيق الخط" + if (name != null) " $name" else ""
            } else {
                fontMessage = "تعذر قراءة هذا الملف كخط. لم يتغير الخط."
            }
        }
    }

    /** Forget the picked font and go back to the built-in one. */
    fun clearCustomFont() {
        customFontFile.delete()
        customFont = null
        customFontName = null
        fontMessage = null
        prefs.edit().remove("custom_font_name").apply()
        setPref(font = "amiri")
    }

    private fun displayName(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    var showSuggest by mutableStateOf(prefs.getBoolean("suggest", true))
    var scope by mutableStateOf(0)   // 0 all, 1 word dictionaries, 2 thematic
    var resultFilter by mutableStateOf<String?>(null)
    var showLevels by mutableStateOf(false)
    var meaningHits by mutableStateOf<List<Hit>>(emptyList()); private set

    fun pack(id: String) = packs.firstOrNull { it.id == id }
    fun packIndex(id: String) = packs.indexOfFirst { it.id == id }.coerceAtLeast(0)

    private fun alphaFor(packId: String) = packs.firstOrNull { it.id == packId }?.kind != "thematic"

    fun step(delta: Int) {
        val e = entry ?: return
        viewModelScope.launch {
            val nid = withContext(Dispatchers.IO) { SearchEngine.neighbor(store, e.packId, e.entryId, delta, alphaFor(e.packId)) }
            if (nid != null) open(e.packId, nid.first) else message = if (delta > 0) "هذه آخر مادة" else "هذه أول مادة"
        }
    }

    private var job: Job? = null

    init {
        // A picked font that has gone missing falls back to the built-in one, and says so once.
        if (entryFont == "custom" && customFont == null) {
            entryFont = "amiri"
            prefs.edit().putString("entry_font", "amiri").apply()
            fontMessage = "الخط الذي اخترته لم يعد موجوداً، فرجعنا إلى أميري."
        }
        viewModelScope.launch(Dispatchers.IO) {
            store.pruneDropped()
            val done = store.importAvailable(prefs)
            val p = store.list()
            withContext(Dispatchers.Main) { packs = p; installing = false; if (done.isNotEmpty()) message = "تم تثبيت ${done.size} من المعاجم" }
            refreshUser()
        }
    }

    private fun refreshUser() {
        val f = userDb.favorites(); val h = userDb.history(); val q = userDb.queries()
        viewModelScope.launch(Dispatchers.Main) { favorites = f; history = h; recentQueries = q }
    }

    fun setPref(theme: String? = null, size: Int? = null, font: String? = null, tashkeel: Boolean? = null, suggest: Boolean? = null, spacing: Float? = null) {
        suggest?.let { showSuggest = it; prefs.edit().putBoolean("suggest", it).apply(); if (!it) suggestions = emptyList() }
        theme?.let { themeMode = it; prefs.edit().putString("theme", it).apply() }
        size?.let { entrySize = it.coerceIn(14, 40); prefs.edit().putInt("entry_size", entrySize).apply() }
        spacing?.let { lineSpacing = it.coerceIn(1.3f, 2.6f); prefs.edit().putFloat("line_spacing", lineSpacing).apply() }
        font?.let { entryFont = it; prefs.edit().putString("entry_font", it).apply() }
        tashkeel?.let { showTashkeel = it; prefs.edit().putBoolean("tashkeel", it).apply() }
    }

    fun onQuery(q: String) { query = q; scheduleSearch(250) }
    fun onLevel(l: Level) { level = l; scheduleSearch(0) }
    fun onMode(text: Boolean) { textMode = text; scheduleSearch(0) }
    fun togglePack(id: String) { packFilter = if (id in packFilter) packFilter - id else packFilter + id; scheduleSearch(0) }

    /** The three chips above the results: all dictionaries, the word ones, or the thematic ones. */
    fun chooseScope(i: Int) {
        scope = i
        resultFilter = null
        if (query.isNotBlank()) scheduleSearch(0)
    }

    /** Packs the current scope allows, before the per-book filter. */
    fun packsInScope(): List<PackInfo> = packs.filter { p ->
        (packFilter.isEmpty() || p.id in packFilter) && when (scope) {
            1 -> p.kind != "thematic"
            2 -> p.kind == "thematic"
            else -> true
        }
    }

    fun scheduleSearch(wait: Long) {
        job?.cancel()
        if (query.isBlank()) { results = emptyList(); meaningHits = emptyList(); searched = false; searching = false; suggestions = emptyList(); return }
        job = viewModelScope.launch {
            delay(wait); searching = true
            val q = query; val lv = level; val tm = textMode; val sc = scope
            val allowed = packsInScope()
            // text mode reads every allowed pack; otherwise the word dictionaries carry the hits and
            // the thematic ones are searched by meaning, so each scope only searches what it shows
            val sel = if (tm) allowed else allowed.filter { it.kind != "thematic" }
            val r = if (sel.isEmpty()) emptyList() else withContext(Dispatchers.IO) { SearchEngine.search(store, sel, q, lv, tm) }
            results = r; searched = true; searching = false
            val tp = allowed.filter { it.kind == "thematic" }
            meaningHits = if (tm || tp.isEmpty()) emptyList() else withContext(Dispatchers.IO) { SearchEngine.meaning(store, tp, q) }
            suggestions = if (tm || !showSuggest || sel.isEmpty()) emptyList() else withContext(Dispatchers.IO) { SearchEngine.suggest(store, sel, q) }
        }
    }

    val thematicPacks get() = packs.filter { it.kind == "thematic" }

    fun onMeaningQuery(q: String) {
        mQuery = q; mJob?.cancel()
        if (q.isBlank()) { mResults = emptyList(); mSearched = false; return }
        mJob = viewModelScope.launch {
            delay(250)
            val r = withContext(Dispatchers.IO) { SearchEngine.meaning(store, thematicPacks, q) }
            mResults = r; mSearched = true
        }
    }

    fun pickMeaningPack(id: String) {
        mPack = id; mGroup = null; mSections = emptyList()
        viewModelScope.launch { mGroups = withContext(Dispatchers.IO) { SearchEngine.topics(store, id) } }
    }

    fun pickGroup(g: String?) {
        mGroup = g
        val p = mPack ?: return
        if (g == null) { mSections = emptyList(); return }
        viewModelScope.launch { mSections = withContext(Dispatchers.IO) { SearchEngine.sections(store, p, g) } }
    }

    var browsePack by mutableStateOf<String?>(null); private set
    var browseEntry by mutableStateOf<EntryDetail?>(null); private set
    var browsePrev by mutableStateOf<Pair<Long, String>?>(null); private set
    var browseNext by mutableStateOf<Pair<Long, String>?>(null); private set
    var browseLetter by mutableStateOf<String?>(null); private set

    /** Continuous browsing (the default): the dictionary reads like a printed book, entries one after another. */
    var browseContinuous by mutableStateOf(prefs.getBoolean("browse_cont", true))
    /** Immersive reading: a light tap on the book text hides the bars; another tap brings them back. */
    var browseImmersive by mutableStateOf(false)
    fun toggleImmersive() { browseImmersive = !browseImmersive }
    /** Reading footer: first/last visible entry and the 1-based position of the first one in book order. */
    var browseFirst by mutableStateOf<BrowseRow?>(null); private set
    var browseLast by mutableStateOf<BrowseRow?>(null); private set
    var browsePos by mutableStateOf(0); private set
    fun browseViewport(first: BrowseRow?, last: BrowseRow?) {
        if (first?.id == browseFirst?.id && last?.id == browseLast?.id) return
        browseFirst = first; browseLast = last
        val p = browsePack ?: return; val f = first ?: run { browsePos = 0; return }
        viewModelScope.launch {
            val pos = withContext(Dispatchers.IO) { SearchEngine.browsePosition(store, p, f.id, f.key, alphaFor(p)) }
            if (browsePack == p && browseFirst?.id == f.id) browsePos = pos
        }
    }
    val browseRows = mutableStateListOf<BrowseRow>()
    private var browseEnd by mutableStateOf(false)
    private var browseBusy = false
    fun chooseBrowseMode(on: Boolean) {
        if (on && browseEntry != null && browsePack?.let { !alphaFor(it) } == true) browseStartId = browseEntry!!.entryId
        browseContinuous = on; prefs.edit().putBoolean("browse_cont", on).apply()
        val first = browseFirst?.id ?: browseRows.firstOrNull()?.id
        if (on) startRows(browseLetter?.let { Normalizer.norm(it) }) else if (first != null) browsePack?.let { loadBrowseEntry(it, first) }
    }
    var browseGeneration by mutableStateOf(0); private set
    private var browseStartId = 0L
    private fun startRows(from: String?) {
        val p = browsePack ?: return
        browseGeneration++; browseRows.clear(); browseEnd = false; browseBusy = false; browseFirst = null; browseLast = null; browsePos = 0
        viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) { if (alphaFor(p)) SearchEngine.browse(store, p, from, true, 40) else SearchEngine.browseById(store, p, browseStartId, true, 40) }
            browseRows.addAll(rows); if (rows.size < 40) browseEnd = true
        }
    }
    fun browseMore() {
        val p = browsePack ?: return; val last = browseRows.lastOrNull() ?: return
        if (browseEnd || browseBusy) return
        browseBusy = true
        viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) { if (alphaFor(p)) SearchEngine.browse(store, p, last.key, false, 40) else SearchEngine.browseById(store, p, last.id, false, 40) }
            // rows with an identical key can repeat across the keyset boundary; keep ids unique
            val seen = browseRows.map { it.id }.toHashSet()
            browseRows.addAll(rows.filter { it.id !in seen }); if (rows.size < 40) browseEnd = true
            browseBusy = false
        }
    }

    fun browse(id: String) { browseStartId = 0L; browsePack = id; browseLetter = null; browseEntry = null; browseImmersive = false; tab = Tab.BROWSE; if (browseContinuous) startRows(null) else browseOpen(null) }

    fun browseThematic(id: String, fromId: Long = 0L) {
        browseStartId = fromId; browsePack = id; browseLetter = null; browseEntry = null
        browseImmersive = false; browseContinuous = true; tab = Tab.BROWSE; startRows(null)
    }

    fun browseJump(letter: String) { browseLetter = letter; if (browseContinuous) startRows(Normalizer.norm(letter)) else browseOpen(letter) }

    fun browseGoto(id: Long) { val p = browsePack ?: return; loadBrowseEntry(p, id) }

    private fun browseOpen(from: String?) {
        val p = browsePack ?: return
        viewModelScope.launch {
            val first = withContext(Dispatchers.IO) { (if (alphaFor(p)) SearchEngine.browse(store, p, from, true, 1) else SearchEngine.browseById(store, p, browseStartId, true, 1)).firstOrNull()?.id }
            if (first == null) { browseEntry = null; browsePrev = null; browseNext = null } else loadBrowseEntry(p, first)
        }
    }

    private fun loadBrowseEntry(p: String, id: Long) {
        viewModelScope.launch {
            val d = withContext(Dispatchers.IO) { SearchEngine.entry(store, packs, p, id) } ?: return@launch
            val prv = withContext(Dispatchers.IO) { SearchEngine.neighbor(store, p, id, -1, alphaFor(p)) }
            val nxt = withContext(Dispatchers.IO) { SearchEngine.neighbor(store, p, id, 1, alphaFor(p)) }
            browseEntry = d; browsePrev = prv; browseNext = nxt
        }
    }

    fun commitQuery() { if (query.isNotBlank()) viewModelScope.launch(Dispatchers.IO) { userDb.addQuery(query.trim()); refreshUser() } }

    fun open(packId: String, id: Long) {
        viewModelScope.launch {
            val d = withContext(Dispatchers.IO) { SearchEngine.entry(store, packs, packId, id) } ?: return@launch
            entry = d; compareHits = emptyList(); sameRoot = emptyList()
            withContext(Dispatchers.IO) {
                userDb.addHistory(Saved(packId, id, d.headword, d.packTitle, System.currentTimeMillis()))
                val fav = userDb.isFavorite(packId, id)
                val cmp = SearchEngine.compare(store, packs, d.rootNorm, d.headword).filter { !(it.packId == packId && it.entryId == id) }
                val sr = SearchEngine.sameRoot(store, packId, d.rootNorm, id)
                val alpha = alphaFor(packId)
                val prv = SearchEngine.neighbor(store, packId, id, -1, alpha)
                val nxt = SearchEngine.neighbor(store, packId, id, 1, alpha)
                withContext(Dispatchers.Main) { entryFav = fav; compareHits = cmp; sameRoot = sr; entryPrev = prv; entryNext = nxt }
                refreshUser()
            }
        }
    }

    fun closeEntry() { entry = null }

    fun toggleFavorite() {
        val e = entry ?: return; val on = !entryFav; entryFav = on
        viewModelScope.launch(Dispatchers.IO) { userDb.setFavorite(Saved(e.packId, e.entryId, e.headword, e.packTitle, System.currentTimeMillis()), on); refreshUser() }
    }

    fun removeFavorite(s: Saved) { viewModelScope.launch(Dispatchers.IO) { userDb.setFavorite(s, false); refreshUser(); if (entry?.entryId == s.entryId) entryFav = false } }
    fun clearHistory() { viewModelScope.launch(Dispatchers.IO) { userDb.clearHistory(); refreshUser() } }

    /** TEST BRANCH ONLY: parse every entry of the first pack and log what throws.
     *  The entry page falls back to plain text when the parse throws, so this counts the class. */
    fun scanParses() {
        viewModelScope.launch(Dispatchers.IO) {
            val p = store.list().firstOrNull()
            if (p == null) { android.util.Log.i("ParseScan", "no pack"); return@launch }
            var total = 0; var failed = 0; var id = 0L
            val msgs = LinkedHashMap<String, Int>()
            val ids = ArrayList<Long>()
            while (id < 20000L) {
                val body = store.body(p.id, id)
                if (body == null) { id++; continue }
                total++
                runCatching { Citations.parseBody(body, store.citations(p.id, id), store.origins(p.id, id)) }
                    .onFailure { t ->
                        failed++
                        val m = (t::class.java.simpleName + ": " + (t.message ?: "")).take(140)
                        msgs[m] = (msgs[m] ?: 0) + 1
                        if (ids.size < 12) ids.add(id)
                    }
                id++
            }
            android.util.Log.i("ParseScan", "pack=${p.id} total=$total failed=$failed")
            for ((m, n) in msgs.entries.sortedByDescending { it.value }) android.util.Log.i("ParseScan", "x$n  $m")
            android.util.Log.i("ParseScan", "example ids=$ids")
        }
    }

    fun install(uris: List<Uri>) {
        installing = true
        viewModelScope.launch(Dispatchers.IO) {
            var ok = 0; var bad = 0
            // TEST BRANCH ONLY: record what the picker handed over and what install() said about each one
            val diag = StringBuilder("picker uris=").append(uris.size).append('\n')
            for (u in uris) runCatching { getApplication<Application>().contentResolver.openInputStream(u)!!.use { store.install(it) } }
                .onSuccess { ok++; diag.append("ok ").append(u).append(" id=").append(it.id).append('\n') }
                .onFailure { bad++; diag.append("FAILED ").append(u).append(' ').append(it::class.java.name).append(": ").append(it.message).append('\n') }
            runCatching { java.io.File(getApplication<Application>().filesDir, "pick.log").writeText(diag.toString()) }
            android.util.Log.i("PackImport", diag.toString())
            val removed = (prefs.getStringSet("removed_packs", emptySet()) ?: emptySet()).toMutableSet()
            val p = store.list(); removed.removeAll(p.map { it.id }.toSet()); prefs.edit().putStringSet("removed_packs", removed).apply()
            withContext(Dispatchers.Main) {
                packs = p; installing = false
                message = if (bad == 0) "تم تثبيت $ok من الحزم" else "تم تثبيت $ok وتعذّر تثبيت $bad (ملف غير صالح)"
            }
            scheduleSearch(0)
        }
    }

    fun deletePack(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            store.delete(id)
            val removed = (prefs.getStringSet("removed_packs", emptySet()) ?: emptySet()) + id
            prefs.edit().putStringSet("removed_packs", removed).apply()
            val p = store.list()
            withContext(Dispatchers.Main) { packs = p; packFilter = packFilter - id; message = "تم حذف الحزمة" }
            scheduleSearch(0)
        }
    }
}
