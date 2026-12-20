package com.temzit.maajim

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * One entry body, drawn the same way wherever the book is read.
 *
 * The entry page, the browse-by-entry page and the continuous book all render through this, so the
 * citation cards, the gold scholar names and the search highlight cannot drift apart again: لسان العرب
 * is parsed into its cards and its prose, every other book is plain paragraphs with the quote lines
 * marked. Nothing here rewrites the text; it is all display-time.
 */
@Composable
fun EntryBody(
    packId: String,
    body: String,
    verified: Map<String, Set<String>>? = null,
    origins: Map<String, String>? = null,
    scholars: Map<String, Set<Int>>? = null,
    headword: String?,
    terms: List<String>,
    hl: Color,
    fam: FontFamily,
    size: TextUnit,
    lineHeight: TextUnit,
    leadColor: Color,
    trailingEllipsis: Boolean = false,
    spacing: Dp = 0.dp,
    tag: String? = null,
    /** التصفح المستمر: لمسة على كلمة المادة تفتح المادة، وليست على الفقرة كلها. */
    onHeadwordTap: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier),
        // spacing is placed per block rather than by the column, so a fragment that carries only
        // punctuation does not open a hole: it sits against the card it belongs to
        verticalArrangement = Arrangement.Top,
    ) {
        // a pack draws cards when its build-time index has something for this entry: the layer is
        // not tied to one book any more
        if (verified != null && verified.isNotEmpty()) {
            // a display-time parse must never take the page down: if anything in it throws, the
            // entry still reads as plain text rather than showing nothing
            val blocks = remember(body, verified, origins) {
                runCatching { Citations.parseBody(body, verified, origins) }
                    .getOrElse { t ->
                        android.util.Log.e("Citations", "parse failed, showing plain text", t)
                        listOf(Citations.Block(Citations.Kind.PROSE, text = body))
                    }
            }
            // A book that wraps a verse across its column defeats the line parser: when it drew no
            // verse but the pack holds one for this entry, find it in the whole body instead.
            val poetryRows = verified["POETRY"] ?: emptySet()
            val shown = if (blocks.none { it.kind == Citations.Kind.POETRY } && poetryRows.isNotEmpty()) {
                val locs = Citations.locatePoetry(body, poetryRows)
                if (locs.isEmpty()) blocks else buildList {
                    // البيت يُقطع من المتن، وما بقي يُحلَّل من جديد على حاله: آيةٌ أو حديثٌ يشارك
                    // المادةَ بيتاً واحداً يبقى موسوماً. البيت سببُ هذا الطريق لا سببُ إسقاط ما سواه.
                    val withoutPoetry = verified.orEmpty() - "POETRY"
                    var cut = 0
                    fun stretch(to: Int) {
                        if (to <= cut) return
                        val text = body.substring(cut, to)
                        val inner = runCatching { Citations.parseBody(text, withoutPoetry, origins) }.getOrNull()
                        if (inner.isNullOrEmpty()) add(Citations.Block(Citations.Kind.PROSE, text = text))
                        // مواضع الفقرات تُنقل إلى إحداثيات المتن، وإلا وُسمت الأعلام في غير موضعها
                        else addAll(inner.map {
                            if (it.srcStart >= 0) it.copy(srcStart = it.srcStart + cut, srcEnd = it.srcEnd + cut) else it
                        })
                        cut = to
                    }
                    for (l in locs) {
                        stretch(l.start)
                        add(Citations.Block(Citations.Kind.POETRY,
                            verses = listOf(Citations.Verse(l.sadr, l.ajuz)), poet = ""))
                        cut = l.end
                    }
                    stretch(body.length)
                }
            } else blocks
            // the pack decides names per entry, so resolve them once against the whole body and then
            // hand each paragraph only the marks that fall inside it
            val allMarks = remember(body, scholars) { if (scholars == null) null else Scholars.spans(body, scholars) }
            var cursor = 0
            var lead = true
            var tight = false
            for ((bi, b) in shown.withIndex()) {
                val last = bi == shown.lastIndex
                val at = if (allMarks == null || b.kind != Citations.Kind.PROSE) -1
                         else if (b.srcStart >= 0) b.srcStart
                         else body.indexOf(b.text, cursor)
                if (at >= 0) cursor = at + b.text.length
                // the pack answered for this entry, so a paragraph it cannot be located in gets no
                // marks rather than falling back to the old rule
                val localMarks = when {
                    allMarks == null -> null
                    at < 0 -> emptyList()
                    else -> allMarks.filter { it.first >= at && it.last < at + b.text.length }
                        .map { (it.first - at)..(it.last - at) }
                }
                // a block with no letters is the book's punctuation left over after a card took the
                // words: keep the mark, but do not let it take a paragraph's worth of air
                val bare = b.kind == Citations.Kind.PROSE && b.text.none { it.isLetter() }
                if (bi > 0 && !bare && !tight) Spacer(Modifier.height(spacing))
                tight = bare
                when (b.kind) {
                    Citations.Kind.QURAN -> QuranBlock(highlight(b.text, terms, hl), b.label, size, lineHeight)
                    Citations.Kind.HADITH -> HadithBlock(highlight(b.text, terms, hl), b.label, fam, size, lineHeight)
                    Citations.Kind.PROVERB -> ProverbBlock(highlight(b.text, terms, hl), b.label, fam, size, lineHeight)
                    Citations.Kind.POETRY -> PoetryBlock(b, fam, size, lineHeight, terms, hl)
                    else -> {
                        val isLead = lead
                        ScholarText(
                            text = b.text + if (trailingEllipsis && last) " \u2026" else "",
                            spans = localMarks,
                            ayahs = b.ayahs,
                            terms = terms, hl = hl,
                            headword = if (isLead) headword else null,
                            leadColor = leadColor, fam = fam, size = size, lineHeight = lineHeight,
                            headwordClick = if (isLead) onHeadwordTap else null,
                        )
                        lead = false
                    }
                }
            }
        } else {
            val paragraphs = remember(body) { body.split('\n').map { it.trim() }.filter { it.isNotEmpty() } }
            // an entry with no citations still carries scholar names: the gold comes from the pack
            // whether or not there is a card on the page
            val plainMarks = remember(body, scholars) { if (scholars == null) null else Scholars.spans(body, scholars) }
            var plainCursor = 0
            for ((pi, p) in paragraphs.withIndex()) {
                val plain = Normalizer.plain(p)
                val isQuote = listOf("قال الشاعر", "وقال الشاعر", "قال الراجز", "وقال الراجز", "وأنشد", "وأنشدني")
                    .any { plain.startsWith(Normalizer.plain(it)) }
                val withEllipsis = if (trailingEllipsis && pi == paragraphs.lastIndex) p + " \u2026" else p
                val annotated = highlight(withEllipsis, terms, hl).let {
                    if (pi == 0 && headword != null) leadHeadword(withEllipsis, headword, it, leadColor) else it
                }
                if (isQuote) Surface(
                    shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth().testTag("quote"),
                ) {
                    Row(Modifier.padding(12.dp)) {
                        Box(Modifier.width(4.dp).height(36.dp).background(Gold))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            annotated, fontFamily = fam, fontSize = size, lineHeight = lineHeight,
                            textAlign = TextAlign.Justify, color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                } else {
                    val at = if (plainMarks == null) -1 else body.indexOf(p, plainCursor)
                    if (at >= 0) plainCursor = at + p.length
                    val marks = when {
                        plainMarks == null -> null
                        at < 0 -> emptyList()
                        else -> plainMarks.filter { it.first >= at && it.last < at + p.length }
                            .map { (it.first - at)..(it.last - at) }
                    }
                    ScholarText(
                        text = withEllipsis, spans = marks, terms = terms, hl = hl,
                        headword = if (pi == 0) headword else null, leadColor = leadColor,
                        fam = fam, size = size, lineHeight = lineHeight,
                        headwordClick = if (pi == 0) onHeadwordTap else null,
                    )
                }
            }
        }
    }
}
