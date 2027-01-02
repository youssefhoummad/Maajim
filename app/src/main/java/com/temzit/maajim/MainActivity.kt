package com.temzit.maajim

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.LayoutDirection

/** The point of the splash clock the UI test holds the opening at, or null to let it run. */
object SplashHold { var at: Float? = null }

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); applyIntent(intent) }

    /** Lets the UI test drive the app (query as base64 UTF-8, level, tab). No data leaves the device. */
    private fun applyIntent(i: Intent?) {
        i ?: return
        // قصدٌ يحمل شاشةً بعينها، أو يفتح ملف حزمة، لا يُلغي عليه الموضع المحفوظ: يُفتح ما جاء في القصد
        if (i.action == Intent.ACTION_VIEW || listOf("tab", "level", "text", "qb64", "mqb64", "browse").any { i.hasExtra(it) }) vm.skipRestore()
        // .maj opened from a file manager or from Downloads: straight into the pack installer, the
        // same validation and the same message as choosing the file by hand
        if (i.action == Intent.ACTION_VIEW) {
            val uri = i.data
            if (uri != null) {
                if (vm.entry != null) vm.closeEntry()
                vm.tab = Tab.PACKS
                vm.install(listOf(uri))
                return
            }
        }
        i.getStringExtra("tab")?.let { t -> Tab.values().firstOrNull { it.name.equals(t, true) }?.let { vm.tab = it } }
        i.getStringExtra("level")?.let { l -> Level.values().firstOrNull { it.name.equals(l, true) }?.let { vm.level = it } }
        if (i.hasExtra("text")) vm.textMode = i.getStringExtra("text") == "1"
        i.getStringExtra("qb64")?.let { vm.onQuery(String(android.util.Base64.decode(it, android.util.Base64.DEFAULT), Charsets.UTF_8)) }
        i.getStringExtra("mqb64")?.let { vm.onMeaningQuery(String(android.util.Base64.decode(it, android.util.Base64.DEFAULT), Charsets.UTF_8)) }
        // held splash for the UI test: --es splashhold 0.15 draws the opening at that point of its clock
        i.getStringExtra("splashhold")?.toFloatOrNull()?.let { SplashHold.at = it }
        i.getStringExtra("browse")?.let { p ->
            // "from" opens the continuous book at a given entry instead of at the start of the book,
            // so a test can read one long entry without walking everything before it
            val from = i.getLongExtra("from", 0L)
            if (from > 0L) vm.browseThematic(p, from) else vm.browse(p)
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        applyIntent(intent)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaajimTheme(vm.themeMode) {
                    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.install(it) }
                    val onInstall = { picker.launch(arrayOf("*/*")) }
                    val onShare = { text: String ->
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                    }
                    // The opening runs its full 1.5s, and longer only while the packs are still loading:
                    // an opening that flashes past in half a second reads as a bug, and the old fixed
                    // hold held a static screen where this one holds a moving one.
                    var opening by remember { mutableStateOf(true) }
                    BackHandler(enabled = vm.entry != null || vm.tab != Tab.HOME) {
                        if (vm.entry != null) vm.closeEntry() else if (vm.tab == Tab.MEANINGS && vm.mGroup != null) vm.pickGroup(null)
                        else if (vm.tab == Tab.HISTORY) vm.tab = Tab.SEARCH else if (vm.tab in listOf(Tab.PACKS, Tab.ABOUT, Tab.PRIVACY)) vm.tab = Tab.MORE else vm.tab = Tab.HOME
                    }
                    Column(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.background(MaterialTheme.colorScheme.background)) {
                        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(headerBg()))
                        Box(Modifier.weight(1f)) {
                            if (opening || (vm.installing && vm.packs.isEmpty())) SplashScreen(onDone = { opening = false }) else if (vm.entry != null || vm.opening) EntryScreen(vm, onShare) else HomeScreen(vm, onInstall)
                        }
                    }
                }
            }
        }
    }
}
