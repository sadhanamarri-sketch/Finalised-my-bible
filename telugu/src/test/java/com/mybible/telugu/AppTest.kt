package com.mybible.telugu

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Drives the real app. Each step also saves a picture under build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class AppTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private val bible get() = BibleTest.bible
    private val john316 = bible.search("యోహాను 3:16").passage!!

    @Before fun waitForBible() = ui.waitUntil(20_000) {
        ui.onAllNodes(hasTestTag("tab_READ")).fetchSemanticsNodes().isNotEmpty()
    }

    private fun shot(name: String) {
        ui.waitForIdle()
        // Draws every window, so sheets are included. captureToImage() waits for
        // a frame that Robolectric never delivers.
        val image = ui.runOnIdle {
            val windows = WindowInspector.getGlobalWindowViews()
            Bitmap.createBitmap(windows[0].width, windows[0].height, Bitmap.Config.ARGB_8888).also { bitmap ->
                windows.forEach { it.draw(Canvas(bitmap)) }
            }
        }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream()
            .use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun back() = ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }.also { ui.waitForIdle() }

    private fun goToJohn316() {
        ui.onNodeWithTag("passage").performClick()
        ui.onNodeWithText("క్రొత్త నిబంధన").performClick()
        ui.onNodeWithTag("book_42").performClick()
        ui.onNodeWithTag("number_3").performClick()
        ui.onNodeWithTag("number_16").performClick()
        ui.onNodeWithTag("verse_$john316").assertIsDisplayed()
    }

    private fun search(text: String) {
        ui.onNodeWithTag("tab_SEARCH").performClick()
        ui.onNodeWithTag("search_field").performTextInput(text)
        ui.waitUntil(10_000) {
            ui.onAllNodes(hasTestTag("hit")).fetchSemanticsNodes().isNotEmpty() ||
                ui.onAllNodes(hasTestTag("go_to_passage")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun readAndSwipeChapters() {
        shot("01-read")
        ui.onNodeWithTag("chapters").performTouchInput { swipeLeft() }
        ui.onNodeWithText("ఆదికాండము 2").assertIsDisplayed()
        ui.onNodeWithTag("passage").performClick()
        shot("02-picker-books")
        ui.onNodeWithTag("book_0").performClick()
        shot("03-picker-chapters")
        back(); back()
        ui.onNodeWithText("ఆదికాండము 2").assertIsDisplayed()
        goToJohn316()
        shot("04-read-john")
    }

    @Test fun highlightAppearsEverywhereAndCanBeRemoved() {
        ui.onNodeWithTag("tab_HIGHLIGHTS").performClick()
        shot("05-highlights-empty")
        ui.onNodeWithTag("tab_READ").performClick()
        goToJohn316()
        ui.onNodeWithTag("verse_$john316").performClick()
        shot("06-verse-sheet")
        ui.onNodeWithTag("marker_KEY").performClick()
        ui.onNodeWithTag("verse_${john316 + 1}").performClick()
        ui.onNodeWithTag("marker_PROMISE").performClick()
        shot("07-read-highlighted")

        ui.onNodeWithTag("tab_HIGHLIGHTS").performClick()
        shot("08-highlights")
        ui.onNodeWithTag("highlight_$john316").performClick()
        ui.onNodeWithTag("verse_$john316").assertIsDisplayed()
        back()
        ui.onNodeWithTag("scroll_highlights").performClick()
        ui.onNodeWithTag("scroll_verse_$john316").assertIsDisplayed()
        shot("09-highlight-scroll")
        ui.onNodeWithTag("verse_pager").performTouchInput { swipeUp() }
        ui.onNodeWithTag("scroll_verse_${john316 + 1}").assertIsDisplayed()
        ui.onNodeWithTag("marker_PROMISE").performClick()
        back()
        ui.onAllNodesWithTag("highlight_${john316 + 1}").assertCountEquals(0)
    }

    @Test fun verseScroll() {
        ui.onNodeWithTag("tab_VERSES").performClick()
        ui.onNodeWithTag("scroll_verse_0").assertIsDisplayed()
        shot("10-verses")
        ui.onNodeWithTag("verse_pager").performTouchInput { swipeUp() }
        ui.onNodeWithTag("scroll_verse_1").assertIsDisplayed()
        goToFromScroll()
        // The tab keeps its place.
        ui.onNodeWithTag("tab_READ").performClick()
        ui.onNodeWithTag("tab_VERSES").performClick()
        ui.onNodeWithTag("scroll_verse_$john316").assertIsDisplayed()
    }

    private fun goToFromScroll() {
        ui.onNodeWithTag("passage").performClick()
        ui.onNodeWithText("క్రొత్త నిబంధన").performClick()
        ui.onNodeWithTag("book_42").performClick()
        ui.onNodeWithTag("number_3").performClick()
        shot("11-picker-verses")
        ui.onNodeWithTag("number_16").performClick()
        ui.onNodeWithTag("scroll_verse_$john316").assertIsDisplayed()
    }

    @Test fun searchOpensReaderAndReturnsToResults() {
        ui.onNodeWithTag("tab_SEARCH").performClick()
        shot("12-search-start")
        search("విశ్వాసం")
        shot("13-search-results")
        ui.onAllNodesWithTag("hit").onFirst().performClick()
        ui.onNodeWithTag("chapters").assertIsDisplayed()
        shot("14-search-in-reader")
        back()
        ui.onNodeWithTag("search_results").assertIsDisplayed()
        ui.onNodeWithTag("tab_READ").performClick()
        ui.onNodeWithText("ఆదికాండము 1").assertIsDisplayed()
    }

    @Test fun crossReferencesChainAndUnwind() {
        search("యోహాను 3:16")
        ui.onNodeWithTag("go_to_passage").performClick()
        ui.onNodeWithTag("verse_$john316").performClick()
        ui.onNodeWithText("సంబంధిత వచనాలు (${bible.crossRefCount(john316)})").performClick()
        shot("15-cross-refs")
        val romans = "రోమీయులకు 5:8"
        ui.onNodeWithTag("cross_refs").performScrollToNode(hasText(romans, substring = true))
        ui.onNodeWithText(romans, substring = true).performClick()
        ui.onNodeWithText("రోమీయులకు 5").assertIsDisplayed()
        shot("16-cross-ref-in-reader")
        back()
        ui.onNodeWithText(romans, substring = true).assertIsDisplayed()
        back()
        ui.onNodeWithTag("verse_$john316").assertIsDisplayed()
    }

    @Test fun displaySettings() {
        ui.onNodeWithTag("chapters").assertIsDisplayed()
        ui.onNode(androidx.compose.ui.test.hasContentDescription("అక్షరాలు, రంగులు")).performClick()
        shot("17-display")
        ui.onNodeWithText("సురన్న").performClick()
        ui.onNodeWithText("రాత్రి").performClick()
        back()
        shot("18-read-dark-suranna")
    }

    @Test fun stateSurvivesRecreation() {
        goToJohn316()
        ui.onNodeWithTag("tab_VERSES").performClick()
        ui.activityRule.scenario.recreate()
        ui.waitForIdle()
        ui.onNodeWithTag("verse_pager").assertIsDisplayed()
        ui.onNodeWithTag("tab_READ").performClick()
        ui.onNodeWithTag("verse_$john316").assertIsDisplayed()
        assertEquals(1, ui.onAllNodesWithTag("tab_READ").fetchSemanticsNodes().size)
    }

    @Test @Config(qualifiers = "w840dp-h600dp-land-320dpi") fun tablet() {
        goToJohn316()
        shot("19-tablet")
    }

    @Test @Config(qualifiers = "w360dp-h640dp-night-420dpi", fontScale = 1.5f) fun smallPhoneLargeTextDark() {
        assertEquals(1.5f, RuntimeEnvironment.getFontScale())
        shot("20-small-read")
        ui.onNodeWithTag("tab_VERSES").performClick()
        ui.onNodeWithTag("marker_PRAISE").performClick()
        shot("21-small-verses")
    }
}
