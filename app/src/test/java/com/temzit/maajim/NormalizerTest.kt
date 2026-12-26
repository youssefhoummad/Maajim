package com.temzit.maajim

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test

class NormalizerTest {
    @Test fun matchesPythonImplementation() {
        val text = javaClass.getResourceAsStream("/norm_vectors.json")!!.readBytes().toString(Charsets.UTF_8)
        val arr = JSONArray(text)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i); val w = o.getString("in")
            assertEquals("norm $w", o.getString("norm"), Normalizer.norm(w))
            assertEquals("plain $w", o.getString("plain"), Normalizer.plain(w))
            val c = o.getJSONArray("cands"); val want = List(c.length()) { c.getString(it) }
            assertEquals("cands $w", want, Normalizer.rootCandidates(w))
        }
    }

    /** The word an entry is about, found in the opening even when the book prints it in another shape.
     *  الصحاح indexes «أبب» and opens «الأبُّ», «صفرد» and opens «الصِّفْرِدُ», «جعد» and opens
     *  «شَعْرٌ جَعْدٌ». The letters decide, not the order of the line. */
    @Test fun findsTheHeadwordWhenTheBookPrintsItInAnotherShape() {
        assertEquals("الأبُّ", marked("الأبُّ: المَرْعى. قال الله تعالى", "أبب"))
        assertEquals("الصِّفْرِدُ", marked("الصِّفْرِدُ: طائِرٌ تُسمِّيه العامّةُ", "صفرد"))
        assertEquals("جَعْدٌ", marked("شَعْرٌ جَعْدٌ بيّن الجُعودَةِ", "جعد"))
        assertEquals("الغَيْظُ", marked("الغَيْظُ: غضبٌ كامنٌ للعاجز", "غيظ"))
        // a headword the entry opens with is bolded where it stands, as it always was
        assertEquals("الوَهْوَهَة", marked("الوَهْوَهَةُ: صِيَاحُ النِّسَاءِ", "الوهوهة"))
    }

    @Test fun doesNotBoldAWordThatOnlyComesEarly() {
        // «الأزهري» is not «إلا»: the article and the letters have to agree, not merely the opening
        assertEquals("إِلَّا", marked(":\nالأَزهري: إِلَّا تَكُونُ اسْتِثْنَاءً", "إلا"))
        // nothing in the opening spells the word
        assertEquals(null, marked("بسم الله الرحمن الرحيم", "قال"))
        // a word past the opening is not the entry word, even when it is the same word
        assertEquals(null, marked("بسم الله الرحمن الرحيم ثم قال في آخر الباب جعد", "جعد"))
    }

    /** الكلمة قد تُطبع مشتقّةً من المادة: «الرَوْضَةُ» عن «روض»، «المِشْوَذُ» عن «شوذ». الجذع وحده هو
     *  المادة، وما حوله زيادةٌ من طرفيه، فتُوسم الكلمة كما طبعها الكتاب. */
    @Test fun aDerivedShapeOfTheWordIsMarked() {
        assertEquals("الرَوْضَةُ", marked("الرَوْضَةُ من البقل والعُشب، والجمع رَوْضٌ", "روض"))
        assertEquals("المِشْوَذُ", marked("المِشْوَذُ: العِمامةُ", "شوذ"))
        // وحرفٌ مقحم في الوسط ليس زيادةً على الطرفين: «الأجيج» ليست «أجج»
        assertEquals(null, marked("الأجيج: تَلَهُّب النار", "أجج"))
    }

    private fun marked(body: String, headword: String): String? {
        val r = Normalizer.headwordSpan(body, headword) ?: return null
        return body.substring(r.first, r.last + 1)
    }
}
