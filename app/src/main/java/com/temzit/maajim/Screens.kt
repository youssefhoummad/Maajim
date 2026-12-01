package com.temzit.maajim

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager

// ---------------------------------------------------------------- Home

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel, onInstall: () -> Unit) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) { vm.message?.let { snack.showSnackbar(it); vm.message = null } }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                val items = listOf(
                    Triple(Tab.SEARCH, "بحث", Icons.Default.Search), Triple(Tab.MEANINGS, "المعاني", Icons.Default.List),
                    Triple(Tab.FAVORITES, "المفضلة", Icons.Default.Favorite), Triple(Tab.HISTORY, "السجل", Icons.Default.DateRange),
                    Triple(Tab.MORE, "المزيد", Icons.Default.Settings),
                )
                for ((t, label, icon) in items) NavigationBarItem(
                    selected = vm.tab == t, onClick = { vm.tab = t }, modifier = Modifier.testTag("nav_" + t.name.lowercase()),
                    icon = { Icon(icon, null) }, label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.onPrimary, indicatorColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary),
                )
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (vm.tab) {
                Tab.SEARCH -> SearchTab(vm, onInstall)
                Tab.FAVORITES -> SavedList("المفضلة", "لا توجد مواد في المفضلة بعد. اضغط رمز القلب داخل أي مادة لحفظها.", vm.favorites, vm, null)
                Tab.HISTORY -> SavedList("السجل", "لم تفتح أي مادة بعد.", vm.history, vm, { vm.clearHistory() })
                Tab.MEANINGS -> MeaningsTab(vm, onInstall)
                Tab.MORE -> Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) { PacksTab(vm, onInstall); SettingsTab(vm) }
            }
        }
    }
}

@Composable
fun ScreenTitle(text: String, trailing: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchTab(vm: MainViewModel, onInstall: () -> Unit) {
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary).statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("معاجم", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.weight(1f))
            Text("لسان العرب وأخواته، دون إنترنت", style = MaterialTheme.typography.bodySmall, color = Gold)
        }
        OutlinedTextField(
            value = vm.query, onValueChange = vm::onQuery, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).testTag("search_field"),
            placeholder = { Text(if (vm.textMode) "ابحث في نصوص المعاجم" else "ابحث عن كلمة أو جذر") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (vm.query.isNotEmpty()) IconButton(onClick = { vm.onQuery("") }) { Icon(Icons.Default.Clear, "مسح") } },
            textStyle = TextStyle(fontFamily = AmiriFamily, fontSize = 20.sp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.commitQuery(); vm.scheduleSearch(0); focus.clearFocus() }),
            shape = RoundedCornerShape(14.dp),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !vm.textMode, onClick = { vm.onMode(false) }, label = { Text("الكلمة") }, modifier = Modifier.testTag("mode_word"))
            FilterChip(selected = vm.textMode, onClick = { vm.onMode(true) }, label = { Text("في النص (المعنى)") }, modifier = Modifier.testTag("mode_text"))
            Spacer(Modifier.width(8.dp))
            if (!vm.textMode) for (l in Level.values()) FilterChip(
                selected = vm.level == l, onClick = { vm.onLevel(l) }, label = { Text(l.label) }, modifier = Modifier.testTag("level_" + l.name.lowercase()),
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer),
            )
        }
        if (vm.packs.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in vm.packs) FilterChip(selected = p.id in vm.packFilter, onClick = { vm.togglePack(p.id) }, label = { Text(p.title, style = MaterialTheme.typography.labelMedium) })
        }
        Box(Modifier.fillMaxSize()) {
            when {
                vm.installing && vm.packs.isEmpty() -> Centered { CircularProgressIndicator(); Spacer(Modifier.height(12.dp)); Text("جارٍ تجهيز المعاجم…", style = MaterialTheme.typography.bodyMedium) }
                vm.packs.isEmpty() -> Centered {
                    Text("لا توجد معاجم مثبّتة", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("ثبّت حزمة معجم بصيغة ‎.maj‎ من ذاكرة الجهاز. لا يحتاج التطبيق إلى الإنترنت.", textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp)); Button(onClick = onInstall) { Text("اختيار ملف حزمة") }
                }
                vm.query.isBlank() -> RecentQueries(vm)
                vm.searched && vm.results.isEmpty() && !vm.searching -> Centered {
                    Text("لا نتائج لـ «${vm.query.trim()}»", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(if (vm.textMode) "جرّب كلمة أخرى." else "جرّب مستوى «صرفي» أو «جذر»، أو ابحث في النص.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(Modifier.fillMaxSize().testTag("results"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Text("${vm.results.size} نتيجة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("result_count")) }
                    items(vm.results, key = { it.packId + ":" + it.entryId }) { h -> HitCard(h, vm) }
                }
            }
        }
    }
}

@Composable
fun Centered(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, content = content)
}

@Composable
fun RecentQueries(vm: MainViewModel) {
    if (vm.recentQueries.isEmpty()) {
        Centered {
            Text("اكتب كلمة أو جذراً للبحث", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text("${vm.packs.sumOf { it.entries }} مادة في ${vm.packs.size} معاجم، كلها على جهازك.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else LazyColumn(contentPadding = PaddingValues(16.dp)) {
        item { Text("عمليات البحث الأخيرة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp)) }
        items(vm.recentQueries) { q ->
            Text(q, fontFamily = AmiriFamily, fontSize = 20.sp, modifier = Modifier.fillMaxWidth().clickable { vm.onQuery(q) }.padding(vertical = 10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
        }
    }
}

@Composable
fun HitCard(h: Hit, vm: MainViewModel) {
    Card(
        onClick = { vm.open(h.packId, h.entryId) }, shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth().testTag("hit"),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(h.headword, fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(h.packTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            }
            if (h.sub.isNotEmpty()) Text(h.sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(h.snippet, fontFamily = AmiriFamily, fontSize = 17.sp, lineHeight = 28.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun SavedList(title: String, empty: String, items: List<Saved>, vm: MainViewModel, onClear: (() -> Unit)?) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle(title) { if (onClear != null && items.isNotEmpty()) TextButton(onClick = onClear) { Text("مسح الكل") } }
        if (items.isEmpty()) Centered { Text(empty, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.packId + ":" + it.entryId }) { s ->
                Card(onClick = { vm.open(s.packId, s.entryId) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(s.headword, fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        Text(s.packTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        if (onClear == null) IconButton(onClick = { vm.removeFavorite(s) }) { Icon(Icons.Default.Close, "إزالة") }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Packs & settings

@Composable
fun PacksTab(vm: MainViewModel, onInstall: () -> Unit) {
    var confirm by remember { mutableStateOf<PackInfo?>(null) }
    Column(Modifier.fillMaxWidth()) {
        ScreenTitle("المعاجم")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (vm.installing) LinearProgressIndicator(Modifier.fillMaxWidth())
            for (p in vm.packs) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth().testTag("pack_" + p.id)) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.title, fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        IconButton(onClick = { confirm = p }) { Icon(Icons.Default.Delete, "حذف") }
                    }
                    Text(p.author, style = MaterialTheme.typography.bodyMedium)
                    Text("${p.entries} مادة، ${p.sizeBytes / 1_000_000} م.ب", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("الترخيص: ${p.licenseName}. ${p.note}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (vm.packs.isEmpty() && !vm.installing) Text("لا توجد حزم مثبّتة.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onInstall, modifier = Modifier.fillMaxWidth().testTag("install_pack")) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("تثبيت حزمة من ملف") }
            Text("الحزم ملفات بصيغة ‎.maj‎ تُنسخ إلى جهازك. لا يطلب التطبيق إذن الإنترنت ولا يرسل أي بيانات.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
        }
    }
    confirm?.let { p ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text("حذف «${p.title}»؟") }, text = { Text("يمكنك تثبيته مجدداً من ملف الحزمة.") },
            confirmButton = { TextButton(onClick = { vm.deletePack(p.id); confirm = null }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("إلغاء") } })
    }
}

@Composable
fun SettingsTab(vm: MainViewModel) {
    Column(Modifier.fillMaxWidth()) {
        ScreenTitle("الإعدادات")
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("المظهر", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((k, l) in listOf("system" to "حسب الجهاز", "light" to "فاتح", "dark" to "داكن")) FilterChip(selected = vm.themeMode == k, onClick = { vm.setPref(theme = k) }, label = { Text(l) }, modifier = Modifier.testTag("theme_$k"))
            }
            Text("خط المواد", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !vm.naskh, onClick = { vm.setPref(naskhFont = false) }, label = { Text("أميري") })
                FilterChip(selected = vm.naskh, onClick = { vm.setPref(naskhFont = true) }, label = { Text("نسخ") })
            }
            Text("حجم الخط: ${vm.entrySize}", style = MaterialTheme.typography.titleMedium)
            Slider(value = vm.entrySize.toFloat(), onValueChange = { vm.setPref(size = it.toInt()) }, valueRange = 14f..40f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("إظهار التشكيل", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(checked = vm.showTashkeel, onCheckedChange = { vm.setPref(tashkeel = it) })
            }
            HorizontalDivider()
            Text("عن التطبيق", style = MaterialTheme.typography.titleMedium)
            Text("معاجم 0.1.0. يعمل دون إنترنت ودون تتبّع ولا يطلب أي إذن. نصوص المعاجم من مجموعة mysamai/m3ajim (الترخيص CC BY-NC 4.0، للاستخدام غير التجاري مع نسبة العمل لأصحابه).", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ---------------------------------------------------------------- Entry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryScreen(vm: MainViewModel, onShare: (String) -> Unit) {
    val e = vm.entry ?: return
    val clip = LocalClipboardManager.current
    var showCompare by remember(e.packId, e.entryId) { mutableStateOf(false) }
    val body = remember(e, vm.showTashkeel) { if (vm.showTashkeel) e.body else Normalizer.plain(e.body) }
    val paragraphs = remember(body) { body.split('\n').map { it.trim() }.filter { it.isNotEmpty() } }
    val terms = remember(vm.query, vm.textMode, e) {
        if (vm.query.isBlank()) emptyList() else Normalizer.norm(vm.query).split(Regex("\\s+")).filter { it.length >= 2 }
    }
    val fam = if (vm.naskh) NaskhFamily else AmiriFamily
    val hl = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(color = MaterialTheme.colorScheme.primary) {
                Row(Modifier.statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = vm::closeEntry, modifier = Modifier.testTag("entry_back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = MaterialTheme.colorScheme.onPrimary) }
                    Text(e.headword, fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("entry_title"))
                    IconButton(onClick = vm::toggleFavorite, modifier = Modifier.testTag("fav_toggle")) { Icon(if (vm.entryFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "مفضلة", tint = Gold) }
                    IconButton(onClick = { clip.setText(AnnotatedString(cite(e) + "\n\n" + e.body)) }) { Icon(Icons.Default.Create, "نسخ", tint = MaterialTheme.colorScheme.onPrimary) }
                    IconButton(onClick = { onShare(cite(e) + "\n\n" + e.body) }) { Icon(Icons.Default.Share, "مشاركة", tint = MaterialTheme.colorScheme.onPrimary) }
                }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.setPref(size = vm.entrySize - 2) }) { Text("أ-") }
                    OutlinedButton(onClick = { vm.setPref(size = vm.entrySize + 2) }) { Text("أ+") }
                    OutlinedButton(onClick = { vm.setPref(tashkeel = !vm.showTashkeel) }) { Text(if (vm.showTashkeel) "إخفاء التشكيل" else "إظهار التشكيل") }
                }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize().testTag("entry_body"), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column {
                    Text(e.packTitle + " · " + e.author, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                    if (e.path.isNotEmpty()) Text(e.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("entry_path"))
                    if (vm.compareHits.isNotEmpty()) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !showCompare, onClick = { showCompare = false }, label = { Text("النص الأصلي") })
                        FilterChip(selected = showCompare, onClick = { showCompare = true }, label = { Text("مقارنة (${vm.compareHits.size})") }, modifier = Modifier.testTag("compare_tab"))
                    }
                }
            }
            if (showCompare) {
                item { Text("مواد من معاجم أخرى بالجذر نفسه", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(vm.compareHits) { h -> HitCard(h, vm) }
            } else {
                items(paragraphs.size) { i ->
                    val p = paragraphs[i]
                    Text(highlight(p, terms, hl), fontFamily = fam, fontSize = vm.entrySize.sp, lineHeight = (vm.entrySize * 1.75).sp, color = MaterialTheme.colorScheme.onSurface)
                }
                item {
                    HorizontalDivider(Modifier.padding(top = 12.dp))
                    Text("المصدر: ${cite(e)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    Text(e.citation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

fun cite(e: EntryDetail) = "${e.packTitle}، ${e.author}، " + (if (e.path.isNotEmpty()) "«${e.headword}»" else "مادة «${e.headword}»") + (if (e.page > 0) "، ج ${e.vol} ص ${e.page}" else "")

fun highlight(text: String, terms: List<String>, color: Color): AnnotatedString {
    if (terms.isEmpty()) return AnnotatedString(text)
    val (n, map) = Normalizer.normWithMap(text)
    val ranges = ArrayList<IntRange>()
    for (t in terms) { var i = n.indexOf(t); while (i >= 0 && ranges.size < 200) { ranges.add(map[i]..(map[i + t.length - 1])); i = n.indexOf(t, i + t.length) } }
    if (ranges.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        for (r in ranges) addStyle(SpanStyle(background = color, fontWeight = FontWeight.Bold), r.first, (r.last + 1).coerceAtMost(text.length))
    }
}

// ---------------------------------------------------------------- Meanings (thematic dictionaries)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeaningsTab(vm: MainViewModel, onInstall: () -> Unit) {
    val packs = vm.thematicPacks
    LaunchedEffect(packs.map { it.id }) { if (packs.isNotEmpty() && (vm.mPack == null || packs.none { it.id == vm.mPack })) vm.pickMeaningPack(packs.first().id) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary).statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("المعاني", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.weight(1f))
            Text("المعاجم الموضوعية: من المعنى إلى اللفظ", style = MaterialTheme.typography.bodySmall, color = Gold)
        }
        if (packs.isEmpty()) {
            Centered {
                Text("لا يوجد معجم موضوعي مثبّت", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text("ثبّت حزمة «المخصص» أو «فقه اللغة» لتتصفح الألفاظ بحسب الموضوع.", textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp)); Button(onClick = onInstall) { Text("اختيار ملف حزمة") }
            }
            return@Column
        }
        OutlinedTextField(
            value = vm.mQuery, onValueChange = vm::onMeaningQuery, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).testTag("meaning_field"),
            placeholder = { Text("ابحث بالمعنى: الخيل، الشيب، المطر…") }, leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (vm.mQuery.isNotEmpty()) IconButton(onClick = { vm.onMeaningQuery("") }) { Icon(Icons.Default.Clear, "مسح") } },
            textStyle = TextStyle(fontFamily = AmiriFamily, fontSize = 20.sp), shape = RoundedCornerShape(14.dp),
        )
        if (vm.mQuery.isNotBlank()) {
            if (vm.mSearched && vm.mResults.isEmpty()) Centered { Text("لا نتائج لـ «${vm.mQuery.trim()}»", style = MaterialTheme.typography.titleMedium) }
            else LazyColumn(Modifier.fillMaxSize().testTag("meaning_results"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text("${vm.mResults.size} نتيجة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(vm.mResults, key = { it.packId + ":" + it.entryId }) { h -> HitCard(h, vm) }
            }
            return@Column
        }
        if (packs.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in packs) FilterChip(selected = vm.mPack == p.id, onClick = { vm.pickMeaningPack(p.id) }, label = { Text(p.title) })
        }
        val g = vm.mGroup
        if (g == null) {
            val p = packs.firstOrNull { it.id == vm.mPack }
            LazyColumn(Modifier.fillMaxSize().testTag("topics"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p != null) item { Text("${p.title} · ${p.author}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 4.dp)) }
                items(vm.mGroups, key = { it.title }) { t ->
                    Card(onClick = { vm.pickGroup(t.title) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth().testTag("topic")) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t.title, fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 21.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            Text("${t.count}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.pickGroup(null) }, modifier = Modifier.testTag("topic_back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
                Text(g, fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
            }
            LazyColumn(Modifier.fillMaxSize().testTag("sections"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                var last = "\u0000"
                for (s in vm.mSections) {
                    if (s.path2 != last) { last = s.path2; val h = s.path2; if (h.isNotEmpty()) item(key = "h:" + h) { Text(h, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 10.dp)) } }
                    item(key = "s:" + s.entryId) {
                        Card(onClick = { vm.open(vm.mPack!!, s.entryId) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth().testTag("section")) {
                            Column(Modifier.padding(14.dp)) {
                                Text(s.title, fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
                                Text(s.snippet, fontFamily = AmiriFamily, fontSize = 16.sp, lineHeight = 26.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}
