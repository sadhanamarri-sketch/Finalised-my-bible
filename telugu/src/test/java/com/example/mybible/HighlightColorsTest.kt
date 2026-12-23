package com.example.mybible

import com.example.mybible.model.HIGHLIGHT_COLOR_DEFS
import com.example.mybible.model.HighlightItem
import com.example.mybible.model.inPalette
import com.example.mybible.model.isColorsOwnName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightColorsTest {
    @Test fun eightNamedForWhatAVerseIsMarkedFor() {
        assertEquals(listOf("ప్రేమ", "హెచ్చరిక", "వాగ్దానం", "ఆజ్ఞ", "ప్రార్థన", "విశ్వాసం", "స్తుతి", "సందేహం"), HIGHLIGHT_COLOR_DEFS.map { it.label })
        assertEquals(8, HIGHLIGHT_COLOR_DEFS.map { it.colorHex }.distinct().size)
    }

    /** No highlight is lost with the four colors that went: all twelve come out in one of the eight. */
    @Test fun olderHighlightsKeepTheNearestColor() {
        val twelve = listOf("#F1B1B1", "#F1D1B1", "#F1F1B1", "#D1F1B1", "#B1F1B1", "#B1F1D1", "#B1F1F1", "#B1D1F1", "#B1B1F1", "#D1B1F1", "#F1B1F1", "#f1b1d1")
        val old = twelve.mapIndexed { i, hex -> HighlightItem("John", 3, i + 1, hex, updatedAt = i.toLong()) }
        val now = old.inPalette()
        val eight = HIGHLIGHT_COLOR_DEFS.map { it.colorHex }
        assertEquals(old.map { it.verse to it.updatedAt }, now.map { it.verse to it.updatedAt })
        assertTrue(now.all { it.colorHex in eight })
        // Lime and Mint on one verse: green, once.
        assertEquals(listOf("#B1F1B1"), listOf("#D1F1B1", "#B1F1B1").map { HighlightItem("John", 3, 16, it, updatedAt = 1) }.inPalette().map { it.colorHex })
        assertEquals(old, old.inPalette(eight = false))
    }

    @Test fun aBackupsOwnNamesAreNotTaken() {
        assertTrue(isColorsOwnName("Rose") && isColorsOwnName("గులాబీ"))
        assertFalse(isColorsOwnName("నా పేరు"))
    }
}
