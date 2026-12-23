package com.example.mybible

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.example.mybible.data.local.AppDatabase
import com.example.mybible.data.local.CrossReferenceEntity
import com.example.mybible.ui.NavTab
import com.example.mybible.versescroll.VerseSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class VerseScrollTest : AppTest() {
    @Test fun everyPart() {
        open()
        val dao = AppDatabase.getInstance(context).bibleDao()
        // John 3's first verses each linked to four others.
        runBlocking {
            dao.insertCrossReferences((1..5).flatMap { v ->
                listOf(Triple("Romans", 5, 8), Triple("1 John", 4, 9), Triple("Isaiah", 41, 10), Triple("Psalms", 23, 1)).mapIndexed { i, (b, c, n) ->
                    CrossReferenceEntity("John", 3, v, b, c, n, n, votes = 50 - i)
                }
            })
        }
        app { viewModel.loadChapter("John", 3) }
        app { viewModel.addHighlightColor("John", 3, 16, "#F1F1B1") }
        val scroll = viewModel.verseScroll
        app { viewModel.openVerseScroll(); scroll.choose(VerseSource.Chapter("John", 3)) }; settle(40)
        assertNoEnglish("the hint"); shot("30-hint")
        press("సరే")
        assertNoEnglish("a card"); shot("31-card")

        press("ఈ వచనానికి రంగు వేయండి"); assertNoEnglish("the color box"); shot("32-colors")
        press("సూర్యకాంతి"); settle(20); assertNoEnglish("a colored card"); shot("33-colored-card")

        press("ఈ వచనాన్ని బొమ్మగా పంపండి"); settle(40); assertNoEnglish("Share"); shot("34-share")
        back()

        press("యోహాను 3"); assertNoEnglish("which verses"); shot("35-which-verses")
        back()

        press("లోతుగా"); settle(20)
        assertNoEnglish("into the Rabbit hole"); shot("36-rabbit-hole")
        ui.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; settle(40)
        assertTrue("linked from", shows("యోహాను 3:1 నుండి"))
        assertNoEnglish("a linked card"); shot("37-linked-card")

        press("వచన స్క్రోల్ సెట్టింగులు"); assertNoEnglish("its settings"); shot("38-settings")
        press("స్వరం, వేగం"); assertNoEnglish("the voice settings from Verse Scroll"); shot("39-voice")
    }

    /** Swipes on by itself to the end of the shortest psalm. */
    @Test fun theEndAndTheCheckIn() {
        open()
        val scroll = viewModel.verseScroll
        app { scroll.dismissHint(); viewModel.openVerseScroll(); scroll.choose(VerseSource.Chapter("Psalms", 117)) }; settle(40)
        repeat(2) { ui.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; settle(30) }
        assertTrue("the end", shows("కీర్తనలు 117 ముగిసింది."))
        assertNoEnglish("the end"); shot("40-end")
        app { scroll.choose(VerseSource.Chapter("Psalms", 119)) }; settle(30)
        repeat(20) { ui.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; settle(12) }
        shot("41-check-in"); assertTrue("check-in", shows("కాస్త ఆగండి")); assertNoEnglish("the check-in")
    }

    private fun back() = app { android.view.inspector.WindowInspector.getGlobalWindowViews().last().let { v ->
        for (a in listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) v.dispatchKeyEvent(android.view.KeyEvent(a, android.view.KeyEvent.KEYCODE_BACK))
    } }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class PicturesPageTest : AppTest() {
    @Test fun thePage() {
        open()
        app { viewModel.verseScroll.dismissHint(); viewModel.openVerseScroll() }; settle(40)
        press("వచన స్క్రోల్ సెట్టింగులు"); press("బొమ్మల పేజీ"); settle(40)
        assertTrue(shows("ఆదియందు దేవుడు భూమ్యాకాశములను సృజించెను"))
        assertNoEnglish("the Pictures page"); shot("42-pictures")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class ReadAloudTest : AppTest() {
    @Test fun settingsAndReading() {
        open()
        app { viewModel.selectTab(NavTab.SETTINGS) }
        press("వినిపించే సెట్టింగులు"); settle(20)
        assertNoEnglish("the reading settings"); shot("50-voice")
        press("మొత్తం 9 స్వరాలు"); assertNoEnglish("every voice")
        press("రికార్డింగ్"); settle(20); assertNoEnglish("the recording's settings"); shot("51-recording")
        press("ఫోన్ స్వరం")

        app { viewModel.selectTab(NavTab.READER); viewModel.loadChapter("John", 3) }
        app { viewModel.readChapterAloud("John", 3, 16) }; settle(20)
        press("వినిపించే బటన్లు"); assertNoEnglish("the reading bar"); shot("52-bar")
        assertEquals(setOf(true), voice.said.map { it.second }.toSet())
        app { viewModel.sleepIn(15) }; assertNoEnglish("the bar with the sleep timer"); shot("53-sleep")
    }
}
