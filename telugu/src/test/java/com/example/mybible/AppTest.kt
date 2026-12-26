package com.example.mybible

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.work.Configuration
import androidx.work.WorkManager
import com.example.mybible.audio.ReadAloudHub
import com.example.mybible.audio.EngineOption
import com.example.mybible.audio.Speaker
import com.example.mybible.audio.VoiceOption
import com.example.mybible.data.BibleDataInitializer
import com.example.mybible.data.TeluguBibleImporter
import com.example.mybible.data.local.AppDatabase
import com.example.mybible.ui.MainViewModel
import com.example.mybible.ui.NavTab
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.concurrent.TimeUnit

// A class a test, each in its own process (forkEvery): the app keeps its place for as long as it runs.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class FirstOpenTest : AppTest() {
    @Test fun firstOpenReadsBeforeTheBibleIsReady() {
        open(imported = false); settle(30)
        shot("00-first-open")
        assertTrue(shows("ఆదికాండము 1"))
        assertTrue(shows("ఆదియందు", substring = true))
        for (n in 1..3) assertTrue("$n's dagger", tagged("xref_marker_$n"))
        assertNoEnglish("the first page")
        assertEquals("నా బైబిల్", context.getString(R.string.app_name))
        val icon = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        context.getDrawable(R.mipmap.ic_launcher)!!.apply { setBounds(0, 0, 432, 432) }.draw(Canvas(icon))
        File("build/screens/00-icon.png").outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class ReaderTest : AppTest() {
    @Test fun readerSheetAndPicker() {
        open()
        val dao = AppDatabase.getInstance(context).bibleDao()
        runBlocking {
            assertEquals(31_101, dao.countAllVerses())
            assertTrue(dao.getChapter("John", 3).single { it.number == 16 }.isRedLetter)
            assertTrue(!dao.getChapter("John", 3).single { it.number == 1 }.isRedLetter)
        }

        // The books, John, chapter 3, verse 3.
        ui.onNodeWithTag("pill_book_chapter").performClick(); settle()
        assertNoEnglish("the books"); shot("01-books")
        app { viewModel.setShowBookPicker(false) }
        app { viewModel.loadChapter("John", 1) }; settle(20)
        app { viewModel.setShowBookPicker(true) }
        shot("01-books-at-john")
        ui.onNodeWithTag("book_row_current").performClick(); settle()
        assertNoEnglish("the chapters"); shot("02-chapters")
        ui.onNodeWithTag("chapter_btn_3").performClick(); settle()
        assertNoEnglish("the verses"); shot("03-verses")
        ui.onNodeWithTag("picker_start_of_chapter").performClick(); settle(30)
        assertTrue(shows("యోహాను 3"))
        assertNoEnglish("the Reader"); shot("04-reader")
        for (gone in listOf("pill_telugu_toggle", "pill_greek_toggle")) assertTrue(gone, !tagged(gone))

        // A tap on a verse's words opens its sheet, not a dictionary; a color marks the verse.
        ui.onNodeWithTag("verse_item_2").performTouchInput { down(centerRight.copy(x = centerRight.x * 0.4f)); up() }; settle(20)
        assertEquals(2, viewModel.selectedVerse.value?.number)
        assertNoEnglish("the verse's sheet"); shot("06-verse-sheet")
        ui.onNodeWithText("వాగ్దానం").performClick(); settle()
        shot("07-colored")
        app { viewModel.setSelectedVerse(null) }
        assertEquals(listOf(2), runBlocking { viewModel.highlights.first() }.filter { it.book == "John" && it.chapter == 3 }.map { it.verse })
        shot("08-highlighted")
        // A long press (My Bible's way into marking studied) opens the sheet too.
        ui.onNodeWithTag("verse_item_1").performTouchInput { longClick() }; settle(20)
        assertEquals(1, viewModel.selectedVerse.value?.number)
        app { viewModel.setSelectedVerse(null) }

        app { viewModel.jumpToVerse("John", 3, 16) }; settle(30)
        shot("09-focused")
        app { viewModel.readChapterAloud("John", 3, 16) }; settle(20)
        assertTrue(voice.said.isNotEmpty() && voice.said.all { it.second })
        assertNoEnglish("the reading bar"); shot("10-reading")
        app { viewModel.stopReading() }

        ui.onNodeWithTag("pill_menu").performClick(); settle()
        for (item in listOf("రంగు వేసిన వచనాలు", "మిగతా వచనాలు మసకగా", "సెట్టింగులు")) assertTrue(item, shows(item))
        assertNoEnglish("the menu"); shot("05-menu")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class OtherPagesTest : AppTest() {
    @Test fun otherPages() {
        open()
        app { viewModel.loadChapter("John", 3) }
        app { viewModel.addHighlightColor("John", 3, 16, "#F1F1B1") }
        for (tab in listOf(NavTab.HIGHLIGHTS, NavTab.SETTINGS, NavTab.SEARCH)) {
            app { viewModel.selectTab(tab) }; settle()
            shot("20-${tab.name.lowercase()}"); assertNoEnglish(tab.name)
        }
        app { viewModel.onSearchQueryChanged("ప్రేమ") }; settle(60)
        shot("21-found"); assertNoEnglish("what a search found")
        app { viewModel.openVerseScroll() }; settle(60)
        shot("22-verse-scroll"); assertNoEnglish("Verse Scroll")
    }
}

/** Uses the real app as a person would; each step also saves a picture under build/screens. */
abstract class AppTest {
    @get:Rule val ui = createEmptyComposeRule()
    protected lateinit var activity: MainActivity
    protected lateinit var viewModel: MainViewModel
    private lateinit var scenario: ActivityScenario<MainActivity>
    protected val context: Context get() = RuntimeEnvironment.getApplication()

    /** A voice that never finishes a verse, until it's told to ([finish]). */
    protected class PhoneVoice : Speaker {
        val said = mutableListOf<Pair<String, Boolean>>()
        private var saying: String? = null
        fun finish() { saying?.let { listener?.onDone(it) } }
        /** It has got [at] of the way (0 to 1) through what it's saying. */
        fun reach(at: Float) { saying?.let { listener?.onRange(it, (said.last().first.length * at).toInt()) } }
        override var listener: Speaker.Listener? = null
        override val ready: Boolean? = true
        override fun hasTelugu(): Boolean? = true
        override fun speak(id: String, text: String, telugu: Boolean, rate: Float, voice: String?, pitch: Float) { said += text to telugu; saying = id }
        override fun stop() {}
        override fun voices(telugu: Boolean): List<VoiceOption> = List(9) { VoiceOption("te-$it", "India ${it + 1}", online = it == 8, depth = 120f + 20 * it) }
        override fun engines() = listOf(EngineOption("google", "Google TTS", usual = true), EngineOption("vox", "VoxSherpa", usual = false))
    }
    protected val voice = PhoneVoice()

    @Before fun start() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(context, Configuration.Builder().build())
        // Here, unlike on a phone, the app of the test before is still there: its reading, and what its view models are made with.
        ReadAloudHub.reset(); ReadAloudHub.speakerFactory = { _, _ -> voice }
        ReflectionHelpers.setStaticField(ViewModelProvider.AndroidViewModelFactory::class.java, "_instance", null)
        ui.mainClock.autoAdvance = false
    }

    /** The app opened; past the tour it offers the first time, unless [tour]. */
    protected fun open(imported: Boolean = true, tour: Boolean = false) {
        if (imported) runBlocking { TeluguBibleImporter.importInto(context, AppDatabase.getInstance(context).bibleDao()) }
        scenario = ActivityScenario.launch(MainActivity::class.java).onActivity {
            activity = it
            viewModel = ViewModelProvider(it)[MainViewModel::class.java]
            if (!tour) viewModel.finishTour()
        }
        settle(40)
    }

    /** The phone or Tab turned, or its screen shared with another app: the window is now [qualifiers]'. */
    protected fun turn(qualifiers: String) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        scenario.recreate().onActivity {
            activity = it
            viewModel = ViewModelProvider(it)[MainViewModel::class.java]
        }
        settle(40)
    }

    protected fun settle(steps: Int = 15) = repeat(steps) {
        ui.mainClock.advanceTimeBy(100)
        ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS)
        Thread.sleep(15)
    }

    protected fun app(action: () -> Unit) { activity.runOnUiThread(action); settle() }

    /** Presses the button [tag], which is on screen. */
    protected fun tap(tag: String, steps: Int = 20) {
        val button = ui.onNodeWithTag(tag)
        button.fetchSemanticsNode().run { assertTrue("$tag is on screen", positionInRoot.y + size.height <= activity.window.decorView.height) }
        button.performClick(); settle(steps)
    }

    /** The phone's own Back. */
    protected fun goBack() { activity.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }; settle(25) }

    /** The whole screen, kept in build/screens as [name]. */
    protected fun shot(name: String): Bitmap {
        settle()
        val views = WindowInspector.getGlobalWindowViews().filter { it.isShown }
        val picture = Bitmap.createBitmap(views[0].width, views[0].height, Bitmap.Config.ARGB_8888)
        for (view in views) {
            val at = IntArray(2).also(view::getLocationOnScreen)
            val params = view.layoutParams as? WindowManager.LayoutParams
            val canvas = Canvas(picture)
            if (view !== views[0] && params != null && params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                canvas.drawColor((params.dimAmount * 255).toInt() shl 24)
            }
            canvas.translate(at[0].toFloat(), at[1].toFloat())
            view.draw(canvas)
        }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return picture
    }

    // Every page's leftover English, told together at the end.
    private val english = mutableListOf<String>()

    @After fun noEnglish() = assertEquals(english.joinToString("\n"), 0, english.size)

    /** Notes any English words on screen. */
    protected fun assertNoEnglish(where: String) {
        val latin = Regex("[A-Za-z]{2,}")
        // Names, and sizes, that stay as they are.
        val names = Regex("ChatGPT|Unsplash|openbible\\.info \\(CC BY\\)|Google( TTS| Speech Services)?|VoxSherpa( TTS)?|YGFM|AI|Genesis [\\d.-]+(png)?|\\d+(px|dp)")
        val left = ui.onAllNodes(SemanticsMatcher("words") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map(AnnotatedString::text) +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }.filter { latin.containsMatchIn(it.replace(names, "")) }
        if (left.isNotEmpty()) english += "$where: ${left.distinct()}"
    }

    /** Presses what says [name], or what a screen reader calls that, scrolling to it if need be. */
    protected fun press(name: String) {
        val node = ui.onAllNodes(hasText(name) or hasContentDescription(name)).onFirst()
        val place = node.fetchSemanticsNode()
        val list = generateSequence(place.parent) { it.parent }.firstOrNull { SemanticsActions.ScrollBy in it.config }
        // By hand: the test library's own way there never ends while the clock is held.
        if (list != null && (place.positionInRoot.y < list.positionInRoot.y || place.positionInRoot.y + place.size.height > list.boundsInRoot.bottom)) {
            app { list.config[SemanticsActions.ScrollBy].action!!(0f, place.positionInRoot.y - list.boundsInRoot.center.y) }
        }
        node.performClick(); settle(20)
    }

    protected fun shows(text: String, substring: Boolean = false) = ui.onAllNodes(hasText(text, substring), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    protected fun tagged(tag: String) = ui.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
}
