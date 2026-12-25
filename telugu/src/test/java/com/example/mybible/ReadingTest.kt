package com.example.mybible

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.mybible.audio.ReadAloudState.Status
import com.example.mybible.audio.ReadUntil
import com.example.mybible.data.local.AppDatabase
import com.example.mybible.data.local.CrossReferenceEntity
import com.example.mybible.ui.NavTab
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE = "w393dp-h852dp-420dpi"

/** The Reader's page, scrolled and read aloud. */
abstract class ReadingTest : AppTest() {
    protected val status get() = viewModel.readAloudState.value.status
    protected fun reading() = viewModel.readAloudState.value.verse?.let { "${it.book} ${it.chapter}:${it.verse}" }
    protected fun page() = "${viewModel.currentBook.value} ${viewModel.currentChapter.value}"
    protected val dp get() = activity.resources.displayMetrics.density
    protected val height get() = activity.window.decorView.height

    /** Where verse [n] of the chapter is down the screen, its top to its bottom; null when none of it is on it. */
    protected fun place(n: Int): ClosedFloatingPointRange<Float>? = ui.onAllNodes(hasTestTag("verse_item_$n")).fetchSemanticsNodes()
        .firstOrNull { it.boundsInRoot.height > 0 }?.let { it.positionInRoot.y..it.positionInRoot.y + it.size.height }

    protected fun topOf(tag: String) = ui.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y
    protected fun firstVerse() = (1..176).first { (place(it)?.start ?: -1f) >= 0f }

    /** A finger drawn over the page, [by] dp down it (or, less than 0, up; no more than its middle) in [steps], and let go without a fling. */
    protected fun drag(by: Int, steps: Int = 20) {
        ui.onNodeWithTag("reader_verses_list").performTouchInput {
            down(center.copy(y = height * if (by < 0) 0.6f else 0.1f)); repeat(steps) { moveBy(Offset(0f, by * dp / steps), 20) }; repeat(8) { move(30) }; up()
        }; settle(10)
    }

    /** The page pulled down a little, quickly: the pill comes back. */
    protected fun pullDown() = drag(80, steps = 5)

    protected fun toTheEnd() {
        var was: Any? = null
        while (true) {
            val now = (1..176).mapNotNull { n -> place(n)?.let { n to it } }
            if (now == was) return
            was = now
            ui.onNodeWithTag("reader_verses_list").performTouchInput { swipeUp(durationMillis = 100) }; settle(30)
        }
    }

    /** The phone's own bar along the bottom of its screen, [high] dp, and the time along the top. */
    protected fun phoneBar(high: Int) {
        app {
            fun insets(top: Int, bottom: Int) = Insets.of(0, (top * dp).toInt(), 0, (bottom * dp).toInt())
            ViewCompat.dispatchApplyWindowInsets(activity.window.decorView, WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), insets(0, high)).setInsets(WindowInsetsCompat.Type.statusBars(), insets(24, 0)).build())
        }
        val pill = ui.onNodeWithTag("fullscreen_floating_bar").fetchSemanticsNode()
        assertEquals("the pill's over the phone's bar", height - (high + 16) * dp, pill.positionInRoot.y + pill.size.height, 2f)
    }
}

/** Scrolled to its end, a chapter's last verse is whole over the pill, and over a reading's bar on it, the phone's own bar under them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class LastVerseTest : ReadingTest() {
    private fun assertSeen(what: String, last: Int, under: Float) {
        val at = place(last)!!
        assertTrue("$what: verse $last ends at ${at.endInclusive}, under what starts at $under", at.endInclusive <= under)
        assertTrue("$what: verse $last ends at ${at.endInclusive}, far over $under", under - at.endInclusive <= 40 * dp)
    }

    @Test fun theLastVerseIsWholeOverThePill() {
        open()
        for ((name, window, letters) in listOf(
            Triple("phone", PHONE, 1f), Triple("small", "w320dp-h568dp-xhdpi", 1.3f), Triple("sideways", "w852dp-h393dp-land-420dpi", 1f),
            Triple("tab-upright", TAB_UPRIGHT, 1f), Triple("tab-sideways", TAB_SIDEWAYS, 1f)
        )) {
            RuntimeEnvironment.setFontScale(letters); turn(window)
            for (bar in if (name == "phone") listOf(24, 48) else listOf(48)) {
                app { viewModel.stopReading(); viewModel.loadChapter("Psalms", 23 + bar) }; settle(20)
                phoneBar(bar)
                app { viewModel.loadChapter("John", 3) }; settle(20)
                toTheEnd(); if (bar == 48) shot("190-last-verse-$name")
                assertSeen("$name, $bar", 36, topOf("fullscreen_floating_bar"))

                // Read, and paused: the reading's bar is over the pill, and the verse over that. Stopped, it comes down again.
                app { viewModel.readChapterAloud("John", 3, 36) }; app { viewModel.pauseReading() }
                toTheEnd(); if (bar == 48) shot("191-last-verse-read-$name")
                assertSeen("$name, $bar, read", 36, topOf("read_aloud_bar"))
                app { viewModel.stopReading() }; settle(10)
                assertSeen("$name, $bar, stopped", 36, topOf("fullscreen_floating_bar"))
            }
        }
        RuntimeEnvironment.setFontScale(1f)
    }
}

/** Whatever's done but with the reading's own buttons pauses it where it is; another chapter gone to, it's over. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class PausedByAnythingElseTest : ReadingTest() {
    private fun assertReads(verse: String, what: String) { assertEquals(what, Status.PLAYING, status); assertEquals(what, verse, reading()) }
    private fun assertPaused(what: String) { assertEquals(what, Status.PAUSED, status); assertEquals(what, "John 3:16", reading()) }
    /** What the round button says it does. */
    private fun roundButton() = ui.onNodeWithTag("read_aloud_button", useUnmergedTree = true).fetchSemanticsNode().let { node -> (listOf(node) + node.children).firstNotNullOf { it.config.getOrNull(SemanticsProperties.ContentDescription) }.first() }
    private fun playOn(what: String) { app { viewModel.resumeReading() }; settle(40); assertReads("John 3:16", "$what, played on"); assertTrue("$what: back at its verse", whole(16)) }
    private fun whole(n: Int) = place(n)?.let { it.start >= 0 && it.endInclusive <= height } == true
    private fun tapVerse(n: Int, long: Boolean = false) {
        ui.onNodeWithTag("verse_item_$n").performTouchInput { if (long) longClick() else { down(centerRight.copy(x = centerRight.x * 0.4f)); up() } }; settle(25)
    }

    @Test fun everythingElse() {
        open()
        runBlocking { AppDatabase.getInstance(context).bibleDao().insertCrossReferences(listOf(CrossReferenceEntity("John", 3, 17, "Romans", 5, 8, 8, votes = 9))) }
        app { viewModel.loadChapter("John", 3) }; app { viewModel.jumpToVerse("John", 3, 16) }; settle(30)
        tap("pill_listen", 60); assertReads("John 3:16", "listening")
        for (gone in listOf("వినడానికి", "చదివే చోటికి")) assertFalse(gone, shows(gone, substring = true))

        // Moved a little, the verse still there: it reads on.
        val was = place(16)!!.start
        drag(-90); assertReads("John 3:16", "moved a little"); assertTrue(place(16)!!.start < was - 40 * dp)
        drag(60); assertReads("John 3:16", "and back")
        // Scrolled off it, either way: paused, and the page stays where it's been put. The round button plays on, back at the verse.
        for ((way, by) in listOf("down" to -400, "up" to 400)) {
            repeat(3) { drag(by) }; assertPaused("scrolled $way"); assertFalse(whole(16))
            val at = firstVerse(); settle(80); assertEquals("the page stays, scrolled $way", at, firstVerse())
            assertFalse(shows("చదివే చోటికి")); assertNoEnglish("paused, scrolled $way"); shot("192-paused-scrolled-$way")
            if (way == "down") {
                assertEquals("చదవడం కొనసాగించు", roundButton())
                tap("read_aloud_button", 40)
            } else tap("read_aloud_play", 40)
            assertReads("John 3:16", "played on"); assertTrue("back at its verse", whole(16)); settle(40)
            assertEquals("వినిపించే బటన్లు", roundButton())
        }

        // A verse tapped, or held, opens as ever; closed, it isn't read on by itself, and the page is as it was.
        for (long in listOf(false, true)) {
            val before = place(17)!!.start
            tapVerse(17, long); assertPaused("a verse tapped"); assertEquals(17, viewModel.selectedVerse.value?.number)
            if (!long) shot("193-verse-tapped")
            app { viewModel.setSelectedVerse(null) }; settle(20); assertPaused("its sheet closed"); assertEquals(before, place(17)!!.start, 2f)
            assertFalse("nothing to undo", shows("రద్దు చేయి")); playOn("a verse tapped")
        }
        // (Read from there instead, from its sheet.)
        tapVerse(17); press("ఇక్కడి నుండి చదివి వినిపించు"); settle(20); assertReads("John 3:17", "from a verse's sheet"); assertEquals(null, viewModel.selectedVerse.value)
        app { viewModel.readFromTap("John", 3, 16) }; settle(20); assertReads("John 3:16", "and back")

        // Another page.
        for ((tag, tab) in listOf("pill_search" to NavTab.SEARCH, "pill_verse_scroll" to NavTab.VERSE_SCROLL, "pill_highlights" to NavTab.HIGHLIGHTS, "pill_settings" to NavTab.SETTINGS)) {
            pullDown()
            if (!tagged(tag)) { tap("pill_menu"); assertReads("John 3:16", "the menu") }
            tap(tag, 30); assertEquals(tab, viewModel.activeTab.value); assertPaused("$tab opened")
            app { viewModel.selectTab(NavTab.READER) }; settle(30); assertPaused("back from $tab"); assertTrue(place(16) != null); playOn("$tab")
        }
        app { viewModel.setShowBookPicker(true) }; assertPaused("the books"); app { viewModel.setShowBookPicker(false) }; playOn("the books")
        app { viewModel.openCrossReferences(viewModel.verses.value[16]) }; settle(20); assertPaused("related verses")
        app { viewModel.selectTab(NavTab.READER) }; settle(20); playOn("related verses")
        app { viewModel.jumpToVerse("John", 3, 30) }; settle(20); assertPaused("another verse gone to"); assertTrue(whole(30)); playOn("another verse gone to")

        // Its own buttons don't: the bar's, the voice's page, the timer's menu, its notification; nor Blur Mode, or the phone put down.
        press("వినిపించే బటన్లు"); tap("read_aloud_timer"); assertReads("John 3:16", "the timer"); press("15 నిమిషాలు"); assertReads("John 3:16", "the timer set")
        app { viewModel.cancelSleep(); viewModel.openReadingFromNotification() }; settle(30); assertReads("John 3:16", "its notification")
        app { viewModel.toggleBlurMode() }; settle(20); assertReads("John 3:16", "Blur Mode")
        // In Blur Mode, a blurred verse tapped is the sharp one.
        tapVerse(17); assertPaused("a blurred verse tapped"); assertEquals(null, viewModel.selectedVerse.value); shot("194-blur-tapped"); playOn("a blurred verse")
        app { viewModel.toggleBlurMode() }; settle(20)

        // Another chapter: the reading's over, and Listen reads that one.
        ui.onNodeWithTag("reader_verses_list").performTouchInput { swipeLeft(durationMillis = 150) }; settle(30)
        assertEquals("John 4", page()); assertEquals(Status.IDLE, status); assertFalse(tagged("read_aloud_bar"))
        tap("pill_listen", 40); assertReads("John 4:1", "the chapter turned to")
        app { viewModel.jumpToVerse("Psalms", 23, 2) }; settle(30); assertEquals(Status.IDLE, status); assertEquals("Psalms 23", page())
    }
}

/** The page goes with the reading: each verse whole on it as it's read, into the next chapter and back, and with its buttons while it's paused. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class PageGoesWithReadingTest : ReadingTest() {
    private fun assertAt(chapter: String, verse: Int, on: Status = Status.PLAYING) {
        assertEquals("$chapter:$verse", reading()); assertEquals(on, status); assertEquals(chapter, page())
        val at = place(verse)
        assertTrue("$chapter:$verse is at $at", at != null && at.start >= 0 && at.endInclusive <= if (on == Status.PLAYING) height.toFloat() else topOf("read_aloud_bar"))
    }

    @Test fun verseAfterVerse() {
        open(); phoneBar(48)
        app { viewModel.readAloudSettings.updateReadUntil(ReadUntil.BOOK); viewModel.loadChapter("Psalms", 133) }; settle(20)
        app { viewModel.readChapterAloud("Psalms", 133, 1) }; settle(40); assertAt("Psalms 133", 1)
        fun next() { app { voice.finish() }; settle(25) }
        // Three verses, then the next chapter's three, and on into the one after, twenty-one long.
        for ((chapter, verses) in listOf(133 to 2..3, 134 to 1..3, 135 to 1..21)) for (verse in verses) { next(); assertAt("Psalms $chapter", verse) }
        assertNoEnglish("reading on"); shot("195-reading-on")
        // The verse it's on when the page is let go, however it was moved meanwhile.
        app { viewModel.readFromChapterStart() }; settle(40); assertAt("Psalms 135", 1)
        drag(-60); next(); assertAt("Psalms 135", 2)

        // Paused and looked around, the bar's buttons take the page back to it; into the chapter before, too.
        app { viewModel.pauseReading() }; repeat(3) { drag(-400) }; assertFalse(place(2)?.let { it.start >= 0 } == true)
        pullDown(); tap("read_aloud_next", 40); assertAt("Psalms 135", 3, Status.PAUSED)
        repeat(3) { tap("read_aloud_previous", 40) }; assertAt("Psalms 134", 3, Status.PAUSED)
        // In Blur Mode, in the middle.
        app { viewModel.toggleBlurMode(); viewModel.resumeReading() }; settle(40); next(); assertAt("Psalms 135", 1)
        repeat(9) { next() }; assertAt("Psalms 135", 10)
        place(10)!!.let { assertEquals("in the middle", height / 2f, (it.start + it.endInclusive) / 2, 60 * dp) }
    }
}
