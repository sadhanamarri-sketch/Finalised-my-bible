package com.example.mybible

import android.content.res.Configuration
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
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
    private val pill = listOf("pill_book_chapter", "pill_listen", "pill_search", "pill_colors", "pill_menu")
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
                                for (place in books) ReaderPill(place, false, "Read aloud", false, false, {}, {}, {}, {}, {}, {}, {}, {}, Modifier.testTag("pill"))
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
                assertTrue("$what: ${buttons.size} buttons", buttons.size == tags.size || tags === pill && buttons.size == 4 && inside(card, "pill_colors") == null)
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
}

/** Each button of the Reader's two pills does its work, says so to a screen reader, and has a name. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class PillsAtWorkTest : AppTest() {
    private fun tap(tag: String, steps: Int = 20) {
        val button = ui.onNodeWithTag(tag)
        button.fetchSemanticsNode().run { assertTrue("$tag is on screen", positionInRoot.y + size.height <= activity.window.decorView.height) }
        button.performClick(); settle(steps)
    }
    private fun back() { activity.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }; settle(25) }
    /** While it's read, the pill's away; pulling the page down brings it back for a moment. */
    private fun pullDown() { ui.onNodeWithTag("reader_verses_list").performTouchInput { swipeDown(centerY, centerY + 400f, 120) }; settle(6) }
    private fun reading() = viewModel.readAloudState.value.verse?.let { "${it.book} ${it.chapter}:${it.verse}" }
    private val status get() = viewModel.readAloudState.value.status

    /** What a screen reader says a tap on [tag] does (and holding it), after its name. */
    private fun says(tag: String): List<String?> = ui.onNodeWithTag(tag).fetchSemanticsNode().config.let { listOf(it.getOrNull(SemanticsActions.OnClick)?.label, it.getOrNull(SemanticsActions.OnLongClick)?.label) }

    @Test fun readingAndListening() {
        open()
        app { viewModel.readAloudSettings.markTapHintShown(); viewModel.loadChapter("John", 3) }; settle(20)
        for (name in listOf("యోహాను 3", "వినిపించు", "వెతుకు", "రంగులు", "మెనూ")) assertTrue(name, shows(name))
        assertEquals(listOf("చదివి వినిపించు", null), says("pill_listen")); assertEquals("పుస్తకాలు", says("pill_book_chapter")[0])
        assertEquals("రంగు వేసిన వచనాలు", says("pill_colors")[0])
        assertNoEnglish("the pill"); shot("140-pill")

        tap("pill_book_chapter"); assertTrue(viewModel.showBookPicker.value); app { viewModel.setShowBookPicker(false) }
        tap("pill_search"); assertEquals(NavTab.SEARCH, viewModel.activeTab.value); back()
        tap("pill_colors"); assertEquals(NavTab.HIGHLIGHTS, viewModel.activeTab.value); back()
        assertEquals(NavTab.READER, viewModel.activeTab.value)

        // The menu has the rest, and only that.
        tap("pill_menu"); for (row in listOf("వచన స్క్రోల్", "వచనాలను మసకబార్చు", "సెట్టింగులు")) assertTrue(row, shows(row))
        for (gone in listOf("చదివి వినిపించు", "రంగు వేసిన వచనాలు")) assertFalse(gone, shows(gone))
        assertNoEnglish("the menu"); shot("141-pill-menu")
        tap("pill_blur_toggle"); assertTrue(viewModel.isBlurModeEnabled.value)
        tap("pill_menu"); tap("pill_blur_toggle"); assertFalse(viewModel.isBlurModeEnabled.value)
        tap("pill_menu"); tap("pill_settings"); assertEquals(NavTab.SETTINGS, viewModel.activeTab.value); tap("back_to_reader")
        tap("pill_menu"); press("వచన స్క్రోల్"); assertEquals(NavTab.VERSE_SCROLL, viewModel.activeTab.value); back()
        assertEquals(NavTab.READER, viewModel.activeTab.value)

        // Listen reads from the verse the page is at; pauses; and goes on from there.
        app { viewModel.jumpToVerse("John", 3, 16) }; settle(30)
        tap("pill_listen", 60); assertEquals(ReadAloudState.Status.PLAYING, status); assertEquals("John 3:16", reading())
        pullDown(); assertEquals("చదవడం ఆపు", says("pill_listen")[0]); shot("142-pill-listening"); settle(40)
        pullDown(); tap("pill_listen"); assertEquals(ReadAloudState.Status.PAUSED, status); assertEquals("చదవడం కొనసాగించు", says("pill_listen")[0])

        // The listening pill.
        for (name in listOf("యోహాను 3:16", "మునుపటి", "చదువు", "తరువాతి", "టైమర్", "స్వరం", "ముగించు")) assertTrue(name, shows(name))
        assertNoEnglish("the listening pill"); shot("143-listening")
        tap("read_aloud_timer"); assertNoEnglish("the timer's choices"); shot("144-timer")
        press("15 నిమిషాలు"); assertTrue(viewModel.readAloudState.value.sleep != null); assertTrue(shows("15 ని.")); assertFalse(shows("టైమర్"))
        tap("read_aloud_timer"); press("టైమర్ రద్దు చేయి"); assertEquals(null, viewModel.readAloudState.value.sleep); assertTrue(shows("టైమర్"))
        tap("read_aloud_next"); assertEquals("John 3:17", reading())
        tap("read_aloud_previous"); assertEquals("John 3:16", reading())
        assertEquals(listOf("మునుపటి వచనం", "అధ్యాయం మొదటి నుండి చదువు"), says("read_aloud_previous"))
        if (status == ReadAloudState.Status.PAUSED) { assertEquals("చదవడం కొనసాగించు", says("read_aloud_play")[0]); tap("read_aloud_play") }
        assertEquals(ReadAloudState.Status.PLAYING, status)
        app { viewModel.pauseReading() }
        ui.onNodeWithTag("read_aloud_previous").performTouchInput { longClick() }; settle(20); assertEquals("John 3:1", reading())

        // Its verse, tapped, is where the page goes back to.
        app { viewModel.pauseReading() }
        ui.onNodeWithTag("reader_verses_list").performTouchInput { swipeUp(durationMillis = 300) }; settle(20)
        ui.onNodeWithTag("reader_verses_list").performTouchInput { swipeUp(durationMillis = 300) }; settle(40)
        val seen = { ui.onAllNodes(hasTestTag("verse_item_1")).fetchSemanticsNodes().any { it.boundsInRoot.height > 0 } }
        assertFalse(seen()); tap("read_aloud_verse", 40); assertTrue(seen())

        // In another chapter, Listen reads that one.
        app { viewModel.loadChapter("Psalms", 23) }; settle(20)
        assertEquals("చదివి వినిపించు", says("pill_listen")[0]); assertNoEnglish("another chapter's reading"); shot("145-listening-elsewhere")
        tap("pill_listen", 60); assertEquals("Psalms 23:1", reading()); assertEquals(ReadAloudState.Status.PLAYING, status)

        app { viewModel.pauseReading() }
        tap("read_aloud_voice"); assertTrue(shows("వేగం", substring = true)); shot("146-voice"); back()
        tap("read_aloud_end"); assertEquals(ReadAloudState.Status.IDLE, status); settle(10); assertFalse(tagged("read_aloud_end"))
    }
}
