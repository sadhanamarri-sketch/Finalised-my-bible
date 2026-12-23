package com.example.mybible.edition

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.example.mybible.ui.theme.FrauncesFontFamily
import com.example.mybible.ui.theme.GelasioFontFamily
import com.example.mybible.ui.theme.WorkSansFontFamily

/** A label's size: [english] in My Bible, for its small capitals; [telugu] in the Telugu app, whose letters need more to read. */
internal fun labelSize(english: Float, telugu: Float): TextUnit = (if (Edition.TELUGU_ONLY) telugu else english).sp

/** A label's font: [english] in My Bible; the phone's own in the Telugu app, as its verses are in. */
internal fun labelFont(english: FontFamily): FontFamily = if (Edition.TELUGU_ONLY) FontFamily.Default else english

/**
 * A weight that Telugu letters and the numbers beside them both come in, so they look equally bold: the
 * phone draws them from two fonts, and those have only regular and bold alike, not the ones between.
 */
internal fun labelWeight(weight: FontWeight): FontWeight = when {
    !Edition.TELUGU_ONLY -> weight
    weight.weight >= FontWeight.SemiBold.weight -> FontWeight.Bold
    else -> FontWeight.Normal
}

// The fonts of My Bible's screens. They have numbers but no Telugu, which the phone's own font stands in for.
private val ENGLISH_FONTS = setOf(WorkSansFontFamily, FrauncesFontFamily, GelasioFontFamily)

/** [style] for Telugu words with numbers among them: both in the phone's own font, and equally bold. */
internal fun evenlyBold(style: TextStyle): TextStyle = style.copy(
    fontFamily = if (style.fontFamily in ENGLISH_FONTS) FontFamily.Default else style.fontFamily,
    fontWeight = labelWeight(style.fontWeight ?: FontWeight.Normal)
)
