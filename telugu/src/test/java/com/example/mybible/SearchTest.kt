package com.example.mybible

import android.app.Activity
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.speech.RecognizerIntent
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import com.example.mybible.data.local.AppDatabase
import com.example.mybible.data.local.CrossReferenceEntity
import com.example.mybible.model.TeluguBooks
import com.example.mybible.ui.NavTab
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class SearchTest : AppTest() {
    private fun search(words: String) { app { viewModel.onSearchQueryChanged(words) }; searched() }
    /** Waits for the search, and for the page to show it. */
    private fun searched() {
        settle(60)
        var waits = 0
        while (viewModel.isSearching.value && waits++ < 100) settle(5)
        settle(10)
    }
    private fun found() = viewModel.searchOutcome.value.hits.map { "${it.verse.book} ${it.verse.chapter}:${it.verse.number}" }

    @Test fun wordsVersesAndPlaces() {
        open()
        app { viewModel.selectTab(NavTab.SEARCH) }; settle(40)
        assertNoEnglish("Search"); shot("60-search")

        search("సమాధానము"); val asPrinted = found()
        search("సమాధానం")
        assertTrue("సమాధానం finds what సమాధానము does", asPrinted.isNotEmpty() && found().containsAll(asPrinted))
        assertNoEnglish("సమాధానం"); shot("61-peace")

        for (reference in listOf("యోహాను 3:16", "యోహాను మూడు పదహారు", "యోహాను 316")) {
            search(reference); assertEquals(reference, listOf("John 3:16"), found())
        }
        assertNoEnglish("a verse"); shot("62-verse")
        search("కీర్తనలు 23"); assertEquals(6, found().size)

        search("యోహాను 15లో ప్రేమ")
        assertTrue(found().isNotEmpty() && found().all { it.startsWith("John 15:") })
        assertNoEnglish("in a chapter"); shot("63-in-a-chapter")
        search("ప్రేమ కీర్తనలు")
        assertTrue(found().isNotEmpty() && found().all { it.startsWith("Psalms ") })
        assertNoEnglish("in a book"); shot("68-in-a-book")
        app { viewModel.clearSearchInput() }

        search("పౌలు ప్రార్థన"); assertNoEnglish("in Paul's letters"); shot("64-paul")
        for (who in listOf("యేసు ప్రేమ", "దావీదు ప్రార్థన", "యిర్మీయా ప్రార్థన", "లూకా ప్రార్థన", "యోహాను ప్రేమ", "పేతురు ప్రేమ", "సొలొమోను ప్రేమ", "యెషయా ప్రేమ")) {
            search(who); assertNoEnglish(who)
        }
        search("ప్రేమ"); press("ఏ వచనాలు చూపించాలి"); assertNoEnglish("the filter"); shot("65-filter")
        app { viewModel.setSearchPlace(BiblePlace.Book("John")) }; settle(20); assertNoEnglish("the filter's chapters"); shot("66-filter-chapters")
        search("ఱఱఱఱ"); assertNoEnglish("nothing found")
        assertTrue(shows("వచనాలు దొరకలేదు"))
    }

    /** What the Bible hasn't as it's typed: the nearest it has, said so, and the next nearest to tap. */
    @Test fun theNearestWord() {
        open()
        app { viewModel.selectTab(NavTab.SEARCH) }; settle(40)
        fun nearest() = viewModel.searchOutcome.value.closest.map { it.text }
        search("అబ్రాహాము"); val abraham = found()
        assertTrue(abraham.size > 200); assertEquals(emptyList<String>(), nearest()); assertFalse(tagged("search_closest"))

        search("అబ్రహం")
        assertEquals("అబ్రాహాము", nearest().first()); assertEquals(abraham, found())
        assertNoEnglish("the nearest word"); shot("69-nearest")
        assertTrue(shows("“అబ్రహం” దొరకలేదు. దానికి దగ్గరగా ఉన్నది: “అబ్రాహాము”"))
        // Come back to from the Reader, the list is where it was left.
        val verse = viewModel.searchOutcome.value.hits[20].verse
        val name = "${TeluguBooks.nameOf(verse.book)} ${verse.chapter}:${verse.number}"
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(20); settle(20); assertFalse(tagged("search_closest"))
        press(name); settle(20); assertEquals(NavTab.READER, viewModel.activeTab.value)
        goBack(); assertEquals(NavTab.SEARCH, viewModel.activeTab.value); assertTrue(shows(name)); assertFalse(tagged("search_closest"))
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0); settle(20); assertTrue(tagged("search_closest"))
        // What's typed stays until another is tapped.
        assertEquals("అబ్రహం", viewModel.searchQuery.value)
        val next = nearest()[1]
        press(next); searched()
        assertEquals(next, viewModel.searchQuery.value); assertTrue(found().isNotEmpty()); assertEquals(emptyList<String>(), nearest())

        // Of several words, and only in the place typed beside them.
        search("మోషె ప్రార్థన"); assertEquals("మోషే ప్రార్థన", nearest().first())
        assertTrue(found().isNotEmpty()); assertNoEnglish("the nearest words"); shot("69-nearest-words")
        search("అబ్రహం రోమీయులకు 4")
        assertTrue(found().isNotEmpty() && found().all { it.startsWith("Romans 4:") }); shot("69-nearest-in-a-chapter")
        app { viewModel.clearSearchInput() }

        // A verse, its book spelled another way.
        search("యోహన్ 3:16"); assertEquals(listOf("John 3:16"), found()); assertEquals(listOf("యోహాను 3:16"), nearest())
        assertNoEnglish("the nearest book"); shot("69-nearest-verse")

        // No verse with all of the words: each by itself.
        search("బాబెల్ గోపురం"); assertEquals(emptyList<String>(), found())
        assertEquals(listOf("బాబెలు", "గోపురం"), viewModel.searchOutcome.value.eachWord.map { it.word })
        assertTrue(tagged("search_each_word")); assertNoEnglish("each word"); shot("69-nearest-each")

        // Said, not typed, it's the same.
        ui.onNode(hasTestTag("search_voice")).performClick(); settle(10)
        app {
            shadowOf(activity).receiveResult(shadowOf(activity).nextStartedActivityForResult.intent, Activity.RESULT_OK,
                Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf("జాన్ మూడు పదహారు")))
        }
        searched(); assertEquals(listOf("John 3:16"), found())
    }

    @Test fun byVoice() {
        open()
        app { viewModel.selectTab(NavTab.SEARCH) }; settle(40)
        ui.onNode(hasTestTag("search_voice")).performClick(); settle(10)
        val asked = shadowOf(activity).nextStartedActivityForResult
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, asked.intent.action)
        assertEquals("te-IN", asked.intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        app {
            shadowOf(activity).receiveResult(asked.intent, Activity.RESULT_OK,
                Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf("యోహాను మూడు పదహారు")))
        }
        settle(60)
        assertEquals(listOf("John 3:16"), found())
        assertEquals("యోహాను మూడు పదహారు", viewModel.searchHistory.value.first())
        assertNoEnglish("what was said"); shot("67-voice")

        // Closed with nothing said, that's all there is to it; without the internet, it's why, and in Telugu.
        val networks = context.getSystemService(ConnectivityManager::class.java)
        fun closed(): String? {
            ShadowToast.reset()
            ui.onNode(hasTestTag("search_voice")).performClick(); settle(10)
            app { shadowOf(activity).receiveResult(shadowOf(activity).nextStartedActivityForResult.intent, Activity.RESULT_CANCELED, null) }
            assertEquals(listOf("John 3:16"), found())
            return ShadowToast.getTextOfLatestToast()
        }
        shadowOf(networks).setNetworkCapabilities(networks.activeNetwork, ShadowNetworkCapabilities.newInstance().also { shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) })
        assertEquals(null, closed())
        shadowOf(networks).setActiveNetworkInfo(null)
        assertEquals("మాట్లాడి వెతకడానికి ఇంటర్నెట్ కావాలి. టైప్ చేసి వెతకండి.", closed())
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class HighlightsAndLinksTest : AppTest() {
    @Test fun bothPages() {
        open()
        app { viewModel.loadChapter("John", 3) }
        app { viewModel.addHighlightColor("John", 3, 16, "#F1F1B1"); viewModel.addHighlightColor("Psalms", 23, 1, "#B1F1B1"); viewModel.addHighlightColor("John", 16, 33, "#F1B1B1") }
        app { viewModel.selectTab(NavTab.HIGHLIGHTS) }; settle(40)
        assertNoEnglish("Highlighted Verses"); shot("70-highlights")
        for ((words, verse) in listOf("సమాధానం" to "John 16:33", "కీర్తనలు" to "Psalms 23:1", "లోకాన్ని" to "John 3:16")) {
            assertTrue(words, viewModel.highlightedVerseItems.value.filtered(BiblePlace.WholeBible, emptySet(), words, "John", 3).any { "${it.book} ${it.chapter}:${it.verse}" == verse })
        }
        press("ఏ వచనాలు చూపించాలి"); assertNoEnglish("its filter"); shot("71-highlights-filter")
        app { viewModel.setHighlightsNewestFirst(false); viewModel.updateHighlightsFilter { it.copy(place = BiblePlace.NewTestament, searchOpen = true) } }; settle(20)
        assertNoEnglish("narrowed"); shot("72-highlights-by-book")

        val dao = AppDatabase.getInstance(context).bibleDao()
        runBlocking {
            dao.insertCrossReferences(listOf(Triple("Romans", 5, 8), Triple("1 John", 4, 9), Triple("Isaiah", 53, 6)).map { (b, c, n) -> CrossReferenceEntity("John", 3, 16, b, c, n, n, votes = 50) })
            dao.insertCrossReferences(listOf(CrossReferenceEntity("Matthew", 1, 23, "Isaiah", 7, 14, 14, votes = 50)))
        }
        for ((book, chapter, verse) in listOf(Triple("John", 3, 16), Triple("Matthew", 1, 23))) {
            val source = runBlocking { com.example.mybible.data.BibleRepository(context).getChapterVerses(book, chapter).first { it.number == verse } }
            app { viewModel.openCrossReferences(source) }; settle(40)
            assertNoEnglish("Cross References"); shot("73-links-${book.lowercase()}")
        }
    }
}
