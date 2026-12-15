package com.temzit.maajim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scholar matching: whole words only, ordinary words left alone, the apparatus never touched. */
class ScholarsTest {

    private fun found(text: String) = Scholars.spans(text).map { text.substring(it.first, it.last + 1) }

    @Test fun aNameHeDidNotConfirmIsNotMarked() {
        // his silence on the other thirty-four is the answer: no gold without an authority
        val t = "الأَزهري: كذا وكذا، وقال الأزهري في موضع آخر"
        assertTrue(found(t).isEmpty())
    }

    @Test fun ordinaryWordIsLeftAlone() {
        val t = "وأَعطاه عَطاءً حَسَناً، وكثيرٌ من الناس"
        assertTrue(found(t).isEmpty())
    }

    @Test fun ambiguousNameIsMarkedOnlyWhenAttributed() {
        assertEquals(1, found("قال ثعلب: كذا").size)
        assertTrue(found("رأيت ثعلباً في الوادي").isEmpty())
        // the head of an entry is the lemma, which is the word itself, so it is never a name
        assertEquals(0, found("ثعلب: كذا وكذا").size)
        assertEquals(1, found("قال غيره. ثعلب: كذا وكذا").size)
    }

    @Test fun aNameAsTheSubjectOfAReportingVerbIsMarked() {
        // his ruling on the review sheet: the evidence can sit after the name
        assertEquals(1, found("صحف الحربي الحرف").size)
        assertEquals(1, found("أنكر السيرافي الضرير").size)
        assertEquals(2, found("حكى شمر عن الأصمعي").size)
        assertTrue(found("رأيت ثعلباً في الوادي").isEmpty())
    }

    @Test fun thePacksDecisionIsTheOnlyAuthority() {
        val t = "قال عطاء: كذا، وهذا عطاءٌ من الله"
        // the pack says the first occurrence is the man and the second is not
        assertEquals(1, Scholars.spans(t, mapOf("عطاء" to setOf(0))).size)
        // a pack whose table says this entry has no names tags nothing, even where the rule would
        assertTrue(Scholars.spans(t, emptyMap()).isEmpty())
    }

    @Test fun theWordBeingUsedIsNotAName() {
        // «ويقال: شمر عن ساقه» and «وهو يقول: شمر فإنك» are the verb, not the man
        assertTrue(found("ويقال: شمر عن ساقه").isEmpty())
        assertTrue(found("وهو يقول: شمر فإنك ماضي العزم").isEmpty())
        // a colon after a report still hands the report to him
        assertEquals(1, found("وقال: شمر عن ابن الأعرابي").size)
    }

    @Test fun editorNotesAreNeverMarked() {
        val t = "قال ثعلب[[. قال ثعلب إلخ]]: كذا"
        assertEquals(listOf("ثعلب"), found(t))
    }

    @Test fun nameIsNotMarkedInsideALongerWord() {
        assertTrue(found("والثعلبيُّ من الناس").isEmpty())
    }
}
