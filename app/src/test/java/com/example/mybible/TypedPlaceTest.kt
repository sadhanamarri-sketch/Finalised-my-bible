package com.example.mybible

import com.example.mybible.ui.components.BIBLE_BOOKS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The place typed after a search: "love in psalms". */
class TypedPlaceTest {

    private fun book(words: String, name: String) = TypedPlace(words, BiblePlace.Book(name))
    private fun chapter(words: String, name: String, n: Int) = TypedPlace(words, BiblePlace.Chapter(name, n))

    @Test
    fun aBook() {
        assertEquals(book("love", "Psalms"), typedPlace("love in psalms"))
        assertEquals(book("Love", "Psalms"), typedPlace(" Love In Psalm "))
        assertEquals(book("love", "Psalms"), typedPlace("love in the book of Psalms"))
        assertEquals(book("love", "John"), typedPlace("love in the gospel of john"))
        assertEquals(book("love", "1 Corinthians"), typedPlace("love in 1 cor"))
        assertEquals(book("love", "1 John"), typedPlace("love in first john"))
        assertEquals(book("love", "2 John"), typedPlace("love in 2john"))
        assertEquals(book("love", "Song of Solomon"), typedPlace("love in song of songs"))
        assertEquals(book("ప్రేమ", "Romans"), typedPlace("ప్రేమ in romans"))
        for (name in BIBLE_BOOKS) assertEquals(book("love", name), typedPlace("love in $name"))
    }

    @Test
    fun aChapter() {
        assertEquals(chapter("love", "Psalms", 119), typedPlace("love in psalm 119"))
        assertEquals(chapter("love", "Psalms", 119), typedPlace("love in ps 119"))
        assertEquals(chapter("love", "1 Corinthians", 13), typedPlace("love in 1 corinthians chapter 13"))
        assertEquals(chapter("beloved", "Song of Solomon", 2), typedPlace("beloved in song 2"))
        assertNull(typedPlace("love in psalm 151"))
        assertNull(typedPlace("love in john 3:16"))
    }

    @Test
    fun theLastInIsThePlaces() {
        assertEquals(book("abide in me", "John"), typedPlace("abide in me in john"))
        assertEquals(book("in Christ", "Romans"), typedPlace("in Christ in romans"))
    }

    @Test
    fun wordsThatAreNoPlace() {
        for (query in listOf(
            "love", "in psalms", "abide in me", "love in", "love in the", "psalms", "john 3", "rest in him",
            "written in hebrew", "few in number", "taken in the act", "sing in song", "in the beginning", "love psalms", "begin psalms"
        )) assertNull(query, typedPlace(query))
    }
}
