package com.example.mybible.data

import com.example.mybible.search.BibleIndex
import com.example.mybible.search.SearchLexicon
import com.example.mybible.ui.components.BIBLE_BOOKS
import com.example.mybible.ui.components.BOOK_CHAPTER_COUNTS
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.text.Normalizer

/** The Bible as it comes with the app: these read the very files it ships. */
class BibleDataTest {
    private val bible = BibleData { name -> ByteBuffer.wrap(File("src/main/assets/bible/$name.pack").readBytes()) }

    // An accented letter can be written in more than one way.
    private fun plain(word: String) = Normalizer.normalize(word, Normalizer.Form.NFC)

    private fun chapters() = BIBLE_BOOKS.flatMap { book -> bible.verseCounts.getValue(book).mapIndexed { i, verses -> Triple(book, i + 1, verses) } }

    @Test
    fun theWholeBibleIsThere() {
        assertEquals(BOOK_CHAPTER_COUNTS, bible.verseCounts.mapValues { it.value.size })
        assertEquals(31_102, bible.verseCounts.values.sumOf { it.sum() })
        for ((book, chapter, verses) in chapters()) {
            val read = bible.verses(book, chapter)
            assertEquals("$book $chapter", (1..verses).toList(), read.map { it.number })
            assertTrue("$book $chapter", read.all { it.book == book && it.chapter == chapter && it.text.isNotBlank() })
        }
    }

    @Test
    fun aVerseInEnglishAndTelugu() {
        val verse = bible.verses("John", 3)[15]
        assertEquals("For God so loved the world, that he gave his only begotten Son, that whosoever believeth in him should not perish, but have everlasting life.", verse.text)
        assertTrue(verse.isRedLetter)
        assertTrue(verse.teluguText!!.startsWith("దేవుడు లోకమును ఎంతో ప్రేమించెను"))
        val first = bible.english("Genesis", 1).first()
        assertEquals("In the beginning God created the heaven and the earth.", first.text)
        assertFalse(first.isRedLetter)
        assertNull(first.teluguText)
    }

    // BSI's text has Exodus 7:25 with 8:1.
    @Test
    fun oneVerseHasNoTeluguOfItsOwn() {
        val without = chapters().flatMap { (book, chapter, _) -> bible.verses(book, chapter).filter { it.teluguText == null } }
        assertEquals(listOf("Exodus 7:25"), without.map { "${it.book} ${it.chapter}:${it.number}" })
    }

    // The Telugu is kept in tools/bible/telugu: a change there is packed again with make_bible_data.py.
    @Test
    fun theTeluguIsAsItsSource() {
        for (book in BIBLE_BOOKS) {
            val source = Json.parseToJsonElement(File("../tools/bible/telugu/$book.json").readText()).jsonObject
            for (chapter in source.getValue("chapters").jsonArray) {
                val number = chapter.jsonObject.getValue("chapter").jsonPrimitive.content.toInt()
                val verses = chapter.jsonObject.getValue("verses").jsonArray.associate {
                    it.jsonObject.getValue("verse").jsonPrimitive.content.toInt() to it.jsonObject.getValue("text").jsonPrimitive.content
                }
                val read = bible.verses(book, number).filter { it.teluguText != null }.associate { it.number to it.teluguText!! }
                assertEquals("$book $number", verses, read)
            }
        }
    }

    @Test
    fun searchReadsEveryVerse() {
        val all = bible.everyVerse()
        assertEquals(31_102, all.size)
        assertEquals(chapters().flatMap { (book, chapter, _) -> bible.english(book, chapter) }, all)
    }

    @Test
    fun teluguWordsAreFoundInOrderAndWithoutTheirJoiners() {
        val love = bible.teluguWith(listOf("ప్రేమించెను"))
        assertTrue(love.any { it.book == "John" && it.chapter == 3 && it.number == 16 && it.text.startsWith("For God so loved") })
        assertEquals(love.sortedWith(compareBy({ BIBLE_BOOKS.indexOf(it.book) }, { it.chapter }, { it.number })), love)
        // Beth-horon has a joiner between its halves in the text, and none as it's typed.
        val bethHoron = bible.teluguWith(listOf("బేత్హోరోను"))
        assertTrue(bethHoron.size > 5 && bethHoron.all { "బేత్\u200Cహోరోను" in it.teluguText!! })
        assertEquals((bethHoron + love).toSet(), bible.teluguWith(listOf("ప్రేమించెను", "బేత్హోరోను")).toSet())
        assertEquals(emptyList<Any>(), bible.teluguWith(listOf("qqq")))
    }

    // Word for word: STEPBible's Greek numbers some verses as newer Bibles do, and says where the King James has them.
    @Test
    fun everyVerseHasItsGreekOrHebrewWords() {
        for ((book, chapter, verses) in chapters()) {
            val words = if (BIBLE_BOOKS.indexOf(book) < 39) bible.hebrewWords(book, chapter) else bible.greekWords(book, chapter)
            assertEquals("$book $chapter", (1..verses).toSet(), words.keys - 0)
            assertTrue("$book $chapter", words.values.all { it.isNotEmpty() })
        }
        val grace = bible.greekWords("2 Corinthians", 13).getValue(14)
        assertEquals("χάρις", plain(grace[1].greek))
        assertEquals("G5485", grace[1].strongs)
        val word = bible.chapter("Genesis", 1, withTelugu = false).first().hebrewWords!!
        assertEquals("H7225G", word.first().strongs)
        assertNull(bible.chapter("Genesis", 1, withTelugu = false).first().greekWords)
    }

    // Search has its own list of the verses each Greek and Hebrew word is in (tools/search): it says the same.
    @Test
    fun searchHasTheWordsInTheSameVerses() {
        val lexicon = SearchLexicon.load { name -> File("src/main/assets/search/$name").inputStream() }
        val verses = HashMap<String, MutableSet<Int>>()
        for ((book, chapter, _) in chapters()) {
            val words = bible.greekWords(book, chapter).mapValues { (_, words) -> words.map { it.strongs } } +
                bible.hebrewWords(book, chapter).mapValues { (_, words) -> words.map { it.strongs } }
            // (A psalm's title, verse 0, isn't searched; two people of a name, H2148V and H2148v, are one there.)
            for ((verse, numbers) in words - 0) for (number in numbers.filterNotNull()) {
                verses.getOrPut(number.uppercase()) { HashSet() } += BibleIndex.packRef(BIBLE_BOOKS.indexOf(book), chapter, verse)
            }
        }
        val known = verses.filterKeys { lexicon.original(it) != null }
        assertTrue(known.size > 0.99 * verses.size)
        assertEquals(emptyList<String>(), known.filter { (number, at) -> lexicon.original(number)!!.verses.toSet() != at }.map { it.key })
        // "Refreshing": newer Bibles have it in Acts 3:20.
        assertEquals(listOf(BibleIndex.packRef(BIBLE_BOOKS.indexOf("Acts"), 3, 19)), lexicon.original("G0403")!!.verses.toList())
    }

    @Test
    fun linksGoToVersesThereAre() {
        var links = 0
        for ((book, chapter, verses) in chapters()) {
            val with = bible.versesWithLinks(book, chapter)
            for (verse in 1..verses) {
                val from = bible.links(book, chapter, verse)
                assertEquals(verse in with, from.isNotEmpty())
                assertEquals(from.map { it.votes }.sortedDescending(), from.map { it.votes })
                for (link in from) {
                    assertTrue("$book $chapter:$verse", link.toVerse in 1..link.toVerseEnd)
                    assertTrue("$book $chapter:$verse", link.toVerseEnd <= bible.verseCounts.getValue(link.toBook)[link.toChapter - 1])
                    assertFalse("$book $chapter:$verse", link.toBook == book && link.toChapter == chapter && link.toVerse == verse)
                }
                links += from.size
            }
        }
        assertEquals(343_564, links)
    }

    @Test
    fun wordsAreFoundByTheirStrongsNumber() {
        assertEquals("ἀγάπη", plain(bible.lexicon("G0026")!!.lemma))
        assertEquals("love", bible.lexicon("G0026")!!.gloss)
        assertEquals("abba", bible.lexicon("G0005")!!.transliteration)
        assertTrue(bible.lexicon("H7225G")!!.gloss.contains("beginning"))
        // Two words of one number.
        assertFalse(bible.lexicon("G0001G") == bible.lexicon("G0001H"))
        // Two people of one name: the prophet, and a man of Nehemiah's time.
        assertTrue(bible.lexicon("H2148v")!!.definition.startsWith("A prophet"))
        assertTrue(bible.lexicon("H2148V")!!.definition.startsWith("A man"))
        // A number, or a sense of it, without an entry of its own: the number's first.
        assertEquals(bible.lexicon("H0430G"), bible.lexicon("H0430J"))
        assertEquals(bible.lexicon("G0001G"), bible.lexicon("G0001"))
        assertNull(bible.lexicon("G99999"))
        assertNull(bible.lexicon("love"))
        // An entry's lines are kept.
        assertTrue(bible.lexicon("G0005")!!.definition.contains("\n"))
    }

    // Every word of the text, tapped, has its dictionary entry.
    @Test
    fun everyGreekAndHebrewWordHasAnEntry() {
        val numbers = chapters().flatMapTo(HashSet()) { (book, chapter, _) ->
            bible.greekWords(book, chapter).values.flatten().mapNotNull { it.strongs } + bible.hebrewWords(book, chapter).values.flatten().mapNotNull { it.strongs }
        }
        assertTrue(numbers.size > 13_000)
        assertEquals(emptyList<String>(), numbers.filter { it.isNotBlank() && bible.lexicon(it)?.definition.isNullOrBlank() })
        // Isaiah 60:14's "city", which the dictionary has under another letter.
        assertEquals("city", bible.lexicon(bible.hebrewWords("Isaiah", 60).getValue(14).first { it.englishGloss.contains("city") }.strongs!!)!!.gloss)
    }

    @Test
    fun websterHasTheKingJamesWords() {
        val tribulation = bible.webster("tribulation")!!
        assertEquals("noun", tribulation.partOfSpeech)
        assertTrue(tribulation.definitions.first().startsWith("Severe affliction"))
        assertTrue(bible.webster("a")!!.definitions.isNotEmpty())
        assertTrue(bible.webster("zion") != null || bible.webster("zeal") != null)
        assertNull(bible.webster("tribulations"))
        assertNull(bible.webster(""))
        assertNull(bible.webster("ప్రేమ"))
    }

    @Test
    fun aPlaceThereIsntIsEmpty() {
        assertEquals(emptyList<Any>(), bible.verses("Jude", 2))
        assertEquals(emptyList<Any>(), bible.verses("Genesis", 0))
        assertEquals(emptyList<Any>(), bible.verses("Tobit", 1))
        assertEquals(emptyList<Any>(), bible.links("Genesis", 1, 99))
        assertTrue(bible.greekWords("Genesis", 1).isEmpty())
    }
}
