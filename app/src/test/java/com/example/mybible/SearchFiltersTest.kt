package com.example.mybible

import com.example.mybible.model.MatchedWord
import com.example.mybible.model.SearchHit
import com.example.mybible.model.SearchOutcome
import com.example.mybible.model.SearchSource
import com.example.mybible.model.Verse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Search's filter: its results in one part of the Bible. */
class SearchFiltersTest {

    private fun hit(book: String, chapter: Int, verse: Int) = SearchHit(Verse(book, chapter, verse, "…"), "…")

    // "worry": the word itself nowhere, the King James wording and merimnaō's verses in other words.
    private val worry = SearchOutcome(
        hits = listOf(
            hit("Psalms", 37, 1),
            hit("Matthew", 6, 25), hit("Luke", 10, 41), hit("Philippians", 4, 6)
        ),
        exactCount = 1,
        sources = listOf(
            SearchSource(listOf("kjv:careful"), "KJV: careful", 2, true, mapOf("Luke" to 1, "Philippians" to 1)),
            SearchSource(listOf("kjv:fret"), "KJV: fret", 1, true, mapOf("Psalms" to 1)),
            SearchSource(listOf("orig:G3309"), "Greek merimnaō", 3, false, mapOf("Matthew" to 1, "Luke" to 1, "Philippians" to 1))
        )
    )

    private fun SearchOutcome.refs() = hits.map { "${it.verse.book} ${it.verse.chapter}:${it.verse.number}" }

    @Test
    fun theWholeBibleIsTheResultsAsTheyAre() {
        assertSame(worry, worry.within(BiblePlace.WholeBible))
    }

    @Test
    fun aTestament() {
        val nt = worry.within(BiblePlace.NewTestament)
        assertEquals(listOf("Matthew 6:25", "Luke 10:41", "Philippians 4:6"), nt.refs())
        assertEquals(0, nt.exactCount)
        // Fret brings nothing here, so it goes; merimnaō is off, so it stays to be switched back on.
        assertEquals(listOf("KJV: careful" to 2, "Greek merimnaō" to 3), nt.sources.map { it.label to it.count })

        val ot = worry.within(BiblePlace.OldTestament)
        assertEquals(listOf("Psalms 37:1"), ot.refs())
        assertEquals(1, ot.exactCount)
        assertEquals(listOf("KJV: fret" to 1, "Greek merimnaō" to 0), ot.sources.map { it.label to it.count })
    }

    // "love": found by its forms, the King James wording and the Greek.
    private val love = MatchedWord("love", MatchedWord.Kind.WORD)
    private val loveth = MatchedWord("loveth", MatchedWord.Kind.WORD)
    private val charity = MatchedWord("charity", MatchedWord.Kind.WORDING)
    private val agape = MatchedWord("Greek agapē", MatchedWord.Kind.ORIGINAL)
    private val loveOutcome = SearchOutcome(
        hits = listOf(
            hit("Leviticus", 19, 18).copy(matched = listOf(love)),
            hit("1 John", 4, 8).copy(matched = listOf(loveth, love)),
            hit("Mark", 12, 30).copy(matched = listOf(love)),
            hit("1 Corinthians", 13, 4).copy(matched = listOf(charity, agape)),
            hit("1 Peter", 4, 8).copy(matched = listOf(charity))
        ),
        exactCount = 3
    )

    @Test
    fun theWordsThatFoundTheVerses() {
        // The word searched for first, then King James wording, then Greek and Hebrew; most verses first.
        assertEquals(listOf(love to 3, loveth to 1, charity to 2, agape to 1), wordsFound(loveOutcome.hits.map { it.matched }))
    }

    @Test
    fun pickedWordsLeaveTheirVerses() {
        assertSame(loveOutcome, loveOutcome.foundBy(emptySet()))
        // Any word that found a verse keeps it; those with the words themselves still come first.
        val picked = loveOutcome.foundBy(setOf(loveth, agape))
        assertEquals(listOf("1 John 4:8", "1 Corinthians 13:4"), picked.refs())
        assertEquals(1, picked.exactCount)
        val other = loveOutcome.foundBy(setOf(charity))
        assertEquals(listOf("1 Corinthians 13:4", "1 Peter 4:8"), other.refs())
        assertEquals(0, other.exactCount)
        // With a place too: the New Testament's of them.
        assertEquals(listOf("1 John 4:8", "Mark 12:30"), loveOutcome.foundBy(setOf(love)).within(BiblePlace.NewTestament).refs())
    }

    @Test
    fun aBook() {
        val luke = worry.within(BiblePlace.Book("Luke"))
        assertEquals(listOf("Luke 10:41"), luke.refs())
        assertEquals(listOf("KJV: careful" to 1, "Greek merimnaō" to 1), luke.sources.map { it.label to it.count })
        assertEquals(listOf("Psalms" to 1, "Matthew" to 1, "Luke" to 1, "Philippians" to 1), worry.versesByBook())
    }

    @Test
    fun aChapter() {
        val john = SearchOutcome(hits = listOf(hit("John", 15, 9), hit("John", 3, 16), hit("John", 15, 12), hit("1 John", 15, 1)), exactCount = 2)
        assertEquals(listOf(3 to 1, 15 to 2), john.versesByChapter("John"))
        val fifteen = john.within(BiblePlace.Chapter("John", 15))
        assertEquals(listOf("John 15:9", "John 15:12"), fifteen.refs())
        assertEquals(1, fifteen.exactCount)
        assertEquals("John 15", BiblePlace.Chapter("John", 15).label("Ruth", 1))
        // The sources, kept by book, count their book's.
        assertEquals(listOf("KJV: careful" to 1, "Greek merimnaō" to 1), worry.within(BiblePlace.Chapter("Luke", 10)).sources.map { it.label to it.count })
    }
}
