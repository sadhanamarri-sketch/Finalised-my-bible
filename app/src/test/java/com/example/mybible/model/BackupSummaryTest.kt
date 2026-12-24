package com.example.mybible.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class BackupSummaryTest {

    private fun has(notes: Int = 0, highlights: Int = 0, studied: Int = 0, words: Int = 0) =
        BackupSummary(null, notes, highlights, studied, words)

    @Test
    fun whatItHoldsInWords() {
        assertEquals("14 notes, 126 highlights and 312 studied verses", has(14, 126, 312).contents())
        assertEquals("1 note, 1 highlight, 1 studied verse and 1 saved word", has(1, 1, 1, 1).contents())
        assertEquals("2 notes and 5 saved words", has(notes = 2, words = 5).contents())
        assertEquals("23,145 studied verses", has(studied = 23145).contents())
        assertEquals("", has().contents())
    }

    @Test
    fun anEmptyOne() {
        assertTrue(has().isEmpty)
        assertFalse(has(words = 1).isEmpty)
        assertTrue(BackupData(tags = listOf("Prayer")).summary().isEmpty)
    }

    @Test
    fun aVerseInTwoColorsIsOneHighlight() {
        val backup = BackupData(
            highlights = listOf(
                HighlightItem("John", 3, 16, "#FFD700"),
                HighlightItem("John", 3, 16, "#90EE90"),
                HighlightItem("John", 3, 17, "#FFD700")
            ),
            completed = listOf(CompletedVerseItem("John", 3, 16, 0L))
        )
        assertEquals("2 highlights and 1 studied verse", backup.summary().contents())
    }

    @Test
    fun theDayItWasMade() {
        val india = ZoneId.of("Asia/Kolkata")
        val today = LocalDate.of(2026, 12, 24)
        fun on(made: String) = BackupData(exportedAt = made).summary().madeOn(today, india)
        assertEquals("today", on("2026-12-24T03:10:00Z"))
        // Before midnight in London, the next day in India.
        assertEquals("today", on("2026-12-23T20:00:00Z"))
        assertEquals("yesterday", on("2026-12-23T10:00:00Z"))
        assertEquals("22 December", on("2026-12-22T10:00:00Z"))
        assertEquals("9 March 2025", on("2025-03-09T10:00:00Z"))
    }

    @Test
    fun oneThatDoesntSayWhen() {
        assertNull(BackupData().summary().madeOn())
        assertNull(BackupData(exportedAt = "last week").summary().madeOn())
    }
}
