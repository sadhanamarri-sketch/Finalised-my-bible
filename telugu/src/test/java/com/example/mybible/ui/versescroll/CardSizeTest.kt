package com.example.mybible.ui.versescroll

import androidx.compose.ui.unit.dp
import com.example.mybible.ui.Room
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How large Verse Scroll's words are on a Tab. */
class CardSizeTest {
    // A phone's words are 363 dp across (411, less the edges).
    private fun across(size: CardSize, width: Int) = minOf(width.dp - size.side * 2, size.most)

    @Test fun aUsualTab() {
        val sideways = CardSize.onTab(Room.WIDE, 1280f, 800f)
        assertEquals(1.46f, sideways.verse, 0.01f); assertEquals(80.dp, sideways.side); assertEquals(700.dp, across(sideways, 1280))
        val upright = CardSize.onTab(Room.PAGE, 800f, 1280f)
        assertEquals(1.38f, upright.verse, 0.01f); assertEquals(688.dp, across(upright, 800))
        // Beside a picture as tall as the screen, 9:16: nearly as large, and in the part that's left.
        val beside = CardSize.onTab(Room.WIDE, 1280f - 450f, 800f)
        assertTrue(beside.verse > 1.35f && across(beside, 830) == 670.dp)
    }

    @Test fun everyTab() {
        // From 8 inches to 14.6, each way up, and half of one's screen: never smaller than a phone's, nor narrower,
        // and the small type grows less than the verse.
        for (width in 600..1500 step 20) for (height in 560..1500 step 20) {
            val size = CardSize.onTab(if (width > height) Room.WIDE else Room.PAGE, width.toFloat(), height.toFloat())
            assertTrue("$width by $height", size.verse in 1f..1.46f && size.labels in 1f..1.3f && size.labels <= size.verse)
            assertTrue("$width by $height", across(size, width) in 440.dp..700.dp)
        }
        // More room, larger words.
        assertTrue(CardSize.onTab(Room.WIDE, 1007f, 601f).verse < CardSize.onTab(Room.WIDE, 1280f, 800f).verse)
    }
}
