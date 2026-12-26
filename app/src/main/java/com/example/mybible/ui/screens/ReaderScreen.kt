package com.example.mybible.ui.screens

import com.example.mybible.edition.Edition
import com.example.mybible.edition.tr
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.example.mybible.edition.Icon
import com.example.mybible.edition.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.example.mybible.audio.ChapterReading
import com.example.mybible.audio.ReadAloudState
import com.example.mybible.audio.ReadingPlace
import com.example.mybible.audio.VerseToRead
import com.example.mybible.data.onVerse
import com.example.mybible.model.CompletedVerseItem
import com.example.mybible.model.HighlightColorDef
import com.example.mybible.model.HighlightItem
import com.example.mybible.model.PrintedTogetherData
import com.example.mybible.model.NoteItem
import com.example.mybible.model.Verse
import com.example.mybible.ui.components.RenameHighlightColorDialog
import com.example.mybible.ui.Detour
import com.example.mybible.ui.LocalRoom
import com.example.mybible.ui.MainViewModel
import com.example.mybible.ui.NavTab
import com.example.mybible.ui.ReaderPickMode
import com.example.mybible.ui.Room
import com.example.mybible.ui.SIDE_PAGE_MS
import com.example.mybible.ui.SidePage
import com.example.mybible.ui.VerseBeside
import com.example.mybible.ui.opensBeside
import com.example.mybible.ui.readingMargin
import com.example.mybible.ui.rememberDoneTyping
import com.example.mybible.ui.rememberTurned
import com.example.mybible.ui.sideWidth
import com.example.mybible.ui.components.ReadAloudBar
import com.example.mybible.ui.components.ReadAloudHint
import com.example.mybible.ui.components.ReadAloudOffer
import com.example.mybible.ui.components.ReadAloudSheet
import com.example.mybible.ui.components.ReaderPill
import com.example.mybible.ui.components.listeningPillHeight
import com.example.mybible.ui.components.readerPillHeight
import com.example.mybible.ui.components.rememberReadAloudNotificationAsk
import com.example.mybible.ui.components.VerseActionToolbar
import com.example.mybible.ui.components.VerseCard
import com.example.mybible.ui.components.PickModeBanner
import com.example.mybible.ui.components.BIBLE_BOOKS

// Notes attached to an exact verse — checks every entry in `refs`, not just
// the legacy single book/chapter/verse fields. A note picked with multiple
// references (see MainViewModel's picking mode) attaches to *all* of them,
// so the old refs-blind check was missing markers/previews for every verse
// past the first one on a multi-ref note. A note on a whole chapter (verse 0) is at its first verse.
private fun com.example.mybible.model.NoteItem.matchesVerse(book: String, chapter: Int, verse: Int): Boolean {
    if (refs.isNotEmpty()) {
        return refs.any { it.book == book && it.chapter == chapter && it.verse.coerceAtLeast(1) == verse }
    }
    return this.book == book && this.chapter == chapter && this.verse == verse
}

// Detour-banner identities — one flat color per destination, all seven built
// the same way, so no banner reads as more "official" than another (this
// replaces an earlier version that mixed theme-tuned M3 ColorScheme roles
// for four of the six with flat colors for the other two). None of these
// are per-theme tuned; instead each banner's background is a low-alpha wash
// of its color composited over the current background (see
// bannerContainerColor below), which self-adapts to whichever of the 5
// themes is active, and the "Return" button uses the flat color directly
// with a computed (not hardcoded) contrasting label.
private val CrossReferencesBannerColor = Color(0xFFC97B63) // warm terracotta
private val SearchBannerColor = Color(0xFF5B8A6E) // sage green
private val LexiconBannerColor = Color(0xFFB08A3E) // gold/amber
private val NoteBannerColor = Color(0xFF3F7D7A) // dusty teal
private val HighlightedVersesBannerColor = Color(0xFF4C6FA5) // muted steel-blue
private val StudiedBannerColor = Color(0xFF7D5BA6) // muted violet
private val VerseScrollBannerColor = Color(0xFF9C5878) // muted plum

// How long the Reader's one-time "Tap a verse to hear it" line stays over the reading bar.
private const val TAP_HINT_MS = 8_000L

// Reading aloud, how long after the page is let go (looked around by hand) it goes back to the verse being read.
private const val LOOK_AROUND_MS = 5_000L

// How long the reading bar shows in full as a reading starts, before it draws in to its round button.
private const val BAR_INTRO_MS = 3_000L

// While it reads, how long the full bar stays after a tap on its round button brought it back (or after it
// was last touched), before it draws in again, as a video player's controls do.
private const val BAR_OPEN_MS = 4_000L

// Reading aloud, how long the pill stays after the reading starts or plays on (or after the page is let go,
// the pill brought back by a scroll up), before it drops away and the bar goes down into its place.
private const val PILL_AWAY_MS = 3_000L

// How long the pill takes to go or come back, and the page's room for it with it.
private const val PILLS_MS = 280

// How far over the bottom of the screen (or the phone's own bar there) the pill is.
private val PILL_FROM_EDGE = 16.dp

// How far over the pill the reading's bar is (in the Telugu app, only what's offered at a reading's end).
private val OVER_PILL = 10.dp

// The Telugu app's room between a chapter's last verse, scrolled to, and the pill.
private val UNDER_LAST_VERSE = 16.dp

// About a line of a verse: with less of it than that on the page, it's out of sight.
private val A_LINE = 24.dp

// Reading a verse longer than the page, how often the Telugu app looks how far down it the words have got.
private const val WORDS_MS = 500L

/**
 * A list's padding whose room at the bottom ([under]) is read as the list is laid out: as it changes little by little
 * (a reading's bar coming and going), only the list moves with it.
 */
private class PagePadding(private val side: Dp, private val top: Dp, private val under: State<Dp>) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = side
    override fun calculateTopPadding(): Dp = top
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = side
    override fun calculateBottomPadding(): Dp = under.value
}

/** Same "subtle container + matching solid button" recipe for all seven
 *  detour banners. */
@Composable
private fun bannerContainerColor(identity: Color): Color =
    identity.copy(alpha = 0.16f).compositeOver(MaterialTheme.colorScheme.background)

private fun bannerOnButtonColor(identity: Color): Color =
    if (identity.luminance() < 0.5f) Color.White else Color.Black

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
    // On a Tab sideways, the list open beside the chapter, if one is.
    beside: (@Composable () -> Unit)? = null
) {
    val verses by viewModel.verses.collectAsState()
    val verseNumbersWithXrefs by viewModel.verseNumbersWithXrefs.collectAsState()
    val quotationSides by viewModel.quotationSides.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val currentBook by viewModel.currentBook.collectAsState()
    val currentChapter by viewModel.currentChapter.collectAsState()

    val redLetterEnabled by viewModel.redLetterEnabled.collectAsState()
    val showTeluguInline by viewModel.showTeluguInline.collectAsState()
    val teluguTogether by viewModel.teluguTogether.collectAsState()
    // Verses the Telugu Bible prints together (backlog 56), shown and acted on as one: with the Telugu on
    // and "Verses printed together" on.
    val printedTogether = remember(currentBook, currentChapter, teluguTogether, showTeluguInline) {
        if (teluguTogether && showTeluguInline) PrintedTogetherData.byVerse(viewModel.printedTogether(currentBook, currentChapter))
        else emptyMap()
    }
    // A verse's group's verses: just the verse, when it's in none.
    fun groupOf(verse: Verse): List<Verse> =
        printedTogether[verse.number]?.takeIf { verse.book == currentBook && verse.chapter == currentChapter }
            ?.of(verses) { it.number }?.takeIf { it.isNotEmpty() } ?: listOf(verse)
    val showInterlinear by viewModel.showInterlinear.collectAsState()
    val fontSizeSp by viewModel.fontSizeSp.collectAsState()
    val teluguFontSizeSp by viewModel.teluguFontSizeSp.collectAsState()
    val greekFontSizeSp by viewModel.greekFontSizeSp.collectAsState()
    val hebrewFontSizeSp by viewModel.hebrewFontSizeSp.collectAsState()
    val verseSpacingDp by viewModel.verseSpacingDp.collectAsState()
    val englishLineHeightMultiplier by viewModel.englishLineHeightMultiplier.collectAsState()
    val teluguLineHeightMultiplier by viewModel.teluguLineHeightMultiplier.collectAsState()
    val englishFontFamilyName by viewModel.englishFontFamilyName.collectAsState()

    val isBlurModeEnabled by viewModel.isBlurModeEnabled.collectAsState()
    val focusedVerseNumber by viewModel.focusedVerseNumber.collectAsState()
    val focusRequest by viewModel.focusRequest.collectAsState()
    val focusedVerseBlurEnabled by viewModel.focusedVerseBlurEnabled.collectAsState()
    val focusedVersePinToTop by viewModel.focusedVersePinToTop.collectAsState()
    val focusedVerseOffsetPx by viewModel.focusedVerseOffsetPx.collectAsState()
    // A verse opened from a Nave's topic page returns to that page (see TopicScreen).
    val searchTopic by viewModel.openTopic.collectAsState()
    val lexiconReturnTab by viewModel.lexiconReturnTab.collectAsState()
    // The banner up: the newest detour's, along the trail of them (backlog 65). On two pages, none for a list,
    // which is there beside the chapter.
    val room = LocalRoom.current
    val newestDetour by viewModel.shownDetour.collectAsState()
    val shownDetour = newestDetour?.takeUnless { room == Room.WIDE && it.opensBeside }
    val readerAnchor by viewModel.readerAnchor.collectAsState()

    val completedVerses by viewModel.completedVerses.collectAsState(initial = emptyList())
    val highlights by viewModel.highlights.collectAsState(initial = emptyList())
    val highlightColorDefs by viewModel.highlightColorDefs.collectAsState(initial = emptyList())
    val notes by viewModel.notes.collectAsState(initial = emptyList())

    val selectedVerse by viewModel.selectedVerse.collectAsState()
    val readerPickMode by viewModel.readerPickMode.collectAsState()
    val pickBannerMessage by viewModel.pickBannerMessage.collectAsState()
    val pickedNoteRefs by viewModel.pickedNoteRefs.collectAsState()
    val noteDraft by viewModel.noteDraft.collectAsState()

    // Reading aloud: a chapter being read in the Reader, the verse being read, and the settings sheet.
    val readAloudState by viewModel.readAloudState.collectAsState()
    val readingInReader = readAloudState.active && readAloudState.place == ReadingPlace.READER
    // Playing, the page is for listening: a tap on a verse reads it (see the verses below).
    val listening = readingInReader && readAloudState.status == ReadAloudState.Status.PLAYING
    // The verse being read, when it's in the chapter on screen.
    val verseBeingRead = readAloudState.verse
        ?.takeIf { readingInReader && it.book == currentBook && it.chapter == currentChapter }?.verse
    // Reading a chapter other than the one on screen (a cross reference looked at while it reads).
    val readingElsewhere = readingInReader && readAloudState.verse != null && verseBeingRead == null
    // The bar's offers: Undo after a tap moved the reading, Next chapter once one's been read through.
    val readingMovedFrom by viewModel.readingMovedFrom.collectAsState()
    val chapterReadThrough by viewModel.chapterReadThrough.collectAsState()
    val teluguForReading by viewModel.teluguForReading.collectAsState()
    var readAloudSheetOpen by rememberTurned(false)
    val barHeightAtFirst = if (Edition.TELUGU_ONLY) with(LocalDensity.current) { listeningPillHeight().roundToPx() } else 0
    var readAloudBarHeightPx by remember { mutableStateOf(barHeightAtFirst) }
    // The page moved by hand while a verse is being read, to look around (see LOOK_AROUND_MS), and the
    // times it was let go (a fling coming to rest).
    var lookingAround by remember { mutableStateOf(false) }
    var letGo by remember { mutableIntStateOf(0) }
    // In the Telugu app, the reading paused by the page being scrolled off it: a tap still reads, so the verse
    // scrolled to can be the next one heard.
    var scrolledOff by rememberTurned(false)
    // The Telugu app has one pill at a time: while its chapter's being read, playing or paused, the reading's own is in
    // the main one's place, in full, and that comes back once the reading's over.
    val readingPillAlone = Edition.TELUGU_ONLY && readingInReader
    // Whether it's being read at this very moment, for what a hand on the page does ([listening] is a frame behind).
    fun readingNow(): Boolean = viewModel.readAloudState.value.let {
        it.status == ReadAloudState.Status.PLAYING && it.place == ReadingPlace.READER
    }
    val readerScope = rememberCoroutineScope()
    val askForNotifications = rememberReadAloudNotificationAsk()
    // Reads the chapter on screen aloud from [verse]; with nothing to read with (Telugu alone, and no
    // Telugu voice), the settings say why.
    fun readAloudFrom(verse: Int) {
        lookingAround = false
        viewModel.readChapterAloud(currentBook, currentChapter, verse)
        val now = viewModel.readAloudState.value
        if (!now.active && (now.noTeluguVoice || now.noVoice)) readAloudSheetOpen = true
        if (now.active) askForNotifications()
    }

    // Seeds the list's first rendered frame near the target verse instead
    // of always starting at index 0 (the chapter header) — the real
    // scroll-to-focus effect below only runs *after* the first frame is
    // composed and drawn (LaunchedEffect bodies run post-composition), so
    // without this, even a mount where verses/focusedVerseNumber are
    // already fully resolved (e.g. after MainActivity's cold-start gate)
    // would still visibly flash the top of the chapter for that one frame
    // before snapping to the target. This is a *different* problem from
    // the one that gate fixed (verses being empty/target not yet landed
    // when the "did the user scroll away" watcher starts observing) —
    // removing this as "redundant" once the gate landed was wrong; the two
    // don't overlap. Approximates "verse N sits at LazyColumn index N"
    // (index 0 is the chapter header, see itemsIndexed(verses) below)
    // since chapters are verse-numbered 1..count without gaps in the vast
    // majority of cases; any off-by-a-little from a rare gap is just a
    // small correction once scrollToItem runs, not a full jump from the
    // top. Only read once (remember has no keys) — later focus changes go
    // through scrollToItem instead.
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = focusedVerseNumber ?: 0)

    // Snapshots the top-visible verse into MainViewModel right before
    // ReaderScreen is torn down (visiting another tab) — see
    // MainViewModel.saveReaderAnchor's doc for why this exists and how
    // it's consumed on the next mount. rememberUpdatedState is required
    // here, not a plain closure over `verses`/`currentBook`/`currentChapter`:
    // DisposableEffect(Unit)'s block (and everything it captures) only
    // actually runs once, at first composition, but onDispose needs
    // whatever the *latest* values were at the moment of teardown, which
    // can be many recompositions later.
    val latestVerses = rememberUpdatedState(verses)
    val latestBook = rememberUpdatedState(currentBook)
    val latestChapter = rememberUpdatedState(currentChapter)
    DisposableEffect(Unit) {
        onDispose {
            val topVerseNumber = latestVerses.value
                .getOrNull(listState.firstVisibleItemIndex - 1)
                ?.number
            viewModel.saveReaderAnchor(latestBook.value, latestChapter.value, topVerseNumber)
        }
    }

    // Keeps MainViewModel's liveTopVerse current for as long as Reader
    // stays on screen — unlike the anchor above (only snapshotted at
    // tab-switch-away), this needs to reflect the actual top-visible verse
    // at any moment, since backgrounding the app with the home button
    // while still on the Reader tab never disposes this composable at all.
    // See MainViewModel.reportLiveTopVerse's doc.
    LaunchedEffect(listState, currentBook, currentChapter, verses) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .collect { idx ->
                val topVerseNumber = verses.getOrNull(idx - 1)?.number
                viewModel.reportLiveTopVerse(currentBook, currentChapter, topVerseNumber)
            }
    }

    // Measured height of whatever's floating over the bottom of the list
    // right now (the chapter-nav pill, or the verse-action toolbar when a
    // verse is selected) — fed into the LazyColumn's bottom padding below
    // instead of a guessed constant, so the last verse never ends up
    // physically hidden underneath it. Mirrors Capacitor's updateBarMetrics,
    // which measures the real header/nav height rather than hardcoding it.
    val pillHeightAtFirst = if (Edition.TELUGU_ONLY) with(LocalDensity.current) { readerPillHeight().roundToPx() } else 0
    var bottomOverlayHeightPx by remember { mutableStateOf(pillHeightAtFirst) }
    // And, in the Telugu app, of what's offered over the pill once a chapter's been read through (Next chapter).
    val nextOffered = Edition.TELUGU_ONLY && chapterReadThrough != null && !readingInReader
    var offerHeightPx by remember { mutableIntStateOf(0) }
    // The phone's own bar, at the bottom of the screen, which the pill stands over and the page goes on down behind.
    val phoneBar by rememberUpdatedState(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
    val bottomOverlayPaddingDp = with(LocalDensity.current) {
        if (Edition.TELUGU_ONLY) {
            // All that's there, the phone's bar too: scrolled to its end, the chapter's last verse is wholly above the
            // pill that's there, and above what's offered over it at a reading's end. (In My Bible a button follows it.)
            phoneBar + PILL_FROM_EDGE + (if (readingPillAlone) readAloudBarHeightPx else bottomOverlayHeightPx).toDp() + UNDER_LAST_VERSE +
                if (nextOffered) offerHeightPx.toDp() + OVER_PILL else 0.dp
        } else {
            (bottomOverlayHeightPx.toDp() + 24.dp).coerceAtLeast(24.dp) +
                // Reading aloud's bar, just over the pill.
                if (readingInReader) readAloudBarHeightPx.toDp() + 10.dp else 0.dp
        }
    }

    // Per-item measured heights (px), keyed by LazyColumn item index —
    // needed to reconstruct an absolute "scrollTop"/"scrollHeight" the way
    // Capacitor's DOM scrollEl.scrollTop/scrollHeight naturally have them,
    // since LazyListLayoutInfo only exposes offsets relative to the
    // viewport for whatever's currently visible. Fed continuously as items
    // are measured; unmeasured items (below/above the current viewport)
    // fall back to the running average in centerItemIndex below.
    val itemHeights = remember { mutableStateMapOf<Int, Int>() }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo }
            .collect { infos ->
                infos.forEach { info -> itemHeights[info.index] = info.size }
            }
    }

    // Which way the chapter changed most recently — drives the slide
    // direction of the AnimatedContent around the verse list below.
    // true = moved forward (next chapter), false = moved backward (prev).
    var chapterSwipeForward by remember { mutableStateOf(true) }

    // Temporary "cross-reference focus blur": when a jump lands on a
    // specific verse (cross-reference tap, or the return-to-source jump),
    // the target verse should sit centered in the viewport with the rest
    // of the chapter blurred — same visual as manual Blur Mode — until the
    // user actually scrolls away from it, at which point it behaves like
    // normal reading again. `xrefFocusLandedIndex`/`xrefFocusLandedOffset`
    // record exactly where we scrolled to (item index *and* pixel offset,
    // since the centering below rarely lands at offset 0); comparing
    // against that captured position — rather than watching for any scroll
    // event, or assuming offset 0 — avoids false-clearing from the
    // scrollToItem calls themselves, which also flow through the same
    // nested-scroll machinery a real drag would.
    var xrefFocusActive by remember { mutableStateOf(false) }
    var xrefFocusLandedIndex by remember { mutableStateOf(-1) }
    var xrefFocusLandedOffset by remember { mutableStateOf(0) }
    // Which jump (MainViewModel.focusRequest) that landing was for — see the
    // "scrolled away" watcher below for why it matters.
    var xrefFocusLandedRequest by remember { mutableStateOf(-1) }
    // Tracks which chapter the effect below last ran for, so it can tell a
    // genuine chapter change (which should reset scroll to the top when
    // there's no focus target) apart from focusedVerseNumber simply being
    // cleared within the *same* chapter — e.g. tapping a blurred verse to
    // dismiss focus, or scrolling away from the landed verse — neither of
    // which should snap the reader back to the top of the chapter.
    var lastFocusEffectChapterKey by remember { mutableStateOf<Pair<String, Int>?>(null) }

    // A Tab sideways: beside the chapter, the verse tapped (its colors, and the verses it goes with), or
    // else the list open.
    val windowWidth = LocalConfiguration.current.screenWidthDp.dp
    val sideWidth = sideWidth(windowWidth)
    val sideOpen = room == Room.WIDE && (selectedVerse != null || beside != null)
    fun marginWith(side: Boolean) = if (room == Room.PHONE) 16.dp else readingMargin(if (side) windowWidth - sideWidth else windowWidth)
    // The chapter is narrower beside it, and its lines may break elsewhere: as it opens or closes, the verse
    // tapped (or the first in view) stays where it is on the screen, and one jumped to lands again (below).
    val tappedItem = remember(currentBook, currentChapter) { intArrayOf(-1) }
    val sideWasOpen = remember { booleanArrayOf(sideOpen) }
    SideEffect {
        if (sideWasOpen[0] == sideOpen) return@SideEffect
        sideWasOpen[0] = sideOpen
        xrefFocusLandedRequest = -1
        itemHeights.clear()
        val inView = listState.layoutInfo.visibleItemsInfo
        val kept = inView.firstOrNull { it.index == tappedItem[0] } ?: inView.firstOrNull { it.offset >= 0 }
        if (kept != null) listState.requestScrollToItem(kept.index, -kept.offset)
    }
    // It comes in from the right, the chapter moving over for it.
    val sideShown by animateFloatAsState(if (sideOpen) 1f else 0f, tween(SIDE_PAGE_MS), label = "sidePage")

    // Scroll to top (or the focused cross-reference/search verse) when the
    // chapter changes. Keyed on `verses` too, not just currentBook/
    // currentChapter: those two update synchronously the moment navigation
    // starts, but the new chapter's verse list arrives later from a
    // suspend/Room query. Without `verses` as a key this effect ran
    // immediately against the *previous* chapter's still-loaded list, so
    // indexOfFirst either matched the wrong verse or (usually for higher
    // verse numbers, which are less likely to coincidentally exist at the
    // same index in the old chapter) found nothing and fell back to
    // scrolling to item 0 — i.e. dropping at the top of the chapter instead
    // of the target verse. Also keyed on focusedVerseNumber: a
    // cross-reference jump within the *same* chapter never changes
    // currentBook/currentChapter (loadChapter is called with the same
    // values, which a MutableStateFlow drops as a no-op), so without this
    // key a same-chapter xref tap wouldn't re-scroll or re-focus at all.
    LaunchedEffect(currentBook, currentChapter, verses, focusedVerseNumber, focusedVerseBlurEnabled, focusedVersePinToTop, readerAnchor, focusRequest, sideOpen) {
        if (verses.isEmpty()) return@LaunchedEffect
        // Guard against a stale `verses` list from before a tab switch —
        // e.g. returning from a Greek/Hebrew lexicon citation tears down
        // and remounts Reader, and loadChapter() updates currentBook/
        // currentChapter synchronously while the *previous* chapter's
        // verses can still be sitting in this shared ViewModel flow until
        // the new chapter's query resolves. Without this check, this
        // effect ran its full landing logic against the wrong chapter's
        // verse list: the indexOfFirst lookup for the target verse
        // correctly found nothing in an unrelated chapter, fell into the
        // "not found" branch below, and left the reader unblurred at item
        // 0 — worse, that branch never syncs xrefFocusLandedIndex/Offset,
        // so the "scrolled away" watcher's very first real sample (once
        // the correct chapter *did* load) saw a mismatch and cleared
        // focusedVerseNumber before this effect got a chance to retry with
        // the right data. `verses` is already a key of this effect, so it
        // reruns the moment the correct list lands — simply waiting here
        // is enough; there's nothing useful to do with a mismatched list.
        if (verses.first().book != currentBook || verses.first().chapter != currentChapter) return@LaunchedEffect
        val chapterKey = currentBook to currentChapter
        val isNewChapter = chapterKey != lastFocusEffectChapterKey
        lastFocusEffectChapterKey = chapterKey
        if (isNewChapter) {
            // A different chapter means a different set of row heights at
            // the same indices (e.g. leaving Psalm 119 for a 3-verse
            // chapter) — old cached heights would skew centerItemIndex's
            // ramp math until re-measured, so start clean each time the
            // chapter actually changes.
            itemHeights.clear()
        }
        val targetVerseNumber = focusedVerseNumber
        if (targetVerseNumber != null) {
            val idx = verses.indexOfFirst { it.number == targetVerseNumber }
            if (idx >= 0) {
                val targetIndex = idx + 1
                // First bring the target item into the laid-out set so its
                // actual measured height is available, then (unless
                // pinToTop) re-scroll with a computed offset so the verse
                // lands centered in the viewport instead of flush with the
                // top — pinToTop skips that: it means this is a scroll-
                // position *restore* (Telugu/interlinear toggle), where the
                // point is to leave the anchor verse exactly where it
                // already was on screen, not spotlight a new one.
                listState.scrollToItem(targetIndex, if (focusedVersePinToTop) -focusedVerseOffsetPx else 0)
                if (!focusedVersePinToTop) {
                    val layoutInfo = listState.layoutInfo
                    val itemInfo = layoutInfo.visibleItemsInfo.find { it.index == targetIndex }
                    if (itemInfo != null) {
                        val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
                        val extraSpace = (viewportHeight - itemInfo.size).coerceAtLeast(0)
                        if (extraSpace > 0) {
                            // Negative scrollOffset pushes the item down from
                            // the top of the viewport by half the leftover
                            // space, centering it.
                            listState.scrollToItem(targetIndex, -(extraSpace / 2))
                        }
                    }
                }
                xrefFocusLandedIndex = listState.firstVisibleItemIndex
                xrefFocusLandedOffset = listState.firstVisibleItemScrollOffset
                xrefFocusLandedRequest = focusRequest
                // No spotlight while the Reader reads aloud: the verse being read is the one to see.
                val reading = viewModel.readAloudState.value
                xrefFocusActive = focusedVerseBlurEnabled &&
                    !(reading.status == ReadAloudState.Status.PLAYING && reading.place == ReadingPlace.READER)
            } else {
                listState.scrollToItem(0)
                xrefFocusActive = false
            }
        } else if (isNewChapter) {
            // No explicit jump target — this is either the very first
            // load, or ReaderScreen was just remounted after a visit to
            // another tab. In the remount case, restore to wherever the
            // reader last was in *this exact* book/chapter (see
            // MainViewModel.saveReaderAnchor's doc) rather than always
            // dropping to the top — a genuine chapter change (swiping
            // forward/back) naturally won't match the anchor's stale
            // book/chapter, so it still falls through to scrolling to 0.
            val anchor = readerAnchor
            val anchorIdx = if (anchor != null && anchor.book == currentBook && anchor.chapter == currentChapter) {
                verses.indexOfFirst { it.number == anchor.verse }
            } else {
                -1
            }
            if (anchorIdx >= 0) {
                listState.scrollToItem(anchorIdx + 1)
                viewModel.consumeReaderAnchor()
            } else {
                listState.scrollToItem(0)
            }
            xrefFocusActive = false
        } else {
            // Same chapter, no focus target — this is focus being cleared
            // (blur dismissed by tap, or the user scrolled away from the
            // landed verse), not a fresh chapter open, so leave the scroll
            // position exactly where the reader already is.
            xrefFocusActive = false
        }
    }

    // Watches for the user actually moving away from the landed verse and
    // clears the temporary jump-target state — both the local blur flag
    // and the ViewModel's focusedVerseNumber itself. The first emission
    // from snapshotFlow is the position we just landed on (matches the
    // target, so the condition below is false and nothing clears); any
    // further emission means the list position changed after that — which
    // can only happen from here on by the user scrolling, since nothing
    // else programmatically scrolls after the initial jump. A few pixels
    // of slack on the offset absorbs float/measurement rounding rather
    // than requiring an exact match.
    //
    // Keyed on focusedVerseNumber (not just xrefFocusActive): a plain
    // non-blurred jump (focusVerse = false — e.g. the Studied tab's browse
    // entry point) lands with xrefFocusActive already false, so gating on
    // that alone meant this effect never ran for that case and
    // focusedVerseNumber stayed set forever. See clearVerseFocus()'s doc
    // for what that broke.
    //
    // Deliberately clearVerseFocus() only, NOT clearStaleReaderDetours() —
    // a version of this once called clearStaleReaderDetours() so scrolling
    // away also silently dismissed the "return to X" banner (reasoning:
    // an untouched banner was blocking widget position-saves indefinitely
    // via isDetourActive()). That broke normal reading: scrolling on to
    // keep reading after a cross-reference/search/etc. jump killed the
    // Return banner and its back-navigation immediately, while tapping the
    // blurred verse first (clearVerseFocus only) left it working — the
    // banner must only go away via its own explicit dismiss/Return, or a
    // real tab switch/backgrounding, never from the reader just scrolling.
    LaunchedEffect(focusedVerseNumber, focusRequest, xrefFocusLandedRequest, xrefFocusLandedIndex, xrefFocusLandedOffset) {
        if (focusedVerseNumber == null) return@LaunchedEffect
        // Only a landing made for *this* jump counts. Until the jump lands
        // (its chapter's verses still loading, or Reader just remounted with
        // its remembered state rebuilt fresh), the landing on record is an
        // earlier jump's — or the -1 sentinel — and comparing against it
        // read as "the user scrolled away": the new target was cleared before
        // its chapter even arrived, and the jump fell through to the top of
        // the chapter. That hit any jump made after an earlier one (the
        // cold-start restore counts) followed by some reading, whenever the
        // screen redrew before the new chapter's verses were in — "sometimes".
        // The main effect above records the request it lands for, which
        // reruns this with real values.
        if (xrefFocusLandedRequest != focusRequest) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (idx, offset) ->
                // The page beside opened or closed: to land again.
                if (xrefFocusLandedRequest != focusRequest) return@collect
                if (idx != xrefFocusLandedIndex || kotlin.math.abs(offset - xrefFocusLandedOffset) > 4) {
                    xrefFocusActive = false
                    viewModel.clearVerseFocus()
                }
            }
    }


    // Centered verse index calculation for Blur Mode — a direct port of
    // Capacitor's applyBlurFocus (see www/index.html), including its ramp:
    // the reference point isn't a hard switch between "top edge" and "true
    // center", it's a continuous linear ramp from the top edge up to true
    // center as you scroll the first half-screen (and mirrored at the
    // bottom). A discrete on/off switch — which is what this used to be —
    // makes the focused verse jump by several verses in a single frame the
    // instant the switch flips, which is what looked like an abrupt/broken
    // transition. LazyListLayoutInfo only gives offsets relative to the
    // current viewport, not an absolute scrollTop/scrollHeight the way the
    // DOM does, so itemHeights (above) reconstructs that: absolute top for
    // item i = sum of heights of items 0 until i.
    val centerItemIndex by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems <= 1) return@derivedStateOf -1
            // Item index 0 is the "Book Chapter" title row, not a verse —
            // Capacitor's `.verse` query never includes it either. Still
            // counted as part of the scrollable content's height below
            // (matching scrollHeight, which includes it in the DOM too),
            // just excluded from the candidate list.
            val visibleItems = layoutInfo.visibleItemsInfo.filter { it.index >= 1 }
            if (visibleItems.isEmpty()) return@derivedStateOf -1

            val avgHeight = if (itemHeights.isNotEmpty()) {
                itemHeights.values.map { it.toFloat() }.average().toFloat()
            } else 120f

            // Single pass: absolute top of every item (known height where
            // measured, average as a fallback for anything never laid
            // out), which doubles as scrollHeight once the loop finishes.
            val absoluteTop = FloatArray(totalItems)
            var cum = 0f
            for (i in 0 until totalItems) {
                absoluteTop[i] = cum
                cum += itemHeights[i]?.toFloat() ?: avgHeight
            }
            val scrollHeight = cum

            val viewH = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat()
            val top = absoluteTop[listState.firstVisibleItemIndex] + listState.firstVisibleItemScrollOffset
            val maxScroll = (scrollHeight - viewH).coerceAtLeast(0f)
            val distFromBottom = maxScroll - top
            val half = viewH / 2f
            val offset = when {
                maxScroll <= 0f -> 0f // whole chapter fits on screen — anchor to top (verse 1)
                top < half -> top // ramp: top edge -> center
                distFromBottom < half -> viewH - distFromBottom // ramp: center -> bottom edge
                else -> half // pure center-tracking through the middle of the chapter
            }
            val refPoint = top + offset

            visibleItems.minByOrNull { item ->
                val mid = absoluteTop[item.index] + item.size / 2f
                kotlin.math.abs(mid - refPoint)
            }?.index ?: -1
        }
    }

    // Blur Mode, paused or not reading: a blurred verse tapped into focus. It's brought to the middle, as
    // near as the chapter's ends allow, and stays the sharp one until the page is dragged.
    var blurPicked by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(isBlurModeEnabled, currentBook, currentChapter) { blurPicked = null }

    // The sharp verse in Blur Mode (outside a reading, which keeps the verse being read sharp).
    fun blurFocus(): Int? = blurPicked ?: verses.getOrNull(centerItemIndex - 1)?.number

    // Scrolls list item [index] (a verse's index + 1: item 0 is the chapter's title) to the middle of the
    // page, as near as the chapter's ends allow.
    suspend fun centre(index: Int) {
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            listState.animateScrollToItem(index, -(listState.layoutInfo.viewportSize.height / 3))
        }
        val layout = listState.layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        listState.animateScrollBy(item.offset + item.size / 2f - (layout.viewportStartOffset + layout.viewportEndOffset) / 2f)
    }

    // Where a reading started from the menu (or the bar's Read here) begins: the verse jumped to; in Blur
    // Mode, the sharp one; otherwise the first verse wholly on screen.
    fun startingVerse(): Int {
        focusedVerseNumber?.let { return it }
        if (isBlurModeEnabled) blurFocus()?.let { return it }
        val whole = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index >= 1 && it.offset >= 0 }
        return verses.getOrNull((whole?.index ?: listState.firstVisibleItemIndex) - 1)?.number ?: verses.firstOrNull()?.number ?: 1
    }

    // Turning Telugu or Greek/Hebrew on or off changes every verse's height, so the Reader is put back on
    // one verse: the verse in focus — one jumped to, or Blur Mode's centre verse — stays centred and in
    // focus (its spotlight too, if it still had one); without one, the verse at the top stays at the top.
    fun keepPlaceAcrossToggle(toggle: (anchorVerse: Int?, keepFocus: Boolean, blur: Boolean) -> Unit) {
        val focused = focusedVerseNumber
            ?: if (isBlurModeEnabled) blurFocus() else null
        if (focused != null) {
            toggle(focused, true, xrefFocusActive && focused == focusedVerseNumber)
        } else {
            // Item 0 in the LazyColumn is the "$currentBook $currentChapter" header (see
            // itemsIndexed(verses) below), so verse array index = list index - 1.
            toggle(verses.getOrNull(listState.firstVisibleItemIndex - 1)?.number, false, false)
        }
    }

    var showReaderMenu by rememberTurned(false)
    val doneTyping = rememberDoneTyping()

    // --- Auto-hide the bottom pill on scroll, matching Capacitor's
    // setupAutoHideBars/hideBars/showBars. Capacitor drives this off
    // scrollTop deltas on the DOM scroller; the closest Compose equivalent
    // is a NestedScrollConnection, which hands us the same kind of raw
    // pixel deltas per scroll event rather than something derived from
    // LazyColumn item indices (which would be unreliable here since verses
    // vary a lot in rendered height).
    var barsHidden by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val hideShowThresholdPx = with(density) { 6.dp.toPx() }

    // Mirrors Capacitor's canHide(): bars are never allowed to hide while
    // a cross-reference back-bar is showing, a sheet/menu is open, or a
    // verse is selected (selection already swaps the pill for the action
    // toolbar, but this also covers the moment the toolbar is dismissing). On two pages the verse's
    // colors aren't over the bars but beside them. The Telugu app's reading pill stays wherever the page is put, and
    // the main one is there again after it.
    val canHideBars = shownDetour == null && !showReaderMenu && (selectedVerse == null || room == Room.WIDE) &&
        readerPickMode == ReaderPickMode.NONE &&
        readerPickMode == ReaderPickMode.NONE && !readingPillAlone

    LaunchedEffect(canHideBars) {
        if (!canHideBars) barsHidden = false
    }

    // Mirrors Capacitor's atBoundary(): index 0 is the title row (see the
    // centerItemIndex comment above), so "top" means the title row is still
    // in view near its natural position.
    val atScrollBoundary by remember {
        derivedStateOf {
            (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 12) ||
                !listState.canScrollForward
        }
    }
    // Settle delay before forcing bars back on at a boundary, so a fast
    // fling that briefly overshoots doesn't flicker them in and out —
    // same reasoning as Capacitor's settleTimer. Not while reading aloud
    // plays: the pill's away then (see PILL_AWAY_MS), and the page
    // following the reading to the chapter's end mustn't bring it back.
    LaunchedEffect(atScrollBoundary, listening) {
        if (atScrollBoundary && !listening) {
            delay(120)
            if (atScrollBoundary) barsHidden = false
        }
    }

    // Where [verse] is in the list (its index + 1: the chapter's title is item 0), once its chapter is the one there.
    fun itemOf(verse: VerseToRead): Int? {
        if (verses.firstOrNull()?.let { it.book == verse.book && it.chapter == verse.chapter } != true) return null
        return verses.indexOfFirst { it.number == verse.verse }.takeIf { it >= 0 }?.plus(1)
    }

    // Whether list item [index] is out of sight as the chapter's read (in the Telugu app): not a line of it on the page,
    // over the reading's pill.
    fun outOfSight(index: Int): Boolean {
        val layout = listState.layoutInfo
        // Not laid out yet (the page just built, the screen still off): not known to be.
        if (layout.visibleItemsInfo.isEmpty()) return false
        val aLine = with(density) { A_LINE.roundToPx() }
        val bottom = layout.viewportEndOffset - with(density) { (phoneBar + PILL_FROM_EDGE).roundToPx() } - readAloudBarHeightPx
        return layout.visibleItemsInfo.none { it.index == index && it.offset + it.size >= aLine && it.offset + aLine <= bottom }
    }

    // Whether the page, just moved [by] so much by hand, has left the verse being read behind, out of sight (not come
    // nearer to it).
    fun leftReading(by: Float): Boolean {
        if (by == 0f || !readingNow()) return false
        val index = viewModel.readAloudState.value.verse?.let(::itemOf) ?: return false
        return outOfSight(index) && if (by < 0) index <= listState.firstVisibleItemIndex else index > listState.firstVisibleItemIndex
    }

    val nestedScrollConnection = remember(canHideBars) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Dragged: Blur Mode's sharp verse is the one in the middle again, and the page is being
                // looked around. (The Telugu app's, read aloud, isn't until it has left the verse being read.)
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    blurPicked = null
                    if (!Edition.TELUGU_ONLY || !readingNow()) lookingAround = true
                }
                if (!canHideBars) return Offset.Zero
                // (At the chapter's end already, the Telugu app's stay, there with its last verse.)
                if (available.y < -hideShowThresholdPx && Edition.TELUGU_ONLY && !listState.canScrollForward) return Offset.Zero
                if (available.y < -hideShowThresholdPx) barsHidden = true
                else if (available.y > hideShowThresholdPx) barsHidden = false
                return Offset.Zero
            }

            // In the Telugu app the reading pauses there (see MainViewModel.pauseForSomethingElse).
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (Edition.TELUGU_ONLY && leftReading(consumed.y)) {
                    lookingAround = true
                    scrolledOff = true
                    viewModel.pauseForSomethingElse()
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                letGo++
                return Velocity.Zero
            }
        }
    }

    // Reading aloud: the verse being read is kept on screen as the reading moves on (in Blur Mode, in
    // the middle) — while it's being followed (the verse before it was in view), so scrolling off to look
    // at something else isn't undone with every verse; the bar offers Follow to go back to it.
    var lastReadVerse by remember(currentBook, currentChapter) { mutableStateOf<Int?>(null) }
    // Whether list item [index] (a verse's index + 1) is wholly on screen, above the pill and the bar.
    fun wholeInView(index: Int): Boolean {
        val layout = listState.layoutInfo
        val bottomEdge = layout.viewportEndOffset - with(density) { bottomOverlayPaddingDp.roundToPx() }
        val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
        return item != null && item.offset >= layout.viewportStartOffset && item.offset + item.size <= bottomEdge
    }
    if (!Edition.TELUGU_ONLY) LaunchedEffect(verseBeingRead, currentBook, currentChapter) {
        val number = verseBeingRead
        val previous = lastReadVerse
        lastReadVerse = number
        // Looked around by hand, the page stays where it's been put for now (see LOOK_AROUND_MS).
        if (number == null || lookingAround) return@LaunchedEffect
        // A chapter come to with the reading in it (turned with it, or the page shown again): its verses
        // laid out first, so what's in view is this chapter's.
        if (previous == null) withFrameNanos { }
        if (verses.firstOrNull()?.let { it.book == currentBook && it.chapter == currentChapter } != true) return@LaunchedEffect
        val index = verses.indexOfFirst { it.number == number }.takeIf { it >= 0 }?.plus(1) ?: return@LaunchedEffect
        val layout = listState.layoutInfo
        val following = previous == null ||
            verses.indexOfFirst { it.number == previous }.let { p -> p >= 0 && layout.visibleItemsInfo.any { it.index == p + 1 } }
        if (!following) return@LaunchedEffect
        if (isBlurModeEnabled) centre(index) else if (!wholeInView(index)) listState.animateScrollToItem(index, -(layout.viewportSize.height / 6))
    }
    // The verse being read scrolled out of view (behind the pill and bar counts as out of view).
    val overlayPx by rememberUpdatedState(with(density) { bottomOverlayPaddingDp.roundToPx() })
    val beingReadOutOfView by remember(verseBeingRead, verses) {
        derivedStateOf {
            val index = verses.indexOfFirst { it.number == verseBeingRead }.takeIf { verseBeingRead != null && it >= 0 }?.plus(1)
                ?: return@derivedStateOf false
            val layout = listState.layoutInfo
            // Not laid out yet (the page just built, the screen still off): not known to be out of view.
            if (layout.visibleItemsInfo.isEmpty()) return@derivedStateOf false
            layout.visibleItemsInfo.none { it.index == index && it.offset + it.size > 0 && it.offset < layout.viewportEndOffset - overlayPx }
        }
    }
    // For the Telugu app's reading. The page ends over the reading's pill, which is there the whole time; and a verse
    // longer than the page goes by its words: about how far down it those being read are.
    fun pageEnd(): Int = listState.layoutInfo.viewportEndOffset - overlayPx
    fun laidOut(index: Int): LazyListItemInfo? = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    fun LazyListItemInfo.words(): Int = offset + (size * (viewModel.readAloud.progress()?.at ?: 0f)).toInt()
    fun LazyListItemInfo.wordsLow(): Boolean = words() > pageEnd() * 3 / 4
    // Whether the verse being read, list item [index], is well where it is: wholly on the page (but not in Blur Mode, where
    // it goes to the middle); or longer than that, filling it, with the words being read there and more under them.
    fun wellPlaced(index: Int): Boolean {
        val item = laidOut(index) ?: return false
        return if (item.size > pageEnd()) item.offset <= 0 && item.words() >= 0 && !item.wordsLow()
            else !isBlurModeEnabled && item.offset >= listState.layoutInfo.viewportStartOffset && item.offset + item.size <= pageEnd()
    }
    // Brings it there: a sixth of the way down the page (in Blur Mode, to its middle), or as much higher as it takes for
    // its end to be on it too. One longer than the page: its start to the top; or, the reading being further into it, the
    // words being read a sixth of the way down.
    suspend fun bringOverPill(index: Int) {
        val sixth = listState.layoutInfo.viewportSize.height / 6
        if (laidOut(index) == null) listState.animateScrollToItem(index, -sixth)
        val item = laidOut(index) ?: return
        val highest = pageEnd() - item.size
        val middle = listState.layoutInfo.run { viewportStartOffset + viewportEndOffset - item.size } / 2
        val top = if (highest < 0) (sixth - (item.words() - item.offset)).coerceIn(highest, 0)
            else minOf(if (isBlurModeEnabled) middle else sixth, highest)
        listState.animateScrollToItem(index, -top)
    }
    // The Telugu app's page keeps to its reading: what takes it off the verse being read pauses that, so it's never
    // left reading somewhere else. Each verse it comes to is brought wholly on screen (in Blur Mode, to the middle) once
    // a hand on the page has let go; played again after a pause, so is the verse it's on, wherever the page has been put
    // meanwhile; and so again if it's out of sight for anything else (the Tab turned, the letters larger). Paused, the
    // page stays where it is, but for a verse gone to with the reading's own buttons.
    var keptTo by remember { mutableStateOf<VerseToRead?>(null) }
    if (Edition.TELUGU_ONLY) LaunchedEffect(listening, verseBeingRead, currentBook, currentChapter) {
        val reading = readAloudState.verse?.takeIf { verseBeingRead != null }
        val movedOn = reading != null && keptTo != null && keptTo != reading
        if (reading != null || !readingInReader) keptTo = reading
        if (reading == null) return@LaunchedEffect
        if (listening) lookingAround = false else if (!movedOn || lookingAround) return@LaunchedEffect
        // In a chapter just turned to: its verses there first, the page at its top (see the effect that lands it).
        val item = snapshotFlow { itemOf(reading).takeIf { lastFocusEffectChapterKey == currentBook to currentChapter } }.filterNotNull().first()
        withFrameNanos { }
        snapshotFlow { listState.isScrollInProgress }.first { !it }
        // (Each move on its own: a hand taking over from it ends only that.)
        suspend fun bring() = coroutineScope<Unit> { launch { if (!wellPlaced(item)) bringOverPill(item) } }
        bring()
        if (!listening) return@LaunchedEffect
        // One longer than the page: on with its words, as they get low on it. (But not where the page has been moved to
        // another part of the verse by hand.)
        launch {
            var was: Pair<Int, Boolean>? = null
            while (true) {
                delay(WORDS_MS)
                val verse = laidOut(item)?.takeIf { it.size > pageEnd() } ?: continue
                val low = verse.wordsLow()
                if (low && was == verse.offset to false) bring()
                was = verse.offset to low
            }
        }
        snapshotFlow { !listState.isScrollInProgress && outOfSight(item) }.collect { if (it) bring() }
    }
    // Read to its end, the chapter's last verse stays whole there, above what's offered over the pill too.
    LaunchedEffect(nextOffered) {
        if (!nextOffered) return@LaunchedEffect
        delay(PILLS_MS.toLong())
        val last = laidOut(verses.size) ?: return@LaunchedEffect
        val under = last.offset + last.size - pageEnd()
        if (under > 0 && !listState.isScrollInProgress) listState.animateScrollBy(under.toFloat())
    }
    // Followed along (the verse being read last seen in view) and not looked around: the reading going on
    // into the next chapter turns the Reader to it, seen or not, which the app does (MainViewModel.
    // readerFollowsReading) so it isn't missed with the screen off or another page open. Looking elsewhere,
    // the bar offers to go back to it instead.
    // (In the Telugu app it's always followed.)
    var followingAlong by remember { mutableStateOf(true) }
    LaunchedEffect(verseBeingRead, beingReadOutOfView) {
        // Judged from this chapter's verses, not the last chapter's still there as it turns.
        val thisChapter = verses.firstOrNull()?.let { it.book == currentBook && it.chapter == currentChapter } == true
        if (verseBeingRead != null && thisChapter) followingAlong = !beingReadOutOfView
    }
    LaunchedEffect(followingAlong, lookingAround) {
        viewModel.readerFollowsReading = Edition.TELUGU_ONLY || followingAlong && !lookingAround
    }
    // Follow (and the bar's verse): back to the verse being read, which is then kept in view again; from the
    // chapter it went on from while the page was looked around, on to it. Not [always] (the page let go a
    // while): only as far as it takes, to the middle in Blur Mode, and otherwise only if it's out of view.
    fun followReading(always: Boolean = true) {
        lookingAround = false
        val index = verses.indexOfFirst { it.number == verseBeingRead }.takeIf { verseBeingRead != null && it >= 0 }?.plus(1)
        if (index == null) {
            if (viewModel.readingLeftFrom == currentBook to currentChapter) viewModel.turnToReading()
            return
        }
        readerScope.launch {
            if (Edition.TELUGU_ONLY) bringOverPill(index)
            else if (isBlurModeEnabled) centre(index)
            else if (always || !wholeInView(index)) listState.animateScrollToItem(index, -(listState.layoutInfo.viewportSize.height / 6))
        }
    }
    // Reading aloud, the page looked around by hand goes back to the verse being read once it's been let go a
    // while, as a song's words do in a music player. Paused, it stays until the reading plays again.
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(listening, lookingAround, dragged, letGo) {
        if (!listening || !lookingAround || dragged) return@LaunchedEffect
        delay(LOOK_AROUND_MS)
        followReading(always = false)
    }

    // A reading in Telugu or both started (or switched to either while it reads): the Telugu lines come
    // on, keeping the verse it reads from where it is on screen. Once per request, so lines turned off by
    // hand stay off until the next reading starts.
    LaunchedEffect(teluguForReading) {
        if (teluguForReading == viewModel.teluguForReadingDone) return@LaunchedEffect
        viewModel.teluguForReadingDone = teluguForReading
        if (showTeluguInline) return@LaunchedEffect
        val anchor = viewModel.teluguForReadingVerse
        val onScreen = verses.firstOrNull()?.let { it.book == currentBook && it.chapter == currentChapter } == true
        val item = anchor?.takeIf { onScreen }
            ?.let { n -> verses.indexOfFirst { it.number == n }.takeIf { it >= 0 } }
            ?.let { i -> listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i + 1 } }
        viewModel.toggleTeluguInline(anchor, keepFocus = false, blur = false, offsetPx = item?.offset ?: 0)
    }

    // Played again (the bar's Play, the earbuds) with a verse's sheet open: the sheet closes. Playing, Blur
    // Mode's sharp verse is the one being read again (not one tapped into focus while paused), and a verse
    // jumped to loses its spotlight, the reading's own shading showing where it is.
    LaunchedEffect(listening) {
        if (!listening) return@LaunchedEffect
        if (viewModel.selectedVerse.value != null) viewModel.setSelectedVerse(null)
        blurPicked = null
        xrefFocusActive = false
        // (On a Tab a page opening or closing beside the chapter would bring the spotlight back, and a tap be lost on it.)
        if (Edition.TELUGU_ONLY) viewModel.clearVerseFocus()
        scrolledOff = false
    }

    // The reading bar: in full for a moment as a reading starts, then, while it plays, drawn in to its round
    // button; in full again while it's paused. The button's ring: how far through its chapter the reading is.
    // A tap on the button brings the full bar back for a moment (BAR_OPEN_MS), kept while it's being used
    // (each touch on it starting the moment again), its settings are open or its sleep timer's menu.
    // (The Telugu app's is in full from the reading's start until it's over.)
    var barIntroDone by remember { mutableStateOf(false) }
    var barOpen by remember { mutableStateOf(false) }
    var barTouches by remember { mutableIntStateOf(0) }
    var barMenuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(readingInReader) {
        barIntroDone = false
        barOpen = false
        if (!readingInReader) return@LaunchedEffect
        delay(BAR_INTRO_MS)
        barIntroDone = true
    }
    LaunchedEffect(barOpen, barTouches, readAloudSheetOpen, barMenuOpen) {
        if (!barOpen || readAloudSheetOpen || barMenuOpen) return@LaunchedEffect
        delay(BAR_OPEN_MS)
        barOpen = false
    }
    val compactBar = !Edition.TELUGU_ONLY && listening && barIntroDone && !barOpen
    var barWasCompact by remember { mutableStateOf(false) }
    SideEffect { if (readingInReader) barWasCompact = compactBar }

    // Reading aloud, the pill drops away a moment after the reading starts or plays on (as the bar draws in to
    // its button), and the bar goes down into its place. A scroll up brings it back, to change chapter; it goes
    // again a moment after the page is let go. Paused or stopped, it's back. (In the Telugu app it's away from the
    // reading's start until it's over: see readingPillAlone.)
    var pillAwayForReading by remember { mutableStateOf(false) }
    LaunchedEffect(listening, barsHidden, canHideBars, dragged, letGo) {
        if (!listening) {
            if (pillAwayForReading) barsHidden = false
            pillAwayForReading = false
            return@LaunchedEffect
        }
        pillAwayForReading = true
        if (barsHidden || !canHideBars || dragged) return@LaunchedEffect
        delay(PILL_AWAY_MS)
        barsHidden = true
    }
    val readingProgress = readAloudState.verse?.takeIf { readingInReader }
        ?.let { (viewModel.readAloud.session as? ChapterReading)?.placeOf(it) }
        ?.let { (at, of) -> at.toFloat() / of } ?: 0f

    // The first reading after a tap on a verse came to read it: one line over the bar, once.
    val tapHintDue = listening && !viewModel.readAloudSettings.tapHintShown
    LaunchedEffect(tapHintDue) {
        if (!tapHintDue) return@LaunchedEffect
        delay(TAP_HINT_MS)
        viewModel.readAloudSettings.markTapHintShown()
    }

    // For the tap-to-reveal below, which outlives any one composition.
    val listeningNow by rememberUpdatedState(listening)

    // Tap-to-reveal: with the pill hidden, a tap on the page brings it back (and does nothing else).
    // On the page only (see the AnimatedContent below), not the whole screen, so the reading bar and
    // what it offers over the page (Follow, its play button, Undo) take a tap at once instead of the
    // first only bringing the pill back. In the page's own modifier chain rather than a separate
    // full-screen sibling Box drawn over the LazyColumn: a sibling overlay depends on Compose's sibling
    // hit-test order to "win" against LazyColumn's own gesture detectors — that order isn't part of
    // the documented contract, so it can (and did) regress into either swallowing every tap or doing
    // nothing at all. Running in PointerEventPass.Initial makes it deterministic: it always sees the
    // pointer BEFORE any descendant (VerseCard, LazyColumn drag) does, because it's an ancestor in the
    // same chain, not a competing sibling.
    val tapToReveal = Modifier.pointerInput(Unit) {
        val touchSlop = viewConfiguration.touchSlop
        while (true) {
            awaitPointerEventScope {
                // Never consume the down itself — LazyColumn's own
                // scrollable needs an untouched down to start a drag
                // from on the very first touch. If we ate the down
                // here, any scroll attempt while bars are hidden
                // would be swallowed whole, forcing a second swipe —
                // the exact bug this is meant to avoid.
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial
                )
                // Reading aloud, a tap reads the verse tapped, pill hidden or not.
                if (!barsHidden || listeningNow) return@awaitPointerEventScope

                val pointerId = down.id
                var totalMovement = 0f
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) {
                        // Genuine release. Only now — and only if the
                        // gesture never moved beyond touch slop (so
                        // it was a tap, not a scroll that LazyColumn
                        // already claimed) — consume it in Initial
                        // pass, pre-empting VerseCard's own Main-pass
                        // click detector so tapping while hidden
                        // reveals the pill instead of also selecting
                        // a verse.
                        if (totalMovement < touchSlop) {
                            change.consume()
                            barsHidden = false
                        }
                        break
                    }
                    totalMovement += (change.position - change.previousPosition).getDistance()
                    if (totalMovement >= touchSlop) {
                        // This is becoming a drag/scroll, not a tap —
                        // back off completely and let LazyColumn's
                        // scrollable (Main pass) own it from here.
                        break
                    }
                }
                // When bars are already visible, nothing above ever
                // runs, so the event falls through untouched to the
                // LazyColumn/VerseCard exactly as if this modifier
                // didn't exist.
            }
        }
    }

    // Which color's rename dialog is open, if any — rendered as its
    // own AlertDialog (a separate window), so its position in this Box
    // doesn't matter — declared once here rather than nested inside the
    // toolbar branch below so it isn't torn down if the toolbar itself
    // closes while the rename dialog is still open.
    var renaming by rememberTurned<String?>(null)
    val colorToRename = highlightColorDefs.firstOrNull { it.colorHex == renaming }

    // Reading aloud's bar: previous and next (held, the chapter's start), play or pause, the verse being
    // read (a tap goes to it), its settings, and stop. Over the pill, it can be drawn in to its button
    // ([compact], see compactBar); with a verse's sheet, it's always the bar.
    val readingBar: @Composable (Modifier, Boolean?) -> Unit = { barModifier, compact ->
        ReadAloudBar(
            state = readAloudState,
            language = viewModel.readAloudSettings.language,
            onPlayPause = {
                if (readAloudState.status == ReadAloudState.Status.PLAYING) viewModel.pauseReading() else viewModel.resumeReading()
            },
            // (In the Telugu app the page goes with them, looked around while the reading's paused too.)
            onPrevious = {
                if (Edition.TELUGU_ONLY) lookingAround = false
                viewModel.readPreviousVerse()
            },
            onNext = {
                if (Edition.TELUGU_ONLY) lookingAround = false
                viewModel.readNextVerse()
            },
            onChapterStart = {
                if (Edition.TELUGU_ONLY) lookingAround = false
                viewModel.readFromChapterStart()
            },
            onOpenVerse = {
                val reading = readAloudState.verse
                if (reading != null && reading.book == currentBook && reading.chapter == currentChapter) {
                    followReading()
                } else if (reading != null) {
                    viewModel.jumpToVerse(reading.book, reading.chapter, reading.verse, focusVerse = false)
                }
            },
            // No other language to go to (no Telugu voice or recording): the settings say why.
            onLanguage = { if (!viewModel.nextReadLanguage()) readAloudSheetOpen = true },
            onSettings = { readAloudSheetOpen = true },
            onStop = { viewModel.stopReading() },
            sleepLeft = viewModel.readAloud::sleepLeftMs,
            onSleepIn = viewModel::sleepIn,
            onSleepAtChapterEnd = viewModel::sleepAtChapterEnd,
            onCancelSleep = viewModel::cancelSleep,
            modifier = barModifier,
            compact = compact,
            onOpen = { barOpen = true; barTouches++ },
            onUsed = { barOpen = true; barTouches++ },
            onMenu = { barMenuOpen = it },
            progress = readingProgress
        )
    }

    // The tapped verse's colors, notes and reading aloud: a sheet over the page, or on a Tab sideways the top
    // of the page [panelWidth] wide beside it.
    val verseActions: @Composable (Verse, Dp?) -> Unit = { verse, panelWidth ->
        // A group printed together acts as one: its colors, notes and reading for all its verses.
        val members = groupOf(verse)
        val notesOnVerse = notes.filter { n -> members.any { n.matchesVerse(it.book, it.chapter, it.number) } }
        val currentHighlights = highlights.onVerse(verse.book, verse.chapter, verse.number)
        // A quick note goes with the color put on last.
        val currentHighlight = currentHighlights.lastOrNull()

        VerseActionToolbar(
            verse = verse,
            label = "${verse.book} ${verse.chapter}:${members.first().number}" + if (members.size > 1) "\u2013${members.last().number}" else "",
            highlightColorDefs = highlightColorDefs,
            currentHighlightColorHexes = currentHighlights.map { it.colorHex },
            highlightHasLinkedNote = currentHighlight?.noteId != null,
            existingNotes = notesOnVerse,
            onToggleHighlight = { hex ->
                viewModel.toggleHighlightColorOn(members, hex)
            },
            onClearHighlight = {
                viewModel.clearHighlights(members)
            },
            onAddQuickNote = { noteText ->
                val currentHex = currentHighlight?.colorHex
                if (currentHex != null) {
                    val colorLabel = highlightColorDefs.find { it.colorHex == currentHex }?.label ?: "Highlight"
                    viewModel.addHighlightQuickNote(members, currentHex, colorLabel, noteText)
                }
            },
            onAddNote = {
                // Same "dismiss before navigating" as onOpenNote below —
                // without this the sheet (now a real modal with a scrim)
                // stayed open underneath the full-screen Note Editor
                // instead of closing when the user left it.
                viewModel.setSelectedVerse(null)
                viewModel.openNoteEditor(defaultVerses = members)
            },
            onOpenNote = { note ->
                // Matches the note-marker dot: opens straight into a
                // read-only view of the note, not the editor — editing
                // is a separate explicit action (the note's own overflow
                // menu), not something a plain tap should land you in.
                viewModel.setSelectedVerse(null)
                viewModel.openNoteReader(note, originTab = NavTab.READER)
            },
            onToggleInterlinear = toggle@{
                if (Edition.TELUGU_ONLY) return@toggle
                // Anchor on the verse in focus, else the one at the top
                // of the viewport, same as the pill toggle below — not on
                // `verse` itself, which is just whichever verse this
                // selection toolbar happens to be attached to (often
                // off-screen or near the bottom, since the toolbar is
                // bottom-aligned) and would jump the view to it instead
                // of preserving where the user was reading.
                keepPlaceAcrossToggle { anchor, keepFocus, blur -> viewModel.toggleInterlinear(anchor, keepFocus, blur) }
            },
            onDismiss = {
                viewModel.setSelectedVerse(null)
            },
            onRenameColor = { def -> renaming = def.colorHex },
            onReadAloud = {
                viewModel.setSelectedVerse(null)
                // Paused on another verse of this chapter: on from this one in the same reading.
                if (readingInReader && verseBeingRead != null) {
                    lookingAround = false
                    lastReadVerse = null
                    viewModel.readFromTap(verse.book, verse.chapter, verse.number)
                } else {
                    readAloudFrom(verse.number)
                }
            },
            // Paused, the reading bar stays with a sheet: its Play goes on (and closes the sheet). Beside the
            // chapter, it's under the chapter as always.
            readingBar = if (readingInReader && panelWidth == null) ({ readingBar(Modifier, null) }) else null,
            panelWidth = panelWidth
        )
    }

    // Back closes the verse beside the chapter (a sheet has its own) before anything else.
    BackHandler(enabled = room == Room.WIDE && selectedVerse != null) { viewModel.setSelectedVerse(null) }

    // Reader owns the whole screen edge-to-edge now (no Scaffold bars to
    // reserve space) — statusBarsPadding here replaces what the old
    // Scaffold topBar used to provide, so the chapter title/first verse
    // never sits under the status bar/notch.
    //
    // On a Tab sideways it's the left of two pages (see SidePage, at the end).
    Box(modifier = modifier.fillMaxSize()) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (room != Room.WIDE) Modifier else Modifier
                    .padding(end = if (sideOpen) sideWidth else 0.dp)
                    .graphicsLayer {
                        val over = (marginWith(side = false) - marginWith(side = true)).toPx()
                        translationX = if (sideOpen) (1f - sideShown) * over else -sideShown * over
                    }
            )
            .statusBarsPadding()
            .nestedScroll(nestedScrollConnection)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Picking-mode banner — shown instead of (takes priority over)
            // the cross-reference back bar, matching Capacitor's #pickBanner
            // / #selectBanner sitting in the same fixed top slot.
            if (readerPickMode != ReaderPickMode.NONE) {
                // Picking a note's verses, the chapter on the page can be one of them, as a whole.
                val notePicking = readerPickMode == ReaderPickMode.NOTE_PICK
                val chapterPicked = notePicking && (pickedNoteRefs + noteDraft?.refs.orEmpty()).any {
                    it.book == currentBook && it.chapter == currentChapter && it.verse == 0
                }
                PickModeBanner(
                    message = pickBannerMessage,
                    doneLabel = "Done",
                    onDone = { viewModel.finishPicking() },
                    extraLabel = if (notePicking) "Whole chapter" else null,
                    extraOn = chapterPicked,
                    onExtra = { viewModel.pickWholeChapter() }
                )
            }
            // "Return to cross references" banner — shown after tapping a
            // cross-reference result, so the user can hop straight back to
            // the same list/scroll position instead of re-opening it, or
            // dismiss it to just keep reading. Mirrors the "return to
            // search results" banner below. One banner at a time, in the
            // same fixed top slot: the newest detour's (backlog 65, see
            // MainViewModel.shownDetour), each of the others shown in turn
            // as the ones after it are gone back from.
            if (readerPickMode == ReaderPickMode.NONE && shownDetour == Detour.CROSS_REFERENCES) {
                Surface(
                    color = bannerContainerColor(CrossReferencesBannerColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                                contentDescription = "Cross references",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Return to cross references",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { viewModel.returnToCrossReferences() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CrossReferencesBannerColor,
                                    contentColor = bannerOnButtonColor(CrossReferencesBannerColor)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Return", fontSize = 12.sp)
                            }
                        }
                        IconButton(
                            onClick = { viewModel.dismissDetours() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // "Return to search results" banner — shown after tapping a
            // search result, so the user can hop straight back to the same
            // results/scroll position instead of re-searching, or dismiss
            // it to just keep reading. One at a time, as the cross-
            // reference banner above says.
            if (readerPickMode == ReaderPickMode.NONE && shownDetour == Detour.SEARCH) {
                Surface(
                    color = bannerContainerColor(SearchBannerColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = searchTopic?.let { "Return to “${it.page.name}”" } ?: "Return to search results",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { viewModel.returnToSearchResults() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SearchBannerColor,
                                    contentColor = bannerOnButtonColor(SearchBannerColor)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Return", fontSize = 12.sp)
                            }
                        }
                        IconButton(
                            onClick = { viewModel.dismissDetours() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // "Return to lexicon" banner — shown after tapping a Scripture
            // reference inside a Greek/Hebrew lexicon definition, so the
            // user can hop straight back to that word's page instead of
            // re-searching for it, or dismiss it to just keep reading.
            // One at a time, as the cross-reference banner above says.
            if (readerPickMode == ReaderPickMode.NONE && shownDetour == Detour.WORD) {
                Surface(
                    color = bannerContainerColor(LexiconBannerColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = "Lexicon",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (lexiconReturnTab == NavTab.HEBREW_WORD) "Return to Hebrew word" else "Return to Greek word",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { viewModel.returnToLexicon() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LexiconBannerColor,
                                    contentColor = bannerOnButtonColor(LexiconBannerColor)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Return", fontSize = 12.sp)
                            }
                        }
                        IconButton(
                            onClick = { viewModel.dismissDetours() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // "Return to note" banner — shown after tapping a verse mention
            // inside a note being read, so the user can hop straight back
            // to it instead of finding it again in the list, or dismiss it
            // to just keep reading. One at a time, as the cross-reference
            // banner above says.
            if (readerPickMode == ReaderPickMode.NONE && shownDetour == Detour.NOTE) {
                Surface(
                    color = bannerContainerColor(NoteBannerColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.EditNote,
                                contentDescription = "Note",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Return to note",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { viewModel.returnToNote() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NoteBannerColor,
                                    contentColor = bannerOnButtonColor(NoteBannerColor)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Return", fontSize = 12.sp)
                            }
                        }
                        IconButton(
                            onClick = { viewModel.dismissDetours() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // "Return to highlighted verses" banner — shown after tapping a
            // highlighted-verse result, same reasoning as "Return to search
            // results": Highlighted Verses has no "origin verse" to undo
            // back to, it's opened as its own destination, so both this
            // banner and system back land back on that list. One at a
            // time, as the cross-reference banner above says. Own color identity (see
            // HighlightedVersesBannerColor) — same "subtle container +
            // matching button" recipe as the four M3-role banners above.
            if (readerPickMode == ReaderPickMode.NONE && shownDetour == Detour.HIGHLIGHTS) {
                Surface(
                    color = bannerContainerColor(HighlightedVersesBannerColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Highlight,
                                contentDescription = "Highlighted verses",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Return to highlighted verses",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { viewModel.returnToHighlightedVerses() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = HighlightedVersesBannerColor,
                                    contentColor = bannerOnButtonColor(HighlightedVersesBannerColor)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Return", fontSize = 12.sp)
                            }
                        }
                        IconButton(
                            onClick = { viewModel.dismissDetours() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // "Return to Studied" banner — shown after jumping in from
            // StudiedScreen's "Recently Studied" card or its verse grid,
            // same reasoning as the highlighted-verses banner above
            // (Studied is its own destination too, no "origin verse" to
            // undo back to). One at a time, as the cross-reference banner
            // above says. Own color identity (see StudiedBannerColor),
            // distinct from the highlights banner even though the two are
            // never shown at once.
            if (readerPickMode == ReaderPickMode.NONE && shownDetour == Detour.STUDIED) {
                Surface(
                    color = bannerContainerColor(StudiedBannerColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Studied",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Return to Studied",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { viewModel.returnToStudied() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StudiedBannerColor,
                                    contentColor = bannerOnButtonColor(StudiedBannerColor)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Return", fontSize = 12.sp)
                            }
                        }
                        IconButton(
                            onClick = { viewModel.dismissDetours() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // "Return to Verse Scroll" banner — shown after a Verse Scroll
            // card's Read button (or a check-in's "Read <chapter>") opened
            // the verse here. Return (and system back, see MainActivity) go
            // back to the same card in the feed. One at a time, as the
            // cross-reference banner above says. Own color identity (see
            // VerseScrollBannerColor), same recipe as the others.
            if (readerPickMode == ReaderPickMode.NONE && shownDetour == Detour.VERSE_SCROLL) {
                Surface(
                    color = bannerContainerColor(VerseScrollBannerColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwipeUp,
                                contentDescription = "Verse Scroll",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Return to Verse Scroll",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { viewModel.returnToVerseScroll() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VerseScrollBannerColor,
                                    contentColor = bannerOnButtonColor(VerseScrollBannerColor)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Return", fontSize = 12.sp)
                            }
                        }
                        IconButton(
                            onClick = { viewModel.dismissDetours() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (isLoading && verses.isEmpty()) {
                // Only the very first load (nothing to show yet) gets the
                // spinner. Every subsequent chapter change also flips
                // isLoading briefly, but swapping this whole subtree out
                // for a spinner on every swipe would tear down the
                // AnimatedContent below and kill its slide transition —
                // local chapter loads are fast enough that staying mounted
                // and just letting the list update in place looks better.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else {
                AnimatedContent(
                    targetState = currentBook to currentChapter,
                    transitionSpec = {
                        // Direction mirrors the swipe (or the ‹ › buttons,
                        // which set the same flag) — content slides out the
                        // way the finger moved and the new chapter slides
                        // in from the opposite edge, like a page turn.
                        if (chapterSwipeForward) {
                            (slideInHorizontally(tween(280)) { w -> w } + fadeIn(tween(180)))
                                .togetherWith(slideOutHorizontally(tween(280)) { w -> -w } + fadeOut(tween(180)))
                        } else {
                            (slideInHorizontally(tween(280)) { w -> -w } + fadeIn(tween(180)))
                                .togetherWith(slideOutHorizontally(tween(280)) { w -> w } + fadeOut(tween(180)))
                        }.using(SizeTransform(clip = false))
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                        .then(tapToReveal)
                        // Horizontal swipe-to-change-chapter. Orthogonal to
                        // the LazyColumn's own vertical scroll gesture below
                        // it — detectHorizontalDragGestures only commits once
                        // a drag clears the horizontal touch slop, so a
                        // vertical scroll never gets hijacked, and a mostly-
                        // horizontal swipe never fights the list for it.
                        .pointerInput(currentBook, currentChapter) {
                            var totalDrag = 0f
                            val threshold = 96.dp.toPx()
                            detectHorizontalDragGestures(
                                onDragStart = { totalDrag = 0f },
                                onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                                onDragEnd = {
                                    when {
                                        totalDrag <= -threshold -> {
                                            chapterSwipeForward = true
                                            viewModel.nextChapter()
                                        }
                                        totalDrag >= threshold -> {
                                            chapterSwipeForward = false
                                            viewModel.prevChapter()
                                        }
                                    }
                                }
                            )
                        },
                    label = "chapterSwipe"
                ) { _ ->
                // The chapter's studied verses, by number: looked up for each verse, not searched for
                // in every verse ever marked.
                val studiedHere = remember(completedVerses, currentBook, currentChapter) {
                    completedVerses.filter { it.book == currentBook && it.chapter == currentChapter }.mapTo(HashSet()) { it.verse }
                }
                val margin = marginWith(sideOpen)
                val pageTop = if (room == Room.PHONE) 8.dp else 20.dp
                LazyColumn(
                    state = listState,
                    contentPadding = if (Edition.TELUGU_ONLY) {
                        val under = animateDpAsState(bottomOverlayPaddingDp, tween(PILLS_MS), label = "roomUnder")
                        remember(margin, pageTop) { PagePadding(margin, pageTop, under) }
                    } else PaddingValues(start = margin, end = margin, top = pageTop, bottom = bottomOverlayPaddingDp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("reader_verses_list")
                ) {
                    item {
                        Text(
                            text = tr("$currentBook $currentChapter"),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        )
                    }

                    itemsIndexed(verses) { idx, verse ->
                        val isCompleted = verse.number in studiedHere
                        // Its colors, in the order they were put on (up to three).
                        val highlightHexes = highlights.onVerse(verse.book, verse.chapter, verse.number).map { it.colorHex }
                        val hasNote = notes.any { it.matchesVerse(verse.book, verse.chapter, verse.number) }
                        // Printed together with other verses in Telugu: one block, its Telugu once, after the last.
                        val group = printedTogether[verse.number]
                        val groupSelected = selectedVerse?.let { s -> s.number == verse.number || (group != null && s.number in group) } == true

                        // Auto-focus (bold) the vertically-centered verse — but
                        // only in Blur Mode, where that's the whole point (every
                        // other verse gets dimmed around it). Previously this
                        // fired in normal reading too, since centerItemIndex
                        // recalculates on every scroll frame: whichever verse
                        // crossed the screen's center got bolded, and because
                        // bold glyphs are wider, that caused a visible
                        // reflow/jerk on that verse as you scrolled past it.
                        //
                        // Reading aloud in Blur Mode, the verse being read is the sharp one (kept in the
                        // middle as the reading moves on), paused too until another's tapped into focus;
                        // but while the page is looked around, the one in the middle. Otherwise a verse
                        // tapped into focus, else the one in the middle.
                        val isFocused = when {
                            isBlurModeEnabled && verseBeingRead != null && !lookingAround && (listening || blurPicked == null) ->
                                verse.number == verseBeingRead
                            focusedVerseNumber != null -> verse.number == focusedVerseNumber
                            isBlurModeEnabled -> verse.number == (blurPicked ?: verses.getOrNull(centerItemIndex - 1)?.number)
                            else -> false
                        }

                        // Manual Blur Mode is always on once toggled; the
                        // cross-reference focus blur is a temporary version
                        // of the same effect that turns itself off the
                        // moment the user scrolls away from the landed verse
                        // (see xrefFocusActive above).
                        val effectiveBlurEnabled = isBlurModeEnabled || xrefFocusActive

                        // Every tap-driven callback below (whole-verse tap,
                        // and the word-level Greek/Hebrew/English/xref-marker
                        // taps, which are separate click targets inside
                        // VerseCard that don't go through onVerseClick at
                        // all) routes through here first: tapping anything on
                        // a blurred, non-focused verse dismisses blur/focus
                        // instead of acting on it. Previously only
                        // onVerseClick had any blur awareness, so a word tap
                        // could still open a lookup for a verse you couldn't
                        // even read.
                        //
                        // In Blur Mode a tap on a blurred verse brings it into focus (a second then acts
                        // on it): Blur Mode turns off only from its own button.
                        //
                        // Reading aloud (playing), the page is for listening: a tap anywhere on a verse —
                        // its words, its Telugu, a Greek or Hebrew word, its cross-reference mark — reads
                        // from it at once, and nothing opens. Picking verses still picks.
                        val readsOnTap = (listening || scrolledOff && readingInReader) && readerPickMode == ReaderPickMode.NONE
                        fun runUnlessBlurred(action: () -> Unit) {
                            tappedItem[0] = idx + 1
                            if (readsOnTap) {
                                if (xrefFocusActive) {
                                    xrefFocusActive = false
                                    viewModel.clearVerseFocus()
                                }
                                // Followed from the verse tapped (in Blur Mode, brought to the middle).
                                lookingAround = false
                                lastReadVerse = null
                                viewModel.readAloudSettings.markTapHintShown()
                                viewModel.readFromTap(verse.book, verse.chapter, verse.number)
                            } else if (effectiveBlurEnabled && !isFocused) {
                                if (xrefFocusActive) {
                                    xrefFocusActive = false
                                    viewModel.clearVerseFocus()
                                }
                                viewModel.pauseForSomethingElse()
                                if (isBlurModeEnabled) {
                                    blurPicked = verse.number
                                    readerScope.launch { centre(idx + 1) }
                                }
                            } else {
                                action()
                            }
                        }

                        // While a pick mode is active, tapping a verse means
                        // "add/toggle this verse" instead of opening the
                        // normal selection toolbar — mirrors Capacitor's
                        // onVerseTap() branching on pickingMode/selectMode
                        // before falling through to openVerseSheet().
                        val isPicked = when (readerPickMode) {
                            ReaderPickMode.NOTE_PICK -> {
                                val onDraft = noteDraft?.refs?.any {
                                    it.book == verse.book && it.chapter == verse.chapter && it.verse == verse.number
                                } == true
                                val onPickedList = pickedNoteRefs.any {
                                    it.book == verse.book && it.chapter == verse.chapter && it.verse == verse.number
                                }
                                onDraft || onPickedList
                            }
                            ReaderPickMode.STUDY_PICK -> isCompleted
                            ReaderPickMode.NONE -> false
                        }

                        VerseCard(
                            verse = verse,
                            isSelected = if (readerPickMode != ReaderPickMode.NONE) isPicked else groupSelected,
                            isCompleted = isCompleted,
                            highlightColorHexes = highlightHexes,
                            redLetterEnabled = redLetterEnabled,
                            showInterlinear = showInterlinear,
                            fontSizeSp = fontSizeSp,
                            hasNotes = hasNote,
                            hasXref = verse.number in verseNumbersWithXrefs,
                            quotation = quotationSides[verse.number],
                            isBlurModeEnabled = effectiveBlurEnabled,
                            isFocusedVerse = isFocused,
                            isBeingRead = verse.number == verseBeingRead,
                            readingTelugu = readAloudState.telugu && !Edition.TELUGU_ONLY,
                            verseSpacingDp = verseSpacingDp,
                            englishLineHeightMultiplier = englishLineHeightMultiplier,
                            teluguLineHeightMultiplier = teluguLineHeightMultiplier,
                            englishFontFamilyName = englishFontFamilyName,
                            teluguFontSizeSp = teluguFontSizeSp,
                            greekFontSizeSp = greekFontSizeSp,
                            hebrewFontSizeSp = hebrewFontSizeSp,
                            teluguText = when {
                                Edition.TELUGU_ONLY -> null
                                group == null -> verse.teluguText
                                verse.number == group.last -> group.telugu
                                else -> null
                            },
                            teluguLabel = group?.takeIf { !Edition.TELUGU_ONLY }?.takeIf { verse.number == it.last }?.label,
                            joinedAbove = group != null && verse.number > group.first,
                            joinedBelow = group != null && verse.number < group.last,
                            onVerseClick = {
                                if (room == Room.WIDE) doneTyping()
                                runUnlessBlurred {
                                    if (readerPickMode != ReaderPickMode.NONE) {
                                        viewModel.onPickModeVersesTap(groupOf(verse))
                                    } else if (groupSelected) {
                                        viewModel.setSelectedVerse(null)
                                    } else {
                                        viewModel.setSelectedVerse(groupOf(verse).first())
                                    }
                                }
                            },
                            onVerseLongClick = {
                                if (Edition.TELUGU_ONLY) {
                                    // Listening too: it opens, as a tap opens it otherwise, and the reading pauses.
                                    scrolledOff = false
                                    viewModel.setSelectedVerse(verse)
                                } else if (readsOnTap) {
                                    // Listening: a long press (marking studied) does nothing.
                                } else if (readerPickMode == ReaderPickMode.NONE) {
                                    viewModel.startStudyPickingFromLongPress(groupOf(verse))
                                } else {
                                    // Already in a picking session (note or
                                    // study) — long-press on a verse,
                                    // including one already picked, should
                                    // behave the same as a tap here: toggle
                                    // it. Previously this branch was a no-op,
                                    // so long-pressing an already-selected
                                    // verse to deselect it silently did
                                    // nothing.
                                    viewModel.onPickModeVersesTap(groupOf(verse))
                                }
                            },
                            onGreekWordClick = { gWord ->
                                runUnlessBlurred { viewModel.selectGreekWord(gWord, verse) }
                            },
                            onHebrewWordClick = { hWord ->
                                runUnlessBlurred { viewModel.selectHebrewWord(hWord, verse) }
                            },
                            onCrossReferenceMarkerClick = {
                                // Bypasses the verse action sheet entirely —
                                // tapping the dagger jumps straight to cross
                                // references, reusing the same sheet/history
                                // stack a manual "Cross References" tap would.
                                runUnlessBlurred { viewModel.openCrossReferences(verse) }
                            },
                            onEnglishWordClick = { word: String ->
                                runUnlessBlurred { viewModel.openEnglishWordLookup(word, baseVerse = verse) }
                            }.takeIf { !Edition.TELUGU_ONLY }
                        )
                    }

                    // The chapter's end: marking all of it studied in one tap, or, once it is, unmarking it.
                    if (!Edition.TELUGU_ONLY && verses.isNotEmpty() && readerPickMode == ReaderPickMode.NONE) {
                        item(key = "chapter-studied") {
                            ChapterStudiedFooter(
                                book = currentBook,
                                chapter = currentChapter,
                                studied = verses.count { it.number in studiedHere },
                                verses = verses.size,
                                onMark = { viewModel.markChapterStudied(currentBook, currentChapter) },
                                onUnmark = { viewModel.unmarkChapterStudied(currentBook, currentChapter) }
                            )
                        }
                    }
                }
                }
            }
        }

        if (readAloudSheetOpen) {
            ReadAloudSheet(
                readAloud = viewModel.readAloud,
                settings = viewModel.readAloudSettings,
                inVerseScroll = false,
                onDismiss = { readAloudSheetOpen = false },
                book = currentBook
            )
        }
        colorToRename?.let { def ->
            RenameHighlightColorDialog(
                colorDef = def,
                onDismiss = { renaming = null },
                onRename = { newLabel ->
                    viewModel.renameHighlightColor(def.colorHex, newLabel)
                    renaming = null
                }
            )
        }

        // Verse action sheet — a real modal bottom sheet now (dimmed scrim,
        // swipe-down-to-dismiss) rather than a floating bar pinned above the
        // nav bar, so it no longer needs to report its height back into
        // bottomOverlayHeightPx: the scrim already makes the rest of the
        // screen non-interactive while it's open.
        if (selectedVerse != null && room != Room.WIDE) {
            verseActions(selectedVerse!!, null)
        } else {
            // Reading aloud: its bar just over the pill — staying on screen while the pill hides, down where
            // the pill was, and drawn in to a round button at the right while it plays — and over it, what
            // the bar offers for now: the one-time hint, Next chapter once a chapter's been read through, Back
            // and Read here while another chapter is on screen, Follow when the verse being read is scrolled
            // out of view, and Undo after a tap moved the reading. (In the Telugu app, only Next chapter, over the
            // main pill: its reading pauses rather than be left behind, and its bar's in that pill's place, always
            // in full.)
            val nextChapterOffer = chapterReadThrough?.takeIf { !readingInReader }
            // (The pill that's there: in the Telugu app, a reading's is the taller.)
            val pillHeight = with(density) { (if (readingPillAlone) readAloudBarHeightPx else bottomOverlayHeightPx).toDp() }
            // (Of this branch alone: as a verse's sheet closes, the pill's there, or away, at once.)
            val barsHiddenProgress by animateFloatAsState(
                targetValue = if (barsHidden || readingPillAlone) 1f else 0f,
                animationSpec = tween(PILLS_MS),
                label = "barsHiddenProgress"
            )
            // Coming as a reading starts, and, as it stops, fading and dropping away as it was.
            val barComingAndGoing: @Composable () -> Unit = {
                AnimatedVisibility(
                    visible = readingInReader,
                    enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 2 },
                    exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 2 }
                ) {
                    readingBar(
                        Modifier
                            .onGloballyPositioned { readAloudBarHeightPx = it.size.height }
                            .testTag("read_aloud_bar"),
                        if (readingInReader) compactBar else barWasCompact
                    )
                }
            }
            // While the bar's drawn in to its button, what it offers lines up with the button's right edge.
            val offerPlace = when {
                Edition.TELUGU_ONLY -> Modifier.padding(horizontal = 12.dp).onGloballyPositioned { offerHeightPx = it.size.height }.testTag("next_chapter_offer")
                compactBar -> Modifier.padding(end = 16.dp)
                else -> Modifier
            }
            Column(
                horizontalAlignment = if (compactBar) Alignment.End else Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = PILL_FROM_EDGE + pillHeight + OVER_PILL)
                    .graphicsLayer { if (!Edition.TELUGU_ONLY) translationY = barsHiddenProgress * (pillHeight + OVER_PILL).toPx() }
            ) {
                if (tapHintDue) {
                    ReadAloudHint(
                        if (Edition.TELUGU_ONLY) "Tap a verse to hear it \u00b7 Hold it to open it" else "Tap a verse to hear it \u00b7 Pause for highlights and notes",
                        Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 32.dp)
                    )
                }
                val reading = readAloudState.verse
                when {
                    nextChapterOffer != null -> ReadAloudOffer(
                        text = "End of ${nextChapterOffer.first} ${nextChapterOffer.second}",
                        actions = listOf("Next chapter" to { viewModel.readNextChapter() }),
                        modifier = offerPlace
                    )
                    Edition.TELUGU_ONLY -> Unit
                    readingElsewhere && reading != null -> ReadAloudOffer(
                        text = "Reading ${reading.label}",
                        actions = listOf(
                            "Back" to { viewModel.jumpToVerse(reading.book, reading.chapter, reading.verse, focusVerse = false) },
                            "Read here" to { readAloudFrom(startingVerse()) }
                        ),
                        modifier = offerPlace
                    )
                    beingReadOutOfView -> ReadAloudOffer(text = null, actions = listOf("Follow" to { followReading() }), modifier = offerPlace)
                }
                readingMovedFrom?.let { from ->
                    val here = reading != null && from.book == reading.book && from.chapter == reading.chapter
                    ReadAloudOffer(
                        text = "From " + if (here) "${from.chapter}:${from.verse}" else from.label,
                        actions = listOf("Undo" to { viewModel.undoReadingMove() }),
                        modifier = offerPlace
                    )
                }
                if (!Edition.TELUGU_ONLY) barComingAndGoing()
            }
            if (Edition.TELUGU_ONLY) Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = PILL_FROM_EDGE)) {
                barComingAndGoing()
            }

            // The only chrome Reader has now — book label plus quick
            // toggles, full settings, and a menu into Notes/Studied/Search.
            // Chapter navigation is chevron-free: swipe left/right on the
            // Reader (see the pointerInput/drag handling above) or tap the
            // book label to open the book/chapter picker. Replaces the old
            // always-on-screen header + bottom nav entirely.
            val pillPlace = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = PILL_FROM_EDGE)
                .testTag("fullscreen_floating_bar")
                // Kept always composed (not removed via `if`) and only
                // transformed, same as Capacitor's CSS transform
                // approach — so bottomOverlayHeightPx keeps measuring a
                // stable value and the LazyColumn's bottom padding never
                // jumps as the pill hides/shows.
                .graphicsLayer {
                    translationY = barsHiddenProgress * (size.height + 120.dp.toPx())
                    alpha = 1f - barsHiddenProgress
                }
                .onGloballyPositioned { bottomOverlayHeightPx = it.size.height }
            if (Edition.TELUGU_ONLY) ReaderPill(
                place = "$currentBook $currentChapter",
                blurOn = isBlurModeEnabled,
                menuOpen = showReaderMenu,
                onMenu = { showReaderMenu = it },
                onBooks = { viewModel.setShowBookPicker(true) },
                // From where the page is (see startingVerse).
                onListen = { readAloudFrom(startingVerse()) },
                onSearch = { viewModel.openPage(NavTab.SEARCH) },
                onVerseScroll = { viewModel.openPage(NavTab.VERSE_SCROLL) },
                onColors = { viewModel.openPage(NavTab.HIGHLIGHTS) },
                onBlur = { viewModel.toggleBlurMode() },
                onSettings = { viewModel.openPage(NavTab.SETTINGS) },
                modifier = pillPlace
            ) else Surface(
                shape = androidx.compose.foundation.shape.CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
                shadowElevation = 8.dp,
                modifier = pillPlace
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    // --- Book/chapter label — plain text, no accent chip.
                    // Tapping opens the full book/chapter picker; there's no
                    // other way to change chapters from the pill anymore
                    // (chevrons removed — use swipe or the picker).
                    Text(
                        text = tr("$currentBook $currentChapter"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .clickable { viewModel.setShowBookPicker(true) }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("pill_book_chapter")
                    )

                    VerticalDivider(
                        modifier = Modifier
                            .height(20.dp)
                            .padding(horizontal = 2.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                    )

                    // --- Telugu / Greek / Blur — direct toggles, each with
                    // a glowing tinted background when active so on/off
                    // state reads at a glance without opening a sheet. ---
                    PillGlyphToggle(
                        glyph = "\u0C05",
                        active = showTeluguInline,
                        contentDescription = "Telugu inline translation",
                        onClick = {
                            // See toggleTeluguInline's doc for why this is
                            // needed at all.
                            keepPlaceAcrossToggle { anchor, keepFocus, blur -> viewModel.toggleTeluguInline(anchor, keepFocus, blur) }
                        },
                        modifier = Modifier.testTag("pill_telugu_toggle"),
                        offsetY = 1.dp
                    )

                    // The pill's glyph reflects whichever interlinear this
                    // toggle actually controls for the book currently open —
                    // Greek alpha for NT books, Hebrew aleph for OT ones —
                    // rather than always showing alpha even over Old
                    // Testament text it has no bearing on.
                    val isOldTestamentBook = BIBLE_BOOKS.indexOf(currentBook).let { it in 0..38 }
                    PillGlyphToggle(
                        glyph = if (isOldTestamentBook) "\u05D0" else "\u03B1",
                        active = showInterlinear,
                        contentDescription = if (isOldTestamentBook) "Hebrew interlinear" else "Greek interlinear",
                        onClick = {
                            // See toggleTeluguInline's/toggleInterlinear's
                            // doc for why this anchor is needed.
                            keepPlaceAcrossToggle { anchor, keepFocus, blur -> viewModel.toggleInterlinear(anchor, keepFocus, blur) }
                        },
                        modifier = Modifier.testTag("pill_greek_toggle"),
                        offsetY = (-1).dp
                    )

                    PillIconToggle(
                        icon = Icons.Default.BlurOn,
                        active = isBlurModeEnabled,
                        contentDescription = "Blur mode",
                        onClick = { viewModel.toggleBlurMode() },
                        modifier = Modifier.testTag("pill_blur_toggle")
                    )

                    VerticalDivider(
                        modifier = Modifier
                            .height(20.dp)
                            .padding(horizontal = 2.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                    )

                    // --- Full settings screen ---
                    IconButton(
                        onClick = { viewModel.openPage(NavTab.SETTINGS) },
                        modifier = Modifier.size(34.dp).testTag("pill_settings")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // --- Menu: Notes / Studied / Search / Highlighted Verses / Verse Scroll ---
                    Box {
                        IconButton(
                            onClick = { showReaderMenu = true },
                            modifier = Modifier.size(34.dp).testTag("pill_menu")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = "Read aloud, Notes, Studied, Search, Highlighted Verses, Verse Scroll",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        DropdownMenu(
                            expanded = showReaderMenu,
                            onDismissRequest = { showReaderMenu = false }
                        ) {
                            // The chapter read aloud: from the verse jumped to, Blur Mode's sharp one, or the first
                            // wholly on screen. While it reads, Stop reading aloud instead.
                            if (readingInReader) {
                                DropdownMenuItem(
                                    text = { Text("Stop reading aloud") },
                                    leadingIcon = { Icon(Icons.Default.HeadsetOff, contentDescription = null) },
                                    onClick = {
                                        showReaderMenu = false
                                        viewModel.stopReading()
                                    }
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text("Read aloud") },
                                    leadingIcon = { Icon(Icons.Default.Headphones, contentDescription = null) },
                                    onClick = {
                                        showReaderMenu = false
                                        readAloudFrom(startingVerse())
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Notes") },
                                leadingIcon = { Icon(Icons.Default.EditNote, contentDescription = null) },
                                onClick = {
                                    showReaderMenu = false
                                    viewModel.selectTab(NavTab.NOTES)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Studied") },
                                leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                                onClick = {
                                    showReaderMenu = false
                                    viewModel.selectTab(NavTab.STUDIED)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Search") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                onClick = {
                                    showReaderMenu = false
                                    viewModel.openPage(NavTab.SEARCH)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Highlighted Verses") },
                                leadingIcon = { Icon(Icons.Default.Highlight, contentDescription = null) },
                                onClick = {
                                    showReaderMenu = false
                                    viewModel.openPage(NavTab.HIGHLIGHTS)
                                }
                            )
                            // One verse at a time, full screen — see VerseScrollScreen.
                            DropdownMenuItem(
                                text = { Text("Verse Scroll") },
                                leadingIcon = { Icon(Icons.Default.SwipeUp, contentDescription = null) },
                                onClick = {
                                    showReaderMenu = false
                                    viewModel.openPage(NavTab.VERSE_SCROLL)
                                }
                            )
                        }
                    }
                }
            }
        }

    }
    if (sideOpen) {
        SidePage(width = sideWidth, shown = { sideShown }) {
            val verse = selectedVerse
            if (verse == null) beside?.invoke() else VerseBeside(viewModel, verse) { verseActions(verse, sideWidth) }
        }
    }
    }
}

// --- Pill toggle buttons — glyph (Telugu/Greek/Hebrew script characters,
// which have no Material icon) and icon variants share the same active-state
// styling: a soft tinted circular backdrop plus a border, so on/off is
// visible at a glance without a label. Both live in the pill row itself
// now instead of behind the removed "Tune" quick-settings sheet. ---

@Composable
private fun PillGlyphToggle(
    glyph: String,
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // Per-glyph fine-tuning — different scripts sit differently against
    // their own baseline/x-height even with includeFontPadding disabled,
    // so each glyph gets its own nudge rather than a shared one.
    offsetY: androidx.compose.ui.unit.Dp = 0.dp
) {
    val activeColor = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .size(34.dp)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = tr(contentDescription) },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            fontSize = 17.sp,
            lineHeight = 17.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
            // Compose's default Text reserves extra space below the
            // baseline for descenders (font padding), which visually
            // pushes single glyphs like this one down and off true center
            // even with contentAlignment = Center on the Box. Disabling it
            // centers the glyph precisely instead of guessing at a
            // hardcoded offset.
            style = LocalTextStyle.current.copy(
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            ),
            modifier = Modifier.offset(y = offsetY)
        )
    }
}

@Composable
private fun PillIconToggle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .size(34.dp)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = tr(contentDescription) },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * The end of a chapter in the Reader: "Mark John 3 studied", one tap for every verse of it (with
 * how many already are), or, once every verse is, that it's studied and a way to unmark it.
 */
@Composable
private fun ChapterStudiedFooter(
    book: String,
    chapter: Int,
    studied: Int,
    verses: Int,
    onMark: () -> Unit,
    onUnmark: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 8.dp)
    ) {
        if (studied >= verses) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "$book $chapter studied",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 8.dp)
                )
                TextButton(onClick = onUnmark) {
                    Text("Unmark", fontSize = 13.sp)
                }
            }
        } else {
            OutlinedButton(
                onClick = onMark,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = "Mark $book $chapter studied",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            if (studied > 0) {
                Text(
                    text = "$studied of $verses verses studied",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}
