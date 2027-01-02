package com.temzit.maajim

import android.util.Log

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.offset
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.graphics.luminance
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val BadgeColors = listOf(Petrol, PetrolDark, Color(0xFF7A6440), Color(0xFF4E5B58))

/** The dictionary's supplied cover art when it has one, otherwise a vector badge with its title. */
@Composable
fun BookBadge(title: String, index: Int, w: Dp = 52.dp, h: Dp = 70.dp) {
    val cover = coverResForTitle(title)
    if (cover != null) {
        Box(Modifier.size(w, h).clip(RoundedCornerShape(8.dp)).background(BadgeColors[index % BadgeColors.size]), contentAlignment = Alignment.Center) {
            Image(painterResource(cover), contentDescription = title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        return
    }
    Box(Modifier.size(w, h).clip(RoundedCornerShape(8.dp)).background(BadgeColors[index % BadgeColors.size]).padding(3.dp)
        .border(1.dp, Gold.copy(alpha = 0.85f), RoundedCornerShape(6.dp)).padding(3.dp), contentAlignment = Alignment.Center) {
        Text(title, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 15.sp, color = Ivory, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** Open book drawn as vectors in gold. */
@Composable
fun BookGlyph(modifier: Modifier, color: Color = Gold) {
    Canvas(modifier) {
        val w = size.width; val h = size.height; val sw = 3.dp.toPx()
        fun page(dir: Float) {
            val cx = w / 2
            val p = Path().apply {
                moveTo(cx, h * 0.30f)
                cubicTo(cx + dir * w * 0.12f, h * 0.18f, cx + dir * w * 0.38f, h * 0.18f, cx + dir * w * 0.48f, h * 0.24f)
                lineTo(cx + dir * w * 0.48f, h * 0.80f)
                cubicTo(cx + dir * w * 0.38f, h * 0.74f, cx + dir * w * 0.12f, h * 0.74f, cx, h * 0.86f)
                close()
            }
            drawPath(p, color.copy(alpha = 0.18f))
            drawPath(p, color, style = Stroke(width = sw))
            for (i in 1..3) {
                val y = h * (0.34f + 0.1f * i)
                drawLine(color.copy(alpha = 0.7f), Offset(cx + dir * w * 0.10f, y), Offset(cx + dir * w * 0.40f, y - h * 0.03f), strokeWidth = sw / 2)
            }
        }
        page(1f); page(-1f)
    }
}

// ---------------------------------------------------------------------------
// The opening, as he drew it. Every path below is the mock's own 320x330 viewBox geometry, path for
// path and star for star, and the motion is the mock's own clock: the same phase windows, the same
// ease-out on each stroke, the same spring on the six stars, the same pulse and settle. Nothing here
// is drawn by eye.
// ---------------------------------------------------------------------------
private class OpeningStroke(val phase: Int, val gold: Boolean, val d: String)
private class OpeningStar(val cx: Float, val cy: Float, val delay: Float, val gold: Boolean, val filled: Boolean, val d: String)

private const val OPEN_W = 320f
private const val OPEN_H = 330f
private const val OPEN_SW = 3.2f

// The mock's own 8-point watermark tile (72x72 viewBox, gold, stroke 0.9), tiled every 68px.
private const val OPEN_WATERMARK = "M36 4L45 27L68 36L45 45L36 68L27 45L4 36L27 27Z M36 26 A10 10 0 1 0 36 46 A10 10 0 1 0 36 26"

// Drawn in the mock's own document order: the constellation group first, then the book, then the
// roots. Where two strokes overlap, the one the mock paints last is the one on top.
private val OpeningStrokes = listOf(
    OpeningStroke(3, false, "M 125 66 L 139 72"),
    OpeningStroke(3, false, "M 156 69 L 175 55"),
    OpeningStroke(3, true, "M 185 61 L 187 82"),
    OpeningStroke(3, true, "M 174 100 L 150 108"),
    OpeningStroke(3, false, "M 195 56 L 208 66"),
    OpeningStroke(1, false, "M 160 124 L 160 194"),
    OpeningStroke(1, false, "M 160 124 C 145 114, 120 112, 102 116 L 102 186 C 120 182, 145 184, 160 194"),
    OpeningStroke(1, false, "M 160 124 C 175 114, 200 112, 218 116 L 218 186 C 200 182, 175 184, 160 194"),
    OpeningStroke(1, false, "M 102 128 L 93 128 Q 92 128 92 131 L 92 191 Q 92 196 98 195 C 118 191, 142 193, 160 203"),
    OpeningStroke(1, false, "M 218 128 L 227 128 Q 228 128 228 131 L 228 191 Q 228 196 222 195 C 202 191, 178 193, 160 203"),
    OpeningStroke(2, false, "M 160 204 C 160 214, 163 224, 159 235"),
    OpeningStroke(2, false, "M 160 211 C 148 213, 136 218, 127 227"),
    OpeningStroke(2, false, "M 145 215 C 143 223, 141 230, 137 236"),
    OpeningStroke(2, false, "M 160 222 C 155 228, 151 234, 148 240"),
    OpeningStroke(2, false, "M 161 212 C 173 214, 184 219, 193 228"),
    OpeningStroke(2, false, "M 175 216 C 177 224, 178 231, 181 237"),
    OpeningStroke(4, true, "M 127 227 C 123 231, 120 235, 117 239"),
    OpeningStroke(4, true, "M 137 236 C 135 240, 133 243, 131 246"),
    OpeningStroke(4, true, "M 148 240 C 146 244, 145 247, 144 250"),
    OpeningStroke(4, true, "M 159 235 C 158 240, 156 245, 155 249"),
    OpeningStroke(4, true, "M 181 237 C 183 241, 184 244, 186 247"),
    OpeningStroke(4, true, "M 193 228 C 197 232, 200 236, 203 240"),
)

private val OpeningStars = listOf(
    OpeningStar(116f, 62f, 0.00f, false, false, "M 116 55 Q 116 62 123 62 Q 116 62 116 69 Q 116 62 109 62 Q 116 62 116 55 Z"),
    OpeningStar(148f, 76f, 0.12f, false, false, "M 148 69 Q 148 76 155 76 Q 148 76 148 83 Q 148 76 141 76 Q 148 76 148 69 Z"),
    OpeningStar(184f, 48f, 0.22f, true, false, "M 184 38 Q 184 48 194 48 Q 184 48 184 58 Q 184 48 174 48 Q 184 48 184 38 Z"),
    OpeningStar(188f, 96f, 0.32f, true, false, "M 188 85 Q 188 96 199 96 Q 188 96 188 107 Q 188 96 177 96 Q 188 96 188 85 Z"),
    OpeningStar(136f, 112f, 0.42f, true, true, "M 136 101 Q 136 112 147 112 Q 136 112 136 123 Q 136 112 125 112 Q 136 112 136 101 Z"),
    OpeningStar(216f, 72f, 0.50f, false, false, "M 216 66 Q 216 72 222 72 Q 216 72 216 78 Q 216 72 210 72 Q 216 72 216 66 Z"),
)

// The mock's own twinkle loops, star by star: (duration, delay, gold pulse rather than gentle fade).
private val OpeningTwinkle = listOf(
    Triple(2.2f, 0.1f, false),
    Triple(2.6f, 0.4f, false),
    Triple(2.3f, 0.15f, true),
    Triple(2.7f, 0.6f, true),
    Triple(2.5f, 0.9f, true),
    Triple(2.1f, 0.7f, false),
)

private fun easeOutCubic(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return 1f - (1f - x) * (1f - x) * (1f - x)
}

/** The mock's star spring: c1 1.9, so each star overshoots its size before it settles. */
private fun easeSpringStar(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    if (x == 0f) return 0f
    if (x == 1f) return 1f
    val c1 = 1.9f
    val c3 = c1 + 1f
    val u = x - 1f
    return 1f + c3 * u * u * u + c1 * u * u
}

@Composable
fun SplashScreen(onDone: () -> Unit = {}) {
    // His mock's opening over 1.5s, in two paintings rather than one gradient tinted: the light one is
    // cream paper with deep-petrol ink, the dark one petrol with gold. The colours stay the app's own;
    // what is taken from the mock is the drawing and the movement.
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ink = if (dark) Gold else Color(0xFF17564F)
    val accent = if (dark) Color(0xFFD8B979) else Color(0xFFB99458)
    val paper = if (dark) Color(0xFF0B3B36) else Color(0xFFF6F2E6)
    val bg = if (dark) Brush.verticalGradient(listOf(Color(0xFF06201E), Color(0xFF0B3B36), Color(0xFF0D2E2A)))
             else Brush.verticalGradient(listOf(Color(0xFFFDFBF4), Color(0xFFF6F2E6), Color(0xFFEFE8D7)))
    val clock = remember { Animatable(0f) }
    // The clock starts when the opening has actually been drawn once, not when it is composed: Android
    // keeps its own launch screen over the window until the app reports a drawn frame, so a clock
    // started earlier spends its first half-second behind that screen.
    val painted = remember { kotlinx.coroutines.CompletableDeferred<Unit>() }
    LaunchedEffect(Unit) {
        painted.await()
        android.util.Log.i("maajim", "splash-start")
        // The UI test holds the opening at one point of its clock instead of letting it run, so a frame
        // can be photographed where the drawing is at a known moment.
        val hold = SplashHold.at
        if (hold != null) {
            clock.snapTo(hold.coerceIn(0f, 1f))
            kotlinx.coroutines.delay(9000)
            onDone()
            return@LaunchedEffect
        }
        clock.animateTo(1f, tween(1500, easing = LinearEasing))
    }
    // The mock's four phase windows, as fractions of the 1.5s clock: the book 0.000-0.300, the upper
    // roots 0.267-0.450, the gold tips 0.417-0.567, the constellation 0.500-0.833, the pulse 0.800-1.000.
    LaunchedEffect(Unit) {
        var logged = -1
        while (true) {
            val v = clock.value
            val p = when {
                v < 0.267f -> 0
                v < 0.500f -> 1
                v < 0.800f -> 2
                else -> 3
            }
            if (p != logged) {
                // a stalled frame can carry the clock past a whole phase between two looks, so every
                // phase the clock has passed is written: the log always carries all four
                var q = logged + 1
                while (q <= p) {
                    android.util.Log.i("maajim", "splash-phase " + q)
                    q++
                }
                logged = p
            }
            if (v >= 1f) break
            kotlinx.coroutines.delay(16)
        }
        // a held opening is left on the screen for its frame to be taken, and the hold ends it itself:
        // otherwise a hold at the very end of the clock would close the opening before it was photographed
        if (SplashHold.at == null) onDone()
    }
    val strokes = remember { OpeningStrokes.map { it to PathParser().parsePathString(it.d).toPath() } }
    val starPaths = remember { OpeningStars.map { PathParser().parsePathString(it.d).toPath() } }
    val measures = remember {
        strokes.map { (_, path) ->
            val pm = androidx.compose.ui.graphics.PathMeasure()
            pm.setPath(path, false)
            Triple(pm, Path(), pm.length)
        }
    }
    val watermark = remember { arrayOfNulls<Path>(1) }
    Box(Modifier.fillMaxSize().background(bg)
            .then(Modifier.drawWithContent { if (!painted.isCompleted) painted.complete(Unit); drawContent() })
            .testTag("splash")) {
        Canvas(Modifier.fillMaxSize()) {
            val t = clock.value
            val w = size.width
            val h = size.height
            val unit = w / 370f // the mock's screen is 370 wide inside its frame; every CSS px scales from that
            val cx = w / 2f
            val cy = h / 2f
            // the mock's own phase windows, each eased with its own ease-out cubic
            val p1 = easeOutCubic((t - 0.000f) / 0.300f)
            val p2 = easeOutCubic((t - 0.267f) / 0.183f)
            val p4 = easeOutCubic((t - 0.417f) / 0.150f)
            val p3 = easeOutCubic((t - 0.500f) / 0.250f)
            val p5 = ((t - 0.800f) / 0.200f).coerceIn(0f, 1f)
            // the watermark the mock lays under everything: 68px tiles at 6% gold
            val tile = 68f * unit
            val wm = watermark[0] ?: run {
                // the tiles are laid in the mock's own 72-unit tile space and the whole field is scaled
                // once when it is drawn, so the geometry stays the mock's numbers
                val built = Path()
                val one = PathParser().parsePathString(OPEN_WATERMARK).toPath()
                for (i in 0..(w / tile).toInt() + 1) for (j in 0..(h / tile).toInt() + 1) {
                    built.addPath(one, Offset(i * 72f, j * 72f))
                }
                built.also { watermark[0] = it }
            }
            withTransform({ scale(tile / 72f, tile / 72f, pivot = Offset.Zero) }) {
                drawPath(wm, accent.copy(alpha = 0.06f), style = Stroke(width = 0.9f))
            }
            // the warm glow behind the mark, pulsing once over the last fifth of the clock
            val wave = sin((p5 * PI).toFloat())
            val glowR = 150f * unit * (1f + wave * 0.14f)
            drawCircle(
                Brush.radialGradient(
                    *arrayOf(0f to accent.copy(alpha = 0.22f * (0.55f + wave * 0.4f)), 0.72f to Color.Transparent),
                    center = Offset(cx, cy), radius = glowR),
                glowR, Offset(cx, cy))
            // the emblem, in the mock's viewBox units, settling by 2.5% as the pulse peaks. Nothing else
            // is on the screen: he asked for the drawing and the movement alone, no wordmark, no line.
            val scale = minOf(w * 0.865f / OPEN_W, h * 0.92f / OPEN_H)
            val pulse = 1f + wave * 0.025f
            withTransform({
                scale(pulse, pulse, pivot = Offset(cx, cy))
                translate(cx - OPEN_W * scale / 2f, cy - OPEN_H * scale / 2f)
                scale(scale, scale, pivot = Offset.Zero)
            }) {
                fun progress(phase: Int): Float = when (phase) {
                    1 -> p1
                    2 -> p2
                    3 -> p3
                    else -> p4
                }
                // the constellation group paints first in the mock's document order
                strokes.forEachIndexed { i, (s, _) ->
                    if (s.phase != 3) return@forEachIndexed
                    val prog = progress(s.phase)
                    if (prog <= 0.01f) return@forEachIndexed
                    val (pm, seg, len) = measures[i]
                    seg.reset()
                    pm.getSegment(0f, len * prog, seg, true)
                    drawPath(seg, if (s.gold) accent else ink,
                        style = Stroke(OPEN_SW, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                }
                OpeningStars.forEachIndexed { i, star ->
                    val startNorm = 0.52f + star.delay * 0.35f
                    val localP = ((t - startNorm) / 0.16f).coerceIn(0f, 1f)
                    if (localP <= 0f) return@forEachIndexed
                    var s = easeSpringStar(localP)
                    var a = (localP * 1.5f).coerceIn(0f, 1f)
                    // once the stars are in, the mock sets them twinkling on their own loops
                    if (t >= 0.84f) {
                        val loop = OpeningTwinkle[i]
                        val since = (t - 0.84f) * 1.5f - loop.second
                        if (since >= 0f) {
                            val phase = (since % loop.first) / loop.first
                            val v = 0.5f - 0.5f * cos((2f * PI * phase).toFloat())
                            val dim = if (loop.third) 0.65f else 0.42f
                            val grow = if (loop.third) 1.14f else 0.84f
                            a = 1f - (1f - dim) * v
                            s = 1f + (grow - 1f) * v
                        }
                    }
                    withTransform({
                        scale(s, s, pivot = Offset(star.cx, star.cy))
                    }) {
                        val colour = if (star.gold) accent else ink
                        if (star.filled) drawPath(starPaths[i], paper)
                        drawPath(starPaths[i], colour.copy(alpha = colour.alpha * a),
                            style = Stroke(OPEN_SW, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                    }
                }
                // then the book, then the roots, exactly as the mock stacks them
                listOf(1, 2, 4).forEach { phase ->
                    strokes.forEachIndexed { i, (s, _) ->
                        if (s.phase != phase) return@forEachIndexed
                        val prog = progress(s.phase)
                        if (prog <= 0.01f) return@forEachIndexed
                        val (pm, seg, len) = measures[i]
                        seg.reset()
                        pm.getSegment(0f, len * prog, seg, true)
                        drawPath(seg, if (s.gold) accent else ink,
                            style = Stroke(OPEN_SW, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchTab(vm: MainViewModel, onInstall: () -> Unit) {
    val focus = LocalFocusManager.current
    val focusReq = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (vm.query.isBlank()) { focusReq.requestFocus(); keyboard?.show() } }
    Column(Modifier.fillMaxSize()) {
        Surface(color = headerBg()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.tab = Tab.HOME }, modifier = Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Ivory) }
                Text(if (vm.query.isBlank()) "البحث" else "نتائج البحث", style = MaterialTheme.typography.titleLarge, color = Ivory, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(48.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val labels = listOf("جميع المعاجم" to "seg_all", "معاجم الألفاظ" to "seg_words", "معاجم المعاني" to "seg_meanings")
            labels.forEachIndexed { i, (l, tag) ->
                FilterChip(selected = vm.scope == i, onClick = { vm.chooseScope(i) }, label = { Text(l, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, maxLines = 1) }, modifier = Modifier.weight(1f).testTag(tag), shape = RoundedCornerShape(22.dp))
            }
        }
        Box(Modifier.weight(1f)) {
            when {
                vm.installing && vm.packs.isEmpty() -> Centered { CircularProgressIndicator(); Spacer(Modifier.height(12.dp)); Text("جارٍ تجهيز المعاجم…", style = MaterialTheme.typography.bodyMedium) }
                vm.packs.isEmpty() -> Centered {
                    Text("لا توجد معاجم مثبّتة", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("ثبّت حزمة معجم بصيغة ‎.maj‎ من ذاكرة الجهاز. لا يحتاج التطبيق إلى الإنترنت.", textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp)); Button(onClick = onInstall) { Text("اختيار ملف حزمة") }
                }
                vm.query.isBlank() -> RecentQueries(vm)
                else -> {
                    val words = vm.results.filter { vm.pack(it.packId)?.kind != "thematic" }
                    val mean = (if (vm.textMode) vm.results.filter { vm.pack(it.packId)?.kind == "thematic" } else vm.meaningHits)
                    val base = when (vm.scope) { 1 -> words; 2 -> mean; else -> words + mean }
                    // التصفية بالمعجم من سطر العدد: تُفتح بقائمة تحت العدد، وتُلغى إن لم يكن معجمها
                    // بين نتائج هذا البحث، فلا يبقى على الصفحة شيء يخفي نتائج بلا أن يُرى
                    val dicts = base.map { it.packId }.distinct()
                    val picked = vm.resultFilter?.takeIf { it in dicts }
                    val shown = if (picked == null) base else base.filter { it.packId == picked }
                    LazyColumn(Modifier.fillMaxSize().testTag("results"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            // البطاقة تحمل الكلمة وحدها، والترس في طرفها الأيسر معها: منه خيارات البحث
                            // (إملائي، صرفي، جذر، ونص المادة) كما كانت، ولا تصفية بالمعجم بعد اليوم
                            var menu by remember { mutableStateOf(false) }
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("كلمة: ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(vm.query.trim(), fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Box {
                                        IconButton(onClick = { menu = true }, modifier = Modifier.testTag("filter_toggle")) { Icon(Icons.Default.Settings, "خيارات البحث", tint = MaterialTheme.colorScheme.primary) }
                                        // الترس بوظيفته التي كانت: بحث إملائي وصرفي وجذري، وفي نص المادة.
                                        // لا تصفية بالمعجم هنا، فصفّ الرقائق زال ولم يُستبدل
                                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                            DropdownMenuItem(text = { Text(if (vm.textMode) "بحث في الكلمات" else "بحث في نص المادة") }, onClick = { vm.onMode(!vm.textMode); menu = false }, modifier = Modifier.testTag("mode_text").semantics { contentDescription = if (vm.textMode) "بحث في الكلمات" else "بحث في نص المادة" })
                                            HorizontalDivider()
                                            for (l in Level.values()) DropdownMenuItem(
                                                text = { Text(l.label) },
                                                onClick = { vm.onLevel(l); menu = false },
                                                leadingIcon = { if (vm.level == l) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) },
                                                modifier = Modifier.testTag("level_" + l.name.lowercase()).semantics { contentDescription = "المستوى: " + l.label },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            var picker by remember { mutableStateOf(false) }
                            Column(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${shown.size} نتيجة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("result_count"))
                                    if (base.isNotEmpty()) {
                                        Spacer(Modifier.width(4.dp))
                                        IconButton(onClick = { picker = !picker }, modifier = Modifier.testTag("result_filter")) {
                                            Icon(Icons.Default.List, "تصفية بالمعجم", tint = if (picked != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                                if (picker) Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth().testTag("dict_picker"),
                                ) {
                                    Column {
                                        for (id in listOf<String?>(null) + dicts) {
                                            val label = if (id == null) "كل المعاجم" else (vm.pack(id)?.title ?: id)
                                            Row(
                                                Modifier.fillMaxWidth()
                                                    .clickable { vm.resultFilter = id; picker = false }
                                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                                    .testTag(if (id == null) "dict_all" else "dict_" + id),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                                if (picked == id) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                                            }
                                            if (id != dicts.lastOrNull()) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                        }
                                    }
                                }
                            }
                        }
                        if (vm.searched && shown.isEmpty() && !vm.searching) item {
                            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("لا نتائج لـ «${vm.query.trim()}» هنا", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (vm.scope == 2) "جرّب كلمة أخرى قريبة من المعنى، أو حوّل الشريط إلى «جميع المعاجم»." else "جرّب مستوى «صرفي» أو «جذر»، أو ابحث في نص المادة من أيقونة الخيارات.",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center
                                )
                            }
                        }
                        items(shown, key = { it.packId + ":" + it.entryId }) { h -> HitCard(h, vm) }
                    }
                }
            }
        }
        // الاقتراحات تبقى بعد أن تُخفى لوحة المفاتيح حتى تُفتح نتيجة: كانت تختفي مع اللوحة ولو بقي على الشاشة متسع
        SuggestionsCard(vm)
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primary, shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 4.dp)) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = { vm.commitQuery(); vm.scheduleSearch(0); focus.clearFocus() }, shape = CircleShape, color = Ivory, modifier = Modifier.size(44.dp).testTag("search_go")) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Search, "بحث", tint = MaterialTheme.colorScheme.primary) }
                }
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = vm.query, onValueChange = vm::onQuery, singleLine = true,
                    textStyle = TextStyle(fontFamily = NaskhFamily, fontSize = 20.sp, color = Ivory),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { vm.commitQuery(); vm.scheduleSearch(0); focus.clearFocus() }),
                    modifier = Modifier.weight(1f).focusRequester(focusReq).testTag("search_field"),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (vm.query.isEmpty()) Text(
                                if (vm.scope == 2) "ابحث بالمعنى: الخيل، الشيب، المطر…" else if (vm.textMode) "ابحث في نصوص المعاجم" else "ابحث عن كلمة أو جذر",
                                fontFamily = NaskhFamily, fontSize = 20.sp, color = Ivory.copy(alpha = 0.7f), maxLines = 1
                            )
                            inner()
                        }
                    },
                )
                if (vm.query.isNotEmpty()) IconButton(onClick = { vm.onQuery("") }, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.Clear, "مسح", tint = Ivory) }
            }
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
}

@Composable
fun HitCard(h: Hit, vm: MainViewModel, showBadge: Boolean = true, respectTashkeel: Boolean = false) {
    val hw = if (respectTashkeel && !vm.showTashkeel) Normalizer.plain(h.headword) else h.headword
    val snip = if (respectTashkeel && !vm.showTashkeel) Normalizer.plain(h.snippet) else h.snippet
    Card(
        onClick = { vm.open(h.packId, h.entryId) }, shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth().testTag("hit"),
    ) {
        Column(Modifier.padding(14.dp)) {
            // سطر واحد: السهم في الطرف، واسم المعجم بجانبه، والكلمة في آخر السطر على اليمين
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(hw, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start, modifier = Modifier.weight(1f))
                Text(h.packTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("hit_source"))
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Default.KeyboardArrowLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            // والمتن أربعة أسطر لا غير، والغلاف بطولها
            Row(verticalAlignment = Alignment.Top) {
                if (showBadge) {
                    BookBadge(h.packTitle, vm.packIndex(h.packId), w = 85.dp, h = 112.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (h.sub.isNotEmpty()) Text(h.sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(snip, fontFamily = entryFontOf(vm.entryFont, vm.customFont), fontSize = 17.sp, lineHeight = 28.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Settings, history, about, privacy

@Composable
fun SubScreen(title: String, back: Tab, vm: MainViewModel, trailing: @Composable (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Surface(color = headerBg()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.tab = back }, modifier = Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Ivory) }
                Text(title, style = MaterialTheme.typography.titleLarge, color = Ivory, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                if (trailing != null) trailing() else Spacer(Modifier.width(48.dp))
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 14.dp, end = 20.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

@Composable
fun SettingsTab(vm: MainViewModel) {
    SubScreen("الإعدادات", Tab.HOME, vm) {
        SettingsGroup("المظهر") {
            for ((k, l) in listOf("light" to "الوضع الفاتح", "dark" to "الوضع الداكن", "system" to "حسب الجهاز"))
                ThemeRow(k, l, vm.themeMode == k) { vm.setPref(theme = k) }
        }
        SettingsGroup("الخطوط والفقرات") {
            Text("خط المواد", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = vm.entryFont == "amiri", onClick = { vm.setPref(font = "amiri") }, label = { Text("أميري") }, modifier = Modifier.testTag("font_amiri"))
                FilterChip(selected = vm.entryFont == "system", onClick = { vm.setPref(font = "system") }, label = { Text("النظام") }, modifier = Modifier.testTag("font_system"))
                val cn = vm.customFontName
                if (vm.customFont != null) FilterChip(selected = vm.entryFont == "custom", onClick = { vm.setPref(font = "custom") },
                    label = { Text(cn ?: "خط من الجهاز", maxLines = 1, overflow = TextOverflow.Ellipsis) }, modifier = Modifier.testTag("font_custom"))
            }
            val picker = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.setCustomFont(uri) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker.launch(arrayOf("font/*", "application/octet-stream", "application/x-font-ttf", "application/vnd.ms-opentype")) },
                    modifier = Modifier.testTag("font_pick")) { Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("خط من الجهاز") }
                if (vm.customFont != null) TextButton(onClick = { vm.clearCustomFont() }, modifier = Modifier.testTag("font_clear")) { Text("إزالة الخط") }
            }
            vm.fontMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("font_message")) }
            Text("حجم الخط: ${vm.entrySize}", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("أ", fontSize = 13.sp)
                SimpleSlider(vm.entrySize.toFloat(), 14f, 40f, Modifier.weight(1f).padding(horizontal = 10.dp).testTag("font_slider")) { vm.setPref(size = it.toInt()) }
                Text("أ", fontSize = 26.sp)
            }
            Text("تباعد الأسطر: \u2066${(vm.lineSpacing * 100).toInt()}%\u2069", style = MaterialTheme.typography.titleSmall)
            SimpleSlider(vm.lineSpacing, 1.3f, 2.6f, Modifier.fillMaxWidth().testTag("spacing_slider")) { vm.setPref(spacing = (it * 20).toInt() / 20f) }
            SwitchRow("إظهار التشكيل", vm.showTashkeel) { vm.setPref(tashkeel = it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val fam = entryFontOf(vm.entryFont, vm.customFont)
                val sample = "خَيْرُ جَلِيسٍ فِي الزَّمَانِ كِتَابُ\nمَنْ رَاقَبَ النَّاسَ مَاتَ هَمًّا\nالعِلْمُ صَيْدٌ وَالكِتَابَةُ قَيْدٌ".let { if (vm.showTashkeel) it else Normalizer.plain(it) }
                Text(sample, fontFamily = fam, fontSize = vm.entrySize.sp, lineHeight = (vm.entrySize * vm.lineSpacing).sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, modifier = Modifier.weight(1f).padding(end = 8.dp).testTag("font_preview"))
                IconButton(onClick = { vm.setPref(size = 17, font = "amiri", spacing = 1.95f) }, modifier = Modifier.testTag("font_reset")) { Icon(Icons.Default.Refresh, "استعادة الافتراضي", tint = MaterialTheme.colorScheme.primary) }
            }
        }
        SettingsGroup("البحث") {
            SwitchRow("إظهار اقتراحات البحث", vm.showSuggest) { vm.setPref(suggest = it) }
        }
        SettingsGroup("عام") {
            LinkRow("إدارة المعاجم", Icons.Default.Settings, "link_packs") { vm.tab = Tab.PACKS }
            LinkRow("إدارة المفضلة", Icons.Default.Favorite, "link_favorites") { vm.tab = Tab.FAVORITES }
            LinkRow("سجل البحث", Icons.Default.DateRange, "link_history") { vm.tab = Tab.HISTORY }
            LinkRow("حول التطبيق", Icons.Default.Info, "link_about") { vm.tab = Tab.ABOUT }
            LinkRow("سياسة الخصوصية", Icons.Default.Lock, "link_privacy") { vm.tab = Tab.PRIVACY }
        }
    }
}

/** A titled card grouping related settings, in the Notes-app style: small title above, card below. */
@Composable
fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.dp))
        Spacer(Modifier.height(6.dp))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

/** Theme option row with a modern outlined icon (sun / crescent / half circle) and a check when selected. */
@Composable
fun ThemeRow(kind: String, label: String, selected: Boolean, onClick: () -> Unit) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp).testTag("theme_$kind"), verticalAlignment = Alignment.CenterVertically) {
        ThemeIcon(kind, tint)
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun ThemeIcon(kind: String, tint: Color) {
    val bg = MaterialTheme.colorScheme.surfaceContainerLowest
    Canvas(Modifier.size(22.dp)) {
        val r = size.minDimension / 2f
        val c = center
        val sw = 1.8.dp.toPx()
        when (kind) {
            "light" -> {
                drawCircle(tint, r * 0.5f, c, style = Stroke(sw))
                for (i in 0 until 8) {
                    val a = i * 45.0 * PI / 180.0
                    drawLine(tint,
                        Offset((c.x + r * 0.68f * cos(a)).toFloat(), (c.y + r * 0.68f * sin(a)).toFloat()),
                        Offset((c.x + r * 0.95f * cos(a)).toFloat(), (c.y + r * 0.95f * sin(a)).toFloat()),
                        strokeWidth = sw, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
            "dark" -> {
                drawCircle(tint, r * 0.82f, c)
                drawCircle(bg, r * 0.7f, Offset(c.x + r * 0.4f, c.y - r * 0.32f))
            }
            else -> {
                drawCircle(tint, r * 0.85f, c, style = Stroke(sw))
                drawArc(tint, -90f, 180f, useCenter = true, topLeft = Offset(c.x - r * 0.62f, c.y - r * 0.62f), size = androidx.compose.ui.geometry.Size(r * 1.24f, r * 1.24f))
            }
        }
    }
}

@Composable
fun SwitchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f)); Switch(checked = on, onCheckedChange = onChange) }
}

@Composable
fun LinkRow(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tag: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp)); Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(Icons.Default.KeyboardArrowLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** التاريخ بأرقام غربية: 2026/12/27 */
private fun historyDate(ts: Long): String = java.text.SimpleDateFormat("yyyy/MM/dd", java.util.Locale.US).format(java.util.Date(ts))

@Composable
fun HistoryScreen(vm: MainViewModel) {
    SubScreen("سجل البحث", Tab.SEARCH, vm) {
        if (vm.recentQueries.isEmpty() && vm.history.isEmpty()) Text("لا يوجد سجل بعد.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (q in vm.recentQueries) Row(Modifier.fillMaxWidth().clickable { vm.onQuery(q); vm.tab = Tab.SEARCH }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(q, fontFamily = NaskhFamily, fontSize = 22.sp, modifier = Modifier.weight(1f)); Icon(Icons.Default.DateRange, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (vm.history.isNotEmpty()) {
            HorizontalDivider(); Text("مواد فتحتها", style = MaterialTheme.typography.titleMedium)
            for (s in vm.history.take(200)) Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { vm.open(s.packId, s.entryId) }.padding(vertical = 6.dp)) {
                    Text(s.headword, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
                    Text(s.packTitle + " · " + historyDate(s.ts), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                }
                IconButton(onClick = { vm.removeHistory(s) }, modifier = Modifier.testTag("hist_del")) { Icon(Icons.Default.Close, "إزالة من السجل", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp)) }
            }
        }
        if (vm.recentQueries.isNotEmpty() || vm.history.isNotEmpty()) Button(onClick = { vm.clearHistory() }, modifier = Modifier.fillMaxWidth().testTag("clear_history"), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)) { Icon(Icons.Default.Delete, null); Spacer(Modifier.width(8.dp)); Text("مسح السجل") }
    }
}

/** Browse one dictionary entry by entry: السابقة/التالية walk the dictionary's own alphabetical order;
 *  the alphabet bar at the bottom jumps to a letter's first entry.
 *  In the continuous book view a light tap does nothing at all: scrolling down hides the top and bottom
 *  bars and scrolling up brings them back, and a long press on an entry selects its text to copy. */
@Composable
fun BrowseScreen(vm: MainViewModel) {
    val p = vm.browsePack?.let { vm.pack(it) }
    val e = vm.browseEntry
    val thematic = p?.kind == "thematic"
    // الشريط العلوي يزحف خارج الشاشة، وصندوقه يقصر معه فيأخذ الكتاب المساحة: لا بلاصة محجوزة
    // ولا مستطيل فارغ مكان الشريط، والصفحة لا تقفز عند عودته لأن الارتفاع يعود معه
    val shift = if (vm.browseContinuous) vm.chromeShift else 0f
    Column(Modifier.fillMaxSize().testTag("browse_col").onSizeChanged { Log.d("MaajimBox", "browse_col ${it.height} shift=$shift") }) {
        SlidingBar(shift, fromTop = true) {
        Surface(color = headerBg()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.tab = if (thematic) Tab.MEANINGS else Tab.HOME }, modifier = Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Ivory) }
                val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
                if (wide && vm.browseContinuous) vm.browseFirst?.let {
                    Text(it.headword, fontFamily = NaskhFamily, fontSize = 18.sp, color = Gold, maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp).testTag("running_head"))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val mode = if (vm.browseContinuous) "تصفح مستمر" else "حسب المادة"
                    Text(if (p == null) "تصفح" else if (wide) p.title + " · " + p.author.substringBefore(" (") else p.title + " · " + mode,
                        style = if (wide) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, color = Ivory, maxLines = 1, modifier = Modifier.testTag("browse_title"))
                }
                Text(if (vm.browseContinuous) "حسب المادة" else "مستمر", color = Ivory, fontSize = 13.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.width(64.dp).clip(RoundedCornerShape(10.dp)).clickable { vm.chooseBrowseMode(!vm.browseContinuous) }.padding(vertical = 8.dp).testTag("browse_mode"))
            }
        }
        }
        if (vm.browseContinuous) ContinuousBook(vm, Modifier.weight(1f).onSizeChanged { Log.d("MaajimBox", "book ${it.height} shift=$shift") })
        else {
        if (e == null) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(if (vm.browseLetter == null) "…" else "لا مواد في هذا القسم.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp)) }
        else key(e.packId, e.entryId) {
            val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
            val previous = vm.browsePrev?.first
            val next = vm.browseNext?.first
            val paging = Modifier.pointerInput(rtl, previous, next) {
                var horizontal = 0f
                val distance = 64.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { horizontal = 0f },
                    onDragEnd = {
                        // In RTL the next page lies to the left, so pull it in with a rightward swipe.
                        val forward = if (rtl) horizontal else -horizontal
                        when {
                            forward >= distance -> next?.let(vm::browseGoto)
                            forward <= -distance -> previous?.let(vm::browseGoto)
                            else -> Unit
                        }
                    },
                ) { _, delta -> horizontal += delta }
            }
            LazyColumn(Modifier.weight(1f).testTag("browse_list").then(paging),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NeighborButton(vm.browsePrev, prev = true, modifier = Modifier.weight(1f)) { vm.browseGoto(it) }
                        NeighborButton(vm.browseNext, prev = false, modifier = Modifier.weight(1f)) { vm.browseGoto(it) }
                    }
                }
                item {
                    val lt = remember(e.headword) { Normalizer.plain(e.headword).firstOrNull { it in '\u0621'..'\u064a' }?.toString().orEmpty() }
                    if (thematic) OrnateBanner(e.path, Modifier.testTag("letter_banner"), fontSize = 17)
                    else if (lt.isNotEmpty()) OrnateBanner("حرف " + (vm.browseLetter ?: lt), Modifier.testTag("letter_banner"))
                }
                item {
                    Text(e.headword, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth().clickable { vm.open(e.packId, e.entryId) }.testTag("browse_headword"))
                }
                item {
                    val body = remember(e.body, vm.showTashkeel) { if (vm.showTashkeel) e.body else Normalizer.plain(e.body) }
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
                        androidx.compose.foundation.layout.Box(Modifier.padding(14.dp)) {
                            EntryBody(
                                packId = e.packId, body = body, headword = e.headword,
                                verified = remember(e.packId, e.entryId) { vm.store.citations(e.packId, e.entryId) },
                                origins = remember(e.packId, e.entryId) { vm.store.origins(e.packId, e.entryId) },
                                scholars = remember(e.packId, e.entryId) { vm.store.scholars(e.packId, e.entryId) },
                                terms = emptyList(), hl = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f),
                                fam = entryFontOf(vm.entryFont, vm.customFont),
                                size = vm.entrySize.sp, lineHeight = (vm.entrySize * vm.lineSpacing).sp,
                                leadColor = MaterialTheme.colorScheme.primary, tag = "browse_body",
                            )
                        }
                    }
                }
            }
        }
        }
        // الشريط السفلي للأرقام وحروف المعجم يزحف مع التمرير داخل صندوقٍ يقصر بارتفاع الزحف، فيأخذ
        // الكتاب المساحة التي يتركها. كان يُزاح بالـoffset ويُخفى بالشفافية، فتبقى مساحته محجوزة
        // فارغة تحت آخر سطر - وهو المستطيل الذي رآه القارئ فوق شريط النظام.
        if (vm.browseContinuous) SlidingBar(shift, fromTop = false) { Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp).testTag("book_footer"), verticalAlignment = Alignment.CenterVertically) {
                val f = vm.browseFirst?.headword; val l = vm.browseLast?.headword
                Text(if (f == null) "" else if (l != null && l != f) "$f ‹ $l" else f, fontFamily = NaskhFamily, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                Spacer(Modifier.weight(1f))
                val total = p?.entries ?: 0
                Text(if (vm.browsePos > 0 && total > 0) "المادة ${vm.browsePos} من $total" else "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } }
        if (thematic) SlidingBar(shift, fromTop = false) { TextButton(onClick = { vm.tab = Tab.MEANINGS }, modifier = Modifier.fillMaxWidth()
            .testTag("book_index")) { Text("فهرس الموضوعات والأبواب") } }
        if (!thematic) SlidingBar(shift, fromTop = false) { Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp).testTag("letters")) {
                for (l in listOf("ا", "ب", "ت", "ث", "ج", "ح", "خ", "د", "ذ", "ر", "ز", "س", "ش", "ص", "ض", "ط", "ظ", "ع", "غ", "ف", "ق", "ك", "ل", "م", "ن", "ه", "و", "ي")) {
                    val sel = vm.browseLetter == l
                    if (sel) Box(Modifier.padding(horizontal = 3.dp).size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                            .clickable { vm.browseJump(l) }.testTag("letter_$l"), contentAlignment = Alignment.Center) {
                        Text(l, fontFamily = NaskhFamily, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                    } else Text(l, fontFamily = NaskhFamily, fontSize = 20.sp, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clip(CircleShape).clickable { vm.browseJump(l) }.padding(horizontal = 9.dp, vertical = 4.dp).testTag("letter_$l"))
                }
            }
        } }
    }
}

@Composable
fun AboutScreen(vm: MainViewModel) {
    SubScreen("حول التطبيق", Tab.MORE, vm) {
        Text("معاجم " + BuildConfig.VERSION_NAME, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text("بوابتك إلى أصول الألفاظ وعوالم معانيها. يعمل دون إنترنت ودون تتبّع ولا يطلب أي إذن.", style = MaterialTheme.typography.bodyLarge)
        Text("المصادر والتراخيص", style = MaterialTheme.typography.titleMedium)
        Text("نصوص معاجم الألفاظ من مجموعة mysamai/m3ajim (الترخيص CC BY-NC 4.0). نصّا «المخصص» و«فقه اللغة» من مشروع OpenITI (الترخيص CC BY-NC-SA 4.0). الاستخدام غير تجاري مع نسبة العمل لأصحابه. كل مادة تُنسب إلى المعجم الذي جاءت منه فقط.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("الخطوط: Noto Naskh Arabic وAmiri (SIL OFL)، IBM Plex Sans Arabic (SIL OFL).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("خط المصحف: KFGQPC Uthman Taha Naskh (الإصدار 2.0) من مجمع الملك فهد لطباعة المصحف الشريف، يُضمَّن كما هو دون تعديل ولا بيع، ويُستعمل في بطاقة الآية وحدها.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val kfgqpc = remember(ctx) {
            runCatching {
                ctx.resources.openRawResource(R.raw.kfgqpc_uthman_taha_naskh_license).bufferedReader().use { it.readText() }
            }.getOrDefault("")
        }
        if (kfgqpc.isNotEmpty()) Text(kfgqpc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun PrivacyScreen(vm: MainViewModel) {
    SubScreen("سياسة الخصوصية", Tab.MORE, vm) {
        Text("لا يطلب التطبيق إذن الإنترنت ولا يرسل أي بيانات إلى أي جهة.", style = MaterialTheme.typography.bodyLarge)
        Text("المفضلة والسجل وإعدادات المظهر تُحفظ على جهازك فقط، وتبقى عند تحديث التطبيق. يمكنك مسح السجل من شاشة «سجل البحث». لا توجد حسابات ولا إعلانات ولا أدوات تحليل.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun PacksScreen(vm: MainViewModel, onInstall: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Surface(color = headerBg()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.tab = Tab.MORE }, modifier = Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Ivory) }
                Text("إدارة المعاجم", style = MaterialTheme.typography.titleLarge, color = Ivory, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)); Spacer(Modifier.width(48.dp))
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { PacksTab(vm, onInstall, header = false) }
    }
}

// ---------------------------------------------------------------- Meanings result header

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeaningTermCard(vm: MainViewModel) {
    val hits = vm.mResults
    val first = hits.firstOrNull()
    var shownCount by remember(vm.mQuery) { mutableStateOf(4) }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(vm.mQuery.trim(), fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.height(6.dp))
            Box(Modifier.width(56.dp).height(3.dp).background(Gold))
        }
    }
    if (hits.isNotEmpty()) {
        Text("ألفاظ مرتبطة بالمعنى", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
        val words = hits.distinctBy { it.headword }.let { l -> val short = l.filter { it.headword.length <= 26 }; if (short.size >= 3) short else l }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (h in words.take(shownCount)) AssistChip(onClick = { vm.open(h.packId, h.entryId) }, label = { Text(h.headword, fontFamily = NaskhFamily, fontSize = 18.sp, maxLines = 1) }, shape = RoundedCornerShape(20.dp))
        }
        if (words.size > shownCount) TextButton(onClick = { shownCount += 4 }, modifier = Modifier.fillMaxWidth().testTag("more_words")) { Text("عرض المزيد") }
    }
    if (first != null) {
        val p = vm.pack(first.packId)
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Text("من: ${first.packTitle}" + (p?.author?.substringBefore(" (")?.let { " - $it" } ?: ""), Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Plain horizontal slider: thin track, filled part, round thumb. Min at the start edge (right in RTL). */
@Composable
fun SimpleSlider(value: Float, min: Float, max: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val track = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f); val fill = MaterialTheme.colorScheme.primary
    var width by remember { mutableStateOf(1f) }
    fun at(x: Float) { val f = (x / width).coerceIn(0f, 1f); onChange(min + (max - min) * (if (rtl) 1f - f else f)) }
    Canvas(modifier.height(40.dp).fillMaxWidth()
        .androidx_pointer({ at(it) }, { width = it })) {
        width = size.width
        val cy = size.height / 2; val f = (value - min) / (max - min)
        val tx = if (rtl) size.width * (1f - f) else size.width * f
        val sx = if (rtl) size.width else 0f
        drawLine(track, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(fill, Offset(sx, cy), Offset(tx, cy), strokeWidth = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(fill, 10.dp.toPx(), Offset(tx, cy))
    }
}

private fun Modifier.androidx_pointer(onX: (Float) -> Unit, onWidth: (Float) -> Unit): Modifier =
    this.pointerInput(Unit) { detectTapGestures { onX(it.x) } }
        .pointerInput(Unit) { detectHorizontalDragGestures(onDragStart = { onX(it.x) }) { change, _ -> onWidth(size.width.toFloat()); onX(change.position.x) } }


private val AR_RANGE = '\u0621'..'\u064a'
private fun letterOf(headword: String): String = Normalizer.norm(headword).firstOrNull { it in AR_RANGE }?.toString().orEmpty()

/** The dictionary as one continuous page: a banner at each new letter (or each new باب in a thematic book), entries
 *  run on in the printed-dictionary manner (bold headword, dash, text). Two columns on wide screens. */
@Composable
fun ContinuousBook(vm: MainViewModel, modifier: Modifier) {
    val rows = vm.browseRows
    val p = vm.browsePack?.let { vm.pack(it) }
    val thematic = p?.kind == "thematic"
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val cols = if (cfg.screenWidthDp >= 600) 2 else 1
    val state = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(vm.browseLetter, vm.browsePack, rows.firstOrNull()?.id) { state.scrollToItem(0) }
    val lastVisible by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 } }
    LaunchedEffect(lastVisible, rows.size) { if (rows.isNotEmpty() && lastVisible >= state.layoutInfo.totalItemsCount - 12) vm.browseMore() }
    val firstId by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.firstOrNull { (it.key as? String)?.startsWith("e:") == true }?.key?.toString()?.removePrefix("e:")?.toLongOrNull() } }
    val lastId by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull { (it.key as? String)?.startsWith("e:") == true }?.key?.toString()?.removePrefix("e:")?.toLongOrNull() } }
    val firstRow = rows.firstOrNull { it.id == firstId }
    val lastRow = rows.firstOrNull { it.id == lastId }
    LaunchedEffect(vm.browseGeneration, firstRow?.id, lastRow?.id) { kotlinx.coroutines.delay(150); vm.browseViewport(firstRow, lastRow) }
    if (rows.isEmpty()) { Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant) }; return }
    Box(modifier.testTag("book_box")) {
    // Follow actual scroll deltas, even when the first visible grid item changes.
    // الشريط يتبع تمرير الشبكة نفسها أيضًا: أي حركة للصفحة تحرّكه، أيًّا كان الطريق الذي سلكته اللمسة
    LaunchedEffect(state) {
        var last = state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset
        androidx.compose.runtime.snapshotFlow { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }.collect { now ->
            val step = if (now.first != last.first) now.first - last.first else now.second - last.second
            last = now
            if (step > 0) vm.slideChrome(0.25f) else if (step < 0) vm.slideChrome(-0.25f)
        }
    }
    val bookChrome = remember(vm, density) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val upAtEdge = available.y.coerceAtLeast(0f)
                val shift = with(density) { (consumed.y + upAtEdge).toDp().value }
                if (shift != 0f) vm.slideChrome(-shift / 90f)
                return Offset.Zero
            }
        }
    }
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(cols),
        Modifier.testTag("browse_book").nestedScroll(bookChrome),
        // مساحة شريط النظام في آخر الصفحة فقط: النصّ يمرّ تحته أثناء القراءة، وآخر سطر يمكن
        // جرّه فوقه بدل أن يبقى تحته بلا طريق لقراءته
        state = state, contentPadding = PaddingValues(start = 18.dp, top = 12.dp, end = 18.dp,
            bottom = 12.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        var prevKey = ""
        var prevSection = ""
        for (r in rows) {
            val key = if (thematic) r.key else letterOf(r.headword)
            if (key.isNotEmpty() && key != prevKey) {
                prevKey = key; prevSection = ""
                item(key = "b:" + r.id, span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    OrnateBanner(if (thematic) key else "حرف $key", Modifier.padding(vertical = 6.dp).testTag("book_banner"), fontSize = if (thematic) 18 else 22)
                }
            }
            if (thematic && r.section.isNotBlank() && r.section != prevSection) {
                prevSection = r.section
                item(key = "s:" + r.id, span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    OrnateBanner(r.section, Modifier.padding(vertical = 4.dp).testTag("section_banner"), fontSize = 17)
                }
            }
            item(key = "e:" + r.id) {
                // The row arrives with a preview of the body so a page of the book stays cheap. An entry
                // longer than that preview is fetched whole the moment its row comes on screen, so the
                // continuous page never stops a body in the middle of a sentence: the entry is read to
                // its last word, and the full text is dropped again when the row scrolls away.
                val packId = vm.browsePack ?: ""
                var full by remember(packId, r.id) { mutableStateOf<String?>(null) }
                LaunchedEffect(packId, r.id) {
                    if (r.body.length >= BROWSE_PREVIEW) {
                        val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vm.store.body(packId, r.id) }
                        if (!text.isNullOrEmpty()) full = text
                    }
                }
                val drawn = rowBody(r.body, full)
                val body = if (vm.showTashkeel) drawn.text else Normalizer.plain(drawn.text)
                val more = drawn.truncated
                Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp)
                    .testTag("browse_item"), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    // ضغطة واحدة لا تفعل شيئًا، والضغط الطويل يحدّد نص المادة ليُنسخ
                    SelectionContainer {
                    EntryBody(
                        packId = vm.browsePack ?: "", body = body, headword = r.headword,
                        verified = remember(vm.browsePack, r.id) { vm.store.citations(vm.browsePack ?: "", r.id) },
                        origins = remember(vm.browsePack, r.id) { vm.store.origins(vm.browsePack ?: "", r.id) },
                        scholars = remember(vm.browsePack, r.id) { vm.store.scholars(vm.browsePack ?: "", r.id) },
                        terms = emptyList(), hl = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f),
                        fam = entryFontOf(vm.entryFont, vm.customFont),
                        size = vm.entrySize.sp, lineHeight = (vm.entrySize * vm.lineSpacing).sp,
                        leadColor = MaterialTheme.colorScheme.primary, trailingEllipsis = more, spacing = 5.dp,
                        // في وضع تصفح الكتاب لا عنوان ولا كلمة تُفتح: الضغط القصير لا يفعل شيئًا
                        onHeadwordTap = null,
                    )
                    }
                    }
                }
            }
        }
    if (cols > 1) {
        val total = state.layoutInfo.totalItemsCount
        val firstIdx = state.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 0
        val visCount = state.layoutInfo.visibleItemsInfo.size
        if (total > visCount) BoxWithConstraints(Modifier.matchParentSize()) {
            val track = constraints.maxHeight.toFloat()
            val thumbH = (track * visCount / total).coerceAtLeast(48f)
            val top = (track - thumbH) * (firstIdx.toFloat() / (total - visCount).coerceAtLeast(1))
            Box(Modifier.align(Alignment.TopStart).offset(y = with(androidx.compose.ui.platform.LocalDensity.current) { top.toDp() }).width(4.dp).height(with(androidx.compose.ui.platform.LocalDensity.current) { thumbH.toDp() }).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)).testTag("book_scrollbar"))
        }
    }
    }
}
