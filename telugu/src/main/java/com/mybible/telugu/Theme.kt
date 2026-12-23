package com.mybible.telugu

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, vararg weights: Int) = FontFamily(
    weights.map { Font(res, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

/** Interface face. Reading text uses [ReadingFont]. */
private val Anek = variable(R.font.anek_telugu, 400, 500, 600)

enum class ReadingFont(val label: String, val family: FontFamily) {
    NOTO("నోటో", variable(R.font.noto_serif_telugu, 400, 600)),
    MANDALI("మండలి", FontFamily(Font(R.font.mandali))),
    SURANNA("సురన్న", FontFamily(Font(R.font.suranna))),
}

private val Light = lightColorScheme(
    primary = Color(0xFF0B5A50),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCBE7E0),
    onPrimaryContainer = Color(0xFF06332D),
    secondary = Color(0xFF0B5A50),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCBE7E0),
    onSecondaryContainer = Color(0xFF06332D),
    tertiary = Color(0xFF835500),
    background = Color(0xFFF6F9F7),
    onBackground = Color(0xFF13201D),
    surface = Color(0xFFF6F9F7),
    onSurface = Color(0xFF13201D),
    surfaceVariant = Color(0xFFE0E9E5),
    onSurfaceVariant = Color(0xFF4A5B56),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F5F2),
    surfaceContainer = Color(0xFFEAF1ED),
    surfaceContainerHigh = Color(0xFFE3EBE7),
    surfaceContainerHighest = Color(0xFFDCE6E1),
    inverseSurface = Color(0xFF24332F),
    inverseOnSurface = Color(0xFFEAF1ED),
    outline = Color(0xFF6B7D77),
    outlineVariant = Color(0xFFCAD6D1),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF86D3C4),
    onPrimary = Color(0xFF04302A),
    primaryContainer = Color(0xFF144C43),
    onPrimaryContainer = Color(0xFFC6EDE4),
    secondary = Color(0xFF86D3C4),
    onSecondary = Color(0xFF04302A),
    secondaryContainer = Color(0xFF144C43),
    onSecondaryContainer = Color(0xFFC6EDE4),
    tertiary = Color(0xFFE8B95A),
    background = Color(0xFF0D1513),
    onBackground = Color(0xFFDFE8E4),
    surface = Color(0xFF0D1513),
    onSurface = Color(0xFFDFE8E4),
    surfaceVariant = Color(0xFF24312D),
    onSurfaceVariant = Color(0xFFA6B7B1),
    surfaceContainerLowest = Color(0xFF09100E),
    surfaceContainerLow = Color(0xFF131D1A),
    surfaceContainer = Color(0xFF17221F),
    surfaceContainerHigh = Color(0xFF1E2A27),
    surfaceContainerHighest = Color(0xFF273530),
    inverseSurface = Color(0xFFDFE8E4),
    inverseOnSurface = Color(0xFF17221F),
    outline = Color(0xFF7C8E88),
    outlineVariant = Color(0xFF2E3D38),
)

/** [ink] marks text; [swatch] is the solid colour on buttons; [page] fills the verse scroll. */
class MarkerColors(val ink: Color, val swatch: Color, val page: Color)

private val LightMarkers = mapOf(
    Marker.KEY to MarkerColors(Color(0xFFFFE48A), Color(0xFFF2C230), Color(0xFFFFF3C9)),
    Marker.PROMISE to MarkerColors(Color(0xFFBDE8B4), Color(0xFF6DBB5E), Color(0xFFE2F5DD)),
    Marker.PRAYER to MarkerColors(Color(0xFFB9DDF7), Color(0xFF58A6DE), Color(0xFFE0F0FB)),
    Marker.COMMAND to MarkerColors(Color(0xFFFFCBC2), Color(0xFFEE8573), Color(0xFFFFE9E4)),
    Marker.PRAISE to MarkerColors(Color(0xFFDECDF6), Color(0xFFA581DA), Color(0xFFF0E8FB)),
)

private val DarkMarkers = mapOf(
    Marker.KEY to MarkerColors(Color(0xFF5E4A0C), Color(0xFFE3B52E), Color(0xFF2B2306)),
    Marker.PROMISE to MarkerColors(Color(0xFF27502A), Color(0xFF6DBB5E), Color(0xFF122614)),
    Marker.PRAYER to MarkerColors(Color(0xFF1D4A68), Color(0xFF58A6DE), Color(0xFF0C2333)),
    Marker.COMMAND to MarkerColors(Color(0xFF6B332A), Color(0xFFEE8573), Color(0xFF321611)),
    Marker.PRAISE to MarkerColors(Color(0xFF4A3670), Color(0xFFA581DA), Color(0xFF221836)),
)

val LocalMarkers = staticCompositionLocalOf { LightMarkers }
val LocalDisplay = staticCompositionLocalOf { Display() }

// Telugu stacks marks above and below the line, so every role gets more
// leading than Material's Latin defaults.
private fun role(size: Int, line: Int, weight: Int) = TextStyle(
    fontFamily = Anek,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = FontWeight(weight),
    // Otherwise the font's deep descent lifts labels above the icons beside them.
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

private val Type = Typography(
    headlineMedium = role(28, 40, 600),
    headlineSmall = role(24, 34, 600),
    titleLarge = role(20, 30, 600),
    titleMedium = role(17, 26, 600),
    titleSmall = role(15, 22, 600),
    bodyLarge = role(17, 28, 400),
    bodyMedium = role(15, 24, 400),
    bodySmall = role(13, 20, 400),
    labelLarge = role(15, 22, 500),
    labelMedium = role(13, 18, 500),
    labelSmall = role(12, 16, 500),
)

@Composable
fun isDark(choice: ThemeChoice): Boolean = when (choice) {
    ThemeChoice.SYSTEM -> isSystemInDarkTheme()
    ThemeChoice.LIGHT -> false
    ThemeChoice.DARK -> true
}

@Composable
fun TeluguTheme(display: Display, content: @Composable () -> Unit) {
    val dark = isDark(display.theme)
    CompositionLocalProvider(
        LocalMarkers provides if (dark) DarkMarkers else LightMarkers,
        LocalDisplay provides display,
    ) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
    }
}

/** Reading style at the reader's chosen face, size and leading, scaled by [scale]. */
@Composable
fun readingStyle(scale: Float = 1f): TextStyle {
    val display = LocalDisplay.current
    val size = display.size * scale
    return TextStyle(
        fontFamily = display.typeface.family,
        fontSize = size.sp,
        lineHeight = (size * display.spacing).sp,
        color = MaterialTheme.colorScheme.onSurface,
    )
}
