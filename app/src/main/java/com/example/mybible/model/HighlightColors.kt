package com.example.mybible.model

import com.example.mybible.edition.tr

/**
 * The full, fixed set of highlight colors — no add/rename/disable/manage
 * flow anymore (that whole "Manage Highlight Colors" feature was removed
 * along with the verse-action-toolbar revamp). Twelve pastel hues stepped
 * evenly around the wheel (30° apart) at the same saturation/lightness, so
 * every color is distinct at a glance and none reads as a near-duplicate of
 * another.
 */
val HIGHLIGHT_COLOR_DEFS: List<HighlightColorDef> = listOf(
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
