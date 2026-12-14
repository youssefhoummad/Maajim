package com.temzit.maajim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A drawn heading banner in the style of an Islamic title cartouche: an elongated petrol band with
 *  scalloped, pointed ends, a gold outline that opens along the sides, and a faint 8-point-star lattice.
 *  Everything is vector drawing (no bitmap, no asset), so it stays light and scales with the width. */
private fun band(w: Float, h: Float, inset: Float): Path {
    val i = inset; val t = i; val b = h - i; val m = h / 2f
    val e = h * 0.95f  // width of one decorated end
    return Path().apply {
        moveTo(w - i, m)                                   // right tip
        cubicTo(w - i - e * 0.22f, m - h * 0.20f, w - i - e * 0.45f, m - h * 0.30f, w - i - e * 0.62f, t + h * 0.20f)
        cubicTo(w - i - e * 0.70f, t + h * 0.10f, w - i - e * 0.85f, t + h * 0.02f, w - i - e, t)   // shoulder
        lineTo(i + e, t)
        cubicTo(i + e * 0.85f, t + h * 0.02f, i + e * 0.70f, t + h * 0.10f, i + e * 0.62f, t + h * 0.20f)
        cubicTo(i + e * 0.45f, m - h * 0.30f, i + e * 0.22f, m - h * 0.20f, i, m)                    // left tip
        cubicTo(i + e * 0.22f, m + h * 0.20f, i + e * 0.45f, m + h * 0.30f, i + e * 0.62f, b - h * 0.20f)
        cubicTo(i + e * 0.70f, b - h * 0.10f, i + e * 0.85f, b - h * 0.02f, i + e, b)
        lineTo(w - i - e, b)
        cubicTo(w - i - e * 0.85f, b - h * 0.02f, w - i - e * 0.70f, b - h * 0.10f, w - i - e * 0.62f, b - h * 0.20f)
        cubicTo(w - i - e * 0.45f, m + h * 0.30f, w - i - e * 0.22f, m + h * 0.20f, w - i, m)
        close()
    }
}

private fun DrawScope.star(cx: Float, cy: Float, r: Float, c: Color, sw: Float) {
    for (k in 0..1) {
        val p = Path()
        for (j in 0..3) {
            val a = (PI / 4 * k + PI / 2 * j).toFloat()
            val x = cx + r * cos(a); val y = cy + r * sin(a)
            if (j == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close(); drawPath(p, c, style = Stroke(sw))
    }
}

@Composable
fun OrnateBanner(text: String, modifier: Modifier = Modifier, fill: Color = Color.Unspecified, line: Color = Gold, ink: Color = Ivory, height: Int = 46, fontSize: Int = 22) {
    val dark = androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fillC = if (fill != Color.Unspecified) fill else if (dark) Color(0xFF1B7A70) else Petrol
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val endPad = height * 0.95f          // one decorated end, in dp
    // The cartouche wraps its heading instead of stretching across the page: measure the text, size
    // the band to it, and only shrink the type when the heading is wider than the page.
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val available = maxWidth
        var fs = fontSize
        fun widthOf(size: Int): Dp = with(density) {
            measurer.measure(AnnotatedString(text),
                TextStyle(fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = size.sp),
                maxLines = 1, softWrap = false).size.width.toDp()
        }
        var textW = widthOf(fs)
        while (fs > 9 && textW + (endPad * 2).dp > available) { fs = (fs * 0.94f).toInt(); textW = widthOf(fs) }
        val bandW = minOf(available, textW + (endPad * 2).dp)
        Box(Modifier.width(bandW).height(height.dp).align(Alignment.Center)) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height; val px = 1.dp.toPx()
                val outer = band(w, h, 1.2f * px)
                val inner = band(w, h, 5f * px)
                drawPath(inner, fillC)
                clipPath(inner) {
                    val cell = h * 0.9f; var x = -cell / 2f; var row = 0
                    while (x < w + cell) { star(x, h / 2f, cell * 0.46f, Color.White.copy(alpha = 0.10f), 0.8f * px)
                        if (row % 1 == 0) star(x + cell / 2f, h / 2f, cell * 0.20f, Color.White.copy(alpha = 0.07f), 0.7f * px)
                        x += cell; row++ }
                }
                // gold outline: both ends in full, the top and bottom lines open in the middle
                val e = h * 0.95f; val gap = w * 0.20f
                clipPath(Path().apply { addRect(androidx.compose.ui.geometry.Rect(0f, 0f, e + gap, h)); addRect(androidx.compose.ui.geometry.Rect(w - e - gap, 0f, w, h)); fillType = PathFillType.NonZero }) {
                    drawPath(outer, line, style = Stroke(1.3f * px))
                }
                drawPath(inner, line.copy(alpha = 0.55f), style = Stroke(0.8f * px))
            }
            Text(text, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = fs.sp, color = ink, textAlign = TextAlign.Center,
                maxLines = 1, modifier = Modifier.align(Alignment.Center).padding(horizontal = (height * 0.8).dp))
        }
    }
}
