package com.example.mybible.versescroll

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Verse Scroll works out from a verse's words, done for the Telugu. */
class TeluguMatchingTest {
    private val kinds = SceneKinds.parse(File("src/main/assets/scene_kinds.txt").readText())

    /** The bundled kinds are the matcher's own: if its list changes, tools/telugu_scene_kinds.py is to be run again. */
    @Test fun kindsAreTheMatchers() {
        val verses = mapOf(
            VerseRef("Psalms", 23, 1) to "The LORD is my shepherd; I shall not want.",
            VerseRef("Psalms", 23, 2) to "He maketh me to lie down in green pastures: he leadeth me beside the still waters.",
            VerseRef("Genesis", 1, 3) to "And God said, Let there be light: and there was light.",
            VerseRef("Psalms", 121, 1) to "I will lift up mine eyes unto the hills, from whence cometh my help.",
            VerseRef("Isaiah", 1, 18) to "Come now, and let us reason together, saith the LORD: though your sins be as scarlet, they shall be as white as snow; though they be red like crimson, they shall be as wool.",
            VerseRef("John", 11, 35) to "Jesus wept."
        )
        for ((ref, words) in verses) assertEquals("$ref", SceneMatcher.kindOf(words), kinds.of(listOf(ref)))
        assertTrue(verses.values.map(SceneMatcher::kindOf).toSet().size >= 4)
    }

    @Test fun aPassageTakesTheFirstKindAnyOfItsVersesHas() {
        val psalm = (1..6).map { VerseRef("Psalms", 23, it) }
        assertEquals(psalm.map { kinds.of(listOf(it)) }.filter { it >= 0 }.min(), kinds.of(psalm))
        assertEquals(-1, kinds.of(listOf(VerseRef("John", 999, 1))))
    }

    @Test fun theSameSayingIsKnownWhateverItsWordsEndIn() {
        assertEquals(RabbitHole.wordsOf("దేవుడు లోకమును"), RabbitHole.wordsOf("దేవుడు, లోకమును!"))
        assertTrue(RabbitHole.wordsOf("పరలోకమందున్న").intersect(RabbitHole.wordsOf("పరలోకమునకు")).isNotEmpty())
        assertTrue(RabbitHole.wordsOf("దేవుడు లోకమును ఎంతో ప్రేమించెను").intersect(RabbitHole.wordsOf("యేసు కన్నీళ్లు విడిచెను")).isEmpty())
    }
}
