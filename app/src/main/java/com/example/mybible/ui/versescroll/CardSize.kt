package com.example.mybible.ui.versescroll

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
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
 * @param side how far in from the edges the words are, and [most] how wide they go.
 */
@Immutable
internal data class CardSize(val verse: Float, val labels: Float, val side: Dp, val most: Dp) {
    companion object {
        val Phone = CardSize(verse = 1f, labels = 1f, side = 24.dp, most = Dp.Unspecified)

        /** On a Tab, the words having [width] by [height] (dp) of the screen. */
        fun onTab(room: Room, width: Float, height: Float): CardSize {
            val side = if (room == Room.WIDE && width >= ROOMY) 80f else 56f
            val verseRoom = minOf(width - 2 * side, MOST) * (height - AROUND_VERSE)
            val verse = sqrt(verseRoom.coerceAtLeast(0f) / VERSE_ROOM).coerceIn(1f, if (room == Room.WIDE) 1.46f else 1.38f)
            return CardSize(verse, minOf(verse, 1.3f), side.dp, MOST.dp)
        }

        // In longer lines, the next is hard to find.
        private const val MOST = 700f
        private const val ROOMY = 700f

        // The bars, and the small type over and under a verse, take about this much of a card's height.
        private const val AROUND_VERSE = 300f

        // The room (dp by dp) a verse at a phone's size is given: about what a phone gives it.
        private const val VERSE_ROOM = 157_000f
    }
}

/** The size of a card's words here, [beside] its picture (see [pictureBeside]) or over all of the screen. */
@Composable
internal fun cardSize(beside: Float = 0f): CardSize {
    val room = LocalRoom.current
    if (room == Room.PHONE) return CardSize.Phone
    val screen = LocalConfiguration.current
    return CardSize.onTab(room, screen.screenWidthDp - beside * screen.screenHeightDp, screen.screenHeightDp.toFloat())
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

/** Keeps clear, at the end, of a picture as wide as [share] of the height there is. */
internal fun Modifier.clearOf(share: Float): Modifier =
    if (share == 0f) this
    else layout { measurable, constraints ->
        val width = (constraints.maxWidth - constraints.maxHeight * share).roundToInt().coerceAtLeast(0)
        val content = measurable.measure(constraints.copy(minWidth = minOf(constraints.minWidth, width), maxWidth = width))
        layout(constraints.maxWidth, content.height) { content.place(0, 0) }
    }
