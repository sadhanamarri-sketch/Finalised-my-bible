package com.example.mybible.edition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordingTest {
    @Test fun thisIsTheTeluguApp() = assertTrue(Edition.TELUGU_ONLY)

    @Test fun booksInReferences() {
        assertEquals("యోహాను 3:16", tr("John 3:16"))
        assertEquals("1 యోహాను 4:9", tr("1 JOHN 4:9"))
        assertEquals("1 పేతురు 3:9", tr("1\u00A0PETER\u00A03:9"))
        assertEquals("ప్రకటన గ్రంథము", tr("Revelation"))
    }

    @Test fun wordsWithSomethingInThem() {
        assertEquals("వెతుకు", tr("SEARCH"))
        assertEquals("21 అధ్యా.", tr("21 ch"))
        assertEquals("ఈరోజు 1 వచనం", tr("1 verse today"))
        assertEquals("యోహాను 3 ముగిసింది", tr("End of John 3"))
        assertEquals("141 వచనాలు · పెద్ద పదాల లోపల మరో 4", tr("141 verses · 4 more inside longer words"))
        // By number, where the Telugu has them in another order.
        assertEquals("Audio: 1,189 అధ్యాయాలలో 9 సిద్ధం", tr("Audio: 9 of 1,189 chapters ready"))
    }

    @Test fun teluguStaysAsItIs() = assertEquals("దేవుడు లోకమును", tr("దేవుడు లోకమును"))

    /** Each line reads, with as many blanks in the Telugu as it can fill, and no English said twice. */
    @Test fun everyLineOfTheFile() {
        val lines = javaClass.getResourceAsStream("/wording.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        val english = lines.map { it.substringBefore(" = ").lowercase() }
        assertEquals(emptyList<String>(), english.groupBy { it }.filterValues { it.size > 1 }.keys.toList())
        for (line in lines) {
            val blanks = Regex("\\{\\d*\\}").findAll(line.substringBefore(" = ")).count()
            assertTrue(line, Regex("\\{\\d*\\}").findAll(line.substringAfter(" = ")).count() <= blanks)
        }
    }
}
