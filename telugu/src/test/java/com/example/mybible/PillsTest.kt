package com.example.mybible

import android.content.res.Configuration
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.mybible.audio.ReadAloudState
import com.example.mybible.audio.ReadLanguage
import com.example.mybible.audio.SleepTimer
import com.example.mybible.audio.VerseToRead
import com.example.mybible.ui.NavTab
import com.example.mybible.ui.components.BIBLE_BOOKS
import com.example.mybible.ui.components.BOOK_CHAPTER_COUNTS
import com.example.mybible.ui.components.PillPlan
import com.example.mybible.ui.components.ReadAloudBar
import com.example.mybible.ui.components.ReaderPill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** How the Reader's pills share their width among their buttons. */
class PillPlanTest {
    // Each name's width for each dp of its letters, about as the phone's Telugu has them.
    private val names = listOf(3.7f, 2.7f, 3.1f, 2.5f)
    private val longest = 10.3f

    @Test fun everyNameFitsAndEveryButtonIsAFingerWide() {
        var planned = 0
        for (width in 230..560) for (asked in listOf(11f, 13f, 14.3f, 16.9f, 19.5f, 26f)) for (some in listOf(names, names - 3.1f)) {
            val plan = PillPlan.of(width.toFloat(), some, asked, longest) ?: continue
            planned++
            assertEquals(width.toFloat(), plan.book + plan.buttons.sum(), 0.1f)
            some.zip(plan.buttons) { name, button -> assertTrue(button >= PillPlan.BUTTON && button >= name * plan.letters + PillPlan.BESIDE - 0.01f) }
            // The longest book's a little smaller than the other names, and every other's as large.
            assertTrue((plan.book - PillPlan.BESIDE_BOOK) / longest >= plan.letters * 0.849f)
            assertTrue(plan.letters <= asked && plan.letters >= minOf(asked, 12f))
        }
        assertTrue(planned > 1000)
    }

    @Test fun aUsualPhoneGetsTheLettersItAsksFor() {
        for (width in listOf(352f, 361f, 379f)) assertEquals(13f, PillPlan.of(width, names, 13f, longest)!!.letters, 0f)
        // Larger ones as far as they go; and where not even 12 go in, no plan: fewer buttons then, or smaller names.
        val large = PillPlan.of(361f, names, 26f, longest)!!.letters
        assertTrue("$large", large > 14f && large < 18f)
        assertNull(PillPlan.of(280f, names, 13f, longest))
        assertTrue(PillPlan.of(280f, names - 3.1f, 13f, longest) != null)
        val squeezed = PillPlan.squeezed(200f, names = 3, asked = 11f, book = true)
        assertEquals(200f, squeezed.book + squeezed.buttons.sum(), 0.01f); assertEquals(11f, squeezed.letters, 0f)
    }
}

/** Both pills drawn for every book, on phones narrow and wide with their letters small and large: no name cut, none run into the next. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class PillNamesTest : AppTest() {
    private val pill = listOf("pill_book_chapter", "pill_listen", "pill_search", "pill_verse_scroll", "pill_menu")
    private val bar = listOf("previous", "play", "next", "timer", "voice", "end").map { "read_aloud_$it" }

    private fun inside(card: SemanticsNode, tag: String): SemanticsNode? {
        if (card.config.getOrNull(SemanticsProperties.TestTag) == tag) return card
        return card.children.firstNotNullOfOrNull { inside(it, tag) }
    }

    private fun drawn(node: SemanticsNode): List<Pair<SemanticsNode, TextLayoutResult>> {
        val results = ArrayList<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.map { node to it } + node.children.flatMap(::drawn)
    }

    @Test fun noNameIsCut() {
        open(imported = false)
        var width by mutableStateOf(393)
        var height by mutableStateOf(852)
        var letters by mutableStateOf(1f)
        val books = BIBLE_BOOKS.map { "$it ${BOOK_CHAPTER_COUNTS[it]}" }
        val verse = { book: String, chapter: Int, n: Int -> VerseToRead(book, chapter, n, "", "") }
        val readings = listOf(
            ReadAloudState(ReadAloudState.Status.PAUSED, title = "John 3", verse = verse("John", 3, 16)),
            ReadAloudState(ReadAloudState.Status.PLAYING, title = "Psalms 119", verse = verse("Psalms", 119, 176), recording = true, sleep = SleepTimer(null)),
            ReadAloudState(ReadAloudState.Status.PLAYING, title = "Deuteronomy 34", verse = verse("Deuteronomy", 34, 12), recording = true, sleep = SleepTimer(1L, minutes = 90, minutesLeft = 90))
        )
        activity.runOnUiThread {
            activity.setContent {
                val phone = Configuration(activity.resources.configuration).apply { fontScale = letters; screenHeightDp = height }
                CompositionLocalProvider(LocalDensity provides Density(activity.createConfigurationContext(phone)), LocalConfiguration provides phone) {
                    MaterialTheme {
                        key(width, height, letters) {
                            Column(Modifier.verticalScroll(rememberScrollState()).requiredWidth(width.dp)) {
                                for (place in books) ReaderPill(place, false, false, {}, {}, {}, {}, {}, {}, {}, {}, Modifier.testTag("pill"))
                                for (state in readings) for (compact in listOf(null, false)) ReadAloudBar(
                                    state, ReadLanguage.TELUGU, {}, {}, {}, {}, {}, {}, {}, {}, { null }, {}, {}, {}, Modifier.testTag("bar"), compact
                                )
                            }
                        }
                    }
                }
            }
        }
        val phones = listOf(320, 360, 393, 411, 480).flatMap { w -> listOf(1f, 1.15f, 1.3f, 1.5f, 2f).map { Triple(w, 800, it) } }
        // A phone turned sideways, a Tab's window and a very narrow one.
        for ((w, h, scale) in phones + listOf(Triple(640, 320, 1f), Triple(852, 393, 1.3f), Triple(915, 411, 2f), Triple(840, 800, 1f), Triple(260, 500, 1f), Triple(260, 500, 2f))) {
            activity.runOnUiThread { width = w; height = h; letters = scale }; settle(4)
            val dp = activity.resources.displayMetrics.density
            val cards = ui.onAllNodes(hasTestTag("pill"), useUnmergedTree = true).fetchSemanticsNodes().map { it to pill } +
                ui.onAllNodes(hasTestTag("bar"), useUnmergedTree = true).fetchSemanticsNodes().map { it to bar }
            assertEquals(books.size + readings.size * 2, cards.size)
            var places: List<Float>? = null
            for ((card, tags) in cards) {
                val buttons = tags.mapNotNull { inside(card, it) }
                val what = "$w wide, letters $scale, ${drawn(card).first().second.layoutInput.text}"
                assertTrue("$what: ${buttons.size} buttons", buttons.size == tags.size || tags === pill && buttons.size == 4 && inside(card, "pill_verse_scroll") == null)
                var end = Float.NEGATIVE_INFINITY
                for (button in buttons) {
                    val (node, words) = drawn(button).single()
                    val name = words.layoutInput.text.text
                    assertEquals("$what: $name on one line", 1, words.lineCount)
                    val room = words.multiParagraph.intrinsics.maxIntrinsicWidth
                    val left = node.positionInRoot.x + (node.size.width - room) / 2
                    assertTrue("$what: $name is $room in ${button.size.width}", room <= button.size.width - 1.5f * dp)
                    assertTrue("$what: $name runs into the name before it", left - end >= 3 * dp)
                    end = left + room
                    if (w >= 320) assertTrue("$what: $name is ${button.size}", button.size.width >= 47.5f * dp && button.size.height >= 47.5f * dp)
                    // Small only for a long book's name, and on a narrow phone for a timer set for the chapter's end.
                    val size = words.layoutInput.run { with(density) { style.fontSize.toDp().value } }
                    if (w >= 320) assertTrue("$what: $name's letters are $size", size >= if (button === buttons[0] && tags === pill || name == "అధ్యాయం") 10f else 12f)
                }
                // Each button's in the same place whichever book is open.
                if (tags === pill) {
                    val now = buttons.map { it.positionInRoot.x }
                    if (places == null) places = now else assertEquals(what, places, now)
                }
            }
        }
        shot("150-pills-large-letters")
    }

    /** The listening pill's verse, in a tab as wide as its words: none cut, and where it's short, the rest of the card's top left free. */
    @Test fun theVersesTabIsAsWideAsItsWords() {
        open(imported = false)
        var width by mutableStateOf(393)
        var height by mutableStateOf(852)
        var letters by mutableStateOf(1f)
        val readings = BIBLE_BOOKS.flatMap { book ->
            listOf(1 to 1, BOOK_CHAPTER_COUNTS.getValue(book) to 28).flatMap { (chapter, n) ->
                listOf(false, true).map { ReadAloudState(ReadAloudState.Status.PLAYING, title = "$book $chapter", verse = VerseToRead(book, chapter, n, "", ""), recording = it) }
            }
        }
        activity.runOnUiThread {
            activity.setContent {
                val phone = Configuration(activity.resources.configuration).apply { fontScale = letters; screenHeightDp = height }
                CompositionLocalProvider(LocalDensity provides Density(activity.createConfigurationContext(phone)), LocalConfiguration provides phone) {
                    MaterialTheme {
                        key(width, height, letters) {
                            Column(Modifier.verticalScroll(rememberScrollState()).requiredWidth(width.dp)) {
                                for (state in readings) ReadAloudBar(state, ReadLanguage.TELUGU, {}, {}, {}, {}, {}, {}, {}, {}, { null }, {}, {}, {}, Modifier.testTag("bar"), false)
                            }
                        }
                    }
                }
            }
        }
        for ((w, h, scale) in listOf(Triple(393, 852, 1f), Triple(320, 640, 1f), Triple(360, 800, 1.3f), Triple(411, 915, 2f), Triple(840, 1200, 1f), Triple(852, 393, 1f), Triple(640, 320, 1.3f))) {
            activity.runOnUiThread { width = w; height = h; letters = scale }; settle(4)
            val dp = activity.resources.displayMetrics.density
            val cards = ui.onAllNodes(hasTestTag("bar"), useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals(readings.size, cards.size)
            for ((card, state) in cards.zip(readings)) {
                val tab = inside(card, "read_aloud_verse")!!
                val words = drawn(tab)
                val what = "$w wide, letters $scale, ${words[0].second.layoutInput.text}"
                assertEquals("$what: the verse and that it's a recording", if (state.recording) 2 else 1, words.size)
                val wide = words.map { it.second.multiParagraph.intrinsics.maxIntrinsicWidth }
                for ((word, needs) in words.zip(wide)) {
                    assertEquals("$what: on one line", 1, word.second.lineCount)
                    assertTrue("$what: over the card's end", word.first.positionInRoot.x + needs <= card.positionInRoot.x + card.size.width - 17 * dp)
                }
                // Nothing round the words but their usual room (a digit's width aside: a 1 may be narrower than a 0).
                val low = h < 480
                val needs = if (low) wide.max() else wide.sum() + (words.size - 1) * 12 * dp
                assertEquals("$what: ${tab.size.width / dp} for ${needs / dp}", needs + 28 * dp, tab.size.width.toFloat(), 6 * dp)
                val names = bar.mapNotNull { inside(card, it) }
                assertTrue("$what: six buttons", names.size == 6 && names.all { it.size.width >= 45 * dp })
            }
        }
    }

    /** The tab as it's drawn: round its words, and beside it what's behind the pill. */
    @Test fun besideTheVersesTabThePageShows() {
        open(imported = false)
        val readings = listOf("John" to 3, "Ruth" to 1, "Deuteronomy" to 34, "1 Chronicles" to 29).map { (book, chapter) ->
            ReadAloudState(ReadAloudState.Status.PLAYING, title = "$book $chapter", verse = VerseToRead(book, chapter, 11, "", ""), recording = book == "Ruth" || book == "1 Chronicles")
        }
        var letters by mutableStateOf(1f)
        activity.runOnUiThread {
            activity.setContent {
                val phone = Configuration(activity.resources.configuration).apply { fontScale = letters }
                CompositionLocalProvider(LocalDensity provides Density(activity.createConfigurationContext(phone)), LocalConfiguration provides phone) {
                    MaterialTheme {
                        Column(Modifier.fillMaxSize().background(Color.Green), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                            for (state in readings) ReadAloudBar(state, ReadLanguage.TELUGU, {}, {}, {}, {}, {}, {}, {}, {}, { null }, {}, {}, {}, Modifier.testTag("bar"), false)
                        }
                    }
                }
            }
        }
        for (scale in listOf(1f, 1.2f)) {
            activity.runOnUiThread { letters = scale }; settle(30)
            val dp = activity.resources.displayMetrics.density
            val page = shot("184-the-verses-tab-$scale")
            var tabs = 0
            for ((card, state) in ui.onAllNodes(hasTestTag("bar"), useUnmergedTree = true).fetchSemanticsNodes().zip(readings)) {
                val top = card.positionInRoot.y
                val end = drawn(inside(card, "read_aloud_verse")!!).last().first.boundsInRoot.right
                val right = card.positionInRoot.x + card.size.width
                fun behind(x: Float, y: Float) = page.getPixel(x.toInt(), (top + y * dp).toInt()).let { android.graphics.Color.green(it) - android.graphics.Color.red(it) > 90 }
                val what = "${state.title}, letters $scale"
                assertFalse("$what: room beside the words", behind(end + 9 * dp, 19f)); assertFalse(what, behind(end + 9 * dp, 34f))
                if (end + (40 + 28) * dp > right) continue
                tabs++
                assertTrue("$what: free from the words' end", behind(end + 28 * dp, 6f)); assertTrue(what, behind(end + 42 * dp, 30f)); assertTrue(what, behind(right - 4 * dp, 30f))
                assertFalse("$what: the bar under it as wide as the card", behind(right - 4 * dp, 38f + 30f))
            }
            assertTrue("$tabs with a tab", tabs >= 3)
        }
    }
}

/** Each button of the Reader's two pills does its work, says so to a screen reader, and has a name. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class PillsAtWorkTest : ReadingTest() {
    /** What a screen reader says a tap on [tag] does (and holding it), after its name. */
    private fun says(tag: String): List<String?> = ui.onNodeWithTag(tag).fetchSemanticsNode().config.let { listOf(it.getOrNull(SemanticsActions.OnClick)?.label, it.getOrNull(SemanticsActions.OnLongClick)?.label) }

    @Test fun readingAndListening() {
        open()
        app { viewModel.readAloudSettings.markTapHintShown(); viewModel.loadChapter("John", 3) }; settle(20)
        for (name in listOf("యోహాను 3", "విను", "వెతుకు", "స్క్రోల్", "మెనూ")) assertTrue(name, shows(name))
        assertEquals(listOf("విను", null), says("pill_listen")); assertEquals("పుస్తకాలు", says("pill_book_chapter")[0])
        assertEquals("వచన స్క్రోల్", says("pill_verse_scroll")[0])
        assertNoEnglish("the pill"); shot("140-pill")

        tap("pill_book_chapter"); assertTrue(viewModel.showBookPicker.value); app { viewModel.setShowBookPicker(false) }
        tap("pill_search"); assertEquals(NavTab.SEARCH, viewModel.activeTab.value); goBack()
        tap("pill_verse_scroll"); assertEquals(NavTab.VERSE_SCROLL, viewModel.activeTab.value); goBack()
        assertEquals(NavTab.READER, viewModel.activeTab.value)

        // The menu has the rest, and only that.
        tap("pill_menu"); for (row in listOf("రంగు వేసిన వచనాలు", "మిగతా వచనాలు మసకగా", "సెట్టింగులు")) assertTrue(row, shows(row))
        assertFalse(shows("వచన స్క్రోల్")); assertEquals("Listen's on the pill alone", 1, ui.onAllNodesWithText("విను").fetchSemanticsNodes().size)
        assertNoEnglish("the menu"); shot("141-pill-menu")
        tap("pill_blur_toggle"); assertTrue(viewModel.isBlurModeEnabled.value)
        tap("pill_menu"); tap("pill_blur_toggle"); assertFalse(viewModel.isBlurModeEnabled.value)
        tap("pill_menu"); tap("pill_settings"); assertEquals(NavTab.SETTINGS, viewModel.activeTab.value); tap("back_to_reader")
        tap("pill_menu"); press("రంగు వేసిన వచనాలు"); assertEquals(NavTab.HIGHLIGHTS, viewModel.activeTab.value); goBack()
        assertEquals(NavTab.READER, viewModel.activeTab.value)

        // Listen reads from the verse the page is at, and the listening pill takes this one's place (see OnePillTest).
        app { viewModel.jumpToVerse("John", 3, 16) }; settle(30)
        tap("pill_listen", 5); assertEquals(ReadAloudState.Status.PLAYING, status); assertEquals("John 3:16", reading()); assertOnePill("listening", reading = true)
        assertEquals("వినడం ఆపు", says("read_aloud_play")[0]); assertTrue(shows("ఆపు")); shot("142-listening")
        tap("read_aloud_play"); assertEquals(ReadAloudState.Status.PAUSED, status)
        for (name in listOf("యోహాను 3:16", "వెనక్కి", "విను", "ముందుకు", "టైమర్", "స్వరం", "ముగించు")) assertTrue(name, shows(name))
        assertNoEnglish("the listening pill"); shot("143-paused")
        tap("read_aloud_timer"); assertNoEnglish("the timer's choices"); shot("144-timer")
        press("15 నిమిషాలు"); assertTrue(viewModel.readAloudState.value.sleep != null); assertTrue(shows("15 ని.")); assertFalse(shows("టైమర్"))
        tap("read_aloud_timer"); press("టైమర్ రద్దు చేయి"); assertEquals(null, viewModel.readAloudState.value.sleep); assertTrue(shows("టైమర్"))
        tap("read_aloud_next"); assertEquals("John 3:17", reading())
        tap("read_aloud_previous"); assertEquals("John 3:16", reading())
        assertEquals(listOf("ఒక వచనం వెనక్కి", "అధ్యాయం మొదటి నుండి విను"), says("read_aloud_previous"))
        if (status == ReadAloudState.Status.PAUSED) { assertEquals("మళ్ళీ విను", says("read_aloud_play")[0]); tap("read_aloud_play") }
        assertEquals(ReadAloudState.Status.PLAYING, status)
        app { viewModel.pauseReading() }
        ui.onNodeWithTag("read_aloud_previous").performTouchInput { longClick() }; settle(20); assertEquals("John 3:1", reading())

        // Its verse, tapped, is where the page goes back to.
        app { viewModel.pauseReading() }
        ui.onNodeWithTag("reader_verses_list").performTouchInput { swipeUp(durationMillis = 300) }; settle(20)
        ui.onNodeWithTag("reader_verses_list").performTouchInput { swipeUp(durationMillis = 300) }; settle(40)
        val seen = { ui.onAllNodes(hasTestTag("verse_item_1")).fetchSemanticsNodes().any { it.boundsInRoot.height > 0 } }
        assertFalse(seen()); tap("read_aloud_verse", 40); assertTrue(seen())

        // Another chapter gone to: the reading's over, and Listen reads that one.
        app { viewModel.loadChapter("Psalms", 23) }; settle(20)
        assertEquals(ReadAloudState.Status.IDLE, status); assertFalse(tagged("read_aloud_end"))
        assertEquals("విను", says("pill_listen")[0])
        tap("pill_listen", 60); assertEquals("Psalms 23:1", reading()); assertEquals(ReadAloudState.Status.PLAYING, status)

        app { viewModel.pauseReading() }
        tap("read_aloud_voice"); assertTrue(shows("వేగం", substring = true)); shot("146-voice"); goBack()
        tap("read_aloud_end"); assertEquals(ReadAloudState.Status.IDLE, status); settle(10); assertFalse(tagged("read_aloud_end"))
    }
}
