package com.example.mybible

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.KeyEvent
import android.view.inspector.WindowInspector
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import com.example.mybible.audio.ReadAloudState
import com.example.mybible.audio.Recordings
import com.example.mybible.model.ThemeMode
import com.example.mybible.ui.NavTab
import com.example.mybible.ui.Room
import com.example.mybible.ui.components.BIBLE_BOOKS
import com.example.mybible.versescroll.VerseFeedCard
import com.example.mybible.versescroll.VerseSource
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// A usual Tab (10.9 inches), turned each way, and a phone turned each way.
internal const val TAB_SIDEWAYS = "w1280dp-h800dp-land-hdpi"
internal const val TAB_UPRIGHT = "w800dp-h1280dp-port-hdpi"

/** On a Tab: sideways, the chapter with what's opened from it beside it; upright, one page. */
abstract class TabTest : AppTest() {
    protected fun reading() = "${viewModel.currentBook.value} ${viewModel.currentChapter.value}"
    protected fun beside() = tagged("side_page")
    protected fun back() { activity.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }; settle(25) }
    protected fun close() { ui.onNodeWithTag("close_beside").performClick(); settle(25) }
    /** Opens [page] from the pill: Search and Verse Scroll on it, the others in its menu. */
    protected fun open(page: String) {
        val button = when (page) { "వెతుకు" -> "pill_search"; "వచన స్క్రోల్" -> "pill_verse_scroll"; else -> "pill_menu" }
        ui.onNodeWithTag(button).performClick(); settle(20)
        if (button == "pill_menu") press(page)
    }

    /** Where verse [n] of the chapter is down the screen; null when it isn't on it. */
    protected fun top(n: Int): Float? = ui.onAllNodes(hasTestTag("verse_item_$n")).fetchSemanticsNodes()
        .firstOrNull { it.boundsInRoot.height > 0 }?.positionInRoot?.y

    /** The first verse with its top on screen. */
    protected fun firstVerse(): Int = (1..176).first { (top(it) ?: -1f) >= 0f }

    protected fun tapVerse(n: Int) {
        ui.onNodeWithTag("verse_item_$n").performTouchInput { down(centerRight.copy(x = centerRight.x * 0.4f)); up() }; settle(25)
    }

    protected fun scrollChapter() { ui.onNodeWithTag("reader_verses_list").performTouchInput { swipeUp(durationMillis = 800) }; settle(40) }

    /** Taps what says [words] on the page beside. */
    protected fun pick(words: String) { ui.onAllNodes(hasText(words, substring = true)).onFirst().performClick(); settle(40) }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class VerseBesideTest : TabTest() {
    @Test fun coloursAndRelatedVersesBesideTheChapter() {
        open()
        app { viewModel.loadChapter("John", 3) }; settle(20)
        assertFalse(beside())
        scrollChapter()
        val tapped = firstVerse() + 2
        val was = top(tapped)!!
        // (Scrolled, the bar's away: the first tap brings it back.)
        tapVerse(tapped); assertFalse(beside())
        tapVerse(tapped); assertTrue(beside())
        assertEquals("the verse tapped stays where it was", was, top(tapped)!!, 2f)
        assertNoEnglish("a verse beside the chapter"); shot("100-verse-beside")

        // Another verse tapped while its colors are there: that one's instead. A color marks it, and they stay.
        val next = tapped + 1
        val nextWas = top(next)!!
        tapVerse(next)
        assertEquals(next, viewModel.selectedVerse.value?.number)
        assertEquals(nextWas, top(next)!!, 2f)
        ui.onNodeWithText("వాగ్దానం").performClick(); settle()
        assertEquals(listOf(next), runBlocking { viewModel.highlights.first() }.filter { it.book == "John" && it.chapter == 3 }.map { it.verse })
        assertTrue(beside())
        press("మూసివేయి")
        assertFalse(beside())
        assertEquals("the chapter stays where it was", nextWas, top(next)!!, 2f)

        // A related verse: its chapter beside the list of them all.
        app { viewModel.jumpToVerse("John", 3, 16) }; settle(30)
        tapVerse(16); settle(20)
        assertTrue(shows("సంబంధిత వచనాలు")); shot("101-verse-and-links")
        pick("అయితే దేవుడు మనయెడల తన ప్రేమను")
        assertEquals("Romans 5", reading()); assertTrue(beside())
        assertNoEnglish("a related verse opened"); shot("102-link-opened")
        pick("మనము ఆయన ద్వారా జీవించునట్లు")
        assertEquals("1 John 4", reading()); assertTrue(beside())
        // Back: to the verse they go with, the list still there; and again: only the chapter.
        back(); assertEquals("John 3", reading()); assertTrue(beside()); assertTrue(top(16) != null)
        back(); assertEquals("John 3", reading()); assertFalse(beside()); assertTrue(top(16) != null)

        // Its × leaves the chapter gone to.
        tapVerse(16); settle(20); pick("అయితే దేవుడు మనయెడల తన ప్రేమను")
        close(); assertEquals("Romans 5", reading()); assertFalse(beside()); assertTrue(top(8) != null)
        // And Back has nothing more to go back to: the app's own.
        assertEquals(null, viewModel.shownDetour.value)
    }
}

/** Every verse that others go with has its dagger, whole, and a tap on it lists them: nothing's downloaded first. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class DaggerTest : TabTest() {
    @Test fun byItsVerseAndTapped() {
        open()
        app { viewModel.loadChapter("John", 3) }; settle(20)
        for (n in 1..6) assertTrue("John 3:$n's dagger", tagged("xref_marker_$n"))
        shot("103-daggers")
        ui.onNodeWithTag("xref_marker_3").performClick(); settle(30)
        assertTrue(beside()); assertTrue(shows("సంబంధిత వచనాలు")); assertTrue("2 Corinthians 5:17", shows("కాగా ఎవడైనను క్రీస్తునందున్నయెడల", substring = true))
        assertNoEnglish("a verse's related verses"); shot("104-dagger-tapped")
        close()

        // However large the letters are set, beside the longest numbers too.
        for (window in listOf(TAB_SIDEWAYS, "w320dp-h640dp-xhdpi")) for (letters in listOf(1f, 1.5f, 2f)) {
            RuntimeEnvironment.setFontScale(letters); turn(window)
            app { viewModel.loadChapter("Psalms", 119) }; app { viewModel.jumpToVerse("Psalms", 119, 105) }; settle(30)
            val at = "$window, letters $letters"
            val (number, dagger, words) = ui.onNodeWithTag("verse_item_105", useUnmergedTree = true).fetchSemanticsNode().texts()
            assertEquals(at, "105", number.config[SemanticsProperties.Text].single().text)
            for (part in listOf(number, dagger)) with(part.laidOut()) { assertTrue("$at: ${layoutInput.text} whole", lineCount == 1 && size.width >= multiParagraph.maxIntrinsicWidth) }
            assertTrue("$at: the dagger after the number", dagger.boundsInRoot.left >= number.boundsInRoot.right)
            assertTrue("$at: and before the words", dagger.boundsInRoot.right <= words.boundsInRoot.left)
            shot("105-dagger-${window.substringBefore('-')}-$letters")
        }
        RuntimeEnvironment.setFontScale(1f)
    }

    private fun SemanticsNode.texts(): List<SemanticsNode> = if (SemanticsProperties.Text in config) listOf(this) else children.flatMap { it.texts() }
    private fun SemanticsNode.laidOut() = mutableListOf<TextLayoutResult>().also { config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class ListsBesideTest : TabTest() {
    @Test fun searchBesideTheChapter() {
        open()
        app { viewModel.loadChapter("Psalms", 119) }; settle(20)
        repeat(3) { scrollChapter() }
        val at = firstVerse(); val was = top(at)!!
        open("వెతుకు"); settle(20)
        assertTrue(beside()); assertTrue(tagged("search_input_field"))
        assertEquals("the chapter stays where it was", was, top(at)!!, 2f)
        ui.onNodeWithTag("search_input_field").performTextInput("ప్రేమించెను"); settle(60)
        val found = viewModel.searchOutcome.value.hits.map { it.verse }
        assertTrue(found.size > 3)
        assertNoEnglish("Search beside the chapter"); shot("110-search-beside")

        // One result after another, the list there all along.
        for (verse in found.take(3)) {
            pick(verse.text.take(30))
            assertEquals("${verse.book} ${verse.chapter}", reading()); assertTrue(beside())
            assertTrue("${verse.number} in view", top(verse.number) != null)
            assertTrue(tagged("search_input_field"))
        }
        shot("111-result-opened")
        // A verse there has its own colors over the list, and closed, the list is back.
        tapVerse(found[2].number); assertFalse(tagged("search_input_field"))
        press("మూసివేయి"); assertTrue(tagged("search_input_field"))
        // Back: where the chapter was (the verse at the top now whole), with the list; and again, without it.
        back(); assertEquals("Psalms 119", reading()); assertTrue(beside()); assertTrue("at $at, now ${firstVerse()}", firstVerse() in at - 1..at)
        back(); assertEquals("Psalms 119", reading()); assertFalse(beside()); assertTrue("at $at, now ${firstVerse()}", firstVerse() in at - 1..at)

        // Opened again (to an empty box), a result picked, and closed: the chapter gone to stays.
        open("వెతుకు"); settle(20)
        assertEquals("", viewModel.searchQuery.value)
        app { viewModel.onSearchQueryChanged("ప్రేమించెను") }; settle(60); pick(found[0].text.take(30))
        close(); assertEquals("${found[0].book} ${found[0].chapter}", reading()); assertFalse(beside())
        assertEquals(null, viewModel.shownDetour.value)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class PagesOverTwoTest : TabTest() {
    @Test fun oneListAfterAnotherAndPagesOverThem() {
        open()
        app { viewModel.loadChapter("John", 3) }
        app { viewModel.addHighlightColor("John", 3, 16, "#F1F1B1"); viewModel.addHighlightColor("Psalms", 23, 1, "#B1F1B1") }
        open("రంగు వేసిన వచనాలు"); settle(20)
        assertTrue(beside()); assertTrue(shows("రంగు వేసిన వచనాలు"))
        pick("యెహోవా నా కాపరి"); assertEquals("Psalms 23", reading()); assertTrue(beside())
        assertNoEnglish("highlighted verses beside the chapter"); shot("120-highlights-beside")

        // Settings over them, and Verse Scroll: back to the same two pages.
        open("సెట్టింగులు")
        assertEquals(NavTab.SETTINGS, viewModel.activeTab.value); assertFalse(beside())
        ui.onNodeWithTag("back_to_reader").performClick(); settle(20)
        assertTrue(beside()); assertEquals("Psalms 23", reading())
        app { viewModel.verseScroll.dismissHint() }
        open("వచన స్క్రోల్"); settle(20)
        assertEquals(NavTab.VERSE_SCROLL, viewModel.activeTab.value); assertFalse(beside())
        back(); settle(20); assertTrue(beside()); assertEquals("Psalms 23", reading())

        // Search opened from a verse the highlights led to: over them, and Back goes back through both.
        open("వెతుకు"); settle(20)
        assertTrue(tagged("search_input_field"))
        app { viewModel.onSearchQueryChanged("యోహాను 3:16") }; settle(60)
        pick("దేవుడు లోకమును ఎంతో ప్రేమించెను"); assertEquals("John 3", reading())
        back(); assertEquals("Psalms 23", reading()); assertTrue(tagged("search_input_field"))
        back(); assertEquals("Psalms 23", reading()); assertTrue(beside()); assertFalse(tagged("search_input_field"))
        back(); assertEquals("John 3", reading()); assertTrue(beside())
        back(); assertFalse(beside()); assertEquals(null, viewModel.shownDetour.value)
        // With nothing picked, one list gives way to another, and × on it leaves none.
        open("వెతుకు"); settle(20); open("రంగు వేసిన వచనాలు"); settle(20)
        assertTrue(beside()); assertFalse(tagged("search_input_field"))
        close(); assertFalse(beside()); assertEquals("John 3", reading())
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_UPRIGHT)
class TurnedTest : TabTest() {
    @Test fun turningKeepsThePlace() {
        open()
        app { viewModel.loadChapter("Psalms", 119) }; settle(20)
        repeat(4) { scrollChapter() }
        val at = firstVerse()
        turn(TAB_SIDEWAYS); assertTrue("verse $at still there, now from ${firstVerse()}", at in firstVerse() - 1..firstVerse() + 1)
        turn(TAB_UPRIGHT); assertTrue("verse $at still there, now from ${firstVerse()}", at in firstVerse() - 1..firstVerse() + 1)

        // The book list, at a book's chapters, and at a chapter's verses.
        app { viewModel.loadChapter("John", 3) }; settle(20)
        ui.onNodeWithTag("pill_book_chapter").performClick(); settle()
        ui.onNodeWithTag("book_row_Ruth").performClick(); settle()
        assertTrue(tagged("chapter_btn_4")); assertFalse(tagged("chapter_btn_5"))
        turn(TAB_SIDEWAYS); assertTrue(tagged("chapter_btn_4")); assertFalse(tagged("chapter_btn_5"))
        ui.onNodeWithTag("chapter_btn_2").performClick(); settle(20); assertTrue(tagged("verse_btn_23"))
        turn(TAB_UPRIGHT); assertTrue(tagged("verse_btn_23"))
        ui.onNodeWithTag("verse_btn_12").performClick(); settle(30)
        assertEquals("Ruth 2", reading()); assertTrue(top(12) != null)

        // A verse's sheet is its page beside the chapter, and the sheet again.
        app { viewModel.clearVerseFocus(); viewModel.loadChapter("John", 3) }; settle(30)
        tapVerse(2); assertTrue(shows("వాగ్దానం")); assertFalse(beside())
        turn(TAB_SIDEWAYS); assertTrue(shows("వాగ్దానం")); assertTrue(beside())
        turn(TAB_UPRIGHT); assertTrue(shows("వాగ్దానం")); assertFalse(beside())
        app { viewModel.setSelectedVerse(null) }

        // Reading aloud goes on without starting its verse over.
        app { viewModel.readChapterAloud("John", 3, 5) }; settle(20)
        val said = voice.said.size
        turn(TAB_SIDEWAYS); assertEquals(said, voice.said.size); assertEquals("యోహాను 3:5", com.example.mybible.edition.tr(viewModel.readAloudState.value.verse!!.label))
        app { viewModel.stopReading() }

        // A result looked up sideways, beside its list: upright, the chapter with the way back to the list, as on a
        // phone; and sideways again, both.
        open("వెతుకు"); settle(20)
        app { viewModel.onSearchQueryChanged("ప్రేమించెను") }; settle(60)
        val found = viewModel.searchOutcome.value.hits[1].verse
        turn(TAB_UPRIGHT)
        assertEquals("with none picked, the list has the page", NavTab.SEARCH, viewModel.activeTab.value); assertTrue(tagged("search_input_field")); assertFalse(beside())
        turn(TAB_SIDEWAYS); assertTrue(beside()); assertTrue(tagged("search_input_field"))
        pick(found.text.take(30)); assertEquals("${found.book} ${found.chapter}", reading())
        turn(TAB_UPRIGHT); assertFalse(beside()); assertFalse(tagged("search_input_field")); assertTrue(top(found.number) != null)
        assertNoEnglish("the way back to the list"); shot("130-way-back")
        turn(TAB_SIDEWAYS); assertTrue(beside()); assertTrue(tagged("search_input_field")); assertTrue(top(found.number) != null)
        back(); assertEquals("John 3", reading()); back(); assertFalse(beside())

        // Verse Scroll stays on its card.
        val scroll = viewModel.verseScroll
        app { scroll.dismissHint(); viewModel.openVerseScroll(); scroll.choose(VerseSource.Chapter("John", 3)) }; settle(60)
        repeat(3) { ui.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; settle(30) }
        val card = scroll.currentIndex
        assertTrue(card > 0)
        turn(TAB_SIDEWAYS); assertEquals(card, scroll.currentIndex); shot("131-scroll-sideways")
    }
}

/** A Tab's screen is sideways for the app however it's held, until that's turned off in Settings; a phone's never is. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_UPRIGHT)
class SidewaysTest : TabTest() {
    private fun assertSideways(what: String, on: Boolean) = assertEquals(
        what, if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, activity.requestedOrientation
    )

    @Test fun onATab() {
        open(); assertSideways("opened, held upright", true)
        turn(TAB_SIDEWAYS); assertSideways("turned", true)
        app { viewModel.openPage(NavTab.SETTINGS) }; settle(20)
        assertNoEnglish("its setting"); shot("132-always-sideways")
        fun flip() { ui.onNode(hasClickAction() and hasAnyAncestor(hasTestTag("settings_always_sideways"))).performClick(); settle(20) }
        flip(); assertSideways("turned off", false)
        turn(TAB_UPRIGHT); assertSideways("and upright", false); shot("132-always-sideways-off")
        flip(); assertSideways("on again", true)
        // A Tab nearly as wide as it's high is still one; a folding phone's opened screen isn't, nor any phone's.
        for ((window, on) in listOf(
            "w1024dp-h768dp-land-xhdpi" to true, "w601dp-h1007dp-port-hdpi" to true, "w673dp-h841dp-port-420dpi" to false, "w841dp-h673dp-land-420dpi" to false,
            "w393dp-h852dp-420dpi" to false, "w852dp-h393dp-land-420dpi" to false
        )) {
            turn(window); assertSideways(window, on)
            app { viewModel.openPage(NavTab.SETTINGS) }; settle(20); assertEquals(window, on, shows("ఎప్పుడూ అడ్డంగా"))
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class AllBooksTest : TabTest() {
    private fun row(book: String) = ui.onAllNodes(hasTestTag("book_row_$book") or (hasTestTag("book_row_current") and hasText(com.example.mybible.edition.tr(book))), useUnmergedTree = false).fetchSemanticsNodes().single()

    @Test fun everyBookInSightAndNoNameCut() {
        open()
        app { viewModel.loadChapter("Revelation", 3) }; settle(20)
        app { viewModel.setShowBookPicker(true) }
        // Tabs from 8 inches to 14.6, each way up, and half of one's screen beside another app.
        for ((name, window, inSight) in listOf(
            Triple("usual-sideways", TAB_SIDEWAYS, true), Triple("usual-upright", TAB_UPRIGHT, true),
            Triple("small-sideways", "w1007dp-h601dp-land-hdpi", false), Triple("small-upright", "w601dp-h1007dp-port-hdpi", false),
            Triple("large-sideways", "w1480dp-h924dp-land-hdpi", true), Triple("large-upright", "w924dp-h1480dp-port-hdpi", true),
            Triple("half", "w640dp-h800dp-port-hdpi", false)
        )) {
            turn(window)
            val page = ui.onNodeWithTag("picker_close").fetchSemanticsNode().root!!.semanticsOwner.rootSemanticsNode.boundsInRoot
            val rows = BIBLE_BOOKS.associateWith { row(it) }
            for ((book, node) in rows) {
                val drawn = ArrayList<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!(drawn)
                for (words in drawn) assertTrue("$name: $book cut", words.lineCount == 1 && words.multiParagraph.intrinsics.maxIntrinsicWidth <= words.size.width + 1)
                if (inSight) assertTrue("$name: $book in sight", node.boundsInRoot.bottom <= page.bottom && node.boundsInRoot.height > 0 && node.boundsInRoot.height == node.size.height.toFloat())
            }
            val current = rows.getValue("Revelation")
            assertTrue("$name: the book being read in sight", current.boundsInRoot.height == current.size.height.toFloat() && current.boundsInRoot.bottom <= page.bottom)
            assertNoEnglish("the books on a Tab"); shot("140-books-$name")
        }
    }
}

/** Verse Scroll on a Tab. */
abstract class TabScrollTest : TabTest() {
    protected val scroll get() = viewModel.verseScroll
    private val dp get() = activity.resources.displayMetrics.density

    /** Opens Verse Scroll at [book] [chapter]. */
    protected fun scroll(book: String, chapter: Int) {
        app { scroll.dismissHint(); viewModel.openVerseScroll(); scroll.choose(VerseSource.Chapter(book, chapter)) }; settle(60)
    }

    /** Back, over a sheet: a window of its own. */
    protected fun closeSheet(steps: Int = 25) {
        app { WindowInspector.getGlobalWindowViews().last().let { v -> for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) v.dispatchKeyEvent(KeyEvent(a, KeyEvent.KEYCODE_BACK)) } }
        settle(steps)
    }

    protected fun ClosedFloatingPointRange<Float>.span() = endInclusive - start

    protected fun swipeOn() { ui.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; settle(50) }
    protected fun card() = scroll.cards[scroll.currentIndex] as VerseFeedCard

    /** Where what says (or is called) [name] is, left to right and top to bottom, in dp. */
    protected fun place(name: String): Pair<ClosedFloatingPointRange<Float>, ClosedFloatingPointRange<Float>> {
        val at = ui.onAllNodes(hasText(name, substring = true) or hasContentDescription(name)).fetchSemanticsNodes().first { it.boundsInRoot.height > 0 && it.boundsInRoot.top >= 0 }.boundsInRoot
        return at.left / dp..at.right / dp to at.top / dp..at.bottom / dp
    }

    /** The size, in sp, of the words of the verse on screen that starts with [start], and what's shown of it. */
    protected fun verse(start: String): Pair<Float, String> {
        val node = ui.onAllNodes(hasText(start, substring = true)).fetchSemanticsNodes().first { it.boundsInRoot.height > 0 && it.boundsInRoot.top >= 0 }
        val drawn = ArrayList<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!(drawn)
        assertFalse("$start: cut at its edges", drawn.single().hasVisualOverflow)
        return drawn.single().layoutInput.style.fontSize.value to drawn.single().layoutInput.text.text
    }

    protected companion object {
        const val COLOUR = "ఈ వచనానికి రంగు వేయండి"
        const val SEND = "ఈ వచనాన్ని బొమ్మగా పంపండి"
        const val ITS_SETTINGS = "వచన స్క్రోల్ సెట్టింగులు"
        const val WALLPAPER = "వాల్‌పేపర్"
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class OwnPictureTest : TabScrollTest() {
    /** The yellow lines at a picture's four edges (see PicturesFolder), each in sight. */
    private fun assertWhole(screen: Bitmap, across: IntRange) {
        fun yellow(x: Int, y: Int) = screen.getPixel(x, y).let { Color.red(it) > 200 && Color.green(it) > 200 && Color.blue(it) < 90 }
        val y = screen.height / 2; val x = (across.first + across.last) / 2
        assertTrue("its left edge", yellow(across.first + 3, y)); assertTrue("its right edge", yellow(across.last - 3, y))
        assertTrue("its top", yellow(x, 3)); assertTrue("its bottom", yellow(x, screen.height - 4))
        assertFalse("nothing but its words beside it", yellow(across.last + 6, y))
    }

    @Test fun yourPictureWholeBesideTheWords() {
        open()
        app { scroll.pictures.choose(PicturesFolder.of(context, Triple("Psalms 23.1.png", 1080, 1920), Triple("Psalms 23.2.png", 1024, 1536), Triple("Psalms 23.3.png", 1536, 1024))) }; settle(40)
        // The first time, what a double-tap does is told beside the picture too.
        app { viewModel.openVerseScroll(); scroll.choose(VerseSource.Chapter("Psalms", 23)) }; settle(60); shot("149-hint-beside-picture")
        for (part in listOf("రంగు ఎంచుకోవడానికి", "సరే")) assertTrue("$part, ${place(part).first}", place(part).first.start >= 450f)
        scroll("Psalms", 23)
        // 9:16, as tall as the screen: 450 of its 1280 dp, at the left. The words and the bars are in the rest, and the
        // verse is there at once: with the picture beside it, there's no look at the picture first.
        assertWhole(shot("150-own-picture"), 0 until 675)
        assertTrue(shows("యెహోవా నా కాపరి", substring = true)); assertFalse(scroll.holdsVerse(card()))
        for (part in listOf("యెహోవా నా కాపరి", COLOUR, SEND, ITS_SETTINGS, "లోతుగా")) assertTrue("$part, ${place(part).first}", place(part).first.let { it.start >= 450f && it.endInclusive <= 1280f })
        assertNoEnglish("your picture beside the words")
        press(COLOUR)
        for (colour in listOf("ప్రేమ", "ప్రార్థన")) assertTrue(place(colour).first.start >= 450f)
        press("ప్రేమ"); settle(20)

        // 2:3: wider, and still whole.
        swipeOn(); assertEquals(2, card().content.ref.verse)
        assertWhole(shot("151-own-picture-wider"), 0 until 800)
        for (part in listOf("పచ్చికగల చోట్లను", COLOUR)) assertTrue(place(part).first.start >= 533f)

        // Its wallpaper: the Tab's shape, the words beside the picture there too.
        press(SEND); settle(40); press(WALLPAPER); settle(40)
        assertTrue(shows("ట్యాబ్")); assertNoEnglish("sharing on a Tab"); shot("152-own-wallpaper"); closeSheet()

        // One that's wider than it's tall has under half of the screen: the words need the rest.
        swipeOn(); shot("153-own-picture-sideways")
        assertTrue(place("నా ప్రాణమునకు").first.start >= 1280 * 0.45f)

        // Upright, the same card, its picture behind the words, as on a phone.
        turn(TAB_UPRIGHT); settle(40)
        assertEquals(3, card().content.ref.verse); assertTrue(shows("నా ప్రాణమునకు", substring = true)); shot("154-own-picture-upright")
        assertTrue(scroll.sceneFor(card(), Room.PAGE)!!.own)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class PhotoAtTheLeftTest : TabScrollTest() {
    /** How bright [picture] is from [across] to its left, on average, 0 to 255. */
    private fun bright(picture: Bitmap, across: Int = picture.width): Double {
        val points = (1..30).flatMap { i -> (1..30).map { j -> picture.getPixel(across * i / 31, picture.height * j / 31) } }
        return points.map { (Color.red(it) + Color.green(it) + Color.blue(it)) / 3.0 }.average()
    }

    @Test fun thePhonesPhotoAtTheLeftAndLargerWords() {
        open()
        scroll("Psalms", 23)
        // The photo a phone has, 9:16 and as tall as the screen, at its left, with none of the dimming it has behind words;
        // beside it, the plain page.
        val photo = scroll.sceneFor(card(), Room.WIDE)!!.id
        for (room in listOf(Room.PAGE, Room.PHONE)) assertEquals(photo, scroll.sceneFor(card(), room)!!.id)
        val screen = shot("159-photo-at-the-left"); val itself = scroll.cachedImage(photo)!!.asAndroidBitmap()
        assertTrue(itself.height > itself.width)
        assertTrue("${bright(screen, 675)}, ${bright(itself)}", bright(screen, 675) > bright(itself) * 0.8)
        assertEquals(setOf(screen.getPixel(1919, 600)), (4 until screen.height step 40).map { screen.getPixel(680, it) }.toSet())
        val (letters, _) = verse("యెహోవా నా కాపరి"); assertTrue("$letters", letters in 26f * 1.35f..26f * 1.46f)
        for (part in listOf("యెహోవా నా కాపరి", "చదివే పేజీకి తిరిగి వెళ్ళు", ITS_SETTINGS, COLOUR, SEND)) assertTrue("$part, ${place(part).first}", place(part).first.let { it.start >= 450f && it.endInclusive <= 1280f })
        // The buttons larger than a phone's (92 dp by 71) and easy to press, and together in the middle of what's left; the color
        // box too, no wider than suits it.
        for (button in listOf(COLOUR, "అధ్యాయంలో చదవండి", SEND)) place(button).let { (across, down) -> assertTrue("$button: $across, $down", across.span() in 109f..112f && down.span() in 83f..88f) }
        for (button in listOf("చదివే పేజీకి తిరిగి వెళ్ళు", ITS_SETTINGS)) place(button).let { (across, down) -> assertTrue("$button: $across, $down", across.span() in 43f..44f && down.span() in 50f..51f) }
        assertEquals(450f + 1280f, place(COLOUR).first.start + place(SEND).first.endInclusive, 4f)
        assertTrue(place(SEND).first.endInclusive - place(COLOUR).first.start <= 690f)
        press(COLOUR); shot("160-colours")
        assertTrue(place("ప్రేమ").first.start > 450f && place("ప్రార్థన").first.endInclusive < 1280f)
        // Turned, it's still open.
        turn(TAB_UPRIGHT); assertTrue(shows("ప్రార్థన")); assertEquals(26f * 1.38f, verse("యెహోవా నా కాపరి").first, 0.1f)
        press("ప్రార్థన"); settle(30); assertEquals(listOf(1), runBlocking { viewModel.highlights.first() }.filter { it.book == "Psalms" && it.chapter == 23 }.map { it.verse })

        // Share, for the same card, through a turn; and its wallpaper in the shape the Tab's held.
        press(SEND); settle(40); press(WALLPAPER); settle(40); shot("161-wallpaper-upright")
        turn(TAB_SIDEWAYS); settle(40)
        assertTrue(shows("కీర్తనలు 23:1 పంపు")); assertTrue(shows("ట్యాబ్‌లో సేవ్ చేయి")); shot("162-wallpaper-sideways"); closeSheet()
        press(ITS_SETTINGS); assertTrue(shows("బొమ్మల పేజీ")); turn(TAB_UPRIGHT); assertTrue(shows("బొమ్మల పేజీ")); closeSheet(); assertFalse(shows("బొమ్మల పేజీ"))
        turn(TAB_SIDEWAYS)

        // The Bible's longest verse: smaller, but none of it cut.
        scroll("2 Chronicles", 2)
        while (card().content.ref.verse < 14) swipeOn()
        val words = card().content.lines.single().text
        val (size, shown) = verse(words.take(20)); shot("163-longest-verse")
        assertEquals(words, shown); assertTrue("$size", size in 26f..34f)
    }
}

/** On a Tab held sideways the title and the buttons go faint a while after the last touch, for the verse alone to stand out. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class OnlyTheVerseTest : TabScrollTest() {
    /** What's beside the picture, where there is one. */
    private var from = 460f

    /** How strongly the title and the buttons show this moment against the page, as shares of how strongly the verse does. */
    private fun shown(): Pair<Float, Float> {
        val window = activity.window.decorView; val dp = window.resources.displayMetrics.density
        val screen = Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888).also { window.draw(Canvas(it)) }
        val left = (from * dp).toInt(); val page = Color.green(screen.getPixel(screen.width - 2, screen.height / 2))
        fun strongest(top: Float, bottom: Float): Float {
            val part = IntArray((screen.width - left) * ((bottom - top) * dp).toInt())
            screen.getPixels(part, 0, screen.width - left, left, (top * dp).toInt(), screen.width - left, part.size / (screen.width - left))
            return part.maxOf { abs(Color.green(it) - page) }.toFloat()
        }
        val high = screen.height / dp; val verse = strongest(high * 0.3f, high * 0.6f)
        assertTrue("the verse itself: $verse", verse > 150f)
        return strongest(0f, 60f) / verse to strongest(high - 95f, high) / verse
    }

    private fun assertFaint(whenever: String, faint: Boolean, left: ClosedFloatingPointRange<Float> = 0.3f..0.42f) {
        val (title, buttons) = shown()
        for (part in listOf(title, buttons)) assertTrue("$whenever: the title $title, the buttons $buttons", if (faint) part in left else part > 0.85f)
    }

    @Test fun theTitleAndTheButtonsGoFaint() {
        open()
        app { scroll.dismissHint(); viewModel.openVerseScroll(); scroll.choose(VerseSource.Chapter("Psalms", 23)) }
        assertFaint("just opened", false)
        settle(40); assertFaint("left alone", true); shot("164-only-the-verse")

        // Faint, a button works at the first touch, and they stay as long as what it opened is open.
        press(COLOUR); assertTrue(shows("ప్రార్థన")); settle(45); assertFaint("choosing a colour", false)
        press("ప్రేమ"); assertFalse(shows("ప్రార్థన")); assertFaint("a colour chosen", false)
        settle(45); assertFaint("a colour chosen a while ago", true); shot("165-only-the-verse-coloured")
        press(ITS_SETTINGS); settle(45); assertFaint("its settings open", false); closeSheet(0); assertFaint("and closed", false)
        settle(40); assertFaint("closed a while ago", true)

        // The next verse; and a tap on it reads it, as ever, and pauses it.
        ui.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; settle(10); assertFaint("the next verse", false)
        settle(40); assertEquals(2, card().content.ref.verse); assertFaint("the next verse, left alone", true)
        fun tapped() = ui.onAllNodes(hasText("పచ్చికగల చోట్లను", substring = true)).onFirst().performClick().also { settle(12) }
        tapped(); assertEquals(ReadAloudState.Status.PLAYING, viewModel.readAloudState.value.status); assertFaint("a verse tapped", false)
        settle(40); assertFaint("while it's read", true); shot("166-only-the-verse-read")
        press("టైమర్"); settle(40); assertFaint("choosing when it stops", false); press("15 నిమిషాలు"); settle(40); assertFaint("chosen a while ago", true)
        tapped(); assertEquals(ReadAloudState.Status.PAUSED, viewModel.readAloudState.value.status); assertFaint("paused", false)
        app { viewModel.stopReading() }

        // On the plain page too, dark or light; but only on a Tab, and only sideways.
        app { scroll.updateBackgroundPhotos(false) }; from = 0f
        settle(40); assertFaint("the plain page", true)
        app { viewModel.setTheme(ThemeMode.LIGHT) }; settle(40); assertFaint("a light page", true, 0.45f..0.6f); shot("167-only-the-verse-light")
        for (window in listOf(TAB_UPRIGHT, "w393dp-h852dp-420dpi", "w852dp-h393dp-land-420dpi")) { turn(window); settle(50); assertFaint(window, false) }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class OpenThroughATurnTest : TabScrollTest() {
    /** What says [words] is open, stays so each way the Tab's turned, and closes. */
    private fun stays(words: String) {
        assertTrue("$words opens", shows(words))
        turn(TAB_UPRIGHT); assertTrue("$words, upright", shows(words))
        turn(TAB_SIDEWAYS); assertTrue("$words, sideways", shows(words))
        closeSheet(); assertFalse("$words closes", shows(words))
    }

    @Test fun whatsOpenStaysOpen() {
        open()
        app { viewModel.selectTab(NavTab.SETTINGS) }; settle(20)
        press("వినే సెట్టింగులు"); stays("ట్యాబ్ స్వరం సెట్టింగులు")
        assertEquals(NavTab.SETTINGS, viewModel.activeTab.value)

        app { viewModel.selectTab(NavTab.READER); viewModel.loadChapter("John", 3) }; settle(20)
        app { viewModel.readChapterAloud("John", 3, 5) }; settle(20)
        press("స్వరం"); stays("ట్యాబ్ స్వరం సెట్టింగులు")
        app { viewModel.stopReading() }

        // Which verses to scroll; and a picture shown large on the Pictures page, which Back closes first.
        app { scroll.pictures.choose(PicturesFolder.of(context, Triple("Genesis 1.1-2.png", 1080, 1920))) }; settle(40)
        scroll("Psalms", 23)
        press("కీర్తనలు 23"); stays("ఏ వచనాలు")
        press(ITS_SETTINGS); press("బొమ్మల పేజీ"); settle(40)
        ui.onNode(SemanticsMatcher("shows its picture") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "బొమ్మ చూడండి" }).performClick(); settle(40)
        for (way in listOf(TAB_UPRIGHT, TAB_SIDEWAYS)) { turn(way); settle(20); assertTrue(shows("Genesis 1.1-2.png")) }
        shot("170-picture-large"); back(); assertFalse(shows("Genesis 1.1-2.png")); assertTrue(shows("బొమ్మల ఫోల్డర్"))
        back(); assertFalse(shows("బొమ్మల ఫోల్డర్")); assertEquals(NavTab.VERSE_SCROLL, viewModel.activeTab.value)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class HalfDoneThroughATurnTest : TabTest() {
    /** The Tab turned with something half done: a color's name being typed, a list's filter, the recordings' folder being picked. */
    @Test fun nothingHalfDoneIsLost() {
        open()
        app { viewModel.loadChapter("John", 3) }; settle(20)
        tapVerse(2)
        ui.onNodeWithText("వాగ్దానం").performTouchInput { longClick() }; settle(20)
        ui.onNode(hasSetTextAction()).performTextReplacement("మాట"); settle()
        for (way in listOf(TAB_UPRIGHT, TAB_SIDEWAYS)) { turn(way); assertTrue(shows("రంగు పేరు మార్చు")); assertTrue(way, shows("మాట")) }
        press("సేవ్ చేయి"); settle(20)
        assertFalse(shows("రంగు పేరు మార్చు")); assertEquals("మాట", runBlocking { viewModel.highlightColorDefs.first() }.single { it.colorHex == "#F1F1B1" }.label)
        app { viewModel.setSelectedVerse(null) }

        // Beside the chapter, then over it, and back.
        app { viewModel.onSearchQueryChanged("ప్రేమ"); viewModel.openPage(NavTab.SEARCH) }; settle(60)
        press("ఏ వచనాలు చూపించాలి"); assertTrue(shows("ఏ వచనాలు చూపించాలి"))
        for (way in listOf(TAB_UPRIGHT, TAB_SIDEWAYS)) { turn(way); settle(20); assertTrue(way, shows("ఏ వచనాలు చూపించాలి")) }
        app { WindowInspector.getGlobalWindowViews().last().let { v -> for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) v.dispatchKeyEvent(KeyEvent(a, KeyEvent.KEYCODE_BACK)) } }; settle(25)
        assertFalse(shows("ఏ వచనాలు చూపించాలి"))
        for (way in listOf(TAB_UPRIGHT, TAB_SIDEWAYS)) { turn(way); assertFalse("closed, it stays closed", shows("ఏ వచనాలు చూపించాలి")) }

        // Android's folder picker is a page of its own over the app's.
        val folder = PicturesFolder.of(context, Triple("01_Genesis.mp3", 90, 90))
        app { viewModel.selectTab(NavTab.SETTINGS) }; settle(20)
        press("వినే సెట్టింగులు"); press("రికార్డింగ్"); press("ఫోల్డర్ ఎంచుకోండి")
        val asked = shadowOf(activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, asked.intent.action)
        turn(TAB_UPRIGHT)
        app { activity.activityResultRegistry.dispatchResult(asked.requestCode, Activity.RESULT_OK, Intent().setData(folder)) }; settle(30)
        val recordings = viewModel.readAloud.recordings as Recordings
        assertEquals("Pictures", recordings.status.value[true]!!.folder)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TAB_SIDEWAYS)
class PausedThroughATurnTest : TabScrollTest() {
    /** A reading paused for the color box plays on when that's closed, the Tab turned in between. */
    @Test fun aReadingPausedForItPlaysOn() {
        open()
        scroll("Psalms", 23)
        app { scroll.playOrPause() }; settle(20)
        val status = { viewModel.readAloudState.value.status }
        assertEquals(ReadAloudState.Status.PLAYING, status())
        press(COLOUR); assertEquals(ReadAloudState.Status.PAUSED, status())
        turn(TAB_UPRIGHT); assertTrue(shows("ప్రార్థన")); assertEquals(ReadAloudState.Status.PAUSED, status())
        press("ప్రేమ"); settle(60); assertFalse(shows("ప్రార్థన")); assertEquals(ReadAloudState.Status.PLAYING, status())
        app { viewModel.stopReading() }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1007dp-h601dp-land-hdpi")
class SmallTabTest : TabScrollTest() {
    /** On an 8.7-inch Tab held sideways, each page's last button in sight without scrolling. */
    @Test fun nothingBelowTheEdge() {
        open()
        scroll("Psalms", 23)
        press(SEND); settle(40); press(WALLPAPER); settle(40); shot("180-share-on-a-small-tab")
        assertTrue("${place("ట్యాబ్\u200Cలో సేవ్ చేయి")}", place("ట్యాబ్\u200Cలో సేవ్ చేయి").second.endInclusive <= 601f)
        closeSheet()
        press(COLOUR); assertTrue(place("తీసివేయి").second.endInclusive <= 601f); shot("181-colours-on-a-small-tab")
    }
}
