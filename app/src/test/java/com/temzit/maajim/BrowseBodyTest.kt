package com.temzit.maajim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a continuous row draws, with المخصص's الرضاع entry as the case: 6,313 characters, four
 *  paragraphs, of which the row carries the first 1,400 until the page fetches the rest. */
class BrowseBodyTest {

    private val preview = "ا".repeat(BROWSE_PREVIEW)
    private val tail = " ولم تلده أمه مقنعا"

    @Test fun theWholeEntryIsDrawnOnceItArrives() {
        val whole = preview + tail
        val drawn = rowBody(preview, whole)
        assertEquals(whole, drawn.text)
        assertFalse("a whole entry carries no ellipsis", drawn.truncated)
    }

    @Test fun thePreviewIsMarkedAsCut() {
        val drawn = rowBody(preview, null)
        assertEquals(preview, drawn.text)
        assertTrue("a preview is drawn with the ellipsis, not as the end of the entry", drawn.truncated)
    }

    @Test fun aShortEntryIsNeverMarkedAsCut() {
        val short = "أبو عبيد، رضع الصبي أمه ورضعها يرضعها"
        val drawn = rowBody(short, null)
        assertEquals(short, drawn.text)
        assertFalse(drawn.truncated)
    }

    @Test fun anEmptyFetchLeavesThePreview() {
        val drawn = rowBody(preview, "")
        assertEquals(preview, drawn.text)
        assertTrue(drawn.truncated)
    }
}
