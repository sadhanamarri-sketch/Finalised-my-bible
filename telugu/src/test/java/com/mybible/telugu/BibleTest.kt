package com.mybible.telugu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Runs against the real bundled files. */
class BibleTest {
    private val john = BOOKS.indexOfFirst { it.name == "యోహాను" }
    private fun at(book: String, chapter: Int, verse: Int) =
        bible.indexOf(BOOKS.indexOfFirst { it.name == book }, chapter, verse)!!

    private fun passage(query: String) = bible.search(query).passage?.let(bible::label)

    @Test fun `every verse maps to a reference and back`() {
        assertEquals(31_101, bible.size)
        assertEquals(1_189, bible.chapterCount)
        for (v in 0 until bible.size) {
            val r = bible.ref(v)
            assertEquals(v, bible.indexOf(r.book, r.chapter, r.verse))
        }
        assertEquals("ఆదికాండము 1:1", bible.label(0))
        assertEquals("ప్రకటన గ్రంథము 22:21", bible.label(bible.size - 1))
    }

    @Test fun `references outside the text are rejected`() {
        assertNull(bible.indexOf(john, 22))
        assertNull(bible.indexOf(john, 3, 37))
        assertNull(bible.indexOf(john, 3, 0))
        assertNull(bible.indexOf(66, 1))
    }

    @Test fun `text has no scraping debris`() {
        for (v in 0 until bible.size) {
            val t = bible.text(v)
            assertTrue(bible.label(v), t.isNotEmpty() && t == t.trim() && "  " !in t && t.none { it in 'a'..'z' || it == '¸' || it == 'é' })
        }
    }

    @Test fun `cross references are ranked and in range`() {
        val refs = bible.crossRefs(at("యోహాను", 3, 16))
        assertEquals(bible.crossRefCount(at("యోహాను", 3, 16)), refs.size)
        assertTrue("Romans 5:8 is among the strongest", refs.take(5).any { it.verse == at("రోమీయులకు", 5, 8) })
        for (v in 0 until bible.size) for (r in bible.crossRefs(v)) {
            assertTrue(r.verse + r.extra < bible.size)
            assertTrue(r.verse != v)
        }
    }

    @Test fun `range labels`() {
        val v = at("యోహాను", 3, 35)
        assertEquals("యోహాను 3:35-36", bible.label(v, 1))
        assertEquals("యోహాను 3:35-4:1", bible.label(v, 2))
    }

    @Test fun `passages are recognised however they are typed`() {
        for (q in listOf("యోహాను 3:16", "యోహాను 3 16", "యోహాను ౩:౧౬", "john 3:16", "John 3.16", "యోహాను3:16")) {
            assertEquals(q, "యోహాను 3:16", passage(q))
        }
        assertEquals("1 యోహాను 4:8", passage("1 యోహాను 4:8"))
        assertEquals("1 యోహాను 4:8", passage("1john 4:8"))
        assertEquals("కీర్తనలు 23:1", passage("కీర్తన 23"))
        assertEquals("రోమీయులకు 8:28", passage("రోమా 8:28"))
        assertEquals("మత్తయి 1:1", passage("మత్తయి"))
        assertNull(passage("యోహాను 99"))
        assertNull(passage("ప్రేమ"))
    }

    @Test fun `modern spelling finds the older form`() {
        val modern = bible.search("విశ్వాసం").hits.map { it.verse }.toSet()
        val older = bible.search("విశ్వాసము").hits.map { it.verse }.toSet()
        assertTrue(older.size > 100 && modern.containsAll(older))
    }

    @Test fun `all words must match`() {
        val hits = bible.search("దేవుడు ప్రేమ").hits
        assertTrue(hits.isNotEmpty())
        assertNotNull(hits.find { it.verse == at("1 యోహాను", 4, 16) })
    }

    @Test fun `a word broken by a stray space is still found, after exact matches`() {
        val broken = (0 until bible.size).first { "కటా క్షము" in bible.text(it) }
        val hits = bible.search("కటాక్షము").hits
        val i = hits.indexOfFirst { it.verse == broken }
        assertTrue(i > 0)
        assertEquals("కటా క్షము", bible.text(broken).substring(hits[i].matches[0]))
        assertTrue("కటాక్షము" in bible.text(hits[0].verse))
    }

    @Test fun `matches end on whole letters`() {
        for (hit in bible.search("దేవ").hits) for (m in hit.matches) {
            val next = bible.text(hit.verse).getOrNull(m.last + 1) ?: continue
            assertTrue(Character.getType(next) != Character.NON_SPACING_MARK.toInt())
        }
    }

    @Test fun `every suggested search works, and nonsense does not crash`() {
        for (q in SEARCH_EXAMPLES) bible.search(q).let { assertTrue(q, it.passage != null || it.hits.isNotEmpty()) }
        for (q in listOf("", " ", ".", "3", "3:16", ":", "ా", "xyz", "(", "ం", "999999 9", "“”")) bible.search(q)
        assertTrue(bible.search("xyzzy").hits.isEmpty())
    }

    @Test fun `search is quick enough to run as you type`() {
        repeat(3) { bible.search("దేవుడు ప్రేమ") }
        val start = System.nanoTime()
        bible.search("దేవుడు ప్రేమ")
        val ms = (System.nanoTime() - start) / 1_000_000
        println("search took $ms ms")
        assertTrue("$ms ms", ms < 1_000)
    }

    companion object {
        private val assets = File("src/main/assets")
        val bible = Bible.load(File(assets, "bible.txt").inputStream(), File(assets, "xrefs.bin").inputStream())
    }
}
