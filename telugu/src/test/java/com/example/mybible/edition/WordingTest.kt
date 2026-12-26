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

    /** A picture's file is looked for, and named, by its name in English. */
    @Test fun aFileKeepsItsName() {
        assertEquals("Genesis 1.1-2.png", tr("Genesis 1.1-2.png"))
        assertEquals("పేరు కాపీ (1 John 4.9-10)", tr("Copy name (1 John 4.9-10)"))
        assertEquals("1 యోహాను 4 · 1 యోహాను 4:9–10", tr("1 John 4 \u00b7 1 John 4:9\u201310"))
    }

    /** A Tab isn't called a phone, but in the line of its own that tells of both. */
    @Test fun aTabsWords() {
        val lines = javaClass.getResourceAsStream("/wording.txt")!!.bufferedReader().readLines()
        val phone = Wording(lines.asSequence())
        val tab = Wording(lines.asSequence(), onTab = true)
        assertEquals("ఫోన్\u200Cలో సేవ్ చేయి", phone.of("Save to phone"))
        assertEquals("ట్యాబ్\u200Cలో సేవ్ చేయి", tab.of("Save to phone"))
        assertEquals("ఫోల్డర్\u200Cలో లేవు, కాబట్టి ట్యాబ్ స్వరం చదువుతుంది: యోహాను 3.", tab.of("Not in the folder, so read by the phone's voice: John 3."))
        val file = "Keep your highlighted verses in a file, and bring them back on another phone."
        val told = lines.filter { "ఫోన్" in it && !it.startsWith("#") }.map { it.removePrefix("Tab: ").substringBefore(" = ").replace("{}", "3") }.toSet()
        assertTrue(told.size > 10)
        for (english in told) {
            assertTrue(english, "ట్యాబ్" !in phone.of(english) && "ఫోన్" in phone.of(english))
            assertTrue(english, "ట్యాబ్" in tab.of(english))
            assertEquals(english, english == file, "ఫోన్" in tab.of(english))
        }
        assertEquals("దేవుడు లోకమును", tab.of("దేవుడు లోకమును"))
        assertEquals("వెతుకు", tab.of("SEARCH"))
    }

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
