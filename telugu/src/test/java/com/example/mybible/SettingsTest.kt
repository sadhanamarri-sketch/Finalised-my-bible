package com.example.mybible

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.compose
import com.example.mybible.edition.tr
import com.example.mybible.reminders.ReminderMessages
import com.example.mybible.reminders.ReminderReceiver
import com.example.mybible.reminders.ReminderScheduler
import com.example.mybible.ui.NavTab
import com.example.mybible.ui.TourMode
import com.example.mybible.ui.components.CURATED_TOUR_STEPS
import com.example.mybible.ui.components.FULL_TOUR_STEPS
import com.example.mybible.widget.ContinueReadingWidget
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
import java.io.File

private val LATIN = Regex("[A-Za-z]{2,}")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class SettingsTest : AppTest() {
    @Test fun settingsAndReminders() {
        shadowOf(context as android.app.Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        open()
        app { viewModel.loadChapter("John", 3) }
        app { viewModel.selectTab(NavTab.SETTINGS) }; settle(30)
        assertNoEnglish("Settings"); shot("80-settings")
        press("మండలి"); shot("81-font")

        press("చదవమని గుర్తు చేయి"); if (!viewModel.remindersEnabled.value) app { viewModel.setRemindersEnabled(true) }
        press("ఎన్నిసార్లు"); assertNoEnglish("reminders with no hours yet")
        app { viewModel.setReminderStartMinutes(6 * 60) }
        press("ఎంచుకోండి"); assertNoEnglish("the hours to pick"); shot("82-hours")
        press("మధ్యాహ్నం 12:00")
        assertEquals(12 * 60, viewModel.reminderEndMinutes.value)
        app { viewModel.setReminderEndMinutes(21 * 60) }
        press("సందేశాల అంశాలు"); assertNoEnglish("reminders"); shot("83-reminders")
        assertEquals(listOf(360, 540, 720, 900, 1080, 1260), ReminderScheduler.slotsMinutes(context))

        // One of them, as it arrives.
        ReminderReceiver().onReceive(context, Intent().putExtra("minutesOfDay", 540))
        val manager = context.getSystemService(NotificationManager::class.java)
        val said = manager.activeNotifications.single { it.id == 540 }.notification.extras
        assertEquals("నా బైబిల్", said.getString(Notification.EXTRA_TITLE))
        val body = said.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue(body, "యోహాను 3" in body && !LATIN.containsMatchIn(body))
        assertTrue(manager.notificationChannels.none { LATIN.containsMatchIn("${it.name} ${it.description}") })

        press("యాప్ పరిచయం చూపించు"); assertEquals(TourMode.CHOOSING, viewModel.tourMode.value)
        app { viewModel.finishTour() }
        shot("84-backup-and-help"); assertNoEnglish("the end of Settings")
        assertFalse(shows("Google", substring = true))

        // Kept in a file, and brought back.
        app { viewModel.addHighlightColor("John", 3, 16, "#F1F1B1") }
        // Another phone's, with a verse this one hasn't; the one taken off here since stays off.
        val here = runBlocking { viewModel.exportBackupJson() }
        val mark = Regex("\\{[^{}]*\"verse\":\\s*16[^{}]*\\}").find(here)!!.value
        val file = here.replace(mark, mark + "," + mark.replace("16", "17"))
        app { viewModel.clearHighlight("John", 3, 16) }
        for ((name, text, says) in listOf(
            Triple("a file that's no backup", "no backup", "Couldn't read that backup file"),
            Triple("a backup brought back", file, "Restored: 1 new highlights")
        )) {
            app { viewModel.importFromBackupJson(text) }
            for (i in 1..30) if (!shows(tr(says))) settle(2)
            assertTrue(name, shows(tr(says))); assertNoEnglish(name)
            if (text == file) shot("85-restored")
            settle(80)
        }
        assertEquals(listOf(17), runBlocking { viewModel.highlights.first() }.map { it.verse })
    }

    @Test fun everyReminderIsInTelugu() {
        for (line in ReminderMessages.ALL) {
            val telugu = tr(line)
            assertEquals(line, 1, Regex(Regex.escape("{ref}")).findAll(telugu).count())
            assertFalse(line, LATIN.containsMatchIn(telugu.replace("{ref}", "")))
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class TourTest : AppTest() {
    @Test fun theTour() {
        open(tour = true)
        assertEquals(TourMode.CHOOSING, viewModel.tourMode.value)
        assertNoEnglish("the tour's choice"); shot("90-tour-choice")
        press("అన్నీ")
        assertTrue(FULL_TOUR_STEPS.none { it.tab == NavTab.NOTES || it.tab == NavTab.STUDIED })
        FULL_TOUR_STEPS.forEachIndexed { i, step ->
            settle(20)
            assertEquals(step.tab, viewModel.activeTab.value)
            assertTrue(step.title, shows(tr(step.description)))
            assertNoEnglish("the tour: ${step.title}"); shot("91-tour-${i + 1}")
            press(if (i == FULL_TOUR_STEPS.lastIndex) "అయింది" else "ముందుకు")
        }
        assertEquals(TourMode.NONE, viewModel.tourMode.value)
        app { viewModel.startTour() }; press("ముఖ్యమైనవి")
        repeat(CURATED_TOUR_STEPS.size) { i -> press(if (i == CURATED_TOUR_STEPS.lastIndex) "అయింది" else "ముందుకు") }
        assertNoEnglish("the short tour's end"); shot("92-tour-end")
    }

    /** On the smallest phone, in large letters, every step's buttons are there whole; words that leave them no room scroll. */
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun inLargeLettersOnASmallPhone() {
        RuntimeEnvironment.setFontScale(1.5f)
        open(tour = true); press("అన్నీ")
        FULL_TOUR_STEPS.forEachIndexed { i, step ->
            settle(20); shot("96-tour-small-${i + 1}")
            // (There, the pill has no room for Scroll: it's in the menu, and the tour says so.)
            if (step.title == "Verse Scroll") { assertFalse(tagged("pill_verse_scroll")); assertTrue(shows("కింద ఉన్న మెనూ నుండి", substring = true)); assertFalse(shows(tr(step.description))) }
            val onward = if (i == FULL_TOUR_STEPS.lastIndex) "అయింది" else "ముందుకు"
            for (name in listOfNotNull("వదిలేయి", "వెనక్కి".takeIf { i > 0 }, onward)) {
                val button = ui.onNode(hasText(name) and hasClickAction()).fetchSemanticsNode(); val dp = context.resources.displayMetrics.density
                assertTrue("${step.title}, $name: broken in two", button.size.height <= 56 * dp)
                assertTrue("${step.title}, $name: off the card", button.boundsInRoot.height >= button.size.height - 1 && button.boundsInRoot.bottom <= (568 - 16) * dp)
            }
            press(onward)
        }
        assertEquals(TourMode.NONE, viewModel.tourMode.value)
        RuntimeEnvironment.setFontScale(1f)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class WidgetTest : AppTest() {
    private fun words(view: View): List<String> = when (view) {
        is android.widget.TextView -> listOf(view.text.toString())
        is android.view.ViewGroup -> (0 until view.childCount).flatMap { words(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test fun theWidget() {
        open()
        for ((name, book, height) in listOf(Triple("93-widget", "John", 94), Triple("94-widget-tall", "John", 188), Triple("95-widget-long", "1 Thessalonians", 94))) {
            app { viewModel.loadChapter(book, 3) }
            app { viewModel.persistCurrentReadingPosition() }
            val views = runBlocking { ContinueReadingWidget().compose(context, size = DpSize(360.dp, height.dp)) }
            val holder = FrameLayout(context)
            val view = views.apply(context, holder); holder.addView(view)
            val density = context.resources.displayMetrics.density
            val w = (360 * density).toInt(); val h = (height * density).toInt()
            holder.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            holder.layout(0, 0, w, h)
            val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { holder.draw(Canvas(it)) }
            File("build/screens/$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val said = words(holder)
            assertTrue("$said", said.none(LATIN::containsMatchIn) && tr("$book 3") in said)
            if (height > 140) assertEquals(listOf("రంగు వేసినవి", "వెతుకు", "వచన స్క్రోల్"), said.takeLast(3))
        }
        assertFalse(LATIN.containsMatchIn(context.getString(R.string.continue_reading_widget_description)))
    }
}
