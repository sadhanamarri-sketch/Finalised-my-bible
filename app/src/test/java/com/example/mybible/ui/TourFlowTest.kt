package com.example.mybible.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TourFlowTest {

    /** The rest of the app: the page it's on, and whether the first question's been answered. */
    private class FakeApp(var tab: NavTab) : TourFlow.App {
        val shown = mutableListOf<TourStop>()
        var answers = 0
        override fun open(stop: TourStop) {
            shown += stop
            tab = stop.tab
        }
        override fun backTo(tab: NavTab) { this.tab = tab }
        override fun answered() { answers++ }
    }

    private val app = FakeApp(NavTab.READER)
    private val flow = TourFlow(app)
    private val step get() = flow.step.value

    private fun fromSettings(tour: Tour) {
        app.tab = NavTab.SETTINGS
        flow.openFromSettings()
        flow.start(tour)
    }

    @Test
    fun startReadingIsTheEndOfIt() {
        flow.welcome()
        assertEquals(TourStep.Looks, step)
        assertEquals("not till they've answered", 0, app.answers)
        flow.close()
        assertNull(step)
        assertEquals(1, app.answers)
        assertTrue("no page opened", app.shown.isEmpty())
    }

    @Test
    fun backOnTheFirstQuestionIsStartReading() {
        flow.welcome()
        flow.back()
        assertNull(step)
        assertEquals(1, app.answers)
    }

    @Test
    fun showMeAroundIsTheQuickTourAndEndsOnTheReader() {
        flow.welcome()
        flow.start(Tour.QUICK)
        assertEquals("answered, should the app be closed halfway round", 1, app.answers)
        for (stop in Tour.QUICK.stops) {
            assertEquals(stop, (step as TourStep.Stop).stop)
            assertEquals("its page is there with it", stop.tab, app.tab)
            flow.next()
        }
        assertNull(step)
        assertEquals(Tour.QUICK.stops, app.shown)
        assertEquals(NavTab.READER, app.tab)
        assertEquals(1, app.answers)
    }

    @Test
    fun theFullTourFromSettingsEndsThere() {
        app.tab = NavTab.SETTINGS
        flow.openFromSettings()
        assertEquals(TourStep.Which, step)
        assertTrue(app.shown.isEmpty())
        flow.start(Tour.FULL)
        repeat(Tour.FULL.stops.size) { flow.next() }
        assertNull(step)
        assertEquals(TourStop.entries, app.shown)
        assertEquals(NavTab.SETTINGS, app.tab)
        assertEquals("not a new install's question", 0, app.answers)
    }

    @Test
    fun neitherTourLeavesSettingsAsItWas() {
        app.tab = NavTab.SETTINGS
        flow.openFromSettings()
        flow.back()
        assertNull(step)
        assertEquals(NavTab.SETTINGS, app.tab)
        assertTrue(app.shown.isEmpty())
    }

    @Test
    fun backIsAStopBackAndFromTheFirstOut() {
        fromSettings(Tour.QUICK)
        flow.next()
        flow.next()
        flow.back()
        assertEquals(TourStop.VERSES, (step as TourStep.Stop).stop)
        flow.back()
        assertTrue((step as TourStep.Stop).first)
        flow.back()
        assertNull(step)
        assertEquals(NavTab.SETTINGS, app.tab)
    }

    @Test
    fun skippedItEndsWhereItBegan() {
        fromSettings(Tour.FULL)
        repeat(4) { flow.next() }
        assertEquals(NavTab.VERSE_SCROLL, app.tab)
        flow.close()
        assertNull(step)
        assertEquals(NavTab.SETTINGS, app.tab)

        flow.welcome()
        flow.start(Tour.QUICK)
        repeat(4) { flow.next() }
        assertEquals(NavTab.SEARCH, app.tab)
        flow.close()
        assertEquals(NavTab.READER, app.tab)
    }

    @Test
    fun aWidgetsPageIsTheOneTheyWant() {
        fromSettings(Tour.QUICK)
        flow.interrupted()
        app.tab = NavTab.NOTES
        assertNull(step)
        // Its buttons, tapped as it goes.
        flow.next()
        flow.back()
        flow.close()
        assertEquals(NavTab.NOTES, app.tab)
    }

    @Test
    fun theFirstQuestionWaitsForThem() {
        flow.welcome()
        flow.interrupted()
        assertEquals(TourStep.Looks, step)
        assertEquals(0, app.answers)
    }

    @Test
    fun theQuickTourIsPartOfTheFullOne() {
        assertEquals(Tour.QUICK.stops, Tour.FULL.stops.filter { it in Tour.QUICK.stops })
        assertFalse(Tour.QUICK.stops.size == Tour.FULL.stops.size)
    }
}
