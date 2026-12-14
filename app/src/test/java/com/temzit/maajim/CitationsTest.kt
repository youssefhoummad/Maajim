package com.temzit.maajim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shāhid recognition on lines taken from the shipped لسان العرب text. */
class CitationsTest {

    private fun norm(s: String) = Normalizer.norm(s)

    @Test fun quranQuoteKeepsTheBooksWording() {
        val body = "بغت: البَغْتُ: الفَجْأَة. وَفِي التَّنْزِيلِ الْعَزِيزِ: وَلَيَأْتِيَنَّهُمْ بَغْتَةً\nأَي فجأَةً؛ قَالَ يَزِيدُ:"
        val q = Citations.parseBody(body).filter { it.kind == Citations.Kind.QURAN }
        assertEquals(1, q.size)
        assertEquals(norm("وَلَيَأْتِيَنَّهُمْ بَغْتَةً"), norm(q[0].text))
        assertTrue(norm(q[0].label).contains(norm("التنزيل")))
    }

    @Test fun hadithOpenerAtEndOfLineStillFindsItsText() {
        val body = "وَفِي الْحَدِيثِ:\nإِنَّ اللَّهَ حَرَّم الخَمْرَ والكُوبةَ؛ قَالَ ابْنُ الأَثير: هِيَ النَّرْدُ"
        val h = Citations.parseBody(body).filter { it.kind == Citations.Kind.HADITH }
        assertEquals(1, h.size)
        assertEquals(norm("إِنَّ اللَّهَ حَرَّم الخَمْرَ والكُوبةَ"), norm(h[0].text))
    }

    @Test fun editorNotesAreNeverScanned() {
        val body = "وَفِي الْمَثَلِ[[. قوله [وفي الحديث إلخ] كذا بالأصل]]: عاطٍ بِغَيْرِ أَنْوَاطٍ"
        val blocks = Citations.parseBody(body)
        assertTrue(blocks.none { it.kind == Citations.Kind.HADITH || it.kind == Citations.Kind.QURAN })
        assertTrue(blocks.any { it.text.contains("[[") })
    }

    @Test fun verseSplitsIntoTwoHemistichsWithItsPoet() {
        val body = "قَالَ عَدِيُّ بْنُ زَيْدٍ:\nمُتَّكِئاً تَصْفِقُ أَبوابُه، ... يَسْعَى عَلَيْهِ العَبْدُ بالكُوبِ\nوَالْجَمْعُ أَكْوابٌ."
        val p = Citations.parseBody(body).filter { it.kind == Citations.Kind.POETRY }
        assertEquals(1, p.size)
        assertEquals(1, p[0].verses.size)
        assertTrue(norm(p[0].verses[0].sadr).contains(norm("متكئا")))
        assertTrue(norm(p[0].verses[0].ajuz).contains(norm("يسعي")))
        assertTrue(norm(p[0].poet).contains(norm("عدي")))
    }

    @Test fun consecutiveVersesShareOneBlockAndOnePoet() {
        val body = "قَالَ الرَّاجِزُ:\nأَوَّلُ ... الثَّانِي\nثَالِثٌ ... رَابِعٌ"
        val p = Citations.parseBody(body).filter { it.kind == Citations.Kind.POETRY }
        assertEquals(1, p.size)
        assertEquals(2, p[0].verses.size)
        assertEquals("راجز", p[0].poet)
    }

    @Test fun proverbIsRecognised() {
        val body = "وَفِي الْمَثَلِ: عاطٍ بِغَيْرِ أَنْوَاطٍ أَي يَتَناوَلُ وَلَيْسَ هُنَاكَ شَيْءٌ"
        val pr = Citations.parseBody(body).filter { it.kind == Citations.Kind.PROVERB }
        assertEquals(1, pr.size)
        assertTrue(norm(pr[0].text).startsWith(norm("عاط")))
    }
}
