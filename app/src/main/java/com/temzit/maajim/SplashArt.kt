package com.temzit.maajim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.PathParser
import kotlin.math.PI
import kotlin.math.sin

/**
 * The animated opening, drawn natively from his mockup: his book-and-roots mark on a warm papyrus
 * ground, in four phases - the book stroked in, the roots in emerald with gold tips, the
 * constellation of stars, then a gold pulse that settles. A thin gold line at the bottom carries the
 * timeline, and the title sits beneath in the bundled Amiri.
 *
 * Timings are the mockup's own, as fractions of a 1.50s timeline:
 *   book 0.000-0.300 | roots 0.267-0.450 | root tips 0.417-0.567 | stars 0.500-0.750 | pulse 0.800-1.000
 * Strokes use easeOutCubic, the stars an overshooting spring, the glow a sine wave.
 */
object SplashArt {

    data class Theme(
        val bg: Color, val bgEdge: Color, val emerald: Color, val gold: Color,
        val text: Color, val subtext: Color, val glow: Color,
    )

    /** His three palettes; the app picks ivory or dark by its own theme. */
    val ivory = Theme(Color(0xFFFAF7F2), Color(0xFFF2ECE1), Color(0xFF0F3D3E), Color(0xFFC59B47), Color(0xFF182022), Color(0xFF526063), Color(0x38C59B47))
    val emeraldTheme = Theme(Color(0xFF0F3D3E), Color(0xFF082526), Color(0xFFFAF7F2), Color(0xFFE2B963), Color(0xFFFAF7F2), Color(0xC7FAF7F2), Color(0x47E2B963))
    val dark = Theme(Color(0xFF0E1214), Color(0xFF07090B), Color(0xFF38B2AC), Color(0xFFE2B963), Color(0xFFF3F1EC), Color(0xFF9CA8AC), Color(0x38E2B963))

    // The mockup's paths, verbatim, in its 320 x 330 viewBox.
    val book = listOf(
        "M 160 124 L 160 194",
        "M 160 124 C 145 114, 120 112, 102 116 L 102 186 C 120 182, 145 184, 160 194",
        "M 160 124 C 175 114, 200 112, 218 116 L 218 186 C 200 182, 175 184, 160 194",
        "M 102 128 L 93 128 Q 92 128 92 131 L 92 191 Q 92 196 98 195 C 118 191, 142 193, 160 203",
        "M 218 128 L 227 128 Q 228 128 228 131 L 228 191 Q 228 196 222 195 C 202 191, 178 193, 160 203",
    )
    val roots = listOf(
        "M 160 204 C 160 214, 163 224, 159 235",
        "M 160 211 C 148 213, 136 218, 127 227",
        "M 145 215 C 143 223, 141 230, 137 236",
        "M 160 222 C 155 228, 151 234, 148 240",
        "M 161 212 C 173 214, 184 219, 193 228",
        "M 175 216 C 177 224, 178 231, 181 237",
    )
    val rootTips = listOf(
        "M 127 227 C 123 231, 120 235, 117 239",
        "M 137 236 C 135 240, 133 243, 131 246",
        "M 148 240 C 146 244, 145 247, 144 250",
        "M 159 235 C 158 240, 156 245, 155 249",
        "M 181 237 C 183 241, 184 244, 186 247",
        "M 193 228 C 197 232, 200 236, 203 240",
    )
    val constellation = listOf(
        "M 125 66 L 139 72" to false,
        "M 156 69 L 175 55" to false,
        "M 185 61 L 187 82" to true,
        "M 174 100 L 150 108" to true,
        "M 195 56 L 208 66" to false,
    )

    data class Star(val d: String, val cx: Float, val cy: Float, val gold: Boolean, val delay: Float)

    val stars = listOf(
        Star("M 116 55 Q 116 62 123 62 Q 116 62 116 69 Q 116 62 109 62 Q 116 62 116 55 Z", 116f, 62f, false, 0.00f),
        Star("M 148 69 Q 148 76 155 76 Q 148 76 148 83 Q 148 76 141 76 Q 148 76 148 69 Z", 148f, 76f, false, 0.08f),
        Star("M 184 38 Q 184 48 194 48 Q 184 48 184 58 Q 184 48 174 48 Q 184 48 184 38 Z", 184f, 48f, true, 0.15f),
        Star("M 188 85 Q 188 96 199 96 Q 188 96 188 107 Q 188 96 177 96 Q 188 96 188 85 Z", 188f, 96f, true, 0.21f),
        Star("M 136 101 Q 136 112 147 112 Q 136 112 136 123 Q 136 112 125 112 Q 136 112 136 101 Z", 136f, 112f, true, 0.28f),
        Star("M 216 66 Q 216 72 222 72 Q 216 72 216 78 Q 216 72 210 72 Q 216 72 216 66 Z", 216f, 72f, false, 0.33f),
    )

    fun path(d: String): Path = PathParser.createPathFromPathData(d)!!.asComposePath()

    fun clamp01(v: Float) = v.coerceIn(0f, 1f)

    fun easeOutCubic(t: Float): Float { val x = clamp01(t); val y = 1 - x; return 1 - y * y * y }

    /** The mockup's overshooting spring for the stars. */
    fun springStar(t: Float): Float {
        val x = clamp01(t)
        if (x >= 1f) return 1f
        val inv = 1 - x
        return 1f - inv * inv * inv * inv * inv * inv + 0.16f * sin(x * PI.toFloat()) * inv
    }

    fun starProgress(t: Float, delay: Float): Float = clamp01((t - 0.500f - delay * 0.25f) / 0.120f)

    fun titleAlpha(t: Float): Float = clamp01((t - 0.620f) / 0.180f)

    fun phases(t: Float): FloatArray = floatArrayOf(
        easeOutCubic((t - 0.000f) / 0.300f),
        easeOutCubic((t - 0.267f) / 0.183f),
        easeOutCubic((t - 0.417f) / 0.150f),
        easeOutCubic((t - 0.500f) / 0.250f),
        clamp01((t - 0.800f) / 0.200f),
    )

    /** Draw a path up to [fraction] of its length: the stroke-by-stroke effect. */
    fun DrawScope.strokePart(p: Path, fraction: Float, color: Color, width: Float) {
        if (fraction <= 0f) return
        val measure = PathMeasure()
        measure.setPath(p, false)
        val len = measure.length
        if (len <= 0f) return
        val dest = Path()
        if (fraction >= 1f) dest.addPath(p) else measure.getSegment(0f, len * fraction, dest, true)
        drawPath(dest, color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * The opening as it appears on screen. [onFinished] fires when the 1.50s timeline is done; the app
 * holds the splash until the packs are in memory too, whichever is later.
 */
@Composable
fun AnimatedSplash(theme: SplashArt.Theme, onFinished: () -> Unit) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (t < 1f) {
            withFrameNanos { now ->
                t = (((now - start) / 1_000_000_000f) / 1.5f).coerceIn(0f, 1f)
            }
        }
        onFinished()
    }
    val p = SplashArt.phases(t)
    val pulse = if (p[4] > 0f) sin(p[4] * PI.toFloat()) else 0f
    val bookPaths = remember { SplashArt.book.map { SplashArt.path(it) } }
    val rootPaths = remember { SplashArt.roots.map { SplashArt.path(it) } }
    val tipPaths = remember { SplashArt.rootTips.map { SplashArt.path(it) } }
    val linePaths = remember { SplashArt.constellation.map { SplashArt.path(it.first) to it.second } }
    val starPaths = remember { SplashArt.stars.map { it to SplashArt.path(it.d) } }

    Box(
        Modifier.fillMaxSize().testTag("splash").background(Brush.radialGradient(listOf(theme.bg, theme.bgEdge))),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(width = 305.dp, height = 315.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val s = size.minDimension / 330f
                    val w = 3.2f
                    if (pulse > 0f) {
                        val r = size.width * 0.62f * (1f + pulse * 0.14f)
                        val c = Offset(size.width / 2f, size.height * 0.48f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(theme.glow.copy(alpha = (0.55f + pulse * 0.4f).coerceIn(0f, 1f)), Color.Transparent),
                                center = c, radius = r,
                            ),
                            radius = r, center = c,
                        )
                    }
                    scale(scaleX = s, scaleY = s, pivot = Offset.Zero) {
                        for (q in bookPaths) SplashArt.strokePart(q, p[0], theme.emerald, w)
                        for (q in rootPaths) SplashArt.strokePart(q, p[1], theme.emerald, w)
                        for (q in tipPaths) SplashArt.strokePart(q, p[2], theme.gold, w)
                        for ((q, gold) in linePaths) SplashArt.strokePart(q, p[3], if (gold) theme.gold else theme.emerald, w)
                        for ((star, q) in starPaths) {
                            val local = SplashArt.starProgress(t, star.delay)
                            if (local <= 0f) continue
                            val grow = SplashArt.springStar(local)
                            val twinkle = 1f + 0.06f * sin((t - star.delay) * 9f)
                            scale(grow * twinkle, grow * twinkle, pivot = Offset(star.cx, star.cy)) {
                                SplashArt.strokePart(q, local, if (star.gold) theme.gold else theme.emerald, w)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "المَعَاجِمُ العَرَبِيَّة",
                fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp,
                color = theme.text.copy(alpha = SplashArt.titleAlpha(t)),
                textAlign = TextAlign.Center, modifier = Modifier.testTag("splash_title"),
            )
            Spacer(Modifier.height(44.dp))
            Box(Modifier.width(132.dp).height(2.dp).background(theme.gold.copy(alpha = 0.22f))) {
                Box(Modifier.width(132.dp * t).height(2.dp).background(theme.gold))
            }
        }
    }
}
