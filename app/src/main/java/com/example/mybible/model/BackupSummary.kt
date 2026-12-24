package com.example.mybible.model

import com.example.mybible.StudiedProgress.count
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** What a backup holds, to say before it's brought back. */
data class BackupSummary(
    val made: Instant?,
    val notes: Int,
    val highlights: Int,
    val studied: Int,
    val words: Int
) {
    val isEmpty: Boolean get() = notes + highlights + studied + words == 0

    /** "14 notes, 126 highlights and 312 studied verses" */
    fun contents(): String {
        val parts = listOf(notes to "note", highlights to "highlight", studied to "studied verse", words to "saved word")
            .filter { (n, _) -> n > 0 }
            .map { (n, what) -> count(n) + " " + what + if (n == 1) "" else "s" }
        return if (parts.size < 2) parts.joinToString() else parts.dropLast(1).joinToString() + " and " + parts.last()
    }

    /** "today", "22 December", or "22 December 2025" once that's another year. Null if the backup doesn't say. */
    fun madeOn(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String? {
        val day = made?.atZone(zone)?.toLocalDate() ?: return null
        return when (day) {
            today -> "today"
            today.minusDays(1) -> "yesterday"
            else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMMM" else "d MMMM yyyy", Locale.ENGLISH))
        }
    }
}

fun BackupData.summary() = BackupSummary(
    made = try { Instant.parse(exportedAt) } catch (e: DateTimeParseException) { null },
    notes = notes.size,
    // A verse in two colors is one highlighted verse.
    highlights = highlights.distinctBy { Triple(it.book, it.chapter, it.verse) }.size,
    studied = completed.size,
    words = savedWords.size
)
