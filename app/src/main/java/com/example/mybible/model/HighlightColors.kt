package com.example.mybible.model

import com.example.mybible.edition.Edition
import com.example.mybible.edition.tr

/**
 * The full, fixed set of highlight colors — no add/rename/disable/manage
 * flow anymore (that whole "Manage Highlight Colors" feature was removed
 * along with the verse-action-toolbar revamp). Twelve pastel hues stepped
 * evenly around the wheel (30° apart) at the same saturation/lightness, so
 * every color is distinct at a glance and none reads as a near-duplicate of
 * another.
 */
private val TWELVE_COLORS: List<HighlightColorDef> = listOf(
    HighlightColorDef(tr("Rose"), "#F1B1B1"),
    HighlightColorDef(tr("Peach"), "#F1D1B1"),
    HighlightColorDef(tr("Sunshine"), "#F1F1B1"),
    HighlightColorDef(tr("Lime"), "#D1F1B1"),
    HighlightColorDef(tr("Mint"), "#B1F1B1"),
    HighlightColorDef(tr("Seafoam"), "#B1F1D1"),
    HighlightColorDef(tr("Sky"), "#B1F1F1"),
    HighlightColorDef(tr("Azure"), "#B1D1F1"),
    HighlightColorDef(tr("Periwinkle"), "#B1B1F1"),
    HighlightColorDef(tr("Lavender"), "#D1B1F1"),
    HighlightColorDef(tr("Orchid"), "#F1B1F1"),
    HighlightColorDef(tr("Blush"), "#F1B1D1")
)

// The Telugu app's eight: those of the twelve easiest to tell apart, named for what a verse is marked for.
private val EIGHT_COLORS: List<HighlightColorDef> = listOf(
    HighlightColorDef(tr("Love"), "#F1B1B1"),
    HighlightColorDef(tr("Warning"), "#F1D1B1"),
    HighlightColorDef(tr("Promise"), "#F1F1B1"),
    HighlightColorDef(tr("Command"), "#B1F1B1"),
    HighlightColorDef(tr("Prayer"), "#B1F1F1"),
    HighlightColorDef(tr("Faith"), "#B1D1F1"),
    HighlightColorDef(tr("Praise"), "#D1B1F1"),
    HighlightColorDef(tr("Doubt"), "#F1B1F1")
)

val HIGHLIGHT_COLOR_DEFS: List<HighlightColorDef> = if (Edition.TELUGU_ONLY) EIGHT_COLORS else TWELVE_COLORS

/** The four of the twelve the Telugu app hasn't, each with the nearest it has: Lime and Seafoam are Mint's green. */
private val NEAREST_OF_EIGHT = mapOf(
    "#D1F1B1" to "#B1F1B1",
    "#B1F1D1" to "#B1F1B1",
    "#B1B1F1" to "#B1D1F1",
    "#F1B1D1" to "#F1B1B1"
)

/** These highlights in the colors this app has: one in a color it hasn't (made before there were eight, or in My Bible) in the nearest. */
fun List<HighlightItem>.inPalette(eight: Boolean = Edition.TELUGU_ONLY): List<HighlightItem> =
    if (!eight) this
    else map { item -> NEAREST_OF_EIGHT[item.colorHex.uppercase()]?.let { item.copy(colorHex = it) } ?: item }
        .distinctBy { listOf(it.book, it.chapter, it.verse, it.colorHex.uppercase()) }

/** Whether [label] is only a color's name as it comes (My Bible's, in either language), not one someone gave it. */
fun isColorsOwnName(label: String): Boolean = TWELVE_COLORS.any { it.label == label } ||
    label in setOf("Rose", "Peach", "Sunshine", "Lime", "Mint", "Seafoam", "Sky", "Azure", "Periwinkle", "Lavender", "Orchid", "Blush")
