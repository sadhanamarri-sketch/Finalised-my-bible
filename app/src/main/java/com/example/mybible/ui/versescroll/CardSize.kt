package com.example.mybible.ui.versescroll

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.mybible.ui.LocalRoom
import com.example.mybible.ui.Room
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * How large a card's words are, and how much of its width they have: a phone's on a phone; on a Tab, larger the
 * more room there is for them, the same for every verse.
 *
 * @param verse how many times a phone's size the verse is, and [labels] the small type above and below it.
 * @param least how small a verse too long for its card is set before it's cut short instead.
 * @param side how far in from the edges the words are, and [most] how wide they go.
 */
@Immutable
internal data class CardSize(val verse: Float, val least: Float, val labels: Float, val side: Dp, val most: Dp) {
    companion object {
        val Phone = CardSize(verse = 1f, least = 1f, labels = 1f, side = 24.dp, most = Dp.Unspecified)

        /** On a Tab, the words having [width] by [height] (dp) of the screen, with its bars [bars] times a phone's size. */
        fun onTab(room: Room, width: Float, height: Float, bars: Float): CardSize {
            val side = if (room == Room.WIDE && width >= ROOMY) 80f else 56f
            val verseRoom = minOf(width - 2 * side, MOST) * (height - PHONE_BARS * bars - AROUND_VERSE)
            val verse = sqrt(verseRoom.coerceAtLeast(0f) / VERSE_ROOM).coerceIn(1f, if (room == Room.WIDE) 1.46f else 1.38f)
            return CardSize(verse, LEAST, minOf(verse, 1.3f), side.dp, MOST.dp)
        }

        private const val LEAST = 0.77f

        // In longer lines, the next is hard to find.
        private const val MOST = 700f
        private const val ROOMY = 700f

        // How much of a card's height a phone's bars take, and the small type over and under a verse, about.
        private const val PHONE_BARS = 196f
        private const val AROUND_VERSE = 104f

        // The room (dp by dp) a verse at a phone's size is given: a little less than a phone gives it.
        private const val VERSE_ROOM = 131_000f
    }
}

/**
 * The size of a card's words here, [beside] its picture (see [pictureBeside]) or over all of the screen, the
 * verse's as large as has been chosen: [letters] times its usual.
 */
@Composable
internal fun cardSize(beside: Float = 0f, letters: Float = 1f): CardSize {
    val room = LocalRoom.current
    val screen = LocalConfiguration.current
    val usual = if (room == Room.PHONE) CardSize.Phone
    else CardSize.onTab(room, screen.screenWidthDp - beside * screen.screenHeightDp, screen.screenHeightDp.toFloat(), barSize())
    return if (letters == 1f) usual else usual.copy(verse = usual.verse * letters)
}

/** How many times a phone's size the bars are here, and all that's on them or comes up in their place: larger on a Tab, as it is. */
@Composable
internal fun barSize(): Float {
    if (LocalRoom.current == Room.PHONE) return 1f
    val screen = LocalConfiguration.current
    return barsOnTab(screen.screenWidthDp, screen.screenHeightDp)
}

/** As [barSize], for a window [width] by [height] dp on a Tab. */
internal fun barsOnTab(width: Int, height: Int): Float = (minOf(width, height) / BARS_FOR).coerceIn(1.25f, 1.5f)

// A phone's bars suit a screen this wide (dp), or this high.
private const val BARS_FOR = 533f

/** What's in [content], its pictures, its letters and the space around them, [barSize] times as large. */
@Composable
internal fun AtBarSize(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val size = barSize()
    CompositionLocalProvider(LocalDensity provides if (size == 1f) density else Density(density.density * size, density.fontScale), content = content)
}

/**
 * How wide a picture [shape] (its width over its height) is beside a card's words on a Tab held sideways, as a
 * share of the screen's height: whole, unless that leaves the words under about half of the screen.
 */
@Composable
internal fun pictureBeside(shape: Float): Float {
    val screen = LocalConfiguration.current
    return shape.coerceIn(0.4f, 0.45f * screen.screenWidthDp / screen.screenHeightDp)
}

/** Keeps clear, at the start, of a picture as wide as [share] of the height there is. */
internal fun Modifier.clearOf(share: Float): Modifier =
    if (share == 0f) this
    else layout { measurable, constraints ->
        val width = (constraints.maxWidth - constraints.maxHeight * share).roundToInt().coerceAtLeast(0)
        val content = measurable.measure(constraints.copy(minWidth = minOf(constraints.minWidth, width), maxWidth = width))
        layout(constraints.maxWidth, content.height) { content.place(constraints.maxWidth - width, 0) }
    }
