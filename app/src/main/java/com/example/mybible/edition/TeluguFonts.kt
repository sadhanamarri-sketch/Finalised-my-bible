package com.example.mybible.edition

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.example.mybible.ui.screens.FontOption

// The Telugu app's reading fonts, by their file in its res/font; the first, the phone's own.
private val FONTS = listOf(
    "phone" to "నోటో సాన్స్",
    "noto_serif_telugu" to "నోటో సెరిఫ్",
    "tiro_telugu" to "తిరో తెలుగు",
    "mandali" to "మండలి",
    "suranna" to "సూరన్న"
)

/** The font a verse is read in, chosen in Settings. Looked up by name: My Bible hasn't these files. */
@SuppressLint("DiscouragedApi")
@Composable
fun teluguFontFamily(id: String): FontFamily {
    val context = LocalContext.current
    return remember(id) {
        val font = if (FONTS.any { it.first == id }) context.resources.getIdentifier(id, "font", context.packageName) else 0
        if (font == 0) FontFamily.Default else FontFamily(Font(font))
    }
}

@Composable
fun teluguFontOptions(): List<FontOption> = FONTS.map { (id, name) -> FontOption(id, name, teluguFontFamily(id)) }
