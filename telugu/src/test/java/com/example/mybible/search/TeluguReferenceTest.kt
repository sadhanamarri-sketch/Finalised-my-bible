package com.example.mybible.search

import com.example.mybible.BiblePlace
import com.example.mybible.TypedPlace
import com.example.mybible.model.TeluguBooks
import com.example.mybible.model.Verse
import com.example.mybible.search.TeluguReference.Reference
import com.example.mybible.typedPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** References and places typed or said in Telugu, and today's spellings, in the Telugu app's Search. */
class TeluguReferenceTest {
    private fun assertRead(expected: Reference?, vararg typed: String) = typed.forEach { assertEquals(it, expected, TeluguReference.parse(it)) }

    @Test fun everyBookByItsName() {
        for (book in TeluguBooks.books) {
            val name = TeluguBooks.nameOf(book)!!
            assertRead(Reference(book, 1, 2), "$name 1:2", "$name ఒకటి రెండు", "$name 1వ అధ్యాయం 2వ వచనం")
            // As it's spoken today: ఆదికాండం.
            assertRead(Reference(book, 1, null), "${name.replace(Regex("ము$"), "ం")} 1")
        }
    }

    @Test fun figuresAndWords() {
        val john = Reference("John", 3, 16)
        assertRead(john, "యోహాను 3:16", "యోహాను 3 16", "యోహాను 3.16", "యోహాను ౩:౧౬", "యోహాను మూడు పదహారు", "యోహాను మూడవ అధ్యాయం పదహారవ వచనం", "యోహాను సువార్త 3:16", "యోహాను మూడో అధ్యాయము 16")
        assertRead(Reference("Psalms", 23, null), "కీర్తనలు 23", "కీర్తన 23", "కీర్తనల గ్రంథము ఇరవై మూడు", "కీర్తనలు ఇరవైమూడు", "కీర్తనలు ఇరవై మూడవ అధ్యాయం")
        assertRead(Reference("Psalms", 119, 105), "కీర్తనలు నూట పంతొమ్మిది నూట ఐదు", "కీర్తనలు 119 105")
        assertRead(Reference("Psalms", 100, 3), "కీర్తనలు వంద మూడు")
        assertRead(Reference("Isaiah", 40, 31), "యెషయా నలభై ముప్పై ఒకటి", "ఏషయా 40:31")
    }

    @Test fun booksAsPeopleSayThem() {
        assertRead(Reference("Romans", 8, 28), "రోమా 8:28", "రోమీయులు 8:28", "రోమీయులకు వ్రాసిన పత్రిక 8:28")
        assertRead(Reference("1 Corinthians", 13, null), "1 కొరింథీయులకు 13", "1కొరింథి 13", "మొదటి కొరింథీయులకు పదమూడు", "కొరింథీయులకు వ్రాసిన మొదటి పత్రిక 13")
        assertRead(Reference("1 John", 4, 8), "1 యోహాను 4:8", "మొదటి యోహాను నాలుగు ఎనిమిది", "యోహాను వ్రాసిన మొదటి పత్రిక 4:8")
        assertRead(Reference("Genesis", 1, 1), "ఆది 1:1", "ఆదికాండం 1:1")
        assertRead(Reference("Acts", 2, 38), "అపొస్తలుల కార్యాలు 2:38", "అపొస్తలుల 2:38")
        assertRead(Reference("Philemon", 1, null), "ఫిలేమోను 1")
        assertRead(Reference("Philippians", 4, 13), "ఫిలిప్పీయులకు 4:13", "ఫిలిప్పి 4:13")
    }

    @Test fun otherSearchesAreNoReference() =
        assertRead(null, "ప్రేమ", "యోహాను", "యోహాను ప్రేమ", "మూడు దినములు", "కొరింథీయులకు 13", "దేవుడు 3", "యోహాను 3 16 18", "పౌలు ప్రార్థన")

    /** The book spelled another way, or by its English name: read only when a search finds nothing. */
    @Test fun aBookByItsSound() {
        fun nearest(typed: String) = TeluguReference.parse(typed) ?: TeluguReference.nearest(typed)
        val john = Reference("John", 3, 16)
        for (q in listOf("యోహన్ 3:16", "యోహను 3:16", "జాన్ 3:16", "జాన్ మూడు పదహారు", "జాన్ సువార్త 3:16")) assertEquals(q, john, nearest(q))
        for ((q, book) in listOf(
            "1 కొరింధీయులకు 13" to "1 Corinthians", "1 కొరింధి 13" to "1 Corinthians", "మొదటి కొరింతియన్స్ 13" to "1 Corinthians",
            "ప్రకటన గ్రంధం 13" to "Revelation", "మాథ్యూ 13" to "Matthew", "మత్తాయి 13" to "Matthew", "మార్క్ 13" to "Mark",
            "అపొస్తలుల కార్యలు 13" to "Acts", "రోమన్స్ 13" to "Romans", "హిబ్రూ 13" to "Hebrews", "ఆదికండము 13" to "Genesis", "రూత్ 13" to "Ruth",
            "1 సామ్యూల్ 13" to "1 Samuel", "2 దినవృత్తంతములు 13" to "2 Chronicles", "నెహెమియా 13" to "Nehemiah", "ఇసయ్య 13" to "Isaiah", "డేనియల్ 13" to "Daniel"
        )) assertEquals(q, Reference(book, 13, null), nearest(q))
        for (q in listOf("ప్రేమ 3", "దేవుడు 40", "దినములు నలుబది", "శిష్యులు 12", "గొర్రెలు 100", "రాజు 1", "మోషే 40", "సమాధి 3", "హైదరాబాద్ 500", "యోహన్")) assertNull(q, nearest(q))
    }

    @Test fun runTogether() {
        assertEquals(listOf(Reference("John", 3, 16)), TeluguReference.splits(Reference("John", 316, null)))
        assertEquals(emptyList<Reference>(), TeluguReference.splits(Reference("John", 3, null)))
        assertEquals("యోహాను 3:16", TeluguReference.bestHeard(listOf("యోహాన్ మూడు పదహారు వింటే", "యోహాను 3:16")))
        assertEquals("ప్రేమ", TeluguReference.bestHeard(listOf("ప్రేమ", "ప్రేమా")))
        assertNull(TeluguReference.bestHeard(emptyList()))
    }

    @Test fun aPlaceToLookIn() {
        val psalms = TypedPlace("ప్రేమ", BiblePlace.Book("Psalms"))
        val john15 = TypedPlace("ప్రేమ", BiblePlace.Chapter("John", 15))
        for (q in listOf("కీర్తనలలో ప్రేమ", "కీర్తనల్లో ప్రేమ", "ప్రేమ కీర్తనలలో", "కీర్తనల గ్రంథంలో ప్రేమ")) assertEquals(q, psalms, typedPlace(q))
        for (q in listOf("యోహాను 15లో ప్రేమ", "ప్రేమ యోహాను 15లో", "యోహాను పదిహేనవ అధ్యాయంలో ప్రేమ", "యోహాను 15 లో ప్రేమ")) assertEquals(q, john15, typedPlace(q))
        assertEquals(TypedPlace("దేవుని ప్రేమ", BiblePlace.Book("1 John")), typedPlace("దేవుని ప్రేమ 1 యోహానులో"))
        // The land as often as the letter; words that aren't books; nothing to look for.
        for (q in listOf("యూదాలో రాజు", "లోకములో వెలుగు", "దేవునిలో సంతోషం", "సంఖ్యలో కొద్ది", "ఆదిలో వాక్యము", "కీర్తనలలో", "లో", "యోహాను 99లో ప్రేమ")) assertNull(q, typedPlace(q))
        // My Bible's own way still reads.
        assertEquals(TypedPlace("love", BiblePlace.Book("Psalms")), typedPlace("love in psalms"))
    }

    @Test fun aBooksNameBesideTheWords() {
        fun assertIn(place: BiblePlace, vararg typed: String) = typed.forEach { assertEquals(it, TypedPlace("ప్రేమ", place), typedPlace(it)) }
        assertIn(BiblePlace.Book("Psalms"), "ప్రేమ కీర్తనలు", "కీర్తనలు ప్రేమ", "ప్రేమ కీర్తనల గ్రంథము")
        assertIn(BiblePlace.Book("Romans"), "ప్రేమ రోమీయులకు", "రోమీయులు ప్రేమ")
        assertIn(BiblePlace.Book("Genesis"), "ప్రేమ ఆదికాండం", "ఆదికాండము ప్రేమ")
        assertIn(BiblePlace.Book("Acts"), "ప్రేమ అపొస్తలుల కార్యములు", "అపొస్తలుల కార్యాలు ప్రేమ")
        assertIn(BiblePlace.Book("1 John"), "ప్రేమ 1 యోహాను", "మొదటి యోహాను ప్రేమ")
        assertIn(BiblePlace.Book("1 Corinthians"), "ప్రేమ 1 కొరింథీయులకు", "1 కొరింథీయులు ప్రేమ")
        assertIn(BiblePlace.Book("John"), "ప్రేమ యోహాను సువార్త", "యోహాను సువార్త ప్రేమ")
        assertIn(BiblePlace.Book("Revelation"), "ప్రేమ ప్రకటన గ్రంథం")
        assertIn(BiblePlace.Chapter("John", 15), "ప్రేమ యోహాను 15", "యోహాను 15 ప్రేమ", "యోహాను పదిహేనవ అధ్యాయం ప్రేమ")
        assertIn(BiblePlace.Chapter("Psalms", 119), "ప్రేమ కీర్తన 119", "కీర్తనలు 119 ప్రేమ")
        assertEquals(TypedPlace("దేవుని ప్రేమ", BiblePlace.Book("Psalms")), typedPlace("దేవుని ప్రేమ కీర్తనలు"))
        // People, words, books alone and verses: searched for as they always were.
        for (q in listOf("యోహాను ప్రేమ", "దానియేలు ప్రార్థన", "యూదా రాజు", "క్రొత్త కీర్తన", "దేవుని కార్యములు", "ప్రకటన ప్రేమ", "హెబ్రీయుల దేవుడు", "కీర్తనలు", "ప్రకటన గ్రంథము",
            "కీర్తనలు ఇరవై మూడు", "యోహాను 3:16", "యోహాను 3:16 ప్రేమ", "యోహాను 3 16 18", "ప్రేమ యోహాను 99")) assertNull(q, typedPlace(q))
    }

    @Test fun todaysSpellings() {
        fun found(query: String, text: String) = TeluguSearch.search(query, listOf(Verse("John", 1, 1, text, teluguText = text))).exactCount == 1
        assertEquals(true, found("సమాధానం", "సమాధానము మీకు"))
        assertEquals(true, found("నిత్య జీవం", "నిత్య జీవమును పొందును"))
        assertEquals(true, found("పాపాలు", "మీ పాపములు క్షమించబడెను"))
        assertEquals(true, found("లోకాన్ని", "దేవుడు లోకమును ఎంతో ప్రేమించెను"))
        assertEquals(false, found("సమాధానం", "సమాజము"))
        // My Bible's search is as it was.
        assertEquals(listOf("సమాధానం"), TeluguSearch.formsOf("సమాధానం", spoken = false))
    }
}
