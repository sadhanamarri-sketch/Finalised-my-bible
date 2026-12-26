package com.example.mybible.ui.versescroll

import androidx.compose.ui.unit.dp
import com.example.mybible.ui.Room
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/** How large Verse Scroll's words are on a Tab. */
class CardSizeTest {
    // A phone's words are 363 dp across (411, less the edges).
    private fun across(size: CardSize, width: Int) = minOf(width.dp - size.side * 2, size.most)

    private fun onTab(room: Room, width: Int, height: Int, picture: Int = 0): CardSize {
        val boxes = boxesOnTab(width, height)
        return CardSize.onTab(room, width.toFloat() - picture, height.toFloat(), if (room == Room.WIDE) boxes * QUIETER else boxes, boxes)
    }

    @Test fun aUsualTab() {
        val sideways = onTab(Room.WIDE, 1280, 800)
        assertEquals(1.46f, sideways.verse, 0.01f); assertEquals(80.dp, sideways.side); assertEquals(700.dp, across(sideways, 1280))
        val upright = onTab(Room.PAGE, 800, 1280)
        assertEquals(1.38f, upright.verse, 0.01f); assertEquals(688.dp, across(upright, 800))
        // Beside a picture as tall as the screen, 9:16: nearly as large, and in the part that's left.
        val beside = onTab(Room.WIDE, 1280, 800, picture = 450)
        assertTrue(beside.verse > 1.35f && across(beside, 830) == 670.dp)
    }

    @Test fun onlyTheVerseStandsOutSideways() {
        // The sizes agreed, in sp: the heading 15, the verse 38, the reference 18; the title and its bar a fifth less too.
        val sideways = onTab(Room.WIDE, 1280, 800, picture = 450)
        assertEquals(listOf(15, 38, 18, 20), listOf(14 * sideways.labels, 26 * sideways.verse, 17 * sideways.labels, 17 * boxesOnTab(1280, 800) * QUIETER).map { it.roundToInt() })
        // Upright, as they were; and so is a page with no verse on it, either way up.
        val upright = onTab(Room.PAGE, 800, 1280)
        assertEquals(listOf(18, 36, 22, 26), listOf(14 * upright.labels, 26 * upright.verse, 17 * upright.labels, 17 * boxesOnTab(800, 1280)).map { it.roundToInt() })
        assertEquals(listOf(1.3f, 1.3f), listOf(sideways.pages, upright.pages))
    }

    @Test fun everyTab() {
        // From 8 inches to 14.6, each way up, and half of one's screen: never smaller than a phone's, nor narrower,
        // and the small type grows less than the verse.
        for (width in 600..1500 step 20) for (height in 560..1500 step 20) {
            val size = onTab(if (width > height) Room.WIDE else Room.PAGE, width, height)
            assertTrue("$width by $height", size.verse in 1f..1.46f && size.labels in 1f..size.pages && size.pages in 1f..1.3f && size.pages <= size.verse)
            assertTrue("$width by $height", across(size, width) in 440.dp..700.dp)
        }
        // What comes up over a card half as large again as a phone's on a usual Tab, either way up, and a quarter on a small
        // one; the bars too, but a fifth less sideways, which is never less than a phone's.
        assertEquals(listOf(1.5f, 1.5f, 1.25f, 1.25f, 1.5f), listOf(1280 to 800, 800 to 1280, 1007 to 601, 601 to 1007, 1480 to 924).map { (w, h) -> boxesOnTab(w, h) })
        assertTrue(1.25f * QUIETER >= 1f)
        // More room, larger words.
        assertTrue(onTab(Room.WIDE, 1007, 601).verse < onTab(Room.WIDE, 1280, 800).verse)
    }
}
