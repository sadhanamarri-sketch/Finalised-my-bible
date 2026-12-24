package com.example.mybible.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemindersFlowTest {

    private class FakeApp(var allowed: Boolean) : RemindersFlow.App {
        var remindersOn = false
        var answers = 0
        override fun notificationsOn() = allowed
        override fun turnOnReminders() { remindersOn = true }
        override fun answered() { answers++ }
    }

    private fun opened(allowed: Boolean): Pair<RemindersFlow, FakeApp> {
        val app = FakeApp(allowed)
        return RemindersFlow(app).apply { open() } to app
    }

    @Test
    fun wantedAndShownByThePhoneTheyreOn() {
        val (flow, app) = opened(allowed = true)
        assertEquals(RemindersStep.ASK, flow.step.value)
        flow.remind()
        assertNull(flow.step.value)
        assertTrue(app.remindersOn)
        assertEquals(1, app.answers)
    }

    @Test
    fun notNowLeavesThemOff() {
        val (flow, app) = opened(allowed = true)
        flow.notNow()
        assertNull(flow.step.value)
        assertFalse(app.remindersOn)
        assertEquals(1, app.answers)
    }

    @Test
    fun refusedByThePhoneItSaysSoAndWaits() {
        val (flow, app) = opened(allowed = false)
        flow.remind()
        assertEquals(RemindersStep.NOTIFICATIONS_OFF, flow.step.value)
        assertFalse("not while they can't show", app.remindersOn)
        assertEquals(0, app.answers)
        // Asked again, refused again.
        flow.remind()
        assertEquals(RemindersStep.NOTIFICATIONS_OFF, flow.step.value)
        // Allowed in the phone's settings.
        app.allowed = true
        flow.remind()
        assertNull(flow.step.value)
        assertTrue(app.remindersOn)
        assertEquals(1, app.answers)
    }

    @Test
    fun notNowAfterRefusingLeavesThemOff() {
        val (flow, app) = opened(allowed = false)
        flow.remind()
        flow.notNow()
        assertNull(flow.step.value)
        assertFalse(app.remindersOn)
        assertEquals(1, app.answers)
    }

    @Test
    fun anAnswerWithThePageGoneTurnsNothingOn() {
        val app = FakeApp(allowed = true)
        val flow = RemindersFlow(app)
        flow.remind()
        flow.notNow()
        assertNull(flow.step.value)
        assertFalse(app.remindersOn)
        assertEquals(0, app.answers)
    }
}
