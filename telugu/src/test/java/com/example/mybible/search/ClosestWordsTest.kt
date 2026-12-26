package com.example.mybible.search

import com.example.mybible.model.Verse
import com.example.mybible.ui.components.BIBLE_BOOKS
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What the Telugu app's Search makes of words the Bible hasn't as they're typed: tried on the whole of its text. */
class ClosestWordsTest {

    private fun assertNearest(vararg pairs: Pair<String, String>) =
        assertEquals(pairs.toList(), pairs.map { (typed, _) -> typed to closest.to(typed).firstOrNull().orEmpty() })

    @Test fun namesAsTheyreWrittenToday() = assertNearest(
        "అబ్రహం" to "అబ్రాహాము", "మోషె" to "మోషే", "దావీద్" to "దావీదు", "ఇస్రాయేల్" to "ఇశ్రాయేలు", "యెరుషలేం" to "యెరూషలేము", "జెరూసలేం" to "యెరూషలేము",
        "సొలోమాన్" to "సొలొమోను", "యోసేఫ్" to "యోసేపు", "దానియేల్" to "దానియేలు", "ఎస్తేర్" to "ఎస్తేరు", "గబ్రియేల్" to "గబ్రియేల", "ఎహోవా" to "యెహోవా"
    )

    @Test fun wordsAsTheyreSaidToday() = assertNearest(
        "స్తుతించండి" to "స్తుతించుడి", "ప్రార్థించండి" to "ప్రార్థించుడి", "క్షమించండి" to "క్షమించుడి", "భయపడకండి" to "భయపడకుడి", "గొర్రెలు" to "గొఱ్ఱెలు",
        "పెళ్ళి" to "పెండ్లి", "వెయ్యి" to "వెయ్యి", "వ్యర్థం" to "వ్యర్థము", "ఆజ్నలు" to "ఆజ్ఞలు"
    )

    /** Names as in English, and words whose sound would tell another: by hand. */
    @Test fun wordsToldByHand() {
        assertNearest("ఈజిప్ట్" to "ఐగుప్తు", "జీసస్" to "యేసు", "జోసెఫ్‌కు" to "యోసేపు", "కళ్ళు" to "కన్నులు", "బాప్టిజం" to "బాప్తిస్మము", "పేదవాళ్ళు" to "బీదలు")
        // Each is a word of the Bible's.
        assertEquals(emptyList<String>(), TodaysTelugu.toldWords.filter { told -> words.none { it.startsWith(told) } })
    }

    @Test fun severalWords() = assertNearest(
        "మోషె ప్రార్థన" to "మోషే ప్రార్థన", "ఎర్ర సముద్రం" to "ఎఱ్ఱసముద్రము", "యేసు క్రీస్తూ ప్రభువు" to "యేసు క్రీస్తు ప్రభువు",
        "యెహోవా నా కాపరీ" to "యెహోవా నా కాపరి"
    )

    @Test fun eachWordByItself() {
        assertEquals(emptyList<String>(), closest.to("బాబెల్ గోపురం"))
        assertEquals(listOf("బాబెలు", "గోపురం"), closest.each("బాబెల్ గోపురం"))
    }

    /** What it gives, an ordinary search finds; three at most, no two the same. */
    @Test fun whatItGivesIsThere() {
        for (typed in listOf("అబ్రహం", "దావీద్", "ప్రేమించండి", "పరలోకపు రాజ్యం", "పరిశుద్దాత్మ", "మోషె ప్రార్థన", "దేవుడు ప్రేమ అయి ఉన్నాడు", "గొర్రెలకాపరి", "తీర్పుతీర్చకండి")) {
            val near = closest.to(typed)
            assertTrue("$typed: $near", near.size in 1..ClosestWords.MOST && near.distinct() == near)
            for (words in near) assertTrue("$typed: $words", finds(words) > 0)
        }
    }

    /** Not in the Bible, nor near anything in it. */
    @Test fun nothingNear() {
        for (typed in listOf("కంప్యూటర్", "హైదరాబాద్", "టెలివిజన్", "ఇంటర్నెట్", "క్రికెట్", "పెట్రోల్", "ఱఱఱఱ", "క్రికెట్ మ్యాచ్ స్కోరు", "ముఖ్యమంత్రి ప్రసంగం")) {
            assertEquals(typed, emptyList<String>(), closest.to(typed))
        }
        assertEquals(emptyList<String>(), closest.to(""))
        assertEquals(emptyList<String>(), closest.to("3:16"))
    }

    @Test fun howWordsSound() {
        for ((a, b) in listOf("గొర్రెలు" to "గొఱ్ఱెలు", "ఎహొవ" to "యెహోవా", "సంసోను" to "సమ్సోను", "గ్నానము" to "జ్ఞానము")) {
            assertEquals("$a, $b", TeluguSounds.of(b), TeluguSounds.of(a))
        }
        assertEquals(1, TeluguSounds.apart("దావీద్", "దావీదు"))
        assertEquals(1, TeluguSounds.apart("ప్రార్ధన", "ప్రార్థన"))
        // One is another's beginning.
        assertEquals(0, TeluguSounds.apart("కొరింథీ", "కొరింథీయులకు"))
    }

    companion object {
        private val verses: List<Verse> by lazy {
            BIBLE_BOOKS.flatMap { book ->
                Json.parseToJsonElement(File("../app/src/main/assets/telugu/$book.json").readText()).jsonObject.getValue("chapters").jsonArray.flatMap { chapter ->
                    chapter.jsonObject.getValue("verses").jsonArray.map { verse ->
                        val text = verse.jsonObject.getValue("text").jsonPrimitive.content
                        Verse(book, chapter.jsonObject.getValue("chapter").jsonPrimitive.content.toInt(), verse.jsonObject.getValue("verse").jsonPrimitive.content.toInt(), text, teluguText = text)
                    }
                }
            }
        }
        private val words by lazy { verses.flatMap { TeluguSearch.wordsIn(it.teluguText!!) }.toSet() }
        private val closest by lazy { ClosestWords(verses.map { it.teluguText!! }) }

        private fun finds(words: String) = TeluguSearch.search(words, verses).hits.size
    }
}
