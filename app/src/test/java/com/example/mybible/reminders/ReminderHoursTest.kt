package com.example.mybible.reminders

import com.example.mybible.ui.screens.timesADay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderHoursTest {

    private fun hours(vararg h: Int) = h.map { it * 60 }

    @Test
    fun theyComeFromTheStartToTheEnd() {
        assertEquals(hours(8, 12, 16, 20), ReminderScheduler.slots(8 * 60, 20 * 60, ReminderFrequency.GENTLE))
        assertEquals(hours(8, 11, 14, 17, 20), ReminderScheduler.slots(8 * 60, 20 * 60, ReminderFrequency.REGULAR))
        assertEquals("not past the end", hours(6, 9, 12, 15), ReminderScheduler.slots(6 * 60, 17 * 60, ReminderFrequency.REGULAR))
    }

    @Test
    fun everyHourThatCanBeChosenBringsAtLeastTwo() {
        for (start in ReminderScheduler.startChoices()) {
            assertTrue(ReminderScheduler.endChoices(start).isNotEmpty())
            for (end in ReminderScheduler.endChoices(start)) for (frequency in ReminderFrequency.entries) {
                assertTrue("$start to $end, $frequency", ReminderScheduler.slots(start, end, frequency).size >= 2)
            }
        }
        assertEquals("6 AM to 5 PM", 6 * 60 to 17 * 60, ReminderScheduler.startChoices().run { first() to last() })
        assertEquals("noon to 9 PM", 12 * 60 to 21 * 60, ReminderScheduler.endChoices(8 * 60).run { first() to last() })
        assertEquals("only 9 PM", listOf(21 * 60), ReminderScheduler.endChoices(17 * 60))
    }

    @Test
    fun theTimesAreSaidInWords() {
        assertEquals("4 a day: 8\u00A0AM, 12\u00A0PM, 4\u00A0PM and 8\u00A0PM", timesADay(hours(8, 12, 16, 20)))
        assertEquals("2 a day: 6:30\u00A0AM and 10:30\u00A0AM", timesADay(listOf(6 * 60 + 30, 10 * 60 + 30)))
    }
}
