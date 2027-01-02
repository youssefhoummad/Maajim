package com.temzit.maajim

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import kotlin.math.roundToInt
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import android.util.Log
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.activity.compose.BackHandler

// ---------------------------------------------------------------- Home

/**
 * شريط يردّ مساحته وهو يزحف خارج الشاشة.
 *
 * الشريط يُرسم كاملًا داخل صندوقٍ يقصر بارتفاع الزحف، فيأخذ المحتوى المساحة التي يتركها بدل أن تبقى
 * بلاصة محجوزة أو مستطيل فارغ مكانه. القياس يؤخذ من الشريط نفسه لا من رقم ثابت، فحجمه يتبع الخط
 * وإعدادات النظام.
 */
@Composable
fun SlidingBar(shift: Float, fromTop: Boolean, bar: @Composable () -> Unit) {
    val d = LocalDensity.current
    // التقدير الأول يمنع إطارًا بلا شريط قبل أول قياس
    var h by remember { mutableStateOf(with(d) { 56.dp.toPx() }) }
    val room = with(d) { (h * (1f - shift)).coerceAtLeast(0f).toDp() }
    Box(Modifier.fillMaxWidth().height(room).clipToBounds()) {
        Box(Modifier.fillMaxWidth()
            .wrapContentHeight(align = if (fromTop) Alignment.Top else Alignment.Bottom, unbounded = true)
            .onSizeChanged { if (it.height > 0) h = it.height.toFloat() }
            .offset { androidx.compose.ui.unit.IntOffset(0, ((if (fromTop) -1 else 1) * (h * shift)).roundToInt()) }
            .alpha(1f - shift)) { bar() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel, onInstall: () -> Unit) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) { vm.message?.let { snack.showSnackbar(it); vm.message = null } }
    // في التصفح المستمر يزحف الشريط السفلي مع التمرير بدل أن يختفي فجأة، ومساحته تعود للمحتوى
    val bShift = if (vm.tab == Tab.BROWSE && vm.browseContinuous) vm.chromeShift else 0f
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val dens = androidx.compose.ui.platform.LocalDensity.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        // الشريط السفلي داخل الصفحة نفسها لا في Scaffold: ارتفاعه هو ارتفاعه المقيس، فإذا اختفى
        // اختفت مساحته معه، ولم يبق تحت آخر سطر مستطيل فارغ يحجز مكانه
        Column(Modifier.padding(pad).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().testTag("page_box")
                .onSizeChanged {
                    Log.d("MaajimBox", "page ${it.width}x${it.height} padTop=${pad.calculateTopPadding().value} padBottom=${pad.calculateBottomPadding().value} shift=$bShift tab=${vm.tab} screen=${cfg.screenHeightDp}dp dens=${dens.density}")
                }) {
                // على الشاشة العريضة يُحدّ عرض عمود القراءة ويُوسّط: السطر العربي الممتد على لوح متعب
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.fillMaxHeight().widthIn(max = 760.dp).fillMaxWidth()) {
                when (vm.tab) {
                    Tab.HOME -> HomeTab(vm)
                    Tab.SEARCH -> SearchTab(vm, onInstall)
                    Tab.FAVORITES -> SavedList(if (vm.favorites.isEmpty()) "المفضلة" else "المفضلة · ${vm.favorites.size}", "لا توجد مواد في المفضلة بعد. احفظ أي مادة من قائمة الخيارات ⋮ داخل صفحتها.", vm.favorites, vm, null)
                    Tab.HISTORY -> HistoryScreen(vm)
                    Tab.MEANINGS -> MeaningsTab(vm, onInstall)
                    Tab.MORE -> SettingsTab(vm)
                    Tab.PACKS -> PacksScreen(vm, onInstall)
                    Tab.ABOUT -> AboutScreen(vm)
                    Tab.PRIVACY -> PrivacyScreen(vm)
                    Tab.BROWSE -> BrowseScreen(vm)
                }
                }
                }
            }
            if (vm.tab != Tab.SEARCH && bShift < 1f) SlidingBar(bShift, fromTop = false) { Row(Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(30.dp), color = Petrol.copy(alpha = 0.95f), shadowElevation = 4.dp, modifier = Modifier.weight(1f).height(60.dp)) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        NavTab("الرئيسية", Icons.Default.Home, vm.tab == Tab.HOME, Modifier.weight(1f).testTag("nav_home")) { vm.tab = Tab.HOME }
                        NavTab("المفضلة", Icons.Default.Favorite, vm.tab == Tab.FAVORITES, Modifier.weight(1f).testTag("nav_favorites")) { vm.tab = Tab.FAVORITES }
                        NavTab("المزيد", Icons.Default.Settings, vm.tab in listOf(Tab.MORE, Tab.PACKS, Tab.ABOUT, Tab.PRIVACY), Modifier.weight(1f).testTag("nav_more")) { vm.tab = Tab.MORE }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Surface(onClick = { vm.tab = Tab.SEARCH }, shape = CircleShape, color = Petrol.copy(alpha = 0.95f), shadowElevation = 4.dp, modifier = Modifier.size(60.dp).testTag("nav_search")) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Search, "البحث", tint = if (vm.tab in listOf(Tab.SEARCH, Tab.MEANINGS, Tab.HISTORY)) Color.White else Color.White.copy(alpha = 0.75f))
                    }
                }
            }
        }
    }
}
}

@Composable
fun ScreenTitle(text: String, topInset: Boolean = true, trailing: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().background(headerBg()).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.headlineMedium, color = Ivory, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Shared top bar: back arrow, centered title, optional subtitle. */
@Composable
fun ScreenHeader(title: String, subtitle: String? = null, onBack: () -> Unit) {
    Surface(color = headerBg()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Ivory) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = Ivory)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Ivory.copy(alpha = 0.85f))
            }
            Spacer(Modifier.width(48.dp))
        }
    }
}

@Composable
fun Centered(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, content = content)
}

@Composable
fun RecentQueries(vm: MainViewModel) {
    LazyColumn(Modifier.testTag("recent"), contentPadding = PaddingValues(16.dp)) {
        item { AvailablePacks(vm); Spacer(Modifier.height(12.dp)) }
        if (vm.recentQueries.isEmpty()) item { Text("اكتب كلمة أو جذراً للبحث. كل المعاجم على جهازك.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) }
        else item { Text("عمليات البحث الأخيرة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp)) }
        items(vm.recentQueries) { q ->
            Text(q, fontFamily = NaskhFamily, fontSize = 20.sp, modifier = Modifier.fillMaxWidth().clickable { vm.onQuery(q) }.padding(vertical = 10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
        }
    }
}

@Composable
fun SavedList(title: String, empty: String, items: List<Saved>, vm: MainViewModel, onClear: (() -> Unit)?) {
    // المفضلة تكبر مع الاستعمال: تجميع اختياري بحسب المعجم يجعلها قابلة للتصفح
    var grouped by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle(title) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onClear == null && items.size > 3) TextButton(onClick = { grouped = !grouped }, modifier = Modifier.testTag("fav_group")) {
                    Text(if (grouped) "بلا تجميع" else "تجميع بحسب المعجم", color = Gold)
                }
                if (onClear != null && items.isNotEmpty()) TextButton(onClick = onClear, colors = ButtonDefaults.textButtonColors(contentColor = Gold)) { Text("مسح الكل") }
            }
        }
        if (items.isEmpty()) Centered { Text(empty, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else LazyColumn(contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (grouped) for ((packId, group) in items.groupBy { it.packId }) {
                item(key = "h:" + packId) {
                    Text(group.first().packTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 6.dp).testTag("fav_group_head"))
                }
                items(group, key = { it.packId + ":" + it.entryId }) { s -> FavRow(s, vm, onClear) }
            } else
            items(items, key = { it.packId + ":" + it.entryId }) { s -> FavRow(s, vm, onClear) }
        }
    }
}

@Composable
private fun FavRow(s: Saved, vm: MainViewModel, onClear: (() -> Unit)?) {
    Card(onClick = { vm.open(s.packId, s.entryId) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.headword, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MaterialTheme.colorScheme.primary)
                Text(s.packTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            }
            BookBadge(s.packTitle, vm.packIndex(s.packId), 40.dp, 54.dp)
            if (onClear == null) IconButton(onClick = { vm.removeFavorite(s) }) { Icon(Icons.Default.Close, "إزالة") }
        }
    }
}

// ---------------------------------------------------------------- Packs & settings

@Composable
fun PacksTab(vm: MainViewModel, onInstall: () -> Unit, header: Boolean = true) {
    var confirm by remember { mutableStateOf<PackInfo?>(null) }
    Column(Modifier.fillMaxWidth()) {
        if (header) ScreenTitle("المعاجم")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (vm.installing) LinearProgressIndicator(Modifier.fillMaxWidth())
            for (p in vm.packs) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth().testTag("pack_" + p.id)) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.title, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        IconButton(onClick = { confirm = p }) { Icon(Icons.Default.Delete, "إزالة") }
                    }
                    Text(p.author, style = MaterialTheme.typography.bodyMedium)
                    Text("${p.entries} مادة، ${p.sizeBytes / 1_000_000} م.ب", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (vm.packs.isEmpty() && !vm.installing) Text("لا توجد حزم مثبّتة.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onInstall, modifier = Modifier.fillMaxWidth().testTag("install_pack")) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("تثبيت حزمة من ملف") }
            Text("الحزم ملفات بصيغة ‎.maj‎ تُنسخ إلى جهازك. لا يطلب التطبيق إذن الإنترنت ولا يرسل أي بيانات.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // سطر ترخيص واحد أسفل الشاشة بدل سطرين تحت كل معجم
            val licences = vm.packs.map { it.licenseName }.distinct()
            if (licences.isNotEmpty()) Text("الترخيص: " + licences.joinToString(" و "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("licence_line"))
            if (vm.removedCount > 0) OutlinedButton(onClick = { vm.restoreBundled() }, modifier = Modifier.fillMaxWidth().testTag("restore_packs")) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("استعادة المعاجم المضمَّنة") }
            Spacer(Modifier.height(96.dp))
        }
    }
    confirm?.let { p ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text("إزالة «${p.title}»؟") }, text = { Text("المعجم مضمَّن في التطبيق. يمكنك استعادته من «استعادة المعاجم المضمَّنة» أسفل هذه الشاشة.") },
            confirmButton = { TextButton(onClick = { vm.deletePack(p.id); confirm = null }) { Text("إزالة") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("إلغاء") } })
    }
}

// ---------------------------------------------------------------- Entry

/** Overlapping-rectangles copy icon (Material content_copy), drawn as a vector so no stock edit icon reads as "edit". */
private val CopyIcon: ImageVector = ImageVector.Builder(
    name = "ContentCopy", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f
).addPath(
    pathData = addPathNodes("M16,1H4c-1.1,0 -2,0.9 -2,2v14h2V3h12V1zM19,5H8c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h11c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2zM19,21H8V7h11v14z"),
    fill = SolidColor(Color.Black)
).build()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryScreen(vm: MainViewModel, onShare: (String) -> Unit) {
    val e = vm.entry
    if (e == null) { EntryLoading(vm); return }
    val clip = LocalClipboardManager.current
    var showCompare by remember(e.packId, e.entryId) { mutableStateOf(false) }
    val body = remember(e, vm.showTashkeel) { if (vm.showTashkeel) e.body else Normalizer.plain(e.body) }
    val terms = remember(vm.query, vm.textMode, e) {
        if (vm.query.isBlank()) emptyList() else Normalizer.norm(vm.query).split(Regex("\\s+")).filter { it.length >= 2 }
    }
    val fam = entryFontOf(vm.entryFont, vm.customFont)
    val hl = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
    val full = cite(e) + "\n\n" + e.body
    var aaSheet by remember { mutableStateOf(false) }
    // زر الرجوع يغلق اللوحة أولاً، ولا يخرج من المادة
    BackHandler(enabled = aaSheet) { aaSheet = false }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(color = headerBg()) {
                Row(Modifier.padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = vm::closeEntry, modifier = Modifier.testTag("entry_back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Ivory) }
                    // في صفحة المقارنة لا اسم معجم في الشريط: كل بطاقة تحمل اسم معجمها
                    if (!showCompare) Text(e.packTitle, style = MaterialTheme.typography.titleLarge, color = Ivory, textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1)
                    else Spacer(Modifier.weight(1f))
                    if (vm.compareHits.isNotEmpty()) TextButton(onClick = { showCompare = !showCompare }, modifier = Modifier.testTag("compare_tab")) { Text("مقارنة", color = if (showCompare) Gold else Ivory, fontWeight = FontWeight.Bold) }
                    IconButton(onClick = { aaSheet = true }, modifier = Modifier.testTag("aa")) { Text("Aa", color = Ivory, fontWeight = FontWeight.Bold) }
                    Box {
                        var menu by remember { mutableStateOf(false) }
                        IconButton(onClick = { menu = true }, modifier = Modifier.testTag("entry_more")) { Icon(Icons.Default.MoreVert, "خيارات", tint = Ivory) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("نسخ") }, leadingIcon = { Icon(CopyIcon, null) }, onClick = { menu = false; clip.setText(AnnotatedString(full)); vm.message = "تم النسخ" }, modifier = Modifier.testTag("act_copy").semantics { contentDescription = "نسخ المادة" })
                            DropdownMenuItem(text = { Text(if (vm.entryFav) "إزالة من المفضلة" else "مفضلة") }, leadingIcon = { Icon(if (vm.entryFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null) }, onClick = { menu = false; vm.toggleFavorite() }, modifier = Modifier.testTag("act_fav_menu").semantics { contentDescription = if (vm.entryFav) "إزالة من المفضلة" else "إضافة إلى المفضلة" })
                            DropdownMenuItem(text = { Text("مشاركة") }, leadingIcon = { Icon(Icons.Default.Share, null) }, onClick = { menu = false; onShare(full) }, modifier = Modifier.testTag("act_share").semantics { contentDescription = "مشاركة المادة" })
                        }
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize()) {
        if (showCompare) {
            // صفحة المقارنة: لا عنوان معجم ولا سنة، والبطاقات في وسط الشاشة، والتلميح في أسفلها،
            // والصفحة كلها من تحت الشريط إلى شريط الأسفل سطح سحب واحد
            ComparePage(vm, Modifier.padding(pad))
        } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.padding(pad).fillMaxHeight().widthIn(max = 760.dp).fillMaxWidth().testTag("entry_body"), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(e.packTitle, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = MaterialTheme.colorScheme.primary)
                        Text(e.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (e.path.isNotEmpty()) Text(e.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 2.dp).testTag("entry_path"))
                    }
                }
            }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
                        Column {
                            SelectionContainer {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                EntryBody(
                                    packId = e.packId, body = body,
                                    verified = remember(e.packId, e.entryId) { vm.store.citations(e.packId, e.entryId) },
                                    origins = remember(e.packId, e.entryId) { vm.store.origins(e.packId, e.entryId) },
                                    scholars = remember(e.packId, e.entryId) { vm.store.scholars(e.packId, e.entryId) },
                                    headword = e.headword,
                                    terms = terms, hl = hl, fam = fam,
                                    size = vm.entrySize.sp, lineHeight = (vm.entrySize * vm.lineSpacing).sp,
                                    leadColor = MaterialTheme.colorScheme.primary,
                                )
                            }
                            }
                        }
                    }
                }
                if (vm.sameRoot.isNotEmpty()) {
                    item { Text("من الجذر نفسه في هذا المعجم", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface) }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("same_root")) {
                            items(vm.sameRoot, key = { it.first }) { (id, hw) ->
                                Surface(onClick = { vm.open(e.packId, id) }, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                                    Text(hw, fontFamily = NaskhFamily, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                                }
                            }
                        }
                    }
                }
                if (vm.compareHits.isNotEmpty()) {
                    item { Text("من المعاجم الأخرى", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("others_title")) }
                    items(vm.compareHits.take(3)) { h -> HitCard(h, vm, showBadge = false, respectTashkeel = true) }
                }
                item {
                    // السابقة والتالية بكلمتيهما أسفل المادة، كما في تصفح الكتاب: قراءة المعجم متتابعة
                    if (vm.entryPrev != null || vm.entryNext != null) Row(Modifier.fillMaxWidth().testTag("entry_step"), verticalAlignment = Alignment.CenterVertically) {
                        NeighborButton(vm.entryPrev, prev = true, modifier = Modifier.weight(1f)) { vm.step(-1) }
                        NeighborButton(vm.entryNext, prev = false, modifier = Modifier.weight(1f)) { vm.step(1) }
                    }
                }
                item {
                    Text("المصدر: ${cite(e)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(e.citation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                }
        }
        }
        }
        // اللوحة تُرسم آخراً فوق الصفحة: ما يُرسم بعدها يغطيها، فلا تُرى ولا تُلمس
        if (aaSheet) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.32f)).clickable { aaSheet = false })
            Box(Modifier.align(Alignment.BottomCenter)) { AaPanel(vm) { aaSheet = false } }
        }
        }
    }
}

/** صفحة المادة قبل أن يصل نصّها: إطارها كما ستكون، فلا تُقرأ الضغطة كعطل. */
@Composable
private fun EntryLoading(vm: MainViewModel) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
        Surface(color = headerBg()) {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::closeEntry, modifier = Modifier.testTag("entry_back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Ivory) }
                Spacer(Modifier.weight(1f))
            }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp).testTag("entry_loading"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(160.dp).height(26.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest))
            Box(Modifier.width(110.dp).height(16.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainer))
            Spacer(Modifier.height(6.dp))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(7) { i -> Box(Modifier.fillMaxWidth(if (i == 6) 0.55f else 1f).height(16.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) }
                }
            }
        }
    }
}

/** لوحة واحدة لحجم الخط وتباعده والتشكيل والخط، تُفتح من Aa؛ الشريط يبقى للرجوع والمقارنة و⋮.
 *  ترسم في نافذة الصفحة نفسها لا في نافذة منبثقة، فيراها كل قارئ شاشة. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AaPanel(vm: MainViewModel, onClose: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth().testTag("aa_sheet")) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("حجم الخط", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.setPref(size = (vm.entrySize - 4).coerceAtLeast(14)) }, modifier = Modifier.testTag("size_down")) { Text("أ−") }
                Text("${vm.entrySize}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("size_value"))
                TextButton(onClick = { vm.setPref(size = (vm.entrySize + 4).coerceAtMost(40)) }, modifier = Modifier.testTag("size_up")) { Text("أ+") }
            }
            SimpleSlider(vm.entrySize.toFloat(), 14f, 40f, Modifier.fillMaxWidth().testTag("entry_size_slider")) { vm.setPref(size = it.toInt()) }
            Text("تباعد الأسطر: \u2066${(vm.lineSpacing * 100).toInt()}%\u2069", style = MaterialTheme.typography.titleSmall)
            SimpleSlider(vm.lineSpacing, 1.3f, 2.6f, Modifier.fillMaxWidth().testTag("entry_spacing_slider")) { vm.setPref(spacing = (it * 20).toInt() / 20f) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("إظهار التشكيل", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = vm.showTashkeel, onCheckedChange = { vm.setPref(tashkeel = it) }, modifier = Modifier.testTag("tashkeel_toggle"))
            }
            Text("الخط", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = vm.entryFont == "amiri", onClick = { vm.setPref(font = "amiri") }, label = { Text("أميري") }, modifier = Modifier.testTag("sheet_font_amiri"))
                FilterChip(selected = vm.entryFont == "system", onClick = { vm.setPref(font = "system") }, label = { Text("النظام") }, modifier = Modifier.testTag("sheet_font_system"))
                if (vm.customFont != null) FilterChip(selected = vm.entryFont == "custom", onClick = { vm.setPref(font = "custom") }, label = { Text(vm.customFontName ?: "خط من الجهاز", maxLines = 1, overflow = TextOverflow.Ellipsis) }, modifier = Modifier.testTag("sheet_font_custom"))
            }
            TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth().testTag("aa_close")) { Text("تم") }
        }
    }
}

/** Almaared-style bottom tab: active shows icon + label on a light pill, inactive is label only. */
@Composable
private fun NavTab(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(RoundedCornerShape(20.dp)).then(if (selected) Modifier.background(Color(0xFFD9E8E4)) else Modifier).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected) { Icon(icon, null, tint = PetrolDark, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(6.dp)) }
            Text(label, fontSize = 14.sp, color = if (selected) PetrolDark else Color.White.copy(alpha = 0.8f), maxLines = 1)
        }
    }
}

fun cite(e: EntryDetail) = "${e.packTitle}، ${e.author}، " + (if (e.path.isNotEmpty()) "«${e.headword}»" else "مادة «${e.headword}»") + (if (e.page > 0) "، ج ${e.vol} ص ${e.page}" else "")

/** One value sampled across the four slots of the reference deck: front, then each card behind. */
private fun deckValue(a: Float, b: Float, c: Float, d: Float, t: Float): Float {
    val x = (t.coerceIn(0f, 1f)) * 3f
    val i = x.toInt().coerceAtMost(2)
    val f = x - i
    return when (i) {
        0 -> a + (b - a) * f
        1 -> b + (c - b) * f
        else -> c + (d - c) * f
    }
}

/**
 * The comparison page: the deck of the reference in the middle of the page, its caption at the bottom,
 * and the whole page - the cards, the empty space around them and the space under the caption - one
 * surface for a vertical drag. A drag down sends the front card to the back of the stack and a drag up
 * brings the back one forward; a horizontal drag leaves the order alone. A tap on a card opens it where
 * it is: the card grows and shows its whole text, and the other cards stay around it.
 */
@Composable
private fun ComparePage(vm: MainViewModel, modifier: Modifier) {
    val keys = vm.compareHits.map { it.packId to it.entryId }
    var order by remember(keys) { mutableStateOf(keys.indices.toList()) }
    var fingerDown by remember(keys) { mutableStateOf(false) }
    var dragAcc by remember(keys) { mutableStateOf(0f) }
    var open by remember(keys) { mutableStateOf<Int?>(null) }
    val step = with(LocalDensity.current) { 60.dp.toPx() }
    Column(
        modifier.fillMaxSize()
            .pointerInput(keys, order) {
                detectVerticalDragGestures(
                    onDragStart = { fingerDown = true; dragAcc = 0f },
                    onDragEnd = {
                        if (open == null) {
                            if (dragAcc > step) order = order.drop(1) + order.first()
                            else if (dragAcc < -step) order = listOf(order.last()) + order.dropLast(1)
                        }
                        fingerDown = false; dragAcc = 0f
                    },
                    onDragCancel = { fingerDown = false; dragAcc = 0f },
                ) { change, dy -> change.consume(); dragAcc += dy }
            }
            .testTag("compare_page"),
    ) {
        Spacer(Modifier.weight(1f))
        CompareStack(vm, order, fingerDown, dragAcc, open) { i -> open = if (open == i) null else i }
        // موضع البطاقة الظاهرة من المجموعة: يُقرأ بنظرة بدل عدّ البطاقات بالسحب
        val cur = open ?: order.firstOrNull()
        val curHit = cur?.let { vm.compareHits.getOrNull(it) }
        if (curHit != null) Text(
            "${curHit.packTitle} · ${(order.indexOf(cur) + 1).coerceAtLeast(1)} من ${order.size}",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().testTag("deck_pos"),
        )
        Spacer(Modifier.weight(1f))
        Text(
            "اسحب لأعلى أو لأسفل من أي موضع هنا لتغيير الترتيب، واضغط البطاقة لتقرأها كاملة",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp).testTag("deck_hint"),
        )
    }
}

/**
 * The deck itself. Each card carries its own animation state through a reorder (keyed by its index in
 * the hits), so the card that leaves the front is seen travelling under the others - downwards for a
 * drag down, upwards for a drag up - instead of the front card quietly changing its text.
 */
@Composable
fun CompareStack(vm: MainViewModel, order: List<Int>, fingerDown: Boolean, dragAcc: Float, open: Int?, onCardTap: (Int) -> Unit) {
    val hits = vm.compareHits
    if (hits.isEmpty()) return
    val cardHeight = 196.dp
    val move = tween<Float>(800, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
    val moveDp = tween<androidx.compose.ui.unit.Dp>(800, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
    val dim = tween<Float>(600)
    val stageH by animateDpAsState(if (open == null) 238.dp else 560.dp, moveDp, label = "stage")
    BoxWithConstraints(Modifier.fillMaxWidth().height(stageH)) {
        // الفتحة تتسع للبطاقات على شاشة الهاتف: أقصى انزياح للطرفين يبقيها داخل العرض
        val fanOuterScale = 0.62f
        val outerX = (maxWidth.value / 2f) - (maxWidth.value * fanOuterScale / 2f) - 6f
        val n = order.size
        val dragDp = with(LocalDensity.current) { dragAcc.toDp().value }
        order.forEachIndexed { depth, i ->
            key(i) {
                val h = hits[i]
                val expanded = open == i
                val t = if (n <= 1) 0f else depth.toFloat() / (n - 1)
                val lifted = fingerDown && depth == 0
                // السكون
                val restScale = deckValue(1.000f, 0.970f, 0.942f, 0.915f, t)
                val restY = deckValue(0f, 9.7f, 18.8f, 27.5f, t)
                val restRot = deckValue(-3f, 2f, -2f, 3f, t)
                val restBright = deckValue(1f, 0.85f, 0.72f, 0.60f, t)
                // الفتح: قوس، والطرفان أعلى وأميل
                val fanScale = deckValue(0.66f, 0.68f, 0.68f, 0.66f, t)
                val fanX = deckValue(-outerX, -outerX * 0.33f, outerX * 0.33f, outerX, t)
                val fanY = deckValue(-14f, 8f, 8f, -14f, t)
                val fanRot = deckValue(-10f, -3f, 3f, 10f, t)
                // بطاقة مفتوحة: الباقي يتراجع تحتها ويبقى ظاهرًا في شريط أسفلها
                val openTop = stageH.value - 104f
                val targetScale = when {
                    expanded -> 1f
                    open != null -> 0.50f
                    fingerDown -> fanScale * (if (lifted) 1.06f else 1f)
                    else -> restScale
                }
                val targetX = if (expanded || open != null || !fingerDown) 0f else fanX
                val targetY = when {
                    expanded -> 0f
                    open != null -> openTop + 6f + depth * 40f
                    fingerDown -> fanY + (if (lifted) -20f else 0f)
                    else -> restY
                }
                val targetRot = if (expanded || open != null) 0f else if (fingerDown) fanRot else restRot
                val targetBright = if (expanded || fingerDown || open != null) 1f else restBright
                val sx by animateFloatAsState(targetScale, move, label = "sx$i")
                val tx by animateFloatAsState(targetX, move, label = "tx$i")
                val ty by animateFloatAsState(targetY + (if (lifted) dragDp else 0f), move, label = "ty$i")
                val rz by animateFloatAsState(targetRot, move, label = "rz$i")
                val br by animateFloatAsState(targetBright, dim, label = "br$i")
                // المقتطف أربعة أسطر: نصّ المادة من أولها، لا نافذة البحث القصيرة، فالسطر الرابع
                // يمتلئ حين يكون في المادة أكثر، والبطاقة المفتوحة تعرض المادة كلها
                val full = remember(i) { vm.store.body(h.packId, h.entryId) ?: h.snippet }
                val shown = remember(full, vm.showTashkeel) { if (vm.showTashkeel) full else Normalizer.plain(full) }
                val excerpt = remember(shown) { if (shown.length > 420) shown.substring(0, 420) else shown }
                Card(
                    onClick = { onCardTap(i) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    elevation = CardDefaults.cardElevation(defaultElevation = if (lifted || expanded) 16.dp else 8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                        .height(if (expanded) stageH - 96.dp else cardHeight)
                        .graphicsLayer {
                            translationX = tx.dp.toPx()
                            translationY = ty.dp.toPx()
                            scaleX = sx; scaleY = sx
                            rotationZ = rz
                        }
                        .zIndex(if (expanded) 200f else if (lifted) 100f else (n - depth).toFloat())
                        .semantics { contentDescription = h.packTitle }
                        .testTag("cmp_card"),
                ) {
                    Box {
                        Column(Modifier.padding(14.dp).fillMaxHeight()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Text(h.packTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("cmp_name"))
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.Top, modifier = Modifier.weight(1f)) {
                                BookBadge(h.packTitle, vm.packIndex(h.packId), w = 85.dp, h = 112.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(
                                    Modifier.weight(1f).then(if (expanded) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                                ) {
                                    Text(h.headword, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        if (expanded) shown else excerpt,
                                        fontFamily = entryFontOf(vm.entryFont, vm.customFont), fontSize = 16.sp, lineHeight = 26.sp,
                                        maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (expanded) TextButton(onClick = { vm.open(h.packId, h.entryId) }, modifier = Modifier.testTag("open_entry_from_card")) { Text("افتح المادة") }
                                }
                            }
                        }
                        Box(
                            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(3.dp)
                                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        // العتمة مع العمق: البطاقات الخلفية أخفت، والمقدَّمة وحدها بلا غشاء
                        val scrim = ((1f - br) * 0.5f).coerceIn(0f, 0.25f)
                        if (scrim > 0.004f) Box(Modifier.matchParentSize().clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = scrim)))
                    }
                }
            }
        }
    }
}

/** Small edge button that opens the previous/next entry, labelled with its headword. */
@Composable
fun NeighborButton(n: Pair<Long, String>?, prev: Boolean, modifier: Modifier, onOpen: (Long) -> Unit) {
    if (n == null) { Spacer(modifier); return }
    Surface(shape = RoundedCornerShape(14.dp), color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = modifier.clip(RoundedCornerShape(14.dp)).clickable { onOpen(n.first) }.testTag(if (prev) "act_prev" else "act_next")) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (prev) Icon(Icons.Default.KeyboardArrowRight, "السابقة", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Text(n.second, fontFamily = NaskhFamily, fontWeight = FontWeight.Normal, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (prev) TextAlign.Right else TextAlign.Left, modifier = Modifier.weight(1f))
            if (!prev) Icon(Icons.Default.KeyboardArrowLeft, "التالية", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

/** Bold accent on the headword where it opens the entry body. */
/** Bold accent on the headword where the entry writes it: at the start when the book prints it there,
 *  otherwise at the first place in the opening that spells the same word (see Normalizer.headwordSpan). */
fun leadHeadword(p: String, headword: String, base: AnnotatedString, color: Color): AnnotatedString {
    val r = Normalizer.headwordSpan(p, headword) ?: return base
    return buildAnnotatedString {
        append(base)
        addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = color), r.first, (r.last + 1).coerceAtMost(base.length))
    }
}

fun highlight(text: String, terms: List<String>, color: Color): AnnotatedString {
    if (terms.isEmpty()) return AnnotatedString(text)
    val (n, map) = Normalizer.normWithMap(text)
    val ranges = ArrayList<IntRange>()
    for (t in terms) { var i = n.indexOf(t); while (i >= 0 && ranges.size < 200) { ranges.add(map[i]..(map[i + t.length - 1])); i = n.indexOf(t, i + t.length) } }
    if (ranges.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        for (r in ranges) addStyle(SpanStyle(background = color), r.first, (r.last + 1).coerceAtMost(text.length))
    }
}

// ---------------------------------------------------------------- Meanings (thematic dictionaries)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeaningsTab(vm: MainViewModel, onInstall: () -> Unit) {
    val packs = vm.thematicPacks
    LaunchedEffect(packs.map { it.id }) { if (packs.isNotEmpty() && (vm.mPack == null || packs.none { it.id == vm.mPack })) vm.pickMeaningPack(packs.first().id) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("المعاني", "المعاجم الموضوعية: من المعنى إلى اللفظ") { vm.tab = Tab.HOME }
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
            textStyle = TextStyle(fontFamily = NaskhFamily, fontSize = 20.sp), shape = RoundedCornerShape(16.dp),
        )
        if (vm.mQuery.isBlank()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (ex in listOf("الخيل", "الشيب", "المطر")) AssistChip(onClick = { vm.onMeaningQuery(ex) }, label = { Text(ex, fontFamily = NaskhFamily, fontSize = 17.sp) }, shape = RoundedCornerShape(20.dp), modifier = Modifier.testTag("meaning_example"))
        }
        if (vm.mQuery.isNotBlank()) {
            if (vm.mSearched && vm.mResults.isEmpty()) Centered { Text("لا نتائج لـ «${vm.mQuery.trim()}»", style = MaterialTheme.typography.titleMedium) }
            else LazyColumn(Modifier.fillMaxSize().testTag("meaning_results"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { MeaningTermCard(vm) } }
                item { Text("${vm.mResults.size} نتيجة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(vm.mResults, key = { it.packId + ":" + it.entryId }) { h -> HitCard(h, vm) }
            }
            return@Column
        }
        if (packs.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in packs) FilterChip(selected = vm.mPack == p.id, onClick = { vm.pickMeaningPack(p.id) }, label = { Text(p.title) })
        }
        vm.mPack?.let { id ->
            TextButton(onClick = { vm.browseThematic(id) }, modifier = Modifier.fillMaxWidth().testTag("meaning_book")) { Text("تصفح الكتاب باستمرار") }
        }
        val g = vm.mGroup
        if (g == null) {
            val p = packs.firstOrNull { it.id == vm.mPack }
            LazyColumn(Modifier.fillMaxSize().testTag("topics"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p != null) item { Text("${p.title} · ${p.author}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 4.dp)) }
                items(vm.mGroups, key = { it.title }) { t ->
                    Card(onClick = { vm.pickGroup(t.title) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth().testTag("topic")) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t.title, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 21.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            Text("${t.count}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.pickGroup(null) }, modifier = Modifier.testTag("topic_back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
                OrnateBanner(g, Modifier.weight(1f).padding(end = 8.dp).testTag("group_banner"), fontSize = 19)
            }
            LazyColumn(Modifier.fillMaxSize().testTag("sections"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                var last = "\u0000"
                for (s in vm.mSections) {
                    if (s.path2 != last) { last = s.path2; val h = s.path2; if (h.isNotEmpty()) item(key = "h:" + h) { OrnateBanner(h, Modifier.padding(top = 10.dp), fill = PetrolDark, height = 40, fontSize = 17) } }
                    item(key = "s:" + s.entryId) {
                        Card(onClick = { vm.open(vm.mPack!!, s.entryId) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth().testTag("section")) {
                            Column(Modifier.padding(14.dp)) {
                                Text(s.title, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
                                Text(s.snippet, fontFamily = entryFontOf(vm.entryFont, vm.customFont), fontSize = 16.sp, lineHeight = 26.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                TextButton(onClick = { vm.browseThematic(vm.mPack!!, s.entryId) }, modifier = Modifier.testTag("section_book")) { Text("تصفح مستمر من هنا") }
                            }
                        }
                    }
                }
            }
        }
    }
}
