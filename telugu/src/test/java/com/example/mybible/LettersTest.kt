package com.example.mybible

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import com.example.mybible.versescroll.VerseRef
import com.example.mybible.versescroll.VerseScrollController
import com.example.mybible.versescroll.VerseSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** How large Verse Scroll's verses are, chosen in its settings. */
abstract class LettersTest : TabScrollTest() {
    /** The verse on the card as it's drawn. */
    private fun drawn(): TextLayoutResult {
        val start = card().content.lines.first().text.take(8)
        val node = ui.onAllNodes(hasText(start, substring = true)).fetchSemanticsNodes().first { it.boundsInRoot.height > 0 && it.boundsInRoot.top >= 0 }
        return ArrayList<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
    }

    private fun size() = drawn().layoutInput.style.fontSize.value
    private fun whole() = drawn().layoutInput.text.text == card().content.lines.first().text

    /** Goes to a verse, and says what's on its card. */
    private fun see(book: String, chapter: Int, verse: Int): String {
        app { scroll.choose(VerseSource.Found("వచనం", "Search", listOf(VerseRef(book, chapter, verse)))) }; settle(30)
        assertEquals(VerseRef(book, chapter, verse), card().content.ref)
        return "$book $chapter:$verse at ${scroll.verseSize}: ${size()}, ${drawn().size}"
    }

    /** As large as chosen, or as goes in, down to [least]; only there is it cut short. And no word's broken in two that needn't be. */
    private fun assertRead(what: String, chosen: Float, least: Float) {
        val drawn = drawn(); val text = drawn.layoutInput.text.text
        assertFalse("$what: cut at its edges", drawn.hasVisualOverflow)
        assertTrue(what, size() in minOf(chosen, least) - 0.1f..chosen + 0.1f)
        if (size() <= least + 0.1f) return
        assertTrue("$what: cut short", whole())
        val needsBreaking = drawn.multiParagraph.minIntrinsicWidth * least / size() > drawn.layoutInput.constraints.maxWidth
        for (line in 0 until drawn.lineCount - 1) {
            val end = drawn.getLineEnd(line)
            assertTrue("$what: a word broken, ${text.substring(0, end).takeLast(12)}|${text.substring(end).take(12)}", needsBreaking || text[end - 1].let { it.isWhitespace() || it in "-–—" })
        }
    }

    /** Smaller, larger, and kept: [usual] sp to begin with, and no smaller than [least] to go in. */
    protected fun lettersAsChosen(usual: Float, least: Float, shots: String) {
        open()
        scroll("Psalms", 23)
        assertEquals(usual, size(), 0.1f)
        press(ITS_SETTINGS); assertNoEnglish("the letters' size"); shot("$shots-size-26")
        assertTrue(shows("26px"))
        val buttons = { ui.onAllNodesWithText("అ") }
        assertEquals(2, buttons().fetchSemanticsNodes().size)
        val places = buttons().fetchSemanticsNodes().map { it.boundsInRoot }
        for (size in 28..VerseScrollController.MAX_VERSE_SIZE step 2) { buttons()[1].performClick(); settle(3); assertTrue("$size", shows("${size}px")) }
        buttons()[1].performClick(); settle(3); assertTrue("no larger", shows("40px")); shot("$shots-size-40")
        assertEquals("the buttons stay under the finger", places, buttons().fetchSemanticsNodes().map { it.boundsInRoot })
        closeSheet()

        // Short verses as large as chosen; one with more words than that leaves room for (the longest is 2 Chronicles
        // 2:14), or with a word longer than a line of them (Deuteronomy 32:26, Psalms 99:8), as large as goes in.
        val large = usual * 40 / 26
        assertEquals(large, size(), 0.1f); assertRead("Psalms 23:1", large, least); shot("$shots-large")
        for ((book, chapter, verse) in listOf(Triple("John", 11, 35), Triple("John", 3, 16), Triple("Deuteronomy", 32, 26), Triple("Psalms", 99, 8), Triple("2 Chronicles", 2, 14))) {
            val what = see(book, chapter, verse); println(what); assertRead(what, large, least)
            if (verse == 35) assertEquals(what, large, size(), 0.1f)
            shot("$shots-large-$book-$chapter")
        }

        // The smallest; and it's kept.
        press(ITS_SETTINGS)
        repeat(12) { buttons()[0].performClick(); settle(3) }; assertTrue(shows("18px")); shot("$shots-size-18"); closeSheet()
        shot("$shots-small"); assertRead("the longest, small", usual * 18 / 26, least); assertTrue("the longest, whole", whole())
        for ((book, chapter, verse) in listOf(Triple("John", 11, 35), Triple("John", 3, 16))) {
            val what = see(book, chapter, verse); println(what); assertEquals(what, usual * 18 / 26, size(), 0.1f); assertTrue(whole())
        }
        assertEquals("kept for the next time", 18, context.getSharedPreferences("verse_scroll", 0).getInt("verse_size", 0))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class LettersOnAPhoneTest : LettersTest() {
    @Test fun onAPhone() = lettersAsChosen(usual = 26f, least = 26f, shots = "200")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class LettersOnATabTest : LettersTest() {
    // (Of the Tab's 1280 dp, 830 are the words', beside the picture.)
    @Test fun sideways() = lettersAsChosen(usual = 26f * 1.434f, least = 26f * 0.77f, shots = "201")
}
