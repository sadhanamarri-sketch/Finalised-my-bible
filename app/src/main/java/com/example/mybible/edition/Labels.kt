package com.example.mybible.edition

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** A label's size: [english] in My Bible, for its small capitals; [telugu] in the Telugu app, whose letters need more to read. */
internal fun labelSize(english: Float, telugu: Float): TextUnit = (if (Edition.TELUGU_ONLY) telugu else english).sp

/** A label's font: [english] in My Bible; the phone's own in the Telugu app, as its verses are in. */
internal fun labelFont(english: FontFamily): FontFamily = if (Edition.TELUGU_ONLY) FontFamily.Default else english
