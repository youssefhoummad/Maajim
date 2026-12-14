package com.temzit.maajim

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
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

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); applyIntent(intent) }

    /** Lets the UI test drive the app (query as base64 UTF-8, level, tab). No data leaves the device. */
    private fun applyIntent(i: Intent?) {
        i ?: return
        i.getStringExtra("tab")?.let { t -> Tab.values().firstOrNull { it.name.equals(t, true) }?.let { vm.tab = it } }
        i.getStringExtra("level")?.let { l -> Level.values().firstOrNull { it.name.equals(l, true) }?.let { vm.level = it } }
        if (i.hasExtra("text")) vm.textMode = i.getStringExtra("text") == "1"
        i.getStringExtra("qb64")?.let { vm.onQuery(String(android.util.Base64.decode(it, android.util.Base64.DEFAULT), Charsets.UTF_8)) }
        i.getStringExtra("mqb64")?.let { vm.onMeaningQuery(String(android.util.Base64.decode(it, android.util.Base64.DEFAULT), Charsets.UTF_8)) }
        i.getStringExtra("browse")?.let { vm.browse(it) }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        // The platform splash stays until the packs are in memory, then fades out - no timer, and no
        // second splash drawn by the app on top of it.
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // The system splash is only the ground colour behind the app's own animated opening: it
        // leaves on the first frame, so there is no white flash and no visible second splash.
        splash.setKeepOnScreenCondition { false }
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        applyIntent(intent)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                val dark = when (vm.themeMode) { "dark" -> true; "light" -> false; else -> androidx.compose.foundation.isSystemInDarkTheme() }
                MaajimTheme(vm.themeMode) {
                    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.install(it) }
                    val onInstall = { picker.launch(arrayOf("*/*")) }
                    val onShare = { text: String ->
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                    }
                    var animDone by remember { mutableStateOf(false) }
                    if (!animDone || !vm.ready) {
                        AnimatedSplash(if (dark) SplashArt.dark else SplashArt.ivory) { animDone = true }
                    } else {
                        BackHandler(enabled = vm.entry != null || vm.tab != Tab.HOME) {
                            if (vm.entry != null) vm.closeEntry() else if (vm.tab == Tab.MEANINGS && vm.mGroup != null) vm.pickGroup(null)
                            else if (vm.tab == Tab.HISTORY) vm.tab = Tab.SEARCH else if (vm.tab in listOf(Tab.PACKS, Tab.ABOUT, Tab.PRIVACY)) vm.tab = Tab.MORE else vm.tab = Tab.HOME
                        }
                        Column(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.background(MaterialTheme.colorScheme.background)) {
                            Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(headerBg()))
                            Box(Modifier.weight(1f)) {
                                if (vm.entry != null) EntryScreen(vm, onShare) else HomeScreen(vm, onInstall)
                            }
                        }
                    }
                }
            }
        }
    }
}
