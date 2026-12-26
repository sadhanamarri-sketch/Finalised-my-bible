package com.example.mybible.data

import com.example.mybible.ui.components.BIBLE_BOOKS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BundledCrossReferencesTest {
    private val links = BundledCrossReferences(File("src/main/assets/cross_references.bin").readBytes())

    private fun from(book: String, chapter: Int, verse: Int) = links.from(book, chapter, verse).map {
        assertEquals("$book $chapter:$verse", "${it.fromBook} ${it.fromChapter}:${it.fromVerse}")
        "${it.toBook} ${it.toChapter}:${it.toVerse}" + (if (it.toVerseEnd > it.toVerse) "-${it.toVerseEnd}" else "") to it.votes
    }

    /** As openbible.info's list has them, the most votes first, from the Bible's first verse to its last. */
    @Test fun aVersesLinksStrongestFirst() {
        assertEquals(343_564, links.size)
        assertEquals(listOf("Romans 5:8" to 178, "1 John 4:9-10" to 122, "John 3:15" to 90, "John 11:25-26" to 81), from("John", 3, 16).take(4))
        assertEquals(listOf("Hebrews 11:3" to 52, "Isaiah 45:18" to 43, "John 1:1-3" to 42), from("Genesis", 1, 1).take(3))
        assertEquals(listOf("2 Thessalonians 3:18" to 4, "Romans 16:20" to 3, "2 Corinthians 13:14" to 2, "Ephesians 6:23-24" to 1), from("Revelation", 22, 21))
        assertEquals(23, links.from("John", 3, 16).size)
    }

    /** Exodus 7:25 is in 8:1 in the Telugu, and 3 John's last verse in the one before it. */
    @Test fun versesNumberedWithTheirNeighbour() {
        assertTrue("2 Samuel 24:13" to 2 in from("Exodus", 8, 1))
        assertTrue("John 10:3" to 2 in from("3 John", 1, 14))
        assertEquals(emptyList<Any>(), from("Exodus", 7, 25))
    }

    @Test fun everyVerseOfTheTeluguBible() {
        var marked = 0
        for (book in BIBLE_BOOKS) {
            val chapters = Regex("\"chapter\"").findAll(File("../app/src/main/assets/telugu/$book.json").readText()).count()
            for (chapter in 1..chapters) {
                val verses = links.versesIn(book, chapter)
                assertTrue("$book $chapter", verses.isNotEmpty())
                assertEquals("$book $chapter", verses, (1..176).filterTo(HashSet()) { links.from(book, chapter, it).isNotEmpty() })
                marked += verses.size
            }
            assertEquals(book, emptySet<Int>(), links.versesIn(book, chapters + 1) + links.versesIn(book, 0))
        }
        assertEquals(29_341, marked)
    }

    @Test fun noSuchVerse() {
        for ((book, chapter, verse) in listOf(Triple("John", 3, 0), Triple("John", 3, 37), Triple("John", 22, 1), Triple("Tobit", 1, 1))) {
            assertEquals("$book $chapter:$verse", emptyList<Any>(), from(book, chapter, verse))
        }
    }
}
