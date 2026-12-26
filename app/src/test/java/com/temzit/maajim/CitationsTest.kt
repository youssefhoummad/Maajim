package com.temzit.maajim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shāhid recognition on lines taken from the shipped لسان العرب text. */
class CitationsTest {

    private fun norm(s: String) = Normalizer.norm(s)

    /** الآية لم تعد بطاقة: تُقرأ من مواضع الوسم داخل الفقرة. */
    private fun ayahs(blocks: List<Citations.Block>): List<String> =
        blocks.flatMap { b ->
            b.ayahs.map { r -> b.text.substring(r.first, (r.last + 1).coerceAtMost(b.text.length)) }
        }

    @Test fun quranQuoteKeepsTheBooksWording() {
        val body = "بغت: البَغْتُ: الفَجْأَة. وَفِي التَّنْزِيلِ الْعَزِيزِ: وَلَيَأْتِيَنَّهُمْ بَغْتَةً\nأَي فجأَةً؛ قَالَ يَزِيدُ:"
        val blocks = Citations.parseBody(body)
        val q = ayahs(blocks)
        assertEquals(1, q.size)
        assertEquals(norm("وَلَيَأْتِيَنَّهُمْ بَغْتَةً"), norm(q[0]))
        assertTrue(norm(blocks.joinToString(" ") { it.text }).contains(norm("التنزيل")))
    }

    @Test fun twoVersesWithProseBetweenThemAreTwoCards() {
        // أبي, the entry he sent: a gloss and a new opener share the first verse's line, then a second
        // verse follows. Prose between two verses closes the card; the second verse opens a new one.
        val body = "أَنشد ابْنُ بَرِّيٍّ لِبِشْرِ بْنِ أَبي خَازِمٍ:\n" +
            "يَراه الناسُ أَخضَر مِنْ بَعيدٍ، ... وتَمْنعُه المَرارةُ والإِبَاءُ فَهُوَ آبٍ وأَبيٌّ " +
            "وأَبَيانٌ، بِالتَّحْرِيكِ؛ قَالَ أَبو المجشِّر، جَاهِلِيٌّ:\n" +
            "وقَبْلك مَا هابَ الرِّجالُ ظُلامَتِي، ... وفَقَّأْتُ عَيْنَ الأَشْوَسِ الأَبَيَانِ"
        val cards = Citations.parseBody(body).filter { it.kind == Citations.Kind.POETRY }
        assertEquals(2, cards.size)
        assertTrue(!norm(cards[0].verses[0].ajuz).contains(norm("فهو آب")))
        assertTrue(norm(cards[0].verses[0].ajuz).contains(norm("والإباء")))
        assertTrue(norm(cards[1].verses[0].sadr).contains(norm("وقبلك")))
    }

    @Test fun verseCardHoldsTheVerseAndNotTheCommentary() {
        // أبب, first verse line, as the book prints it: the عجز runs straight on into قال ثعلب.
        val body = "جِذْمُنا قَيْسٌ، ونَجْدٌ دارُنا، ... ولَنا الأَبُّ بهِ والمَكْرَعُ قَالَ ثَعْلَبٌ: " +
            "الأَبُّ كُلُّ مَا أَخْرَجَتِ الأَرضُ مِنَ النَّباتِ. وَقَالَ عَطَاءٌ: كُلُّ شيءٍ يَنْبُتُ"
        val blocks = Citations.parseBody(body)
        val p = blocks.filter { it.kind == Citations.Kind.POETRY }
        assertEquals(1, p.size)
        assertEquals(1, p[0].verses.size)
        assertTrue(norm(p[0].verses[0].ajuz).contains(norm("والمكرع")))
        assertTrue("the عجز must stop before قال ثعلب", !norm(p[0].verses[0].ajuz).contains(norm("ثعلب")))
        val prose = blocks.filter { it.kind == Citations.Kind.PROSE }.joinToString(" ") { it.text }
        assertTrue("the commentary stays on the page", norm(prose).contains(norm("قال ثعلب")))
    }

    @Test fun quranQuoteStopsAtTheBooksAsterisk() {
        // حرف الألف, first entry, as the book prints it: only "الم*" is Quran, the rest is commentary.
        val body = "قَوْلُهُ تَعَالَى: الم*، أَنَّ الأَلِفَ اسْمٌ مِنْ أَسْمَاءِ اللَّهِ تَعَالَى وَتَقَدَّسَ، " +
            "وَاللَّهُ أَعْلَمُ بِمَا أَرَادَ، وَالأَلِفُ اللَّيِّنَةُ لَا صَرْفَ لَهَا"
        val q = ayahs(Citations.parseBody(body))
        assertEquals(1, q.size)
        assertEquals(norm("الم"), norm(q[0]))
    }

    @Test fun quranQuoteStopsAtTheNextAttribution() {
        val body = "وَفِي التَّنْزِيلِ: وَالْعَصْرِ إِنَّ الإِنْسَانَ لَفِي خُسْرٍ " +
            "وَرَوَى الأَزْهَرِي عَن أَبِي الْعَبَّاسِ أَنَّ الأَلِفَ اسْمٌ"
        val q = ayahs(Citations.parseBody(body))
        assertEquals(1, q.size)
        assertTrue(norm(q[0]).contains(norm("خُسْرٍ")))
        assertTrue(!norm(q[0]).contains(norm("الأزهري")))
    }

    @Test fun quranQuoteStopsAtTheNextOpener() {
        val body = "وَفِي التَّنْزِيلِ: وَالْعَصْرِ إِنَّ الإِنْسَانَ لَفِي خُسْرٍ\n" +
            "وَفِي الْحَدِيثِ:\nإِنَّ اللَّهَ حَرَّم الخَمْرَ؛ قَالَ ابْنُ الأَثير: هِيَ النَّرْدُ"
        val blocks = Citations.parseBody(body)
        val q = ayahs(blocks)
        val h = blocks.filter { it.kind == Citations.Kind.HADITH }
        assertEquals(1, q.size)
        assertEquals(1, h.size)
        assertTrue(!norm(q[0]).contains(norm("حرم")))
        assertTrue(norm(h[0].text).contains(norm("حَرَّم")))
    }

    @Test fun aQuoteWithNoEndMarkIsCutShort() {
        val long = "وَالْكَلِمَةُ ".repeat(60)
        val q = ayahs(Citations.parseBody("وَفِي التَّنْزِيلِ: " + long))
        assertEquals(1, q.size)
        assertTrue("quote must not swallow the paragraph", norm(q[0]).length <= 300)
    }

    @Test fun hadithOpenerAtEndOfLineStillFindsItsText() {
        val body = "وَفِي الْحَدِيثِ:\nإِنَّ اللَّهَ حَرَّم الخَمْرَ والكُوبةَ؛ قَالَ ابْنُ الأَثير: هِيَ النَّرْدُ"
        val h = Citations.parseBody(body).filter { it.kind == Citations.Kind.HADITH }
        assertEquals(1, h.size)
        assertEquals(norm("إِنَّ اللَّهَ حَرَّم الخَمْرَ والكُوبةَ"), norm(h[0].text))
    }

    @Test fun aNarrationRunsPastItsHonourificsAndItsOwnVerbs() {
        // the أبب narration: the card used to stop at «قرأ» and would stop at the honourific in the
        // isnad, leaving the rest of the report as prose under a card claiming to be a hadith
        val body = "وَفِي حَدِيثِ أَنَسٍ: أَنَّ عُمَرَ بْنَ الْخَطَّابِ، رَضِيَ اللهُ عَنْهُمَا، قَرَأَ قَوْلَهُ، " +
            "عَزَّ وَجَلَّ، وَفَاكِهَةً وَأَبًّا، وَقَالَ: فَمَا الأَبُّ، ثُمَّ قَالَ: مَا كَلَّفْنَا وَمَا أُمِرْنَا بِهَذَا. " +
            "وَالأَبُّ: الْمَرْعَى."
        val h = Citations.parseBody(body).filter { it.kind == Citations.Kind.HADITH }
        assertEquals(1, h.size)
        assertTrue(norm(h[0].text).contains(norm("ما كلفنا")))
        assertTrue("the book's gloss is not part of the narration", !norm(h[0].text).contains(norm("المرعى")))
    }

    @Test fun editorNotesAreNeverScanned() {
        val body = "وَفِي الْمَثَلِ[[. قوله [وفي الحديث إلخ] كذا بالأصل]]: عاطٍ بِغَيْرِ أَنْوَاطٍ"
        val blocks = Citations.parseBody(body)
        assertTrue(blocks.none { it.kind == Citations.Kind.HADITH || it.ayahs.isNotEmpty() })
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

    @Test fun aVerseWithTheBooksProseGluedOnIsStillACard() {
        // القاموس marks the break with asterisks and runs its own words into both ends of the verse
        val body = "قَالَ جُبَيْهَاءُ الأَشْجَعِيُّ:\n" +
            "وَعَدْت وَكَانَ الخُلْفُ مِنْكَ سَجِيَّةً **** مَوَاعِيدَ عُرْقُوبٍ أَخَاهُ بِيَثْرَبِ وَشَرُّ مَا"
        val row = Citations.key("وعدت وكان الخلف منك سجية مواعيد عرقوب أخاه بيثرب")
        val blocks = Citations.parseBody(body, mapOf("POETRY" to setOf(row)))
        val p = blocks.filter { it.kind == Citations.Kind.POETRY }
        assertEquals(1, p.size)
        assertEquals(Citations.key("وعدت وكان الخلف منك سجية"), Citations.key(p[0].verses[0].sadr))
        assertEquals(Citations.key("مواعيد عرقوب أخاه بيثرب"), Citations.key(p[0].verses[0].ajuz))
        // what the card does not hold is the book's prose and stays on the page
        assertTrue(blocks.any { it.kind == Citations.Kind.PROSE && Citations.key(it.text).contains("وشر ما") })
    }

    @Test fun aWordTheCardHoldsInItsMiddleIsNotTakenForARepeat() {
        // لسان 3491: the card's own عجز holds «وفي», and the book's next words after the verse open
        // with «وفي الحديث». Only the card's ending can be a repeat of what the print ran on with.
        val row = Citations.key("وشاركنا قريشا في تقاها") + " | " + Citations.key("وفي أحسابها شرك العنان")
        val body = "قَالَ الْجَعْدِيُّ:\n" +
            "وشارَكْنا قُرَيْشاً فِي تُقاها، ... وَفِي أَحْسابها شِرْكَ العِنان وَفِي الْحَدِيثِ: " +
            "مَنْ أَعتق شِرْكاً لَهُ فِي عَبْدٍ"
        val blocks = Citations.parseBody(body, mapOf("POETRY" to setOf(row)))
        assertEquals(1, blocks.count { it.kind == Citations.Kind.POETRY })
        val prose = blocks.filter { it.kind == Citations.Kind.PROSE }.joinToString(" ") { it.text }
        assertTrue("the book's own «وفي الحديث» stays on the page",
            Citations.key(prose).contains("وفي الحديث"))
    }

    /** لسان 4044: the verse's ending is written again after the card, its last word carrying another
     *  vowel there («قُمَّسُ» against the row's «قُمَّس»). Those words are the card's ending, so the
     *  page writes them once: a run of two words or more is the same words whatever their vowels. */
    @Test fun theVersesEndingWrittenAgainWithAnotherVowelIsNotPrintedTwice() {
        val body = "قَالَ ابْنُ الأَعرابي:\n" +
            "وعَلِمتُ أَني قَدْ مُنِيتُ بِنئْطِلٍ، ... إِذ قِيلَ كَانَ منَ الِ دَوْفَنَ قُمَّسُ.\n" +
            "قَالَ: فإِن كَانَ رَجُلًا فَعَسَى أَن يَكُونَ أَعجَمِيّاً"
        val row = Citations.key("وعلمت اني قد منيت بنيطل") + " | " + Citations.key("اذ قيل كان من ال دوفن قمس")
        val blocks = Citations.parseBody(body, mapOf("POETRY" to setOf(row)))
        assertEquals(1, blocks.count { it.kind == Citations.Kind.POETRY })
        val words = Citations.key(page(blocks)).split(" ").filter { it.isNotEmpty() }
        assertEquals("the verse's ending is on the page once", 1, words.count { it == "قمس" })
        assertTrue("the book's own words after the verse stay", Citations.key(page(blocks)).contains("فان كان رجلا"))
    }

    /** لسان 623: the editor's note sits at the end of the printed line, and the page's own words run
     *  between the verse and the note. Written before them, the note pushed «إلى أبي طلحة» behind it
     *  and the entry read out of order. */
    @Test fun theEditorNoteStaysWhereTheLinePrintsIt() {
        val body = "فَإِذَا كَانَ ذَلِكَ فَهُوَ على وجه.\n" +
            "مَنْ يَكُ لَا ساءَ، فَقَدْ ساءَني ... تَرْكُ أُبَيْنِيك إِلَى غَيْرِ رَاعٍ إِلَى أَبي طَلحةَ، " +
            "أَو واقدٍ ... عُمْرِي فَاعْلَمِي لِلضَّيَاعِ[[. قوله [عمري فاعلمي إلخ] كذا بالأصل]].\n" +
            "قَالَ: أُبَيْنِي تَصْغِيرُ بَنِينَ، ثُمَّ جَمَعَهُ."
        val row = Citations.key("من يك لا ساء فقد ساءني") + " | " + Citations.key("ترك ابينيك الي غير راع")
        val blocks = Citations.parseBody(body, mapOf("POETRY" to setOf(row)))
        assertEquals(1, blocks.count { it.kind == Citations.Kind.POETRY })
        val p = Citations.key(page(blocks))
        assertTrue("the page's words before the note", p.indexOf("ابي طلحه") in 0 until p.indexOf("قوله"))
    }

    /** المخصص يطبع الآية بين هلالين، وأحياناً يعكس الزوج: «وفي التنزيل) فاعترفوا بذنبهم (». القوس
     *  الذي فتح الاقتباس يحدّه نظيره، فلا تُترك الآية نثراً. */
    @Test fun aVerseInReversedParensIsStillACard() {
        val body = "العذر: ما أدليت به من حجة. وفي التنزيل:) فاعترفوا بذنبهم (. ثعلب: عرفه فاعترف."
        val blocks = Citations.parseBody(body, mapOf("QURAN" to setOf(norm("فاعترفوا بذنبهم"))))
        val marked = blocks.any { it.kind == Citations.Kind.QURAN } || ayahs(blocks).isNotEmpty()
        assertTrue("the verse in the reversed parens is tagged", marked)
        assertTrue(ayahs(blocks).joinToString(" ").let { it.isEmpty() || norm(it).contains("فاعترفوا") })
    }

    /** ولسان يضع الهلالين داخل الآية للتنبيه على رواية: «قال (الملا) الذين استكبروا (من قومه)».
     *  الهلال فاصلٌ حيث فتح الاقتباس فقط، لا في كل موضع، وإلا انقطعت الآية في نصفها. */
    @Test fun aParenInsideTheVerseDoesNotCutIt() {
        val verse = "قال الملا الذين استكبروا من قومه للذين استضعفوا لمن امن منهم"
        val body = "هم، ومنه قوله تعالي: قال (الملا) الذين استكبروا (من قومه) للذين استضعفوا لمن امن منهم. " +
            "وفي الحديث: بادروا بالأعمال."
        val blocks = Citations.parseBody(body, mapOf("QURAN" to setOf(norm(verse))))
        val got = ayahs(blocks).joinToString(" ").ifEmpty { blocks.filter { it.kind == Citations.Kind.QURAN }.joinToString(" ") { it.text } }
        assertTrue("the verse is tagged whole, parens and all", norm(got).contains(norm("للذين استضعفوا لمن امن منهم")))
    }

    /** ما يُرسم من الآية لا يحمل علامات الكتاب: قوسٌ أو هلال أو معكوسهما. */
    private fun drawn(blocks: List<Citations.Block>): String =
        (blocks.filter { it.kind == Citations.Kind.QURAN }.map { it.text } + ayahs(blocks)).joinToString(" | ")

    @Test fun aDrawnVerseCarriesTheOrnateBracketsOnly() {
        val body = "الطغيان وفي التنزيل العزيز {كذبت ثمود بطغواها}"
        val blocks = Citations.parseBody(body, mapOf("QURAN" to setOf(norm("كذبت ثمود بطغواها"))))
        val d = drawn(blocks)
        assertTrue("something is drawn: " + d, d.isNotEmpty() && d.contains("كذبت"))
        assertTrue("the book's braces are gone: " + d, !d.contains("{") && !d.contains("}"))
    }

    @Test fun aDrawnVerseInReversedParensCarriesTheOrnateBracketsOnly() {
        val body = "العذر: ما أدليت به من حجة. وفي التنزيل:) فاعترفوا بذنبهم (. ثعلب: عرفه فاعترف."
        val blocks = Citations.parseBody(body, mapOf("QURAN" to setOf(norm("فاعترفوا بذنبهم"))))
        val d = drawn(blocks)
        assertTrue("something is drawn: " + d, d.isNotEmpty() && d.contains("فاعترفوا"))
        assertTrue("no parens left at the edges: " + d, !d.contains("(") && !d.contains(")"))
    }

    /** والقوس داخل الآية من نصّ الكتاب، لا يُنزع: «قال (الملا) الذين استكبروا (من قومه)». */
    @Test fun aParenInsideTheVerseIsNotStripped() {
        val verse = "قال الملا الذين استكبروا من قومه للذين استضعفوا لمن امن منهم"
        val body = "هم، ومنه قوله تعالي: قال (الملا) الذين استكبروا (من قومه) للذين استضعفوا لمن امن منهم."
        val blocks = Citations.parseBody(body, mapOf("QURAN" to setOf(norm(verse))))
        val d = drawn(blocks)
        assertTrue("the verse is drawn: " + d, d.contains("استكبروا"))
        assertTrue("the inner parens stay: " + d, d.contains("(الملا)") && d.contains("(من قومه)"))
    }

    @Test fun consecutiveVersesShareOneBlockAndOnePoet() {
        val body = "قَالَ الرَّاجِزُ:\nأَوَّلُ ... الثَّانِي\nثَالِثٌ ... رَابِعٌ"
        val p = Citations.parseBody(body).filter { it.kind == Citations.Kind.POETRY }
        assertEquals(1, p.size)
        assertEquals(2, p[0].verses.size)
        assertEquals("راجز", p[0].poet)
    }

    @Test fun anUnverifiedQuranSpanStaysProse() {
        val body = "وَفِي التَّنْزِيلِ: وَلَيَأْتِيَنَّهُمْ بَغْتَةً أَي فجأَةً؛ قَالَ يَزِيدُ:"
        val blocks = Citations.parseBody(body, emptyMap())
        assertTrue(blocks.none { it.ayahs.isNotEmpty() })
        assertTrue(blocks.any { it.kind == Citations.Kind.PROSE })
    }

    @Test fun aVerifiedSpanIsTaggedAndCutToWhatVerified() {
        val body = "وَفِي التَّنْزِيلِ: وَلَيَأْتِيَنَّهُمْ بَغْتَةً أَي فجأَةً"
        val set = mapOf("QURAN" to setOf(Citations.key("وَلَيَأْتِيَنَّهُمْ بَغْتَةً")))
        val q = ayahs(Citations.parseBody(body, set))
        assertEquals(1, q.size)
        assertEquals(norm("ولياتينهم بغتة"), norm(q[0]))
    }

    @Test fun poetryStaysProseUntilTheDiwansAreIndexed() {
        val body = "قَالَ الرَّاجِزُ:\nأَوَّلُ ... الثَّانِي\nثَالِثٌ ... رَابِعٌ"
        val blocks = Citations.parseBody(body, emptyMap())
        assertTrue(blocks.none { it.kind == Citations.Kind.POETRY })
        assertTrue(blocks.any { it.kind == Citations.Kind.PROSE })
    }

    @Test fun aVerifiedHadithIsTaggedAndAnUnindexedKindIsNot() {
        val body = "وَفِي الْحَدِيثِ: إِنَّمَا الأَعْمَالُ بِالنِّيَّاتِ\nوَفِي الْمَثَلِ: عاطٍ بِغَيْرِ أَنْوَاطٍ"
        val set = mapOf("HADITH" to setOf(Citations.key("إنما الأعمال بالنيات")))
        val blocks = Citations.parseBody(body, set)
        assertEquals(1, blocks.count { it.kind == Citations.Kind.HADITH })
        assertTrue(blocks.none { it.kind == Citations.Kind.PROVERB })
    }

    @Test fun theSameVerseLettersWithoutAnOpenerStayProse() {
        // الم is a whole verse, but here the letters are ordinary dictionary prose and no opener
        // introduces them, so nothing may be tagged: the opener is the evidence of citation.
        val body = "الم: الألف واللام والميم حروف هجاء، والميم من الحروف الشفوية"
        val set = mapOf("QURAN" to setOf(Citations.key("الم")))
        assertTrue(Citations.parseBody(body, set).none { it.ayahs.isNotEmpty() })
    }

    @Test fun theOpenerMakesItACitationAndTheCardStopsAtTheAyah() {
        val body = "وَفِي التَّنْزِيلِ: الم* أَي حروف الهجاء"
        val set = mapOf("QURAN" to setOf(Citations.key("الم")))
        val q = ayahs(Citations.parseBody(body, set))
        assertEquals(1, q.size)
        assertEquals(norm("الم"), norm(q[0]).trim())
    }

    @Test fun proverbIsRecognised() {
        val body = "وَفِي الْمَثَلِ: عاطٍ بِغَيْرِ أَنْوَاطٍ أَي يَتَناوَلُ وَلَيْسَ هُنَاكَ شَيْءٌ"
        val pr = Citations.parseBody(body).filter { it.kind == Citations.Kind.PROVERB }
        assertEquals(1, pr.size)
        assertTrue(norm(pr[0].text).startsWith(norm("عاط")))
    }

    /** لسان العرب, the entry for آ: «وقوله: أأنتم أعلم أم الله، أأنتم أنشأتم شجرتها» is two ayahs, and
     *  each one is its own card - not one card for the passage and not a verse left as prose. */
    @Test fun everyVerifiedAyahInAPassageIsItsOwnCard() {
        val body = "فَكَقَوْلِهِ عَزَّ وَجَلَّ: أَصْطَفَى الْبَناتِ عَلَى الْبَنِينَ، وَقَوْلِهِ: " +
            "أَأَنْتُمْ أَعْلَمُ أَمِ اللَّهُ، أَأَنْتُمْ أَنْشَأْتُمْ شَجَرَتَها؛ وَقَالَ أَبُو مَنْصُورٍ: " +
            "فَهَذِهِ أُصُولُ الأَلِفاتِ."
        val verified = mapOf(
            "QURAN" to setOf(
                norm("اصطفي البنات علي البنين"),
                norm("أأنتم أعلم أم الله"),
                norm("أأنتم أنشأتم شجرتها"),
            )
        )
        val cards = ayahs(Citations.parseBody(body, verified))
        assertEquals("each verified ayah gets its own mark", 3, cards.size)
        assertTrue(norm(cards[1]).contains(norm("أأنتم أعلم أم الله")))
        assertTrue(norm(cards[2]).contains(norm("أأنتم أنشأتم شجرتها")))
    }

    /** A verse the pack did not verify stays prose, opener or no opener. */
    @Test fun anUnverifiedVerseStaysProse() {
        val body = "وَقَوْلِهِ: أَأَنْتُمْ أَعْلَمُ أَمِ اللَّهُ، أَأَنْتُمْ أَنْشَأْتُمْ شَجَرَتَها؛ وَقَالَ غَيْرُهُ."
        val verified = mapOf("QURAN" to setOf(norm("أأنتم أعلم أم الله")))
        val cards = ayahs(Citations.parseBody(body, verified))
        assertEquals(1, cards.size)
        val prose = Citations.parseBody(body, verified).filter { it.kind == Citations.Kind.PROSE }
            .joinToString(" ") { it.text }
        assertTrue("the unverified verse is still on the page", norm(prose).contains(norm("أأنتم أنشأتم شجرتها")))
    }

    /** الفقرة التي تحمل آيةً في السطر نفسه تبقى شريحةً من المتن، فيُعلَّق وسمُ العلم عليها بموضعها. */
    @Test fun paragraphWithInlineAyahIsAVerbatimSliceOfTheBody() {
        val body = "آ: الأَلف: تأْليفها من همزة ولام وفاء. وقد جاء عن بعضهم في قوله تعالى: أَلَمْ*، " +
            "أن الألف اسم من أسماء الله. وروى الأزهري عن أبي العباس أحمد بن يحيى قالا: أصول الألفات ثلاثة."
        val blocks = Citations.parseBody(body)
        val para = blocks.first { it.ayahs.isNotEmpty() }
        assertTrue("srcStart must be placed", para.srcStart >= 0)
        assertEquals(para.text, body.substring(para.srcStart, para.srcEnd))
        assertTrue(para.text.contains("وروى الأزهري"))
        val r = para.ayahs.first()
        assertTrue(r.first >= 0 && r.last < para.text.length)
        assertTrue(norm(para.text.substring(r.first, r.last + 1)).contains(norm("أَلَمْ")))
    }

    /** The page he reported, as the pack holds it: entry 2591 «آ» of لسان العرب, its whole body and the
     *  citation index the build shipped for it. The paragraph that opens the entry carries «قوله تعالى:
     *  أَلَمْ*» and «وروى الأزهري عن أبي العباس» in the same line, so the fix has to leave it one
     *  paragraph, drawn from the body itself, with the ayah marked inside it. */
    private fun lisan2591(): Pair<String, Map<String, Set<String>>> {
        fun res(name: String) = javaClass.getResourceAsStream("/" + name)!!.bufferedReader().readText()
        val body = res("lisan-2591-body.txt")
        val verified = res("lisan-2591-citations.tsv").lines().filter { it.isNotBlank() }
            .groupBy({ it.substringBefore('\t') }, { it.substringAfter('\t') })
            .mapValues { it.value.toSet() }
        return body to verified
    }

    @Test fun theReportedEntryKeepsItsAyahInsideTheParagraph() {
        val (body, verified) = lisan2591()
        val blocks = Citations.parseBody(body, verified)
        // the ayah is not lifted into a card: nothing on this entry's page is a Quran block
        assertEquals(0, blocks.count { it.kind == Citations.Kind.QURAN })
        val first = blocks.first()
        assertEquals(Citations.Kind.PROSE, first.kind)
        assertEquals("the paragraph is the body's own text", 0, first.srcStart)
        assertEquals(body.substring(first.srcStart, first.srcEnd), first.text)
        assertTrue("the ayah is inside it", norm(first.text).contains(norm("أَلَمْ")))
        assertTrue("al-Azhari is in the same paragraph", norm(first.text).contains(norm("وروى الأزهري")))
        assertTrue("the ayah is marked where it sits", first.ayahs.isNotEmpty())
        assertTrue(first.ayahs.all { it.first >= 0 && it.last < first.text.length })
        // القوس الخاتم بعد حركة آخر حرف، لا بينهما: «﴿أَلَمْ﴾» لا «﴿أَلَم﴾ْ»
        assertEquals("أَلَمْ", first.text.substring(first.ayahs[0].first, first.ayahs[0].last + 1))
        // and the name is marked inside the same paragraph, which is what the page draws in gold
        val marks = Scholars.spans(body, mapOf("الازهري" to setOf(0)))
        assertTrue(marks.isNotEmpty())
        assertTrue(marks.all { it.first >= first.srcStart && it.last < first.srcEnd })
    }

    /** كل كلمة على الصفحة: وسم البطاقة ونصّها بالترتيب، حروفاً فقط - الصورة نفسها التي يقارن بها
     *  البناء. حاشية سقطت بين بطاقتين، أو نثر ابتلعته بطاقة، تظهر هنا كلمةً في المتن وليست في الصفحة. */
    private fun page(blocks: List<Citations.Block>): String = norm(blocks.joinToString(" ") { b ->
        when (b.kind) {
            Citations.Kind.POETRY -> b.verses.joinToString(" ") { it.sadr + " " + it.ajuz }
            else -> b.label + " " + b.text
        }
    })

    /** A bayt the diwans do not hold draws by its printed shape, and the editor's note glued to its
     *  end is the book's own text: it goes back on the page after the card, not into the bin. */
    @Test fun aNoteAfterAShapeOnlyBaytStaysOnThePage() {
        val body = "قَالَ البَعِيثُ:\n" +
            "لَقىً حَمَلَتْه أُمُّه، وَهِيَ ضَيْفةٌ، ... فَجَاءَتْ بِهِ يَتْنَ الضِّيافةِ أَرْشَما" +
            "[[. قوله: كذا في الأَصل هنا]].\nابْنُ خالَوَيْهِ، يَتْنٌ وأَتْنٌ."
        val blocks = Citations.parseBody(body, mapOf("POETRY" to setOf(norm("لا يطابق هذا شيئا"))))
        assertTrue(page(blocks).contains(norm("كذا في الأَصل هنا")))
        assertTrue(page(blocks).contains(norm("ابْنُ خالَوَيْهِ")))
    }

    /** «وفي الحديث في مدينة الرسول» is one opener. Matched from the «حديث» inside «الحديث» it left
     *  «وفي ال» stranded in the prose and swallowed «حديث في مدينة الرسول» between the two. */
    @Test fun aHadithOpenerTakesItsArticleWithIt() {
        val body = "العَضُدُ: العَضُد. وَفِي الحَدِيثِ فِي مَدِينَةِ الرَّسُولِ: \"لَا يُعْضَدُ شَجَرُهَا\". " +
            "وَقَالَ فِي المِعْضَدِ:"
        val blocks = Citations.parseBody(body, mapOf("HADITH" to setOf(norm("لا يعضد شجرها"))))
        assertTrue(page(blocks).contains(norm("في مدينة الرسول")))
        assertTrue(blocks.none { it.text.trim() == "وفي ال" })
        assertTrue(page(blocks).contains(norm("وقال في المعضد")))
    }

    /** حروف وكلمات فقط: الصورة التي يقارن بها البناء كلمةً بكلمة. */
    private fun words(s: String): List<String> {
        val sb = StringBuilder()
        for (c in s) {
            val o = c.code
            if (o in 0x0610..0x061A || o in 0x064B..0x065F || o == 0x0670 || o in 0x06D6..0x06ED || o == 0x0640) continue
            val m = when (c) {
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ى' -> 'ي'
                'ة' -> 'ه'
                'ؤ' -> 'و'
                'ئ' -> 'ي'
                else -> c
            }
            if (m.code in 0x0621..0x064A || m == ' ') sb.append(m) else sb.append(' ')
        }
        return sb.toString().split(' ').filter { it.isNotEmpty() }
    }

    /** The page he reported at 140: the print breaks a verse in the middle of its عجز, so the card holds
     *  «أقول إذا ما قيل أين تريد» while the print put «قيل أين تريد» after the break. The card carries
     *  those words once; writing them again beside it printed the hemistich twice on the page. */
    @Test fun aHemistichTheCardHoldsIsNotPrintedTwice() {
        fun res(name: String) = javaClass.getResourceAsStream("/" + name)!!.bufferedReader().readText()
        val body = res("lisan-140-body.txt")
        val verified = res("lisan-140-citations.tsv").lines().filter { it.isNotBlank() }
            .groupBy({ it.substringBefore('\t') }, { it.substringAfter('\t') })
            .mapValues { it.value.toSet() }
        val page = Citations.parseBody(body, verified).flatMap { b ->
            val t = if (b.kind == Citations.Kind.POETRY) b.verses.joinToString(" ") { it.sadr + " " + it.ajuz }
                    else b.label + " " + b.text
            words(t)
        }
        val bodyWords = words(body)
        assertEquals("every word of the body is on the page, once", bodyWords, page)
    }
}
