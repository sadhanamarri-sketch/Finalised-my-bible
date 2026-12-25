package com.example.mybible.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SwipeUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mybible.audio.ReadAloudState
import com.example.mybible.edition.Icon
import com.example.mybible.edition.Text
import com.example.mybible.edition.tr
import com.example.mybible.ui.LocalRoom
import com.example.mybible.ui.Room

// The Telugu app's two pills on the Reader, the chapter's and the listening one: each button with its name under
// it, on a solid card about as wide as a phone (My Bible's are smaller, with pictures alone). The names are as
// large as the phone's own letter size asks, as far as there's room (see PillPlan), so that none is ever cut.

/** The corner of both cards: that of the round button the listening one draws in to (see ReadAloudBar). */
internal val PILL_CORNER = READ_BUTTON_SIZE / 2

/** A card's edge, telling it from the words behind it. */
@Composable
internal fun pillEdge() = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

// The widest a card goes, its names' letters and its pictures: larger on a Tab, held further away.
private class PillSize(val widest: Dp, val letters: TextUnit, val picture: Dp)

private val ON_PHONE = PillSize(480.dp, 13.sp, 25.dp)
private val ON_TAB = PillSize(560.dp, 15.sp, 28.dp)

private val pillSize: PillSize @Composable get() = if (LocalRoom.current == Room.PHONE) ON_PHONE else ON_TAB

// Inside a card, around its buttons.
private val INSET = 4.dp

// Down a button: above its picture and below its name, and between them; and a line of its letters, for each dp of them.
private val DOWN = 8.dp
private val OVER_NAME = 3.dp
private const val LINE_HEIGHT = 1.4f

/** A window lower than this (dp) is a phone's turned sideways, or shared. */
internal const val LOW_WINDOW = 480

// The listening card there, wider: the verse is beside its buttons, not over them.
private val WIDEST_LOW = 660.dp
private val VERSE_BESIDE = 176.dp
private val VERSE_OVER = 38.dp

/** How high the chapter's pill is, or no less, and the listening one: for before they're first laid out. */
@Composable
internal fun readerPillHeight(): Dp = buttonHeight() + INSET * 2

@Composable
internal fun listeningPillHeight(): Dp =
    readerPillHeight() + if (LocalConfiguration.current.screenHeightDp < LOW_WINDOW) 0.dp else VERSE_OVER

@Composable
private fun buttonHeight(): Dp {
    val size = pillSize
    return DOWN * 2 + size.picture + OVER_NAME + with(LocalDensity.current) { size.letters.toDp() } * LINE_HEIGHT
}

/** How wide a card is, in a space [width] wide: nearly all of it, up to [widest]. */
private fun cardWidth(width: Dp, widest: Dp): Dp = minOf(width - (width * 0.03f).coerceAtMost(12.dp) * 2, widest)

/**
 * How a card's width is shared: its names in letters [letters] high, the book's button [book] wide (0: there's
 * none) and the others [buttons], all in dp. The same whichever book is open, its name being given the room that
 * the longest needs, or nearly: each button stays where the thumb knows it.
 */
internal class PillPlan(val letters: Float, val book: Float, val buttons: List<Float>) {
    companion object {
        /** The least a button is across, for a finger. */
        const val BUTTON = 48f

        /** The space beside a name, both its sides together, and beside a book's: more, that it's not read as one with Listen. */
        const val BESIDE = 4f
        const val BESIDE_BOOK = 8f

        // Letters no smaller than this, but for the longest books' names: those a little smaller than the others',
        // and no less than this much of them.
        private const val LETTERS = 12f
        private const val LONGEST = 0.92f
        private const val LONGEST_LEAST = 0.85f

        /**
         * For [width] dp, with the buttons' [names] and the [longest] book's as wide as they are for each dp of
         * their letters: the largest letters they all go in with, up to [asked]. Null when they don't.
         */
        fun of(width: Float, names: List<Float>, asked: Float, longest: Float = 0f): PillPlan? {
            var letters = asked
            while (letters >= minOf(asked, LETTERS)) {
                val needs = names.map { maxOf(BUTTON, it * letters + BESIDE) }
                val left = width - needs.sum()
                if (left >= if (longest > 0f) longest * letters * LONGEST_LEAST + BESIDE_BOOK else 0f) {
                    val book = if (longest > 0f) minOf(left, longest * letters * LONGEST + BESIDE_BOOK) else 0f
                    return PillPlan(letters, book, BooksPlan.shareOut(width - book, needs) ?: needs)
                }
                letters -= 0.25f
            }
            return null
        }

        /** Where they don't: the book given two buttons' room, and each name as large as its button takes (see PillButton). */
        fun squeezed(width: Float, names: Int, asked: Float, book: Boolean): PillPlan {
            val each = width / (names + if (book) 2 else 0)
            return PillPlan(minOf(asked, LETTERS), if (book) each * 2 else 0f, List(names) { each })
        }
    }
}

private val NAME_STYLE = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, letterSpacing = 0.sp)

/** How wide a name is, in dp, for each dp of its letters' height. */
private class NameWidths(private val measurer: TextMeasurer, private val density: Density) {
    private val known = HashMap<String, Float>()

    operator fun get(name: String): Float = known.getOrPut(name) {
        with(density) { measurer.measure(tr(name), NAME_STYLE.copy(fontSize = MEASURED.toSp()), softWrap = false, maxLines = 1).size.width.toDp() / MEASURED }
    }

    private companion object { val MEASURED = 40.dp }
}

@Composable
private fun rememberNameWidths(): NameWidths {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    return remember(measurer, density) { NameWidths(measurer, density) }
}

// The books with the longest names, at their last chapters, one of which is the widest in whatever letters the phone has.
private val LONGEST_PLACES: List<String> by lazy {
    BIBLE_BOOKS.map { "$it ${BOOK_CHAPTER_COUNTS[it] ?: 1}" }.sortedByDescending { tr(it).length }.take(6)
}

/**
 * The chapter's pill: its book and chapter ([place], "John 3") for the list of them, Listen, lit while it's
 * read ([listening]), Search, Verse Scroll, and a menu of the rest. In a very narrow window, or with very large
 * letters, Verse Scroll is in the menu too.
 */
@Composable
fun ReaderPill(
    place: String,
    listening: Boolean,
    listenDoes: String,
    blurOn: Boolean,
    menuOpen: Boolean,
    onMenu: (Boolean) -> Unit,
    onBooks: () -> Unit,
    onListen: () -> Unit,
    onSearch: () -> Unit,
    onVerseScroll: () -> Unit,
    onColors: () -> Unit,
    onBlur: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val size = pillSize
    val widths = rememberNameWidths()
    val asked = with(LocalDensity.current) { size.letters.toDp().value }
    BoxWithConstraints(contentAlignment = Alignment.BottomCenter, modifier = modifier) {
        val card = cardWidth(maxWidth, size.widest)
        val plan = remember(card, asked, widths) {
            val room = (card - INSET * 2).value
            val longest = LONGEST_PLACES.maxOf { widths[it] }
            listOf(listOf("Listen", "Search", "Scroll", "Menu"), listOf("Listen", "Search", "Menu"))
                .firstNotNullOfOrNull { names -> PillPlan.of(room, names.map { widths[it] }, asked, longest) }
                ?: PillPlan.squeezed(room, names = 3, asked, book = true)
        }
        val scrollInMenu = plan.buttons.size < 4
        val close = { onMenu(false) }
        Surface(
            shape = RoundedCornerShape(PILL_CORNER),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = pillEdge(),
            shadowElevation = 8.dp,
            modifier = Modifier.width(card)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(INSET)) {
                PillButton(
                    Icons.AutoMirrored.Filled.MenuBook, place, plan.book, plan.letters, widths,
                    Modifier.weight(plan.book).testTag("pill_book_chapter"), beside = PillPlan.BESIDE_BOOK, does = "Books", onClick = onBooks
                )
                val each = plan.buttons.iterator()
                each.next().let {
                    PillButton(
                        Icons.Default.Headphones, "Listen", it, plan.letters, widths,
                        Modifier.weight(it).testTag("pill_listen"), on = listening, does = listenDoes, onClick = onListen
                    )
                }
                each.next().let { PillButton(Icons.Default.Search, "Search", it, plan.letters, widths, Modifier.weight(it).testTag("pill_search"), onClick = onSearch) }
                // One verse at a time, full screen: see VerseScrollScreen.
                if (!scrollInMenu) each.next().let {
                    PillButton(
                        Icons.Default.SwipeUp, "Scroll", it, plan.letters, widths,
                        Modifier.weight(it).testTag("pill_verse_scroll"), does = "Verse Scroll", onClick = onVerseScroll
                    )
                }
                each.next().let {
                    Box(Modifier.weight(it)) {
                        PillButton(Icons.Default.Menu, "Menu", it, plan.letters, widths, Modifier.fillMaxWidth().testTag("pill_menu")) { onMenu(true) }
                        PillMenu(menuOpen, close) {
                            if (scrollInMenu) PillMenuRow(Icons.Default.SwipeUp, "Verse Scroll", Modifier.testTag("pill_verse_scroll")) { close(); onVerseScroll() }
                            PillMenuRow(Icons.Default.Highlight, "Highlighted Verses", Modifier.testTag("pill_highlights")) { close(); onColors() }
                            PillMenuRow(Icons.Default.BlurOn, "Blur mode", Modifier.testTag("pill_blur_toggle"), on = blurOn) { close(); onBlur() }
                            PillMenuRow(Icons.Default.Settings, "Settings", Modifier.testTag("pill_settings")) { close(); onSettings() }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The listening pill's buttons, for ReadAloudBar to put on its card: over them the verse being read (a tap goes to
 * it) and whether a recording's heard; in a low window (a phone turned sideways), beside them. [inSheet], the
 * space given is all its own, as in a verse's sheet.
 */
@Composable
internal fun ListeningButtons(
    state: ReadAloudState,
    inSheet: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onChapterStart: () -> Unit,
    onOpenVerse: () -> Unit,
    onVoice: () -> Unit,
    onEnd: () -> Unit,
    sleepLeft: () -> Long?,
    onSleepIn: (Int) -> Unit,
    onSleepAtChapterEnd: () -> Unit,
    onCancelSleep: () -> Unit,
    onMenu: (Boolean) -> Unit
) {
    val size = pillSize
    val widths = rememberNameWidths()
    val asked = with(LocalDensity.current) { size.letters.toDp().value }
    val low = LocalConfiguration.current.screenHeightDp < LOW_WINDOW
    BoxWithConstraints {
        val widest = if (low) WIDEST_LOW else size.widest
        val card = if (inSheet) minOf(maxWidth, widest) else cardWidth(maxWidth, widest)
        // Beside the buttons, the verse needs its own room.
        val beside = low && card - INSET * 2 - VERSE_BESIDE >= (PillPlan.BUTTON * 6).dp
        val room = (card - INSET * 2 - if (beside) VERSE_BESIDE else 0.dp).value
        val plan = remember(room, asked, widths) {
            // Play and Pause are one button, as wide as the wider.
            val names = listOf(widths["Previous"], maxOf(widths["Play"], widths["Pause"]), widths["Next"], widths["Timer"], widths["Voice"], widths["End"])
            PillPlan.of(room, names, asked) ?: PillPlan.squeezed(room, names.size, asked, book = false)
        }
        val verse: @Composable (Modifier) -> Unit = { modifier ->
            BeingRead(state, plan.letters, widths, stacked = beside, wide = if (beside) VERSE_BESIDE else card - INSET * 2, modifier = modifier, onClick = onOpenVerse)
        }
        Column(Modifier.width(card).padding(INSET)) {
            if (!beside) verse(Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (beside) verse(Modifier.width(VERSE_BESIDE))
                val playing = state.status == ReadAloudState.Status.PLAYING
                val (previous, play, next, timer, voice) = plan.buttons
                val end = plan.buttons.last()
                // The verse again, or early in it the one before; held, the chapter from its first verse.
                PillButton(
                    Icons.Default.SkipPrevious, "Previous", previous, plan.letters, widths, Modifier.weight(previous).testTag("read_aloud_previous"),
                    does = "Previous verse", held = "Read from the start of the chapter" to onChapterStart, onClick = onPrevious
                )
                PillButton(
                    if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play", play, plan.letters, widths,
                    Modifier.weight(play).testTag("read_aloud_play"),
                    main = true, does = if (playing) "Pause reading aloud" else "Go on reading aloud", onClick = onPlayPause
                )
                PillButton(
                    Icons.Default.SkipNext, "Next", next, plan.letters, widths,
                    Modifier.weight(next).testTag("read_aloud_next"), does = "Next verse", onClick = onNext
                )
                // With one set, the time left in its name's place.
                SleepTimerButton(state, sleepLeft, onSleepIn, onSleepAtChapterEnd, onCancelSleep, Modifier.weight(timer), onMenu) { left, open ->
                    PillButton(
                        Icons.Outlined.Bedtime, left ?: "Timer", timer, plan.letters, widths,
                        Modifier.fillMaxWidth().testTag("read_aloud_timer"), on = left != null, does = "Sleep timer", onClick = open
                    )
                }
                PillButton(
                    Icons.Default.Tune, "Voice", voice, plan.letters, widths,
                    Modifier.weight(voice).testTag("read_aloud_voice"), does = "Reading aloud settings", onClick = onVoice
                )
                PillButton(
                    Icons.Default.Close, "End", end, plan.letters, widths,
                    Modifier.weight(end).testTag("read_aloud_end"), does = "Stop reading aloud", onClick = onEnd
                )
            }
        }
    }
}

/** The verse being read, in a space [wide] wide, and at its other end (or, [stacked], under it) that it's a recording that's heard. */
@Composable
private fun BeingRead(
    state: ReadAloudState,
    letters: Float,
    widths: NameWidths,
    stacked: Boolean,
    wide: Dp,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val label = state.verse?.label ?: state.title
    val heard = if (state.recording) "Telugu recording" else null
    val room = wide.value - 28f - if (heard != null && !stacked) widths[heard] * letters + 12f else 0f
    val verse: @Composable () -> Unit = {
        Text(
            text = label, style = NAME_STYLE, fontSize = dpToSp(minOf(letters * 1.23f, room / widths[label])),
            maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, color = MaterialTheme.colorScheme.onSurface
        )
    }
    val recording: @Composable () -> Unit = {
        if (heard != null) Text(
            text = heard, style = NAME_STYLE, fontSize = dpToSp(letters),
            maxLines = 1, softWrap = false, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    val place = modifier
        .clip(RoundedCornerShape(20.dp))
        .clickable(role = Role.Button, onClickLabel = tr("Follow"), onClick = onClick)
        .testTag("read_aloud_verse")
        .heightIn(min = VERSE_OVER)
        .padding(horizontal = 14.dp)
    if (stacked) Column(verticalArrangement = Arrangement.Center, modifier = place.heightIn(min = 48.dp)) { verse(); recording() }
    else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = place) { verse(); recording() }
}

@Composable
private fun dpToSp(dp: Float): TextUnit = with(LocalDensity.current) { dp.dp.toSp() }

/**
 * A pill's button, [width] dp across: [picture] over its [name], in letters [letters] dp high, or for a name too long
 * for that as large as go in with [beside] at its sides. [main], it's in the app's own color, and [on], while what it's for is on, on a ground of
 * that too (in some themes the color alone hardly shows). A screen reader says what a tap [does] where the name alone
 * is too short to tell, and what the button [held] does.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PillButton(
    picture: ImageVector,
    name: String,
    width: Float,
    letters: Float,
    widths: NameWidths,
    modifier: Modifier = Modifier,
    beside: Float = PillPlan.BESIDE,
    main: Boolean = false,
    on: Boolean = false,
    does: String? = null,
    held: Pair<String, () -> Unit>? = null,
    onClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary
    val color = if (main || on) accent else MaterialTheme.colorScheme.onSurface
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (on) accent.copy(alpha = 0.14f) else Color.Transparent)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = does?.let(::tr),
                onLongClickLabel = held?.first?.let(::tr),
                onLongClick = held?.let { (_, hold) -> { haptics.performHapticFeedback(HapticFeedbackType.LongPress); hold() } },
                onClick = onClick
            )
            .padding(vertical = DOWN)
    ) {
        Icon(picture, contentDescription = null, tint = color, modifier = Modifier.size(pillSize.picture))
        // As high whatever its letters, so that the pictures are in line.
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = OVER_NAME).height((letters * LINE_HEIGHT).dp)) {
            Text(
                text = name, style = NAME_STYLE, fontSize = dpToSp(minOf(letters, (width - beside) / widths[name])),
                maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, color = color
            )
        }
    }
}

/** What opens over a pill's button: rows a thumb can't miss. Of the pill's color, so with its edge, and a little above it. */
@Composable
internal fun PillMenu(open: Boolean, onClose: () -> Unit, rows: @Composable () -> Unit) {
    DropdownMenu(
        expanded = open,
        onDismissRequest = onClose,
        offset = DpOffset(0.dp, -(INSET + 6.dp)),
        shape = RoundedCornerShape(18.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = pillEdge()
    ) { rows() }
}

/** A row of it: [on] or off, for one that switches something, with a tick while it's on. */
@Composable
internal fun PillMenuRow(picture: ImageVector?, name: String, modifier: Modifier = Modifier, on: Boolean? = null, onClick: () -> Unit) {
    val lit = MaterialTheme.colorScheme.primary
    val tint = if (on == true) lit else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(name, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface) },
        leadingIcon = picture?.let { { Icon(it, contentDescription = null, tint = tint, modifier = Modifier.size(25.dp)) } },
        trailingIcon = if (on == true) ({ Icon(Icons.Default.Check, contentDescription = null, tint = lit) }) else null,
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 56.dp)
            .then(if (on != null) Modifier.semantics { toggleableState = ToggleableState(on) } else Modifier)
    )
}
