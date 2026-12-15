package com.temzit.maajim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scholar matching: whole words only, ordinary words left alone, the apparatus never touched. */
class ScholarsTest {

    private fun found(text: String) = Scholars.spans(text).map { text.substring(it.first, it.last + 1) }

    @Test fun unambiguousNameIsMarkedWhereverItStands() {
        val t = "الأَزهري: كذا وكذا، وقال الأزهري في موضع آخر"
        assertEquals(2, found(t).size)
    }

    @Test fun ordinaryWordIsLeftAlone() {
        val t = "وأَعطاه عَطاءً حَسَناً، وكثيرٌ من الناس"
        assertTrue(found(t).isEmpty())
    }

    @Test fun ambiguousNameIsMarkedOnlyWhenAttributed() {
        assertEquals(1, found("قال عطاء: كذا").size)
        assertTrue(found("هذا عطاءٌ من الله").isEmpty())
        assertEquals(1, found("عطاء: كذا وكذا").size)
    }

    @Test fun aNameAsTheSubjectOfAReportingVerbIsMarked() {
        // his ruling on the review sheet: the evidence can sit after the name
        assertEquals(1, found("صحف الليث الحرف").size)
        assertEquals(1, found("حمل الخليل الواحد").size)
        assertEquals(1, found("أنكر أبو سعيد الضرير").size)
        assertTrue(found("هذا عطاءٌ من الله").isEmpty())
    }

    @Test fun editorNotesAreNeverMarked() {
        val t = "الأزهري[[. قال الأزهري إلخ]]: كذا"
        assertEquals(listOf("الأزهري"), found(t))
    }

    @Test fun nameIsNotMarkedInsideALongerWord() {
        assertTrue(found("والليثيُّ من الناس").isEmpty())
    }
}
