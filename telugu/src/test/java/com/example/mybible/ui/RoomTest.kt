package com.example.mybible.ui

import android.content.res.Configuration
import androidx.compose.ui.unit.dp
import com.example.mybible.ui.components.BooksPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** How much room each window has, and what goes in it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomTest {
    private fun room(width: Int, height: Int, smallest: Int = minOf(width, height)) = roomOf(Configuration().apply {
        screenWidthDp = width; screenHeightDp = height; smallestScreenWidthDp = smallest
    })

    @Test fun phonesTabsAndSharedScreens() {
        // Phones, upright and sideways, one unfolded, and a large one shared.
        for ((w, h) in listOf(393 to 852, 852 to 393, 411 to 891, 915 to 412, 480 to 1040, 915 to 200)) assertEquals("$w by $h", Room.PHONE, room(w, h, minOf(w, h, 480)))
        // Tabs: 8.7, 10.9 and 14.6 inches.
        for ((w, h) in listOf(601 to 1007, 800 to 1280, 924 to 1480)) {
            assertEquals("$w by $h", Room.PAGE, room(w, h))
            assertEquals("$h by $w", Room.WIDE, room(h, w))
        }
        // One's screen shared with another app: side by side, a third of it, and one above the other.
        assertEquals(Room.PAGE, room(635, 800, 600)); assertEquals(Room.PHONE, room(420, 800, 420)); assertEquals(Room.PHONE, room(800, 440, 440))
    }

    @Test fun theChapterAndThePageBeside() {
        // Never narrower than a phone, either of them.
        for (window in 840..1600) {
            val side = sideWidth(window.dp)
            assertTrue("$window", side >= 336.dp && window.dp - side >= 480.dp)
            assertTrue("$window", window.dp - readingMargin(window.dp) * 2 <= READING_WIDTH)
        }
    }

    @Test fun theBooksPlan() {
        val old = List(39) { "o$it" }; val new = List(27) { "n$it" }
        fun need(book: String) = if (book == "o4" || book == "n4") 190f else 140f
        fun plan(width: Int, height: Int) = BooksPlan.of(old, new, width.toFloat(), height.toFloat(), 30f, ::need)
        fun check(plan: BooksPlan, width: Int, columns: Pair<Int, Int>) {
            assertEquals(columns, plan.old.size to plan.new.size)
            // Across the whole page and no more, and each column no narrower than its names.
            assertEquals(width.toFloat(), (plan.old + plan.new).sum() + plan.edge * 2 + plan.betweenTestaments + plan.betweenColumns * (plan.old.size + plan.new.size - 2), 0.5f)
            BooksPlan.inColumns(old, plan.old.size).plus(BooksPlan.inColumns(new, plan.new.size)).zip(plan.old + plan.new) { books, wide -> assertTrue(books.all { need(it) <= wide + 0.01f }) }
            assertTrue(plan.rowHeight in 44f..56f)
        }
        check(plan(1280, 660)!!, 1280, 3 to 2)
        check(plan(800, 1140)!!, 800, 2 to 2)
        check(plan(601, 850)!!, 601, 2 to 1)
        check(plan(500, 850)!!, 500, 1 to 1)
        assertNull(plan(400, 850))
        assertEquals(listOf(13, 13, 13), BooksPlan.inColumns(old, 3).map { it.size })
        assertEquals(listOf(14, 13), BooksPlan.inColumns(new, 2).map { it.size })
        assertEquals(old, BooksPlan.inColumns(old, 2).flatten())
    }

    @Test fun whichListIsOpen() {
        assertEquals(NavTab.SEARCH, listOpen(NavTab.SEARCH, null))
        assertEquals(NavTab.SEARCH, listOpen(NavTab.SEARCH, Detour.HIGHLIGHTS))
        assertEquals(NavTab.HIGHLIGHTS, listOpen(NavTab.READER, Detour.HIGHLIGHTS))
        assertNull(listOpen(NavTab.READER, Detour.VERSE_SCROLL)); assertNull(listOpen(NavTab.READER, null))
        assertNull(listOpen(NavTab.SETTINGS, Detour.SEARCH)); assertNull(listOpen(NavTab.VERSE_SCROLL, Detour.SEARCH))
    }
}
