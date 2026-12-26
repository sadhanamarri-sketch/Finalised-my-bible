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
 * @param pages as [labels], on a page with no verse on it (a pause, the end).
 * @param least how small a verse too long for its card is set before it's cut short instead.
 * @param side how far in from the edges the words are, and [most] how wide they go.
 */
@Immutable
internal data class CardSize(val verse: Float, val least: Float, val labels: Float, val side: Dp, val most: Dp, val pages: Float = labels) {
    companion object {
        val Phone = CardSize(verse = 1f, least = 1f, labels = 1f, side = 24.dp, most = Dp.Unspecified)

        /** On a Tab, the words having [width] by [height] (dp) of the screen, with its bars [bars] times a phone's size, and its boxes [boxes] times. */
        fun onTab(room: Room, width: Float, height: Float, bars: Float, boxes: Float): CardSize {
            val side = if (room == Room.WIDE && width >= ROOMY) 80f else 56f
            val verseRoom = minOf(width - 2 * side, MOST) * (height - CardTopPadding.value * bars - CardBottomPadding.value * boxes - AROUND_VERSE)
            val verse = sqrt(verseRoom.coerceAtLeast(0f) / VERSE_ROOM).coerceIn(1f, if (room == Room.WIDE) 1.46f else 1.38f)
            val pages = minOf(verse, 1.3f)
            val labels = if (room == Room.WIDE) maxOf(pages * QUIETER, 1f) else pages
            return CardSize(verse, LEAST, labels, side.dp, MOST.dp, pages)
        }

        private const val LEAST = 0.77f

        // In longer lines, the next is hard to find.
        private const val MOST = 700f
        private const val ROOMY = 700f

        // How much of a card's height the small type over and under a verse takes, about.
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
    else CardSize.onTab(room, screen.screenWidthDp - beside * screen.screenHeightDp, screen.screenHeightDp.toFloat(), barSize(), boxSize())
    return if (letters == 1f) usual else usual.copy(verse = usual.verse * letters)
}

/**
 * How many times a phone's size the bars are here, with all that's on them: larger on a Tab, as it is. On one held
 * sideways they and the small type around a verse are a fifth less, for the verse alone to stand out.
 */
@Composable
internal fun barSize(): Float = if (LocalRoom.current == Room.WIDE) boxSize() * QUIETER else boxSize()

/** As [barSize], what comes up over a card or in a bar's place: the color box, what's just been done, the first hint. */
@Composable
internal fun boxSize(): Float {
    if (LocalRoom.current == Room.PHONE) return 1f
    val screen = LocalConfiguration.current
    return boxesOnTab(screen.screenWidthDp, screen.screenHeightDp)
}

/** As [boxSize], for a window [width] by [height] dp on a Tab. */
internal fun boxesOnTab(width: Int, height: Int): Float = (minOf(width, height) / BARS_FOR).coerceIn(1.25f, 1.5f)

// A phone's bars suit a screen this wide (dp), or this high.
private const val BARS_FOR = 533f

internal const val QUIETER = 0.8f

/** What's in [content], its pictures, its letters and the space around them, [size] times as large. */
@Composable
internal fun AtSize(size: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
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
