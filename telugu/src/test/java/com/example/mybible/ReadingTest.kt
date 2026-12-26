package com.example.mybible

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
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
import com.example.mybible.edition.tr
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
    protected fun bottomOf(tag: String) = ui.onNodeWithTag(tag).fetchSemanticsNode().run { positionInRoot.y + size.height }

    /** Whether the one pill on the page is the reading's, in full, or else the chapter's own. */
    protected fun assertOnePill(what: String, reading: Boolean) {
        assertEquals(what, if (reading) listOf("read_aloud_bar", "read_aloud_end") else listOf("pill_book_chapter"), listOf("pill_book_chapter", "read_aloud_bar", "read_aloud_end").filter(::there))
        assertFalse("$what: no round button", tagged("read_aloud_button"))
    }
    protected fun there(tag: String) = ui.onAllNodes(hasTestTag(tag), useUnmergedTree = true).let { all -> all.fetchSemanticsNodes().indices.any { all[it].isDisplayed() } }
    protected fun firstVerse() = (1..176).first { (place(it)?.start ?: -1f) >= 0f }
    protected fun assertReads(verse: String, what: String) { assertEquals(what, Status.PLAYING, status); assertEquals(what, verse, reading()) }
    protected fun whole(n: Int) = place(n)?.let { it.start >= 0 && it.endInclusive <= height } == true
    protected fun tapVerse(n: Int, long: Boolean = false) {
        ui.onNodeWithTag("verse_item_$n").performTouchInput { if (long) longClick() else { down(centerRight.copy(x = centerRight.x * 0.4f)); up() } }; settle(25)
    }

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
        assertEquals("the pill's over the phone's bar", height - (high + 16) * dp, bottomOf("fullscreen_floating_bar"), 2f)
    }
}

/** Scrolled to its end, a chapter's last verse is whole over the pill, or over a reading's in its place, the phone's own bar under them. */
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

                // Read, the reading's pill is there instead, and the verse comes over that; paused, too. Stopped, it comes down again.
                // (In large letters on a small phone, it's longer than the page there: over it once the words are most of the way down.)
                app { viewModel.readChapterAloud("John", 3, 36) }; settle(20)
                if (name == "small") { app { voice.reach(0.9f) }; settle(10) }
                assertSeen("$name, $bar, listening", 36, topOf("read_aloud_bar"))
                app { viewModel.pauseReading() }
                toTheEnd(); if (bar == 48) shot("191-last-verse-read-$name")
                assertSeen("$name, $bar, read", 36, topOf("read_aloud_bar"))
                app { viewModel.stopReading() }; settle(10)
                assertSeen("$name, $bar, stopped", 36, topOf("fullscreen_floating_bar"))
            }
        }
        RuntimeEnvironment.setFontScale(1f)
    }
}

/** While a chapter's read aloud, a verse tapped is the next one heard, wherever the page has been scrolled to; held, it opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class TapToHearTest : ReadingTest() {
    private val opened get() = viewModel.selectedVerse.value?.number
    private fun hintTop() = ui.onAllNodesWithText(HINT, substring = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
    /** Whether verse [n]'s middle is there to tap: over the pill, and over the hint while that's there. */
    private fun onPage(n: Int) = place(n)?.let { (it.start + it.endInclusive) / 2 in 0f..(hintTop() ?: topOf("read_aloud_bar")) } == true

    @Test fun aVerseTapped() {
        open()
        for ((name, window) in listOf(
            "phone" to PHONE, "sideways" to "w852dp-h393dp-land-420dpi", "tab-upright" to TAB_UPRIGHT, "tab-sideways" to TAB_SIDEWAYS
        )) {
            fun assertPaused(what: String, at: Int) { assertEquals("$name, $what", Status.PAUSED, status); assertEquals("$name, $what", "John 3:$at", reading()) }
            fun close(what: String, at: Int) { app { viewModel.setSelectedVerse(null) }; settle(20); assertPaused("$what, closed", at) }
            turn(window); app { viewModel.loadChapter("John", 3) }; app { viewModel.jumpToVerse("John", 3, 16) }; settle(30)
            tap("pill_listen", 30); assertReads("John 3:16", name)
            // The first time, a line over the reading's pill says so; not once a verse has been tapped.
            assertEquals(name, name == "phone", shows(HINT, substring = true)); assertNoEnglish("the hint")
            if (name == "phone") { shot("186-tap-hint"); assertTrue("over the pill, not under it", ui.onNodeWithText(HINT, substring = true).fetchSemanticsNode().boundsInRoot.bottom <= topOf("read_aloud_bar")) }

            // Nothing opens, and there's nothing over the page: only the verse being read is another one.
            val next = if (onPage(17)) 17 else 15
            tapVerse(next); assertReads("John 3:$next", "$name, tapped"); assertEquals(name, null, opened); assertTrue(name, whole(next)); shot("187-tapped-$name")
            assertFalse(shows(HINT, substring = true)); assertFalse(shows("John 3:16")); assertOnePill(name, reading = true)
            // (The one being read: again from its start.)
            app { voice.reach(0.5f) }; val said = voice.said.size
            tapVerse(next); assertReads("John 3:$next", "$name, tapped again"); assertEquals(name, said + 1, voice.said.size)
            tapVerse(16); assertReads("John 3:16", "$name, and back")

            // Held, it opens, and the reading pauses. Paused, a tap opens too.
            for (long in listOf(true, false)) {
                val near = if (onPage(17)) 17 else 15; val before = place(near)!!.start
                tapVerse(near, long); assertPaused("held $long", 16); assertEquals(name, near, opened); shot("188-opened-$name-$long")
                close("held $long", 16); assertEquals(name, before, place(near)!!.start, 2f)
            }

            // Scrolled off the verse being read, it's paused, and the next one tapped is read from.
            app { viewModel.resumeReading() }; settle(40); assertReads("John 3:16", "$name, played on"); assertTrue(whole(16))
            repeat(if (name == "tab-upright") 4 else 3) { drag(-400) }; assertPaused("scrolled off", 16); assertFalse(whole(16)); shot("189-scrolled-$name")
            val there = firstVerse() + 1; assertTrue("$name: $there", there > 17)
            tapVerse(there); assertReads("John 3:$there", "$name, scrolled to"); assertEquals(name, null, opened); assertTrue(name, whole(there))
            // One held there opens, and once it has, a tap does too.
            repeat(3) { drag(400) }; assertPaused("scrolled back", there); val back = firstVerse() + 1; assertTrue("$name: $back", back < there)
            tapVerse(back, long = true); assertEquals(name, back, opened); close("held after a scroll", there)
            tapVerse(back); assertEquals(name, back, opened); assertPaused("tapped after that", there); close("tapped after that", there)
            // Paused first by its own button, too.
            tap("read_aloud_play", 40); assertReads("John 3:$there", "$name, played"); tap("read_aloud_play", 10); assertPaused("its button", there)
            tapVerse(there); assertEquals(name, there, opened); close("its button", there)

            // In Blur Mode, a blurred verse tapped is read from, and the sharp one.
            app { viewModel.toggleBlurMode(); viewModel.resumeReading() }; settle(40)
            tapVerse(there - 1); assertReads("John 3:${there - 1}", "$name, Blur Mode"); assertEquals(name, null, opened); shot("189-blur-$name")
            app { viewModel.toggleBlurMode(); viewModel.stopReading() }; settle(20)
            tapVerse(firstVerse() + 1); assertTrue("$name, over", opened != null); app { viewModel.setSelectedVerse(null) }
        }
    }

    /** Beside the verse's tab, over the pill's buttons, there's nothing of the pill's: a tap there is the page's. */
    @Test fun besideThePillsTab() {
        open(); app { viewModel.readAloudSettings.markTapHintShown() }
        for ((name, window) in listOf("phone" to PHONE, "tab-upright" to TAB_UPRIGHT, "tab-sideways" to TAB_SIDEWAYS)) {
            turn(window); app { viewModel.loadChapter("John", 3) }; settle(20)
            // Read from a verse with another one behind the corner. (On the tab itself, a tap's the pill's: the page goes to the verse being read.)
            val behind = (10..20).firstNotNullOf { at ->
                app { viewModel.stopReading(); viewModel.jumpToVerse("John", 3, at) }; settle(30); tap("pill_listen", 30)
                tapAt(ui.onNodeWithTag("read_aloud_verse").fetchSemanticsNode().boundsInRoot.center); assertReads("John 3:$at", "$name, its tab")
                (1..36).firstOrNull { it != at && place(it)?.let { y -> corner().y - 8 * dp >= y.start && corner().y + 8 * dp <= y.endInclusive } == true }
            }
            shot("185-beside-the-tab-$name"); tapAt(corner()); assertReads("John 3:$behind", "$name, beside its tab")
        }
    }

    private fun tapAt(place: Offset) { ui.onRoot().performTouchInput { click(place) }; settle(30) }

    /** In the pill's cut-away corner, over its last button. */
    private fun corner() = ui.onNodeWithTag("read_aloud_bar").fetchSemanticsNode().boundsInRoot.let { Offset(it.right - 60 * dp, it.top + 16 * dp) }

    private companion object {
        const val HINT = "వినడానికి వచనాన్ని తాకండి"
    }
}

/** Whatever's done but with the reading's own buttons pauses it where it is; another chapter gone to, it's over. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class PausedByAnythingElseTest : ReadingTest() {
    private fun assertPaused(what: String) { assertEquals(what, Status.PAUSED, status); assertEquals(what, "John 3:16", reading()) }
    private fun playOn(what: String) { app { viewModel.resumeReading() }; settle(40); assertReads("John 3:16", "$what, played on"); assertTrue("$what: back at its verse", whole(16)) }

    @Test fun everythingElse() {
        open()
        runBlocking { AppDatabase.getInstance(context).bibleDao().insertCrossReferences(listOf(CrossReferenceEntity("John", 3, 17, "Romans", 5, 8, 8, votes = 9))) }
        app { viewModel.loadChapter("John", 3) }; app { viewModel.jumpToVerse("John", 3, 16) }; settle(30)
        tap("pill_listen", 60); assertReads("John 3:16", "listening")

        // Moved a little, the verse still there: it reads on.
        val was = place(16)!!.start
        drag(-90); assertReads("John 3:16", "moved a little"); assertTrue(place(16)!!.start < was - 40 * dp)
        drag(60); assertReads("John 3:16", "and back")
        // Scrolled off it, either way: paused, and the page stays where it's been put. Play goes on, back at the verse.
        for ((way, by) in listOf("down" to -400, "up" to 400)) {
            repeat(3) { drag(by) }; assertPaused("scrolled $way"); assertFalse(whole(16))
            val at = firstVerse(); settle(80); assertEquals("the page stays, scrolled $way", at, firstVerse())
            assertFalse(shows("చదివే చోటికి")); assertNoEnglish("paused, scrolled $way"); shot("192-paused-scrolled-$way")
            tap("read_aloud_play", 40); assertReads("John 3:16", "played on"); assertTrue("back at its verse", whole(16)); settle(40)
        }

        // A verse held opens; closed, it isn't read on by itself, and the page is as it was.
        val before = place(17)!!.start
        tapVerse(17, long = true); assertPaused("a verse held"); assertEquals(17, viewModel.selectedVerse.value?.number); shot("193-verse-held")
        app { viewModel.setSelectedVerse(null) }; settle(20); assertPaused("its sheet closed"); assertEquals(before, place(17)!!.start, 2f); playOn("a verse held")
        // (Read from there instead, from its sheet; and tapped, back.)
        tapVerse(17, long = true); press("ఇక్కడి నుండి విను"); settle(20); assertReads("John 3:17", "from a verse's sheet"); assertEquals(null, viewModel.selectedVerse.value)
        tapVerse(16); assertReads("John 3:16", "and back")

        // Another page. (The pill with the buttons for them is away; the phone's home screen has some of them too.)
        for (tab in listOf(NavTab.SEARCH, NavTab.VERSE_SCROLL, NavTab.HIGHLIGHTS, NavTab.SETTINGS)) {
            app { viewModel.openPage(tab) }; settle(20); assertEquals(tab, viewModel.activeTab.value); assertPaused("$tab opened")
            app { viewModel.selectTab(NavTab.READER) }; settle(30); assertPaused("back from $tab"); assertTrue(place(16) != null); playOn("$tab")
        }
        app { viewModel.setShowBookPicker(true) }; assertPaused("the books"); app { viewModel.setShowBookPicker(false) }; playOn("the books")
        app { viewModel.openCrossReferences(viewModel.verses.value[16]) }; settle(20); assertPaused("related verses")
        app { viewModel.selectTab(NavTab.READER) }; settle(20); playOn("related verses")
        app { viewModel.jumpToVerse("John", 3, 30) }; settle(20); assertPaused("another verse gone to"); assertTrue(whole(30)); playOn("another verse gone to")

        // Its own buttons don't: the bar's, the voice's page, the timer's menu, its notification; nor Blur Mode, or the phone put down.
        tap("read_aloud_timer"); assertReads("John 3:16", "the timer"); press("15 నిమిషాలు"); assertReads("John 3:16", "the timer set")
        app { viewModel.cancelSleep(); viewModel.openReadingFromNotification() }; settle(30); assertReads("John 3:16", "its notification")
        app { viewModel.toggleBlurMode() }; settle(20); assertReads("John 3:16", "Blur Mode")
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
        assertTrue("$chapter:$verse is at $at", at != null && at.start >= 0 && at.endInclusive <= topOf("read_aloud_bar"))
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
        tap("read_aloud_next", 40); assertAt("Psalms 135", 3, Status.PAUSED)
        repeat(3) { tap("read_aloud_previous", 40) }; assertAt("Psalms 134", 3, Status.PAUSED)
        // In Blur Mode, in the middle.
        app { viewModel.toggleBlurMode(); viewModel.resumeReading() }; settle(40); next(); assertAt("Psalms 135", 1)
        repeat(9) { next() }; assertAt("Psalms 135", 10)
        place(10)!!.let { assertEquals("in the middle", height / 2f, (it.start + it.endInclusive) / 2, 60 * dp) }
    }
}

/**
 * One pill at a time: the reading's from Listen until it's over, playing or paused, in full whatever's done meanwhile, in
 * the chapter's own pill's place; then that one again.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class OnePillTest : ReadingTest() {
    @Test fun fromListenToTheEnd() {
        open()
        for ((name, window) in listOf(
            "phone" to PHONE, "small" to "w320dp-h568dp-xhdpi", "sideways" to "w852dp-h393dp-land-420dpi", "tab-upright" to TAB_UPRIGHT, "tab-sideways" to TAB_SIDEWAYS
        )) {
            turn(window); app { viewModel.loadChapter("John", 3) }; app { viewModel.jumpToVerse("John", 3, 16) }; settle(30)
            assertOnePill("$name, before", reading = false)
            val bottom = bottomOf("fullscreen_floating_bar")
            tap("pill_listen", 8); assertEquals(Status.PLAYING, status); assertEquals(name, bottom, bottomOf("read_aloud_bar"), 1f)
            fun pill() = ui.onNodeWithTag("read_aloud_bar").fetchSemanticsNode().boundsInRoot
            val at = pill()
            fun stays(what: String, on: Status) { assertEquals("$name, $what", on, status); assertOnePill("$name, $what", reading = true); assertEquals("$name, $what", at, pill()) }
            stays("listening", Status.PLAYING); shot("196-one-pill-$name")

            // However long it reads, and wherever the page is put; and so while it's paused.
            settle(60); stays("a while after", Status.PLAYING); shot("196-one-pill-$name-after")
            drag(-60, steps = 5); stays("scrolled on", Status.PLAYING); settle(50); stays("let go", Status.PLAYING)
            pullDown(); stays("scrolled up", Status.PLAYING)
            app { viewModel.pauseReading() }; stays("paused", Status.PAUSED)
            drag(-60, steps = 5); stays("paused, scrolled on", Status.PAUSED); settle(50); stays("paused, let go", Status.PAUSED)
            // A verse tapped then opens at once.
            ui.onNodeWithTag("verse_item_16").performTouchInput { down(centerRight.copy(x = centerRight.x * 0.4f)); up() }; settle(25)
            assertEquals(name, 16, viewModel.selectedVerse.value?.number); app { viewModel.setSelectedVerse(null) }; stays("a verse closed", Status.PAUSED)
            app { viewModel.openPage(NavTab.SEARCH) }; settle(20); app { viewModel.selectTab(NavTab.READER) }; settle(20); stays("back from Search", Status.PAUSED)

            // Its End brings back the chapter's, the page scrolled on or not.
            drag(-60, steps = 5)
            tap("read_aloud_end", 8); assertEquals(Status.IDLE, status); assertOnePill("$name, ended", reading = false); assertEquals(name, bottom, bottomOf("fullscreen_floating_bar"), 1f)
            // And so does another chapter gone to.
            tap("pill_listen", 8); assertOnePill("$name, again", reading = true); drag(-60, steps = 5); app { viewModel.nextChapter() }; settle(20)
            assertEquals("John 4", page()); assertOnePill("$name, the next chapter", reading = false)
        }
    }

    /** Read to its end, the chapter's pill is back, the next chapter offered over it, and the last verse whole over both. */
    @Test fun aChapterReadThrough() {
        open()
        for ((letters, chapter) in listOf(1f to ("John" to 3), 1f to ("Deuteronomy" to 34), 1.5f to ("Deuteronomy" to 34))) {
            val (book, number) = chapter
            RuntimeEnvironment.setFontScale(letters); turn(PHONE); phoneBar(48)
            app { viewModel.loadChapter(book, number) }; settle(20)
            val last = viewModel.verses.value.size
            app { viewModel.readChapterAloud(book, number, last) }; settle(40); toTheEnd(); assertEquals("$book $number:$last", reading()); assertOnePill("$book, its last verse", reading = true)
            app { voice.finish() }; settle(10)
            assertEquals(Status.IDLE, status); assertOnePill("$book, read through", reading = false); assertTrue(shows("తర్వాతి అధ్యాయం"))
            assertNoEnglish("read through"); shot("197-read-through-$book-$letters")
            val offer = topOf("next_chapter_offer")
            assertTrue("$book $number:$last ends at ${place(last)}, what's offered starts at $offer", place(last)!!.endInclusive <= offer)
            press("తర్వాతి అధ్యాయం"); settle(20); assertEquals("${tr(book)} next", 1, viewModel.readAloudState.value.verse?.verse); assertOnePill("the next chapter read", reading = true)
            app { viewModel.stopReading() }
        }
        RuntimeEnvironment.setFontScale(1f)
    }
}

/** The reading's pill never hides what's being read: each verse is whole over it, or, one longer than the page there, its words as they're read. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class LongVersesTest : ReadingTest() {
    @Test fun theWordsBeingReadAreSeen() {
        open()
        for ((name, window, letters) in listOf(
            Triple("phone", PHONE, 1f), Triple("large", PHONE, 1.5f), Triple("sideways", "w852dp-h393dp-land-420dpi", 1f), Triple("blurred", PHONE, 1.2f)
        )) {
            RuntimeEnvironment.setFontScale(letters); turn(window); phoneBar(48)
            if (name == "blurred") app { viewModel.toggleBlurMode() }
            app { viewModel.loadChapter("Jeremiah", 44) }; settle(20)
            app { viewModel.readChapterAloud("Jeremiah", 44, 11) }; settle(20)
            var longer = 0
            // The second is the longest; and by the third the page has been moved along it.
            for (verse in 11..13) {
                for (tenth in 0..9) {
                    app { voice.reach(tenth / 10f) }
                    assertEquals("Jeremiah 44:$verse", reading()); assertEquals(Status.PLAYING, status)
                    val at = place(verse)!!; val high = at.endInclusive - at.start; val pill = topOf("read_aloud_bar")
                    val words = at.start + high * tenth / 10
                    if (high > pill - 40 * dp) longer++
                    if (high <= pill - 40 * dp) assertTrue("$name, $verse: at $at, the pill at $pill", at.start >= 0 && at.endInclusive <= pill)
                    else assertTrue("$name, $verse, $tenth tenths read: $words of $at, the pill at $pill", words >= -1 && (words <= pill - 60 * dp || at.endInclusive <= pill))
                    if (verse == 12 && tenth in listOf(0, 9)) shot("198-long-verse-$name-$tenth")
                }
                app { voice.finish() }; settle(20)
            }
            assertTrue("$name: longer than the page", longer > 0)
            app { viewModel.stopReading() }
        }
        app { viewModel.toggleBlurMode() }; RuntimeEnvironment.setFontScale(1f)
    }
}
