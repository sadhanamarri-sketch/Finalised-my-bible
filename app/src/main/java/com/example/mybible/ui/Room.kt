package com.example.mybible.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.autoSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.example.mybible.edition.Edition
import com.example.mybible.edition.TAB_DP

/**
 * How much room the window has: a phone's; a page's, a Tab upright (or half of one sideways), laid out as on
 * a phone but larger; or two pages' side by side, a Tab sideways: the chapter, and beside it what's opened
 * from it. Only in the Telugu app: My Bible is laid out as on a phone on every screen.
 */
enum class Room { PHONE, PAGE, WIDE }

/** The room this page is laid out for: a phone's, unless MainActivity says otherwise. */
val LocalRoom = staticCompositionLocalOf { Room.PHONE }

/**
 * Set for a page shown beside the chapter, not over it: what its × does. Its top bar shows the × in place of
 * the arrow back to the chapter, which is there beside it already (see BackTopBar).
 */
val LocalBeside = staticCompositionLocalOf<(() -> Unit)?> { null }

// Wide enough for two pages, each no narrower than a phone.
private const val TWO_PAGES_DP = 840

// Shorter than this (a Tab's screen shared with another app, one above the other), it's a phone turned sideways.
private const val PAGE_HEIGHT_DP = 480

fun roomOf(configuration: Configuration): Room {
    val width = configuration.screenWidthDp
    val height = configuration.screenHeightDp
    return when {
        !Edition.TELUGU_ONLY -> Room.PHONE
        minOf(configuration.smallestScreenWidthDp, width) < TAB_DP || height < PAGE_HEIGHT_DP -> Room.PHONE
        width >= TWO_PAGES_DP && width > height -> Room.WIDE
        else -> Room.PAGE
    }
}

/** The widest the chapter's words go: in longer lines, the next is hard to find. */
val READING_WIDTH = 780.dp

/** How far in from the edges the chapter's words are, on a page [width] wide on a Tab. */
fun readingMargin(width: Dp): Dp = maxOf(28.dp, (width - READING_WIDTH) / 2)

/** The widest a page of settings goes: each row's switch near enough to its words. */
val ROWS_WIDTH = 720.dp

/** How far in from the edges such a page's rows are, [phone] on a phone, for a list that scrolls by its margins too. */
@Composable
fun rowsMargin(phone: Dp): Dp =
    if (LocalRoom.current == Room.PHONE) phone
    else maxOf(phone, (LocalConfiguration.current.screenWidthDp.dp - ROWS_WIDTH) / 2 + phone)

/** How wide the page beside the chapter is, in a window [width] wide: about a phone's page. */
fun sideWidth(width: Dp): Dp = (width * 0.4f).coerceIn(360.dp, 440.dp)

/** On a Tab, a page's words and rows no wider than [most], in the middle. On a phone, as it is. */
@Composable
fun Modifier.pageWidth(most: Dp = READING_WIDTH): Modifier =
    if (LocalRoom.current == Room.PHONE) this
    else wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = most).fillMaxWidth()

/** On a Tab, no wider than [most]. On a phone, as it is. */
@Composable
fun Modifier.noWider(most: Dp): Modifier = if (LocalRoom.current == Room.PHONE) this else widthIn(max = most)

/**
 * What's open on a page, say: kept as the screen's turned, in the Telugu app (in My Bible it closes). With a
 * [key], for a page that isn't where it was once it's turned: a list, beside the chapter and then over it.
 */
@Composable
fun <T> rememberTurned(first: T, saver: Saver<T, out Any> = autoSaver(), key: String? = null): MutableState<T> =
    if (Edition.TELUGU_ONLY) rememberSaveable(stateSaver = saver, key = key) { mutableStateOf(first) } else remember { mutableStateOf(first) }

// The lists that open beside the chapter on two pages, not over it: each one's page, and its detour, whose
// "Return to …" banner a phone shows over a verse picked from it.
private val LISTS = mapOf(
    NavTab.SEARCH to Detour.SEARCH,
    NavTab.HIGHLIGHTS to Detour.HIGHLIGHTS,
    NavTab.CROSS_REFERENCES to Detour.CROSS_REFERENCES
)

val NavTab.opensBeside: Boolean get() = this in LISTS
val Detour.opensBeside: Boolean get() = this in LISTS.values

/**
 * The list open: the one [tab] is, or, in the Reader, the one the verse there was picked from ([shown], see
 * MainViewModel.shownDetour). Two pages show it beside the chapter for as long as it's open.
 */
fun listOpen(tab: NavTab, shown: Detour?): NavTab? = when {
    tab.opensBeside -> tab
    tab == NavTab.READER -> LISTS.entries.firstOrNull { it.value == shown }?.key
    else -> null
}
