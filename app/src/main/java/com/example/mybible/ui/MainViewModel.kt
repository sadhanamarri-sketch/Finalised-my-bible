package com.example.mybible.ui

import com.example.mybible.edition.Edition
import android.app.Application
import android.content.Intent
import android.util.Log
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.mybible.BiblePlace
import com.example.mybible.TypedPlace
import com.example.mybible.typedPlace
import com.example.mybible.HighlightedVerseItem
import com.example.mybible.HighlightsFilter
import com.example.mybible.StudiedProgress
import com.example.mybible.buildHighlightedVerseItems
import com.example.mybible.data.onVerse
import com.example.mybible.data.BibleDataImportWorker
import com.example.mybible.data.BibleRepository
import com.example.mybible.data.DriveBackupManager
import com.example.mybible.data.DriveSyncWorker
import com.example.mybible.data.Pronunciation
import com.example.mybible.reminders.ReminderFrequency
import com.example.mybible.reminders.ReminderScheduler
import com.example.mybible.reminders.ReminderTheme
import com.example.mybible.audio.ChapterReading
import com.example.mybible.audio.ReadAloud
import com.example.mybible.audio.ReadAloudHub
import com.example.mybible.audio.ReadAloudSettings
import com.example.mybible.audio.ReadAloudState
import com.example.mybible.audio.ReadLanguage
import com.example.mybible.audio.ReadUntil
import com.example.mybible.audio.ReadingPlace
import com.example.mybible.audio.VerseToRead
import com.example.mybible.audio.withPrintedTogether
import com.example.mybible.versescroll.VerseRef
import com.example.mybible.versescroll.VerseScrollController
import com.example.mybible.data.resolveBookName
import com.example.mybible.data.LexiconLookupResult
import com.example.mybible.data.linkNumber
import com.example.mybible.model.PrintedTogether
import com.example.mybible.model.*
import com.example.mybible.ui.components.BIBLE_BOOKS
import com.example.mybible.ui.components.BOOK_CHAPTER_COUNTS
import com.example.mybible.foundBy
import com.example.mybible.within
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class NavTab {
    READER, STUDIED, NOTES, SEARCH, SETTINGS, HIGHLIGHTS, CROSS_REFERENCES, GREEK_WORD, HEBREW_WORD, VERSE_SCROLL
}

// Mirrors Capacitor's pickingMode (notes) and selectMode (studied) — a
// banner overlay on the Reader that changes what tapping a verse does.
// Only one can be active at a time.
enum class ReaderPickMode {
    NONE, NOTE_PICK, STUDY_PICK
}

// Guided app tour state — see MainViewModel.tourMode's doc. CHOOSING is
// the upfront "curated or everything" prompt; CURATED/FULL are the tour
// itself actually running.
enum class TourMode { NONE, CHOOSING, CURATED, FULL }

// In-memory-only "last scroll position in Reader" marker — see
// MainViewModel.saveReaderAnchor's doc. Deliberately not @Serializable/
// persisted: it only needs to survive a live tab switch, not an app
// restart (repository.saveLastPosition already covers that, at
// book/chapter granularity).
data class ReaderScrollAnchor(val book: String, val chapter: Int, val verse: Int)

// A Nave's topic open over Search's results (see TopicScreen): its page, which of its sections are
// unfolded, where its list was scrolled to, and a section to bring into view when it opens.
data class OpenTopic(
    val page: TopicPage,
    val expanded: Set<Int>,
    val focusSection: Int? = null,
    val scrollIndex: Int = 0,
    val scrollOffset: Int = 0
)

// A topic with up to this many references opens with every section unfolded; a bigger one (God
// has over 3,000 references under 72 headings) with its headings folded, to open one at a time.
private const val TOPIC_UNFOLDED_MAX = 40

// How long to wait after the last scroll update before writing the exact
// reading position to disk (see MainViewModel.reportLiveTopVerse) — long
// enough that active scrolling doesn't turn into a write per frame, short
// enough that the on-disk position is never far behind if the process dies
// without a clean onStop.
private const val POSITION_SAVE_DEBOUNCE_MS = 1500L

// How long the user needs to have been continuously reading the current
// chapter, while a "return to X" detour banner is still active, before that
// position counts as "settled" enough to persist — see
// MainViewModel.isPositionSettled's doc. Long enough that briefly glancing
// at a search/cross-reference/etc. result (a few seconds, maybe a scroll or
// two) never corrupts the saved position with a chapter the user didn't
// mean to stay in; short enough that genuinely reading on past a detour for
// several minutes doesn't get silently discarded just because the banner
// was never explicitly dismissed.
private const val DETOUR_SETTLE_MS = 300_000L

// How long a tab change takes on screen (MainActivity's AnimatedContent:
// the old tab is gone by 90 ms, or 300 ms to and from Verse Scroll, and the
// new one in by about 310 ms). Work that would show on the outgoing tab
// waits this long — see leaveReaderThenRestore, closeCrossReferences and
// resetHighlightsPageWhenOffScreen.
private const val TAB_CHANGE_MS = 400L

// How far below the top of the page a chapter's first verse is put back (see putReaderBack): further than it
// goes, which is under the chapter's title.
private const val CHAPTER_TOP_PX = 10_000

// How long the reading bar offers Undo after a tap moved the reading, and Next chapter once a chapter's
// been read to its end.
private const val UNDO_OFFER_MS = 5_000L
private const val NEXT_CHAPTER_OFFER_MS = 8_000L

// How long the app's first page has to itself before the rest is read.
private const val AFTER_FIRST_PAGE_MS = 500L

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = BibleRepository(application)
    private val appContext: Application = application
    private val driveBackupManager = DriveBackupManager(application)

    // Active Navigation Tab
    private val _activeTab = MutableStateFlow(NavTab.READER)
    val activeTab: StateFlow<NavTab> = _activeTab.asStateFlow()

    // Current Bible Position
    private val _currentBook = MutableStateFlow("Genesis")
    val currentBook: StateFlow<String> = _currentBook.asStateFlow()

    private val _currentChapter = MutableStateFlow(1)
    val currentChapter: StateFlow<Int> = _currentChapter.asStateFlow()

    private val _verses = MutableStateFlow<List<Verse>>(emptyList())
    val verses: StateFlow<List<Verse>> = _verses.asStateFlow()

    // Which verse numbers in the currently-loaded chapter have at least one
    // cross-reference — loaded once per chapter alongside the verses
    // themselves, so VerseCard can render the dagger marker without a
    // per-verse query. Empty while a chapter is loading/import hasn't
    // reached this chapter's data yet, same as verses defaulting empty.
    private val _verseNumbersWithXrefs = MutableStateFlow<Set<Int>>(emptySet())
    val verseNumbersWithXrefs: StateFlow<Set<Int>> = _verseNumbersWithXrefs.asStateFlow()

    // Of those, the verses that quote the Old Testament or are quoted in the New: their dagger is purple.
    private val _quotationSides = MutableStateFlow<Map<Int, QuoteSide>>(emptyMap())
    val quotationSides: StateFlow<Map<Int, QuoteSide>> = _quotationSides.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // Settings / Preferences
    private val _themeMode = MutableStateFlow(repository.getSavedTheme())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _redLetterEnabled = MutableStateFlow(repository.getRedLetterEnabled())
    val redLetterEnabled: StateFlow<Boolean> = _redLetterEnabled.asStateFlow()

    private val _sidewaysOnTab = MutableStateFlow(repository.getSidewaysOnTab())
    val sidewaysOnTab: StateFlow<Boolean> = _sidewaysOnTab.asStateFlow()

    // Off at every start: the Reader opens in English only. Its Telugu
    // toggle (and Settings') turns the Telugu lines on for the rest of the
    // session — not saved, so the next start is English only again.
    private val _showTeluguInline = MutableStateFlow(false)
    val showTeluguInline: StateFlow<Boolean> = _showTeluguInline.asStateFlow()

    private val _showInterlinear = MutableStateFlow(false)
    val showInterlinear: StateFlow<Boolean> = _showInterlinear.asStateFlow()

    private val _fontSizeSp = MutableStateFlow(repository.getSavedFontSize())
    val fontSizeSp: StateFlow<Int> = _fontSizeSp.asStateFlow()

    // Independent Telugu and Greek text sizes — previously Telugu was just
    // (English size - 2) and Greek was hardcoded at 14sp, neither
    // adjustable on their own like the Capacitor app's three separate
    // sliders (--reading-size / --telugu-size / --greek-size).
    private val _teluguTogether = MutableStateFlow(repository.getTeluguTogether())

    /** "Verses printed together" (backlog 56): a group's English verses, then its Telugu once. */
    val teluguTogether: StateFlow<Boolean> = _teluguTogether.asStateFlow()

    fun setTeluguTogether(on: Boolean) {
        _teluguTogether.value = on
        repository.saveTeluguTogether(on)
    }

    /** The verses of [book] [chapter] the Telugu Bible prints together, in order. */
    fun printedTogether(book: String, chapter: Int): List<PrintedTogether> = repository.printedTogether(book, chapter)

    private val _teluguFontSizeSp = MutableStateFlow(repository.getSavedTeluguFontSize())
    val teluguFontSizeSp: StateFlow<Int> = _teluguFontSizeSp.asStateFlow()

    private val _greekFontSizeSp = MutableStateFlow(repository.getSavedGreekFontSize())
    val greekFontSizeSp: StateFlow<Int> = _greekFontSizeSp.asStateFlow()

    private val _hebrewFontSizeSp = MutableStateFlow(repository.getSavedHebrewFontSize())
    val hebrewFontSizeSp: StateFlow<Int> = _hebrewFontSizeSp.asStateFlow()

    // Capacitor's line-height is fixed (1.85), never user-adjustable — what
    // IS adjustable there is the padding between verse blocks
    // ("--verse-spacing", 6-28px, default 14, step 2). This used to be
    // mislabeled/mis-implemented as an adjustable line-height instead.
    private val _verseSpacingDp = MutableStateFlow(repository.getSavedVerseSpacing())
    val verseSpacingDp: StateFlow<Int> = _verseSpacingDp.asStateFlow()

    // Line spacing (line-height as a multiplier of font size) — a new
    // control not present in Capacitor, added on request. Independently
    // adjustable for English and Telugu since the two scripts can want
    // different breathing room. Defaults to Capacitor's fixed 1.85 ratio.
    private val _englishLineHeightMultiplier = MutableStateFlow(repository.getSavedEnglishLineHeight())
    val englishLineHeightMultiplier: StateFlow<Float> = _englishLineHeightMultiplier.asStateFlow()

    private val _teluguLineHeightMultiplier = MutableStateFlow(repository.getSavedTeluguLineHeight())
    val teluguLineHeightMultiplier: StateFlow<Float> = _teluguLineHeightMultiplier.asStateFlow()

    private val _englishFontFamilyName = MutableStateFlow(repository.getSavedEnglishFont())
    val englishFontFamilyName: StateFlow<String> = _englishFontFamilyName.asStateFlow()

    // Blur Mode state
    private val _isBlurModeEnabled = MutableStateFlow(false)
    val isBlurModeEnabled: StateFlow<Boolean> = _isBlurModeEnabled.asStateFlow()

    // Focused Verse
    private val _focusedVerseNumber = MutableStateFlow<Int?>(null)
    val focusedVerseNumber: StateFlow<Int?> = _focusedVerseNumber.asStateFlow()

    // Whether landing on focusedVerseNumber should also trigger the
    // temporary "blur the rest of the chapter" effect, vs just scrolling to
    // that verse and leaving the chapter reading normally. True for
    // cross-reference jumps and other "spotlight this exact verse" entry
    // points; false for browse-style entry points (see jumpToVerse).
    private val _focusedVerseBlurEnabled = MutableStateFlow(true)
    val focusedVerseBlurEnabled: StateFlow<Boolean> = _focusedVerseBlurEnabled.asStateFlow()

    // Whether landing on focusedVerseNumber should pin it flush to the exact
    // top of the viewport (offset 0) instead of the default centered "jump
    // to this verse" landing. True only for the Telugu/interlinear inline-
    // toggle case (toggleTeluguInline/toggleInterlinear below) — its whole
    // point is to keep whatever verse was already at the top of the screen
    // there, not to spotlight a new one, so centering it instead reads as a
    // scroll jump (the verse that was pinned at the top drifts toward the
    // middle of the screen, and drifts again on the next toggle since the
    // next anchor capture reads the now-wrong top verse). Every real "jump
    // to verse X" entry point (jumpToVerse, navigateToCrossReference, the
    // lexicon-page return below) explicitly resets this to false.
    private val _focusedVersePinToTop = MutableStateFlow(false)
    val focusedVersePinToTop: StateFlow<Boolean> = _focusedVersePinToTop.asStateFlow()

    // With pinToTop, how far below the top (px) the verse is put back: 0, flush with the top; the Telugu
    // lines coming on for a reading put the verse being read back where it was.
    private val _focusedVerseOffsetPx = MutableStateFlow(0)
    val focusedVerseOffsetPx: StateFlow<Int> = _focusedVerseOffsetPx.asStateFlow()

    // Goes up with every new focusedVerseNumber target (see setJumpTarget), so
    // ReaderScreen can tell its landing for *this* jump apart from the last
    // one's — its "scrolled away" watcher only ever compares the list's
    // position with a landing made for the jump that's current.
    private val _focusRequest = MutableStateFlow(0)
    val focusRequest: StateFlow<Int> = _focusRequest.asStateFlow()

    // Sets a new jump target for the Reader: every place that does goes
    // through here, so each one is counted as its own request.
    private fun setJumpTarget(verse: Int, blur: Boolean, pinToTop: Boolean, offsetPx: Int = 0) {
        _focusedVerseNumber.value = verse
        _focusedVerseBlurEnabled.value = blur
        _focusedVersePinToTop.value = pinToTop
        _focusedVerseOffsetPx.value = offsetPx
        _focusRequest.value++
    }

    // English Dictionary Lookup state
    private val _selectedEnglishWord = MutableStateFlow<String?>(null)
    val selectedEnglishWord: StateFlow<String?> = _selectedEnglishWord.asStateFlow()

    private val _dictionaryEntry = MutableStateFlow<EnglishDictionaryEntry?>(null)
    val dictionaryEntry: StateFlow<EnglishDictionaryEntry?> = _dictionaryEntry.asStateFlow()

    private val _isLoadingDictionary = MutableStateFlow(false)
    val isLoadingDictionary: StateFlow<Boolean> = _isLoadingDictionary.asStateFlow()

    // Room DB Observables
    // completedVerses is a StateFlow (not a plain Flow) so pick-mode logic
    // below can read .value synchronously when a verse is tapped, the same
    // way Capacitor's toggleSelectVerse() reads the in-memory `completed`
    // array directly rather than awaiting a fresh emission. Kept current the
    // whole session (Eagerly), not only while a screen shows it, so that
    // .value is never a stale copy.
    val completedVerses: StateFlow<List<CompletedVerseItem>> =
        repository.allCompletedVerses.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val notes = repository.allNotes
    val tagDefinitions = repository.allTagDefinitions
    val highlights = repository.allHighlights
    val highlightColorDefs = repository.allHighlightColorDefs
    val savedWords = repository.allSavedWords

    // NotesScreen is fully disposed (not just hidden) when the user
    // switches tabs, same as Search/CrossReferenceScreen — without this,
    // the list silently reset to the top every time you left the Notes
    // tab and came back, even though nothing else about it had changed.
    private val _notesScrollIndex = MutableStateFlow(0)
    val notesScrollIndex: StateFlow<Int> = _notesScrollIndex.asStateFlow()

    private val _notesScrollOffset = MutableStateFlow(0)
    val notesScrollOffset: StateFlow<Int> = _notesScrollOffset.asStateFlow()

    // Same reasoning, for SettingsScreen — a plain verticalScroll(ScrollState)
    // page rather than a LazyColumn, so it's a single pixel offset instead
    // of an index/offset pair.
    private val _settingsScrollPosition = MutableStateFlow(0)
    val settingsScrollPosition: StateFlow<Int> = _settingsScrollPosition.asStateFlow()

    fun saveSettingsScrollPosition(value: Int) {
        _settingsScrollPosition.value = value
    }

    fun saveNotesScrollPosition(index: Int, offset: Int) {
        _notesScrollIndex.value = index
        _notesScrollOffset.value = offset
    }

    // The notes list's search, filters and order, kept here so they're as they were when Notes is
    // left (for a verse, say) and come back to; the order is kept between visits to the app too.
    private val _notesQuery = MutableStateFlow(
        NotesQuery(sort = NoteSort.entries.firstOrNull { it.name == repository.getNotesSort() } ?: NoteSort.NEWEST)
    )
    val notesQuery: StateFlow<NotesQuery> = _notesQuery.asStateFlow()

    fun setNotesQuery(query: NotesQuery) {
        if (query.sort != _notesQuery.value.sort) repository.saveNotesSort(query.sort.name)
        _notesQuery.value = query
    }

    fun setNotePinned(note: NoteItem, pinned: Boolean) {
        viewModelScope.launch { repository.setNotePinned(note.id, pinned) }
    }

    fun setNoteSpecial(note: NoteItem, special: Boolean) {
        viewModelScope.launch { repository.setNoteSpecial(note.id, special) }
    }

    // Feeds HighlightedVersesScreen (the "Highlighted Verses" browser tab):
    // joins the two flows above against each verse's text. Recomputes
    // whenever either the highlight set or the color labels change; verse
    // text lookups are cheap single-row Room queries, not worth caching
    // separately given highlight counts are small relative to the full text.
    val highlightedVerseItems: StateFlow<List<HighlightedVerseItem>> =
        combine(repository.allHighlights, repository.allHighlightColorDefs, repository.allNotes) { highlightList, colorDefs, notes ->
            buildHighlightedVerseItems(highlightList, colorDefs, notes = notes) { book, chapter, verse ->
                repository.getVerseText(book, chapter, verse)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Whether a "return to highlighted verses" banner should be showing in
    // the Reader — set when a highlighted-verse result is tapped, cleared
    // when the user either returns via the banner or dismisses it. The
    // banner's own Return button still goes to that list (same as
    // returnToSearchResults for search) — but fully exiting Highlights back
    // to Reader (its own close button, or system back from that tab) now
    // restores wherever Reader actually was before, via
    // _highlightsSourceVerse below, same as search/cross-reference/lexicon.
    private val _highlightsReturnAvailable = MutableStateFlow(false)
    val highlightsReturnAvailable: StateFlow<Boolean> = _highlightsReturnAvailable.asStateFlow()

    // Mirrors _searchSourceVerse: Reader's actual position before this
    // detour started, captured once (openHighlightedVerse guards on
    // already-set) and restored by backToHighlightsSourceVerse when the
    // Highlights tab is exited entirely.
    private val _highlightsSourceVerse = MutableStateFlow<ReaderScrollAnchor?>(null)

    // What the Highlighted Verses page is narrowed to, and where its list
    // was scrolled. Kept here, not in the screen (which is torn down with
    // its tab), so opening a verse and tapping Return lands back on the
    // same list. Leaving the page starts it over — see
    // resetHighlightsPageWhenOffScreen.
    private val _highlightsFilter = MutableStateFlow(HighlightsFilter())
    val highlightsFilter: StateFlow<HighlightsFilter> = _highlightsFilter.asStateFlow()

    fun updateHighlightsFilter(change: (HighlightsFilter) -> HighlightsFilter) {
        _highlightsFilter.value = change(_highlightsFilter.value)
    }

    private val _highlightsScrollIndex = MutableStateFlow(0)
    val highlightsScrollIndex: StateFlow<Int> = _highlightsScrollIndex.asStateFlow()

    private val _highlightsScrollOffset = MutableStateFlow(0)
    val highlightsScrollOffset: StateFlow<Int> = _highlightsScrollOffset.asStateFlow()

    fun saveHighlightsScrollPosition(index: Int, offset: Int) {
        _highlightsScrollIndex.value = index
        _highlightsScrollOffset.value = offset
    }

    // Newest first or Bible order: a preference, so it's saved and outlives
    // the page's filters.
    private val _highlightsNewestFirst = MutableStateFlow(repository.getHighlightsNewestFirst())
    val highlightsNewestFirst: StateFlow<Boolean> = _highlightsNewestFirst.asStateFlow()

    fun setHighlightsNewestFirst(newestFirst: Boolean) {
        _highlightsNewestFirst.value = newestFirst
        repository.setHighlightsNewestFirst(newestFirst)
    }

    private fun resetHighlightsPage() {
        _highlightsFilter.value = HighlightsFilter()
        _highlightsScrollIndex.value = 0
        _highlightsScrollOffset.value = 0
    }

    // The page was left for good: next time it opens unfiltered, at the
    // top. Done once it's off screen (it fades out — see TAB_CHANGE_MS), and
    // skipped if it has been opened again by then.
    private fun resetHighlightsPageWhenOffScreen() {
        viewModelScope.launch {
            delay(TAB_CHANGE_MS)
            if (_activeTab.value != NavTab.HIGHLIGHTS) resetHighlightsPage()
        }
    }

    // Same pattern, for StudiedScreen's two jump-to-Reader entry points
    // ("Recently Studied" card, verse grid selection) — neither of those
    // used to set any return flag at all, so system back after either one
    // fell through with nothing to catch it and exited/backgrounded the
    // app instead of doing anything sensible.
    private val _studiedReturnAvailable = MutableStateFlow(false)
    val studiedReturnAvailable: StateFlow<Boolean> = _studiedReturnAvailable.asStateFlow()

    // Mirrors _highlightsSourceVerse above, for Studied.
    private val _studiedSourceVerse = MutableStateFlow<ReaderScrollAnchor?>(null)

    private fun captureReaderSourceVerseIfNeeded(existing: MutableStateFlow<ReaderScrollAnchor?>) {
        finishReaderRestore()
        if (existing.value != null) return
        val anchor = _readerAnchor.value
        // Beside its list (two pages) the Reader is still on screen, wherever it's been moved to since.
        val sourceVerseNumber = if (twoPages && readerOnScreen()) liveTopVerse ?: 1 else anchor?.takeIf {
            it.book == _currentBook.value && it.chapter == _currentChapter.value
        }?.verse ?: 1
        existing.value = ReaderScrollAnchor(_currentBook.value, _currentChapter.value, sourceVerseNumber)
    }

    // A "Return" from a detour in the Reader that's still waiting to put the
    // Reader back where it was (see leaveReaderThenRestore), and the timer
    // that will.
    private var readerRestore: (() -> Unit)? = null
    private var readerRestoreJob: Job? = null

    // Every detour's "Return" (banner button or system back): leaves the
    // Reader for [tab], and puts the Reader back where it was ([restore],
    // which also closes the detour) only once it's off screen. Done first,
    // as these used to, the chapter it goes back to flashed up while the
    // Reader was still fading out (tab changes are animated, see
    // MainActivity's AnimatedContent). Until [restore] runs the detour stays
    // open, so nothing saves the verse that was only glanced at as the
    // reading position; anything that changes tabs, moves the Reader, or
    // notes where it is in the meantime runs [restore] first.
    private fun leaveReaderThenRestore(tab: NavTab, restore: () -> Unit) {
        selectTab(tab)
        if (twoPages && tab.opensBeside) {
            // The list is beside the Reader, which isn't left.
            restore()
            return
        }
        readerRestore = restore
        readerRestoreJob = viewModelScope.launch {
            delay(TAB_CHANGE_MS)
            readerRestoreJob = null
            finishReaderRestore()
        }
    }

    // Puts the Reader back now if a Return is still waiting to.
    private fun finishReaderRestore() {
        val restore = readerRestore ?: return
        readerRestore = null
        readerRestoreJob?.cancel()
        readerRestoreJob = null
        restore()
    }

    // The Reader put back on the verse a list was opened from ([source]), as a Return goes back to that list:
    // in focus, for when it's next seen. Beside the list (two pages) it's seen all along: just where it was,
    // and the list done with that verse, the next one picked going back to wherever the Reader is by then.
    private fun putReaderBack(source: MutableStateFlow<ReaderScrollAnchor?>) {
        val from = source.value ?: return
        if (!twoPages) return jumpToVerse(from.book, from.chapter, from.verse)
        source.value = null
        setJumpTarget(from.verse, blur = false, pinToTop = true, offsetPx = if (from.verse == 1) CHAPTER_TOP_PX else 0)
        loadChapter(from.book, from.chapter)
    }

    // ---- Two pages side by side: a Tab sideways (see Room.WIDE) ----

    /**
     * Set by MainActivity on a Tab sideways. A list (see listOpen) then opens beside the chapter, not over it,
     * and stays there while its verses are looked up one after another, the Reader on screen with it. The
     * detours are the same as on a phone, so turning the Tab goes on from wherever it was.
     */
    var twoPages = false
        set(on) {
            if (field == on) return
            field = on
            // A list opened again over a verse picked from it is, beside that verse, the list it was picked from.
            if (on && _activeTab.value.opensBeside && listOpen(NavTab.READER, shownDetourNow()) == _activeTab.value) selectTab(NavTab.READER)
        }

    /** The list open now, if one is (see listOpen): beside the chapter, on two pages. */
    fun listOpenNow(): NavTab? = listOpen(_activeTab.value, shownDetourNow())

    // On two pages, whether the Reader is one of them: not under Settings, Verse Scroll and such.
    private fun readerOnScreen(): Boolean = _activeTab.value == NavTab.READER || _activeTab.value.opensBeside

    /**
     * The × on the list beside the chapter, and Back there with nothing picked from it: the list closed, and the
     * one it was opened from back in its place, if any. The chapter stays where it is. (Back with a verse picked
     * goes back to where the chapter was before, the list still there: see backFromDetour.)
     */
    fun closeListBeside() {
        finishReaderRestore()
        val list = listOpenNow() ?: return
        if (list == NavTab.CROSS_REFERENCES) {
            val origin = crossReferenceOrigin
            _detours.update { it.left(Detour.CROSS_REFERENCES) }
            endCrossReferenceSession()
            selectTab(origin)
            return
        }
        // Opened again over a verse picked from it before, that detour is still there to go back along.
        val openedAgain = _activeTab.value == list
        if (list == NavTab.SEARCH) {
            if (!openedAgain || !_searchReturnAvailable.value) endSearchDetour()
        } else if (!openedAgain || !_highlightsReturnAvailable.value) {
            val more = endDetour(Detour.HIGHLIGHTS, _highlightsReturnAvailable, _highlightsSourceVerse, highlightsDetoursBelow)
            if (!more) resetHighlightsPageWhenOffScreen()
        }
        selectTab(NavTab.READER)
    }

    /**
     * A page opened from the Reader's bar or menu, or the home screen widget. On two pages, a list that's there
     * already isn't opened over itself, and one with nothing picked from it gives way to another.
     */
    fun openPage(tab: NavTab) {
        if (tab != NavTab.READER) pauseForSomethingElse()
        if (tab == NavTab.SEARCH) _searchFocusAsked.value++
        if (twoPages && (tab == NavTab.READER || tab.opensBeside)) {
            _selectedVerse.value = null
            if (listOpenNow() == tab) return
            if (_activeTab.value.opensBeside) closeListBeside()
            if (listOpenNow() == tab) return
        }
        if (twoPages && tab == NavTab.SETTINGS) listUnderSettings = _activeTab.value.takeIf { it.opensBeside }
        if (tab == NavTab.VERSE_SCROLL) openVerseScroll() else selectTab(tab)
    }

    // The list Settings was opened over, beside the chapter.
    private var listUnderSettings: NavTab? = null

    /** Settings' back arrow, and Back there: to the Reader, with the list it had beside it. */
    fun leaveSettings() = selectTab(listUnderSettings ?: NavTab.READER)

    // Search opened to type in, its box to be focused: how many times, and how many of them it has been. On a
    // Tab its page also comes back beside the chapter and as the Tab's turned, where the keyboard isn't wanted.
    private val _searchFocusAsked = MutableStateFlow(0)
    val searchFocusAsked: StateFlow<Int> = _searchFocusAsked.asStateFlow()
    var searchFocusGiven = 0

    // ---- The detours' trail (backlog 65) ----

    // The detours taken, in order: which "Return to …" banner the Reader shows, and where its Back goes.
    private val _detours = MutableStateFlow(DetourTrail())

    // Search, Highlights, Studied and Verse Scroll have one list each, but more than one detour can be
    // made from it: a verse picked from it once it was opened again from a verse its banner is up on is a
    // detour of its own (see pickedFrom). The verses the ones before it go back to wait here, newest last,
    // each back with its banner once the one after it is over (see endDetour).
    private val searchDetoursBelow = ArrayList<ReaderScrollAnchor?>()
    private val highlightsDetoursBelow = ArrayList<ReaderScrollAnchor?>()
    private val studiedDetoursBelow = ArrayList<ReaderScrollAnchor?>()
    private val verseScrollDetoursBelow = ArrayList<ReaderScrollAnchor?>()
    // And the lists and notes of detours made from a verse another's banner is up on (see
    // CrossReferenceDetour and NoteDetour; word pages keep theirs in wordPagesBelow).
    private val crossReferenceDetoursBelow = ArrayList<CrossReferenceDetour>()
    private val noteDetoursBelow = ArrayList<NoteDetour>()

    private fun isUp(kind: Detour): Boolean = when (kind) {
        Detour.CROSS_REFERENCES -> _crossReferenceReturnAvailable.value
        Detour.SEARCH -> _searchReturnAvailable.value
        Detour.WORD -> _lexiconReturnTab.value != null
        Detour.NOTE -> _noteReturnItem.value != null
        Detour.HIGHLIGHTS -> _highlightsReturnAvailable.value
        Detour.STUDIED -> _studiedReturnAvailable.value
        Detour.VERSE_SCROLL -> _verseScrollReturnAvailable.value
    }

    // The newest detour with its banner up; one that somehow isn't on the trail goes by the old fixed order.
    private fun shownDetourNow(): Detour? = _detours.value.shown(::isUp) ?: Detour.entries.firstOrNull(::isUp)

    /** The detour whose "Return to …" banner the Reader shows, and that its Back goes back from; null for none. */
    val shownDetour: StateFlow<Detour?> by lazy {
        combine(
            listOf<Flow<Any?>>(
                _detours, _crossReferenceReturnAvailable, _searchReturnAvailable, _lexiconReturnTab, _noteReturnItem,
                _highlightsReturnAvailable, _studiedReturnAvailable, _verseScrollReturnAvailable
            )
        ) { shownDetourNow() }.stateIn(viewModelScope, SharingStarted.Eagerly, shownDetourNow())
    }

    /**
     * The phone's Back in the Reader while a "Return to …" banner shows: to that detour's list, as the
     * banner's Return goes (backlog 65). Back on the list goes on to the verse it was opened from, where
     * the detour before it shows its banner, and so on back to where the reading started.
     */
    fun backFromDetour() {
        when (shownDetourNow()) {
            Detour.CROSS_REFERENCES -> returnToCrossReferences()
            Detour.SEARCH -> returnToSearchResults()
            Detour.WORD -> returnToLexicon()
            Detour.NOTE -> returnToNote()
            Detour.HIGHLIGHTS -> returnToHighlightedVerses()
            Detour.STUDIED -> returnToStudied()
            Detour.VERSE_SCROLL -> returnToVerseScroll()
            null -> Unit
        }
    }

    /**
     * "Cancel" (✕) on any "Return to …" banner: the whole trail dropped, every detour on it over, and the
     * Reader left where it is — no banner comes back, and Back has nothing to go back along. A search's
     * results and the cross references' lists on it go too, as their Cancel always did: the next search
     * starts from an empty box.
     */
    fun dismissDetours() {
        if (_searchReturnAvailable.value || searchDetoursBelow.isNotEmpty()) endSearchSession()
        crossReferenceSessionEndJob?.cancel()
        crossReferenceSessionEndJob = null
        crossReferenceDetoursBelow.clear()
        // (On two pages, not the list open beside the chapter now: the banner cancelled is another detour's.)
        if (!twoPages || _activeTab.value != NavTab.CROSS_REFERENCES) endCrossReferenceSession()
        // The word page a "Return to … word" went back to; any under it go with the rest.
        selectGreekWord(null)
        selectHebrewWord(null)
        clearStaleReaderDetours(clearFocus = false)
    }

    // A verse picked from [kind]'s list, [up] its banner and [source] the verse its way back ends on. With
    // its banner up, the list was opened again from the verse that banner shows on (the Reader's menu),
    // not gone back to by the banner's Return, which takes it down: this is a detour of its own, from
    // that verse, and the one before it waits in [below].
    private fun pickedFrom(
        kind: Detour,
        up: MutableStateFlow<Boolean>,
        source: MutableStateFlow<ReaderScrollAnchor?>,
        below: MutableList<ReaderScrollAnchor?>
    ) {
        finishReaderRestore()
        // One after another from the list beside the Reader (two pages) is still the one detour.
        val again = up.value && !(twoPages && _activeTab.value == NavTab.READER && shownDetourNow() == kind)
        if (again) {
            below += source.value
            source.value = null
        }
        captureReaderSourceVerseIfNeeded(source)
        up.value = true
        _detours.update { if (again) it.began(kind) else it.picked(kind) }
    }

    // [kind]'s newest detour over: the one before it, if [below] has one, back with its banner up.
    // False when there's none, and nothing is left of [kind]'s detours.
    private fun endDetour(
        kind: Detour,
        up: MutableStateFlow<Boolean>,
        source: MutableStateFlow<ReaderScrollAnchor?>,
        below: MutableList<ReaderScrollAnchor?>
    ): Boolean {
        _detours.update { it.left(kind) }
        if (below.isEmpty()) {
            up.value = false
            source.value = null
            return false
        }
        source.value = below.removeAt(below.lastIndex)
        up.value = true
        return true
    }

    fun markStudiedNavigation() {
        pickedFrom(Detour.STUDIED, _studiedReturnAvailable, _studiedSourceVerse, studiedDetoursBelow)
    }

    // Restores currentBook/currentChapter to wherever Studied's detour
    // actually started (once the Reader is off screen, see
    // leaveReaderThenRestore, with the detour kept open until then) — not
    // just cosmetic: leaving them pointed at whatever verse the detour
    // jumped to in Reader meant isDetourActive() went false the instant
    // this ran (studiedReturnAvailable is what it was gating on), so closing
    // the app right after tapping Return persisted *that* verse's chapter
    // as the resume position instead of the chapter genuinely being read.
    // Doesn't consume
    // _studiedSourceVerse — backToStudiedSourceVerse still needs it for a
    // full exit from Studied later.
    fun returnToStudied() {
        leaveReaderThenRestore(NavTab.STUDIED) {
            _studiedReturnAvailable.value = false
            _studiedSourceVerse.value?.let { jumpToVerse(it.book, it.chapter, it.verse) }
        }
    }

    // System back / Studied's own back arrow when fully exiting the tab
    // (not the banner's Return button, which still goes to Studied — see
    // returnToStudied) — restores wherever Reader actually was before this
    // detour, same as backToSearchSourceVerse/backToHighlightsSourceVerse,
    // where the detour before it, if any, shows its banner. Opened again
    // from the Reader's menu, with the banner still up (its Return takes it
    // down): back to the verse it was opened from, as it was.
    fun backToStudiedSourceVerse() {
        finishReaderRestore()
        if (_studiedReturnAvailable.value) return
        val source = _studiedSourceVerse.value
        endDetour(Detour.STUDIED, _studiedReturnAvailable, _studiedSourceVerse, studiedDetoursBelow)
        if (source != null) {
            jumpToVerse(source.book, source.chapter, source.verse)
            _isBlurModeEnabled.value = false
        }
    }

    // StudiedScreen's own book/chapter drill-down + book-list scroll
    // position — same reasoning as notesScrollIndex/Offset: the screen is
    // fully disposed on a tab switch, so without this, leaving mid-browse
    // and coming back always reset to the top-level dashboard instead of
    // wherever you'd drilled into.
    private val _studiedSelectedBook = MutableStateFlow<String?>(null)
    val studiedSelectedBook: StateFlow<String?> = _studiedSelectedBook.asStateFlow()

    private val _studiedSelectedChapter = MutableStateFlow<Int?>(null)
    val studiedSelectedChapter: StateFlow<Int?> = _studiedSelectedChapter.asStateFlow()

    private val _studiedBookListScrollIndex = MutableStateFlow(0)
    val studiedBookListScrollIndex: StateFlow<Int> = _studiedBookListScrollIndex.asStateFlow()

    private val _studiedBookListScrollOffset = MutableStateFlow(0)
    val studiedBookListScrollOffset: StateFlow<Int> = _studiedBookListScrollOffset.asStateFlow()

    fun saveStudiedScreenState(book: String?, chapter: Int?, scrollIndex: Int, scrollOffset: Int) {
        _studiedSelectedBook.value = book
        _studiedSelectedChapter.value = chapter
        _studiedBookListScrollIndex.value = scrollIndex
        _studiedBookListScrollOffset.value = scrollOffset
    }

    // Used by HighlightedVersesScreen when the user taps a result: jump the
    // Reader to that verse and switch back to it, same as tapping a Studied
    // or Search result does.
    fun openHighlightedVerse(item: HighlightedVerseItem) {
        pickedFrom(Detour.HIGHLIGHTS, _highlightsReturnAvailable, _highlightsSourceVerse, highlightsDetoursBelow)
        jumpToVerse(item.book, item.chapter, item.verse)
        // Same reasoning as navigateToCrossReference — you tapped this to
        // read the verse, blur mode would hide the very thing you came for.
        _isBlurModeEnabled.value = false
        selectTab(NavTab.READER)
    }

    // System back / HighlightedVersesScreen's own close button when fully
    // exiting the tab (not the banner's Return button, which still goes to
    // Highlights — see returnToHighlightedVerses) — restores wherever
    // Reader actually was before this detour, same as
    // backToSearchSourceVerse/backToStudiedSourceVerse — and both of those
    // ways, as there, when opened again from the Reader's menu with the
    // banner up, or with a detour before it.
    fun backToHighlightsSourceVerse() {
        finishReaderRestore()
        if (_highlightsReturnAvailable.value) return
        val source = _highlightsSourceVerse.value
        val more = endDetour(Detour.HIGHLIGHTS, _highlightsReturnAvailable, _highlightsSourceVerse, highlightsDetoursBelow)
        if (source != null) {
            jumpToVerse(source.book, source.chapter, source.verse)
            _isBlurModeEnabled.value = false
        }
        // Its filters stay for the Return of the detour before, while there's one.
        if (!more) resetHighlightsPageWhenOffScreen()
    }

    // See returnToStudied's doc for why this restores currentBook/
    // currentChapter — same isDetourActive()/persisted-resume-
    // position bug, same fix. Doesn't consume _highlightsSourceVerse —
    // backToHighlightsSourceVerse still needs it for a full exit later.
    fun returnToHighlightedVerses() {
        leaveReaderThenRestore(NavTab.HIGHLIGHTS) {
            _highlightsReturnAvailable.value = false
            putReaderBack(_highlightsSourceVerse)
        }
    }

    // ---- Reading aloud ----

    // The phone's own voice reading the Reader's chapter or Verse Scroll's cards: one reader for the whole
    // app, kept going with the screen off by its service (see audio/ReadAloudService).
    val readAloud: ReadAloud = ReadAloudHub.get(application)
    val readAloudSettings: ReadAloudSettings = ReadAloudHub.settings(application)
    val readAloudState: StateFlow<ReadAloudState> = readAloud.state

    /**
     * The Reader's chapter, read aloud from [fromVerse] to the chapter's end, or on past it as Read until
     * says: a reading started (from the menu, a verse's sheet, the bar's Read here or Next chapter). In
     * Telugu or both, the Reader's Telugu lines come on with it (see teluguForReading).
     */
    fun readChapterAloud(book: String, chapter: Int, fromVerse: Int) {
        startChapterReading(book, chapter, fromVerse)
        if (readAloud.state.value.active && readAloudSettings.language != ReadLanguage.ENGLISH) {
            teluguForReadingVerse = fromVerse
            _teluguForReading.value++
        }
    }

    private fun startChapterReading(book: String, chapter: Int, fromVerse: Int) {
        offerUndo(null)
        offerNextChapter(null)
        lateinit var reading: ChapterReading
        reading = ChapterReading(
            book, chapter, fromVerse,
            until = { readAloudSettings.readUntil },
            chapterAfter = ::chapterAfter,
            // Read to its chapter's end, Next chapter is offered (read on to a book's end, or the Bible's, not).
            onEnd = { finished ->
                if (finished && readAloudSettings.readUntil == ReadUntil.CHAPTER) offerNextChapter(reading.book to reading.chapter)
            }
        ) { b, c ->
            val verses = repository.getChapterVerses(b, c, includeTelugu = true)
            // The bundled Telugu text for any verse the database doesn't have it for yet.
            val telugu = if (verses.any { it.teluguText.isNullOrBlank() }) repository.getTeluguChapterVerses(b, c) else emptyMap()
            val toRead = verses.map { v -> VerseToRead(v.book, v.chapter, v.number, v.text, v.teluguText?.takeIf { it.isNotBlank() } ?: telugu[v.number]) }
            // A group printed together: its English verses, then its Telugu once.
            if (_teluguTogether.value) withPrintedTogether(toRead, repository.printedTogether(b, c)) else toRead
        }
        readAloud.start(reading)
    }

    /**
     * Whether the Reader is following its reading: the verse being read kept in view and the page not
     * looked around, as the Reader last showed it (ReaderScreen keeps it up to date). While it is, the
     * reading going on from the chapter the Reader's on turns the Reader with it, seen or not, so with the
     * screen off or another page open it's on the chapter being read when it's next seen (backlog 50).
     */
    var readerFollowsReading = true

    /** The chapter the reading went on from while the Reader, on it, was looked around: Follow turns to the reading. */
    var readingLeftFrom: Pair<String, Int>? = null
        private set

    // The Reader's reading going into another chapter (on by itself, the earbuds, previous at a chapter's
    // first verse): the Reader goes with it while it's followed; looked around, it stays where it is.
    init {
        viewModelScope.launch {
            var last: Pair<String, Int>? = null
            readAloud.state.collect { state ->
                val now = state.verse?.takeIf { state.active && state.place == ReadingPlace.READER }?.let { it.book to it.chapter }
                val before = last
                last = now
                if (now == before) return@collect
                readingLeftFrom = null
                if (now == null || before == null || before != _currentBook.value to _currentChapter.value) return@collect
                if (readerFollowsReading) turnToReading() else readingLeftFrom = before
            }
        }
    }

    /** The Reader to the chapter its reading is in, as if it had been followed there. */
    fun turnToReading() {
        val verse = readAloud.state.value.verse?.takeIf { readAloud.state.value.place == ReadingPlace.READER } ?: return
        readingLeftFrom = null
        clearVerseFocus()
        loadChapter(verse.book, verse.chapter)
        // Seen or not, the place to come back to is the verse being read.
        liveTopVerse = verse.verse
        if (isPositionSettled()) savePositionToDisk(durable = false)
    }

    /** A sleep timer for the reading going on: it stops in [minutes] (see ReadAloud.sleepIn). */
    fun sleepIn(minutes: Int) = readAloud.sleepIn(minutes)

    /** A sleep timer that stops the Reader's reading at the end of the chapter it's in. */
    fun sleepAtChapterEnd() = readAloud.sleepAtChapterEnd()

    fun cancelSleep() = readAloud.cancelSleep()

    /**
     * A tap on a verse while the Reader's reading plays: read from that verse at once, in the same reading
     * when it's the chapter being read, else that chapter from it. The verse it was on is offered back
     * for a few seconds (readingMovedFrom).
     */
    fun readFromTap(book: String, chapter: Int, verse: Int) {
        val was = readAloud.state.value.verse
        moveReading(book, chapter, verse)
        // (Not in the Telugu app: the verse it was on is there on the page to tap, or was scrolled off on purpose.)
        if (!Edition.TELUGU_ONLY) offerUndo(was?.takeUnless { it.book == book && it.chapter == chapter && it.verse == verse })
    }

    /** The bar's Undo: back to the verse the reading was on before a tap moved it. */
    fun undoReadingMove() {
        val back = _readingMovedFrom.value ?: return
        offerUndo(null)
        moveReading(back.book, back.chapter, back.verse)
    }

    private fun moveReading(book: String, chapter: Int, verse: Int) {
        val reading = readAloud.session as? ChapterReading
        if (reading != null && reading.book == book && reading.chapter == chapter) {
            readAloud.moveTo(book, chapter, verse)
        } else {
            startChapterReading(book, chapter, verse)
        }
    }

    // After a tap moved the reading: the verse it was on, for the bar's Undo, for a few seconds.
    private val _readingMovedFrom = MutableStateFlow<VerseToRead?>(null)
    val readingMovedFrom: StateFlow<VerseToRead?> = _readingMovedFrom.asStateFlow()
    private var undoOffer: Job? = null

    private fun offerUndo(verse: VerseToRead?) {
        undoOffer?.cancel()
        _readingMovedFrom.value = verse
        if (verse != null) undoOffer = viewModelScope.launch {
            delay(UNDO_OFFER_MS)
            _readingMovedFrom.value = null
        }
    }

    // A Reader reading come to its chapter's end: that chapter, for a few seconds, for the bar's Next chapter.
    private val _chapterReadThrough = MutableStateFlow<Pair<String, Int>?>(null)
    val chapterReadThrough: StateFlow<Pair<String, Int>?> = _chapterReadThrough.asStateFlow()
    private var nextChapterOffer: Job? = null

    private fun offerNextChapter(chapter: Pair<String, Int>?) {
        nextChapterOffer?.cancel()
        _chapterReadThrough.value = chapter
        if (chapter != null) nextChapterOffer = viewModelScope.launch {
            delay(NEXT_CHAPTER_OFFER_MS)
            _chapterReadThrough.value = null
        }
    }

    /** The bar's Next chapter, once a chapter's been read to its end: the chapter after it, opened and read from its start. */
    fun readNextChapter() {
        val (book, chapter) = _chapterReadThrough.value ?: return
        offerNextChapter(null)
        val (nextBook, nextChapter) = chapterAfter(book, chapter) ?: return
        clearVerseFocus()
        loadChapter(nextBook, nextChapter)
        readChapterAloud(nextBook, nextChapter, 1)
    }

    /**
     * Goes up each time the Reader's Telugu lines should come on for its reading: one started in Telugu
     * or both, or switched to either while it reads. The Reader turns them on if they're off, keeping the
     * verse being read where it is on screen, and notes it in teluguForReadingDone. Turned off by hand
     * during a reading, they stay off until the next one starts (a tap that moves the reading isn't one).
     */
    private val _teluguForReading = MutableStateFlow(0)
    val teluguForReading: StateFlow<Int> = _teluguForReading.asStateFlow()
    var teluguForReadingDone = 0

    /** The verse kept where it is as the Telugu lines come on: the one the reading starts from, or the one it's on. */
    var teluguForReadingVerse: Int? = null
        private set

    /** The reading's notification, tapped: the Reader at the verse being read (a Verse Scroll reading's, the app as it was). */
    fun openReadingFromNotification() {
        val now = readAloud.state.value
        val verse = now.verse?.takeIf { now.place == ReadingPlace.READER } ?: return
        selectTab(NavTab.READER)
        jumpToVerse(verse.book, verse.chapter, verse.verse, focusVerse = false)
    }

    fun pauseReading() = readAloud.pause()

    /**
     * In the Telugu app, while the Reader's chapter is read aloud, whatever's done but with the reading's own buttons
     * pauses it: a verse held open or gone to (tapped, it's read from: see readFromTap), the page scrolled off the
     * verse being read (see ReaderScreen), another page opened. It goes on when it's played again, and the page goes
     * back to its verse. (In My Bible it reads on, and offers the way back to it.)
     */
    fun pauseForSomethingElse() {
        val now = readAloud.state.value
        if (Edition.TELUGU_ONLY && now.place == ReadingPlace.READER && now.status == ReadAloudState.Status.PLAYING) readAloud.pause()
    }

    // And with another chapter gone to, its reading is over: Listen reads the chapter that's on the page. (Going on into
    // the next by itself, the reading is in it already as the Reader turns to it.)
    private fun endReadingOfAnotherChapter(book: String, chapter: Int) {
        if (!Edition.TELUGU_ONLY) return
        val reading = readAloud.session as? ChapterReading
        // (It can be in the next chapter while the last verse of this one is still being said.)
        val said = readAloud.state.value.verse
        val inIt = reading != null && (reading.book == book && reading.chapter == chapter || said?.book == book && said.chapter == chapter)
        if (reading != null && !inIt) readAloud.stop()
        // (And the chapter after the one read through isn't offered over another.)
        if (_chapterReadThrough.value?.equals(book to chapter) == false) offerNextChapter(null)
    }

    /**
     * A Greek or Hebrew word's speaker: says what its sounds-like spelling [soundsLike] shows
     * (ah-GAH-pay), in the English voice. False when there's no English voice.
     */
    fun sayPronunciation(soundsLike: String): Boolean? = readAloud.sayWord(Pronunciation.spoken(soundsLike))

    /** Whether there's an English voice to say a word with: null while its speech engine is starting. */
    fun hasPronunciationVoice(): Boolean? = readAloud.englishReady()

    fun resumeReading() = readAloud.resume()

    fun stopReading() = readAloud.stop()

    /** The reading bar's previous: the verse again, or (early in it) the one before. */
    fun readPreviousVerse() = readAloud.skipToPrevious()

    fun readNextVerse() = readAloud.skipToNext()

    /** The reading bar's previous, held: the chapter from its first verse. */
    fun readFromChapterStart() = readAloud.skipToStart()

    /**
     * The language button (Verse Scroll's top bar, the Reader's reading bar): English, Telugu, Both, round
     * again, leaving out Telugu and Both without a Telugu voice or recording. Being read, the verse starts
     * again in the new language at once. False when there's no other language to go to.
     */
    fun nextReadLanguage(): Boolean {
        val now = readAloudSettings.language
        val next = now.next(telugu = readAloud.canReadTelugu())
        if (next == now) return false
        readAloudSettings.updateLanguage(next)
        if (readAloud.state.value.active) readAloud.restartVerse()
        return true
    }

    override fun onCleared() {
        // Verse Scroll's reading needs its feed, which goes with this; the Reader's chapter can read on.
        if (readAloud.state.value.place == ReadingPlace.VERSE_SCROLL) readAloud.stop()
        super.onCleared()
    }

    // ---- Verse Scroll ----

    // The feed, its settings and today's count — kept here rather than in
    // the screen so a trip to the Reader ("Read") and back lands on the
    // same card.
    val verseScroll = VerseScrollController(application, repository, viewModelScope, readAloud)

    // The reading's language changed to Telugu or both while it reads: the Reader's Telugu lines, or
    // Verse Scroll's Telugu, come on with it.
    init {
        viewModelScope.launch {
            snapshotFlow { readAloudSettings.language }.drop(1).collect { language ->
                if (language == ReadLanguage.ENGLISH) return@collect
                when (readAloud.session?.place) {
                    ReadingPlace.READER -> {
                        teluguForReadingVerse = readAloud.state.value.verse?.verse
                        _teluguForReading.value++
                    }
                    ReadingPlace.VERSE_SCROLL -> verseScroll.showTeluguForReading()
                    null -> Unit
                }
            }
        }
    }

    // Same detour pattern as Highlights/Studied above: "Read" on a Verse
    // Scroll card opens that verse in the Reader with a "Return to Verse
    // Scroll" banner, and Reader's own position from before is restored on
    // the way back so a glance at a verse never becomes the saved place.
    private val _verseScrollReturnAvailable = MutableStateFlow(false)
    val verseScrollReturnAvailable: StateFlow<Boolean> = _verseScrollReturnAvailable.asStateFlow()

    private val _verseScrollSourceVerse = MutableStateFlow<ReaderScrollAnchor?>(null)

    // Where Verse Scroll's back goes: the Reader, or Search when it was opened with a search's results
    // or a topic's verses ("Scroll these"), which are still there underneath.
    private var verseScrollOrigin = NavTab.READER

    /** From the Reader's menu or the widget: Verse Scroll in its chosen mode. */
    fun openVerseScroll() {
        // On two pages, over the Reader and the list beside it.
        verseScrollOrigin = _activeTab.value.takeIf { twoPages && it.opensBeside } ?: NavTab.READER
        verseScroll.useSavedSource()
        selectTab(NavTab.VERSE_SCROLL)
    }

    /**
     * "Scroll these" on Search's results or a Nave's topic: Verse Scroll through just those verses,
     * shuffled. [title] names them ("“love”", "Faith"); [from] says where they came from; [matched],
     * for a search's, what found each verse (by VerseRef.key), to show on its card and filter by,
     * and [only] the words picked on Search, still picked there.
     */
    fun scrollVerses(
        title: String,
        from: String,
        refs: List<VerseRef>,
        matched: Map<String, List<MatchedWord>> = emptyMap(),
        only: Set<MatchedWord> = emptySet()
    ) {
        if (refs.isEmpty()) return
        // (On two pages, the Reader with a result looked up in it, and the results beside it.)
        verseScrollOrigin = if (twoPages) _activeTab.value else NavTab.SEARCH
        verseScroll.showFound(title, from, refs, matched, only)
        selectTab(NavTab.VERSE_SCROLL)
    }

    // Left for good, its detour is over (the Reader already back where it was, see returnToVerseScroll),
    // and the one before it, if from Verse Scroll too, shows its banner again. Opened again from the
    // Reader's menu with the banner still up, it's left as it was.
    fun closeVerseScroll() {
        finishReaderRestore()
        val origin = verseScrollOrigin
        verseScrollOrigin = NavTab.READER
        if (!_verseScrollReturnAvailable.value) {
            endDetour(Detour.VERSE_SCROLL, _verseScrollReturnAvailable, _verseScrollSourceVerse, verseScrollDetoursBelow)
        }
        selectTab(origin)
    }

    fun readFromVerseScroll(book: String, chapter: Int, verse: Int) {
        pickedFrom(Detour.VERSE_SCROLL, _verseScrollReturnAvailable, _verseScrollSourceVerse, verseScrollDetoursBelow)
        jumpToVerse(book, chapter, verse)
        // Same reasoning as openHighlightedVerse — blur would hide the very verse you came to read.
        _isBlurModeEnabled.value = false
        selectTab(NavTab.READER)
    }

    // The banner's Return button and system back alike — unlike Search's
    // results list, there's nothing else to go back to.
    fun returnToVerseScroll() {
        leaveReaderThenRestore(NavTab.VERSE_SCROLL) {
            val source = _verseScrollSourceVerse.value
            _verseScrollSourceVerse.value = null
            _verseScrollReturnAvailable.value = false
            if (source != null) jumpToVerse(source.book, source.chapter, source.verse, focusVerse = false)
        }
    }

    // Undo for removing a highlight in Verse Scroll — restores the exact
    // items (every color it had), quick-note links included.
    fun restoreHighlights(items: List<HighlightItem>) {
        viewModelScope.launch { repository.restoreHighlights(items) }
    }

    // Interactive UI overlays & actions
    private val _selectedVerse = MutableStateFlow<Verse?>(null)
    val selectedVerse: StateFlow<Verse?> = _selectedVerse.asStateFlow()

    private val _selectedGreekWord = MutableStateFlow<GreekWord?>(null)
    val selectedGreekWord: StateFlow<GreekWord?> = _selectedGreekWord.asStateFlow()

    private val _selectedHebrewWord = MutableStateFlow<HebrewWord?>(null)
    val selectedHebrewWord: StateFlow<HebrewWord?> = _selectedHebrewWord.asStateFlow()

    // Greek Lexicon (TBESG) Lookup state — GreekWordScreen's inline gloss
    // comes straight off selectedGreekWord above; this is the fuller entry
    // fetched lazily once the page opens, mirroring Capacitor's
    // openGreekWordSheet() (the page here, its bottom sheet there).
    private val _lexiconResult = MutableStateFlow<LexiconLookupResult?>(null)
    val lexiconResult: StateFlow<LexiconLookupResult?> = _lexiconResult.asStateFlow()

    private val _isLoadingLexicon = MutableStateFlow(false)
    val isLoadingLexicon: StateFlow<Boolean> = _isLoadingLexicon.asStateFlow()

    private var lexiconLookupJob: Job? = null

    // Hebrew lexicon lookup state — separate StateFlows from the Greek ones
    // above (not shared) so opening a Hebrew word sheet can't flash stale
    // Greek lexicon content, and vice versa, if one sheet opens right after
    // the other closes.
    private val _hebrewLexiconResult = MutableStateFlow<LexiconLookupResult?>(null)
    val hebrewLexiconResult: StateFlow<LexiconLookupResult?> = _hebrewLexiconResult.asStateFlow()

    private val _isLoadingHebrewLexicon = MutableStateFlow(false)
    val isLoadingHebrewLexicon: StateFlow<Boolean> = _isLoadingHebrewLexicon.asStateFlow()

    private var hebrewLexiconLookupJob: Job? = null

    // The word pages under the open one, the last the one just below it (see WordPage).
    private val wordPagesBelow = ArrayList<WordPage>()

    // Scroll position within GreekWordScreen/HebrewWordScreen's definition
    // text, saved/restored across the trip to Reader and back the same way
    // Search/CrossReferenceScreen do (see _searchScrollIndex etc. below) —
    // a single Int since the page is one continuously-scrolling Column, not
    // a LazyColumn of discrete items.
    private val _greekWordScrollPosition = MutableStateFlow(0)
    val greekWordScrollPosition: StateFlow<Int> = _greekWordScrollPosition.asStateFlow()

    private val _hebrewWordScrollPosition = MutableStateFlow(0)
    val hebrewWordScrollPosition: StateFlow<Int> = _hebrewWordScrollPosition.asStateFlow()

    fun saveGreekWordScrollPosition(position: Int) {
        _greekWordScrollPosition.value = position
    }

    fun saveHebrewWordScrollPosition(position: Int) {
        _hebrewWordScrollPosition.value = position
    }

    // Cross References page (see CrossReferenceScreen) — same
    // persisted-list-and-scroll-position pattern as Search (see
    // _searchOutcome / _searchScrollIndex below): the list and source verse
    // survive navigating to the Reader to follow a reference, so "return to
    // cross references" lands back on the same list instead of a fresh
    // lookup.
    private val _crossReferenceList = MutableStateFlow<List<CrossReferenceItem>?>(null)
    val crossReferenceList: StateFlow<List<CrossReferenceItem>?> = _crossReferenceList.asStateFlow()

    // The verse the currently-open cross-reference list was opened *from*.
    // Tracked separately from _selectedVerse since opening xrefs via the
    // dagger marker never selects the verse. Shown as the "base verse" at
    // the top of CrossReferenceScreen.
    private val _crossReferenceSourceVerse = MutableStateFlow<Verse?>(null)
    val crossReferenceSourceVerse: StateFlow<Verse?> = _crossReferenceSourceVerse.asStateFlow()

    private val _crossReferenceScrollIndex = MutableStateFlow(0)
    val crossReferenceScrollIndex: StateFlow<Int> = _crossReferenceScrollIndex.asStateFlow()

    private val _crossReferenceScrollOffset = MutableStateFlow(0)
    val crossReferenceScrollOffset: StateFlow<Int> = _crossReferenceScrollOffset.asStateFlow()

    fun saveCrossReferenceScrollPosition(index: Int, offset: Int) {
        _crossReferenceScrollIndex.value = index
        _crossReferenceScrollOffset.value = offset
    }

    // Whether a "return to cross references" banner should be showing in
    // the Reader — set when a cross-reference result is tapped, cleared
    // when the user either returns via the banner or dismisses it. Same
    // pattern as _searchReturnAvailable below.
    private val _crossReferenceReturnAvailable = MutableStateFlow(false)
    val crossReferenceReturnAvailable: StateFlow<Boolean> = _crossReferenceReturnAvailable.asStateFlow()

    // "targetBook:targetChapter:targetVerse" key of the last reference
    // tapped — same idea and lifecycle as _searchLastTappedKey above, for
    // CrossReferenceScreen's list instead of Search's.
    private val _crossReferenceLastTappedKey = MutableStateFlow<String?>(null)
    val crossReferenceLastTappedKey: StateFlow<String?> = _crossReferenceLastTappedKey.asStateFlow()

    fun clearCrossReferenceLastTapped() {
        _crossReferenceLastTappedKey.value = null
    }

    // Verse-mention preview sheet — opened by tapping a linkified reference
    // inside note text (see data/VerseMentionLinkifier.kt) or a clickable
    // Scripture citation inside a Greek/Hebrew lexicon definition (see
    // ui/components/LexiconDefinitionView.kt). Matches Capacitor's
    // openVerseTextSheet/closeVerseTextSheet: shows the reference + verse
    // text without leaving the note/lexicon page; "Open in Reader" is an
    // explicit separate action.
    //
    // lexiconOriginTab is non-null only for the lexicon-reference case — it
    // records which of NavTab.GREEK_WORD/HEBREW_WORD to return to (see
    // _lexiconReturnTab below) once "Open in Reader" is tapped.
    //
    // noteReturnItem is non-null only when the mention was tapped inside
    // NoteReaderScreen (see _noteReturnItem below) — the note to reopen
    // once "Open in Reader" is tapped. Null for the note-editor origin too
    // (a mention tapped mid-edit): reopening the editor there would reseed
    // its local draft state from the saved note, discarding any unsaved
    // edits, so that case keeps the old behavior (closes the editor, no
    // return banner) until that's handled properly.
    data class VerseMentionPreview(
        val book: String,
        val chapter: Int,
        val verse: Int,
        val text: String?,
        val lexiconOriginTab: NavTab? = null,
        val noteReturnItem: NoteItem? = null,
        // The last verse, for a passage ("John 15:1–8"); its text with each verse's number.
        val toVerse: Int = verse,
        // Opened from the note being written: it can be put in it as a quote ([quote], the words alone).
        val quotable: Boolean = false,
        val quote: String? = null
    ) {
        val label: String get() = RefRange(book, chapter, verse, toVerse).label
    }

    private val _verseMentionPreview = MutableStateFlow<VerseMentionPreview?>(null)
    val verseMentionPreview: StateFlow<VerseMentionPreview?> = _verseMentionPreview.asStateFlow()

    fun openVerseMentionPreview(
        book: String,
        chapter: Int,
        verse: Int,
        lexiconOriginTab: NavTab? = null,
        noteReturnItem: NoteItem? = null,
        toVerse: Int = verse,
        quotable: Boolean = false
    ) {
        val last = maxOf(verse, toVerse)
        _verseMentionPreview.value = VerseMentionPreview(book, chapter, verse, null, lexiconOriginTab, noteReturnItem, last, quotable)
        viewModelScope.launch {
            // A whole chapter (verse 0): each of its verses.
            val texts = repository.getVerseRange(book, chapter, maxOf(verse, 1), if (verse == 0) Int.MAX_VALUE else last)
                .map { it.number to it.text }
            val text = when {
                texts.isEmpty() -> null
                verse > 0 && last == verse -> texts.first().second
                // A passage: each verse with its number, as the Reader shows them.
                else -> texts.joinToString(" ") { (v, t) -> superscriptNumber(v) + "\u2009" + t }
            }
            // bail if the sheet moved on to a different reference while
            // this was loading, or was dismissed — same guard as
            // Capacitor's guard against a stale ref completing after the
            // sheet has already moved on or been dismissed.
            val current = _verseMentionPreview.value
            if (current != null && current.book == book && current.chapter == chapter && current.verse == verse && current.toVerse == last) {
                _verseMentionPreview.value = current.copy(
                    text = text ?: "This verse's text isn't available offline right now.",
                    quote = texts.takeIf { it.isNotEmpty() }?.joinToString(" ") { it.second }
                )
            }
        }
    }

    private fun superscriptNumber(n: Int): String = n.toString().map { "\u2070\u00b9\u00b2\u00b3\u2074\u2075\u2076\u2077\u2078\u2079"[it - '0'] }.joinToString("")

    /** "Insert in note" on a verse's preview: its words put in the note being written, as a quote with the reference after. */
    fun insertPreviewInNote() {
        val preview = _verseMentionPreview.value ?: return
        val words = preview.quote ?: return
        _noteDraft.value?.body?.insertQuote("\u201c$words\u201d \u2014 ${preview.label}")
        _verseMentionPreview.value = null
    }

    fun closeVerseMentionPreview() {
        _verseMentionPreview.value = null
    }

    // Which lexicon tab (if any) a "return to lexicon" banner in the
    // Reader should jump back to — set when a reference tapped inside a
    // Greek/Hebrew lexicon definition is opened in the Reader. Mirrors
    // _crossReferenceReturnAvailable's pattern, but needs to remember
    // *which* of the two lexicon tabs to return to (GREEK_WORD vs
    // HEBREW_WORD), unlike cross-references which only ever return to one
    // place.
    private val _lexiconReturnTab = MutableStateFlow<NavTab?>(null)
    val lexiconReturnTab: StateFlow<NavTab?> = _lexiconReturnTab.asStateFlow()

    fun setLexiconReturnTab(tab: NavTab) {
        // A Return to the page still putting the Reader back would take this banner down as it did.
        finishReaderRestore()
        _lexiconReturnTab.value = tab
        _detours.update { it.picked(Detour.WORD) }
    }

    // See returnToStudied's doc for why this restores currentBook/
    // currentChapter — same isDetourActive()/persisted-resume-
    // position bug (confirmed via the "Open in Reader from a lexicon
    // citation" investigation's on-device logging: closing the app right
    // after tapping Return persisted the *cited* chapter as the resume
    // position instead of wherever the lexicon lookup actually started).
    // Doesn't consume _lexiconBaseVerse — closeGreekWordPage/
    // closeHebrewWordPage's jumpToLexiconBaseVerse still needs it for a
    // full exit from the lexicon page later.
    fun returnToLexicon() {
        val tab = _lexiconReturnTab.value ?: return
        leaveReaderThenRestore(tab) {
            _lexiconReturnTab.value = null
            _lexiconBaseVerse.value?.let { jumpToVerse(it.book, it.chapter, it.number) }
        }
    }

    // Which note (if any) a "return to note" banner in the Reader should
    // reopen — set when a verse mention tapped inside NoteReaderScreen is
    // opened in the Reader. Same pattern as _lexiconReturnTab, but unlike
    // cross-references/lexicon there's no "verse reading started from" to
    // distinguish a system-back destination from a button destination —
    // you were reading a note, not a Bible verse, so both the banner's
    // Return button and system back do the same thing here: reopen that
    // note (see MainActivity's back-handling comment).
    private val _noteReturnItem = MutableStateFlow<NoteItem?>(null)
    val noteReturnItem: StateFlow<NoteItem?> = _noteReturnItem.asStateFlow()

    // Where Reader actually was before the user ever went to the Notes tab
    // — separate from _noteReturnItem above, which only tracks "which note
    // to reopen" one step at a time. A verse-mention jump can nest several
    // notes deep (note A's mention -> Reader -> back to note A -> back to
    // notes list), and each of those steps disposes/remounts Reader — which
    // would clobber a shared anchor like readerAnchor — so this is captured
    // once (guarded, see captureReaderSourceVerseIfNeeded) the first time a
    // note-mention jump happens, and only consumed when the Notes tab is
    // exited entirely (see backToNotesSourceVerse), not by the individual
    // note-mention "return to note" steps in between.
    private val _notesSourceVerse = MutableStateFlow<ReaderScrollAnchor?>(null)

    // Where the note of "Return to note" was being read — over Notes, the Reader or Verse Scroll — which
    // is where its Return opens it again. Kept with the banner, as other notes can be read meanwhile.
    private var noteReturnOrigin = NavTab.NOTES

    // A note's verse opened from a verse another note's banner is up on: a detour of its own (backlog
    // 65). What the one before it goes back to waits here, newest last, until this one is over.
    private class NoteDetour(val note: NoteItem, val origin: NavTab, val source: ReaderScrollAnchor?)

    fun setNoteReturnItem(note: NoteItem) {
        // A Return to the note still putting the Reader back would take this banner down as it did.
        finishReaderRestore()
        val before = _noteReturnItem.value
        if (before != null) {
            noteDetoursBelow += NoteDetour(before, noteReturnOrigin, _notesSourceVerse.value)
            _notesSourceVerse.value = null
        }
        captureReaderSourceVerseIfNeeded(_notesSourceVerse)
        _noteReturnItem.value = note
        noteReturnOrigin = _noteReaderOriginTab.value
        _detours.update { if (before != null) it.began(Detour.NOTE) else it.picked(Detour.NOTE) }
    }

    // The newest note detour over: the one before it, if any, back with its banner up.
    private fun endNoteDetour() {
        _detours.update { it.left(Detour.NOTE) }
        val below = noteDetoursBelow.removeLastOrNull()
        _noteReturnItem.value = below?.note
        noteReturnOrigin = below?.origin ?: NavTab.NOTES
        _notesSourceVerse.value = below?.source
    }

    // Called when the Notes tab is exited entirely — its own back arrow, or
    // system back from the Notes list (not from within a note or its
    // "return to note" banner, which keep working as before). Restores
    // wherever Reader actually was before the user ever opened Notes, where
    // the detour before it, if any, shows its banner. Opened again from the
    // Reader's menu with a note's banner up (its Return takes it down):
    // back to that verse, as it was.
    fun backToNotesSourceVerse() {
        finishReaderRestore()
        if (_noteReturnItem.value != null) return
        val source = _notesSourceVerse.value
        endNoteDetour()
        if (source != null) {
            jumpToVerse(source.book, source.chapter, source.verse)
            _isBlurModeEnabled.value = false
        }
    }

    // See returnToStudied's doc for why this restores currentBook/
    // currentChapter — same isDetourActive()/persisted-resume-
    // position bug, same fix. Doesn't consume _notesSourceVerse —
    // backToNotesSourceVerse still needs it for a full exit from Notes
    // later (see its own doc for why a note-mention chain can nest several
    // steps deep before that happens).
    fun returnToNote() {
        val note = _noteReturnItem.value ?: return
        val originTab = noteReturnOrigin
        openNoteReader(note, originTab)
        leaveReaderThenRestore(originTab) {
            _noteReturnItem.value = null
            _notesSourceVerse.value?.let { jumpToVerse(it.book, it.chapter, it.verse) }
        }
    }

    private val _showBookPicker = MutableStateFlow(false)
    val showBookPicker: StateFlow<Boolean> = _showBookPicker.asStateFlow()

    private val _showNoteEditor = MutableStateFlow(false)
    val showNoteEditor: StateFlow<Boolean> = _showNoteEditor.asStateFlow()

    // The note being written (see NoteDraft): here rather than on its page, so turning the phone or
    // going to the Reader to add a verse keeps it, undo and all. Null while no note is being written.
    private val _noteDraft = MutableStateFlow<NoteDraft?>(null)
    val noteDraft: StateFlow<NoteDraft?> = _noteDraft.asStateFlow()

    private val _noteToRead = MutableStateFlow<NoteItem?>(null)
    val noteToRead: StateFlow<NoteItem?> = _noteToRead.asStateFlow()

    // Guided app tour — replaces the old static 4-slide AlertDialog with a
    // real walkthrough that switches through the actual tabs (see
    // ui/components/GuidedTourComponents.kt for the step content and
    // overlay UI). CHOOSING is the upfront "curated or everything" prompt;
    // starts there automatically on first launch, same trigger the old
    // showOnboarding used.
    private val _tourMode = MutableStateFlow(if (repository.isFirstLaunch()) TourMode.CHOOSING else TourMode.NONE)
    val tourMode: StateFlow<TourMode> = _tourMode.asStateFlow()

    private val _tourStepIndex = MutableStateFlow(0)
    val tourStepIndex: StateFlow<Int> = _tourStepIndex.asStateFlow()

    // Shown once, right after a CURATED tour ends, noting the full
    // walkthrough is still available later — not shown after FULL, and not
    // shown at all if the user skips out of the tour entirely (skipping
    // isn't "I want the short version," it's "not now").
    private val _tourJustFinishedCurated = MutableStateFlow(false)
    val tourJustFinishedCurated: StateFlow<Boolean> = _tourJustFinishedCurated.asStateFlow()

    /** Opens the upfront curated/everything choice — used by Settings'
     *  "Show app tour" button to relaunch the tour on demand. */
    fun startTour() {
        _tourMode.value = TourMode.CHOOSING
        _tourStepIndex.value = 0
    }

    fun chooseTourVariant(mode: TourMode) {
        _tourMode.value = mode
        _tourStepIndex.value = 0
    }

    fun setTourStepIndex(index: Int) {
        _tourStepIndex.value = index
    }

    /** Ends the tour, whatever mode it was in — used for both "finished
     *  the last step" and "tapped Skip"/dismissed the choice prompt. */
    fun finishTour() {
        val wasCurated = _tourMode.value == TourMode.CURATED
        _tourMode.value = TourMode.NONE
        repository.setFirstLaunchCompleted()
        if (wasCurated) _tourJustFinishedCurated.value = true
    }

    fun dismissTourCuratedEndNote() {
        _tourJustFinishedCurated.value = false
    }

    // Search state
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // The current search's result: the verses found (those with the words themselves first, then
    // the ones saying it in other words), what found each, and a spelling to try when nothing was
    // found. See BibleRepository.searchBible.
    private val _searchOutcome = MutableStateFlow(SearchOutcome())

    // Where Search's results are narrowed to with its filter button: the whole Bible, a testament
    // or a book, or a chapter of one. Kept from one search to the next until the search session ends.
    private val _searchPlace = MutableStateFlow<BiblePlace>(BiblePlace.WholeBible)
    val searchPlace: StateFlow<BiblePlace> = _searchPlace.asStateFlow()

    fun setSearchPlace(place: BiblePlace) {
        _searchPlace.value = place
    }

    // The place typed in the search ("love in psalms"), once the filter's been set to it; where the
    // filter was before; and one typed that was taken off (✕): its search is for all its words, as typed.
    private var typedPlaceSet: TypedPlace? = null
    private var placeBeforeTyped: BiblePlace = BiblePlace.WholeBible
    private var typedPlaceOff: TypedPlace? = null

    // What was searched for: the search as typed, without its place ("love").
    private val _searchedFor = MutableStateFlow("")
    val searchedFor: StateFlow<String> = _searchedFor.asStateFlow()

    /** The ✕ on the filter's label: the whole Bible, and, when the place was typed, all the words as typed. */
    fun clearSearchPlace() {
        val typed = typedPlaceSet
        val asTyped = typed != null && _searchPlace.value == typed.place
        _searchPlace.value = BiblePlace.WholeBible
        if (!asTyped) return
        typedPlaceOff = typed
        typedPlaceSet = null
        _searchPicked.value = emptySet()
        runSearch()
    }

    // The place typed in [query], unless it was taken off.
    private fun placeTypedIn(query: String): TypedPlace? {
        val typed = typedPlace(query)
        if (typed != typedPlaceOff) typedPlaceOff = null
        return typed?.takeIf { it != typedPlaceOff }
    }

    // The filter follows the place typed: set to it, and back to where it was once it's not typed any
    // more. One picked in the filter since stays.
    private fun followTypedPlace(typed: TypedPlace?) {
        val before = typedPlaceSet
        if (typed?.place != before?.place) {
            if (typed != null) {
                if (before == null) placeBeforeTyped = _searchPlace.value
                _searchPlace.value = typed.place
            } else if (_searchPlace.value == before?.place) {
                _searchPlace.value = placeBeforeTyped
            }
        }
        typedPlaceSet = typed
    }

    /** Another search in place of the words searched for ("Did you mean"), where a place was typed with them, there. */
    fun searchInstead(words: String) {
        val typed = typedPlaceSet
        searchFromHistory(if (typed == null) words else _searchQuery.value.trim().replaceFirst(typed.words, words))
    }

    // The word chips picked under the search box ("loveth", "KJV: charity", "Greek agapē"): only
    // the verses they found. None at first, which is all of them; a new search starts with none.
    private val _searchPicked = MutableStateFlow<Set<MatchedWord>>(emptySet())
    val searchPicked: StateFlow<Set<MatchedWord>> = _searchPicked.asStateFlow()

    fun toggleSearchWord(word: MatchedWord) {
        val picked = _searchPicked.value
        _searchPicked.value = if (word in picked) picked - word else picked + word
    }

    fun clearSearchWords() {
        _searchPicked.value = emptySet()
    }

    /** The search's results over the whole Bible, with the words picked: what the filter's choices count. */
    val searchOutcomeAll: StateFlow<SearchOutcome> = combine(_searchOutcome, _searchPicked) { outcome, picked -> outcome.foundBy(picked) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchOutcome())

    /** The results in the filter's place, whatever found them: what the word chips count, and Scroll these takes. */
    val searchOutcomeInPlace: StateFlow<SearchOutcome> = combine(_searchOutcome, _searchPlace) { outcome, place -> outcome.within(place) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchOutcome())

    /** The results shown: those in the filter's place that the words picked found (see SearchFilters). */
    val searchOutcome: StateFlow<SearchOutcome> = combine(searchOutcomeInPlace, _searchPicked) { outcome, picked -> outcome.foundBy(picked) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchOutcome())

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _searchCaseSensitive = MutableStateFlow(false)
    val searchCaseSensitive: StateFlow<Boolean> = _searchCaseSensitive.asStateFlow()

    // The Greek or Hebrew word page this search session started from ("Find every verse with
    // this word"), which Search's back returns to instead of the Reader.
    private val _searchFromWordPage = MutableStateFlow<NavTab?>(null)

    // Nave's topics opened from Search, the one on screen last: a topic's "see" links open more on
    // top, and back closes them one at a time. Kept through a trip to the Reader and back, like
    // the results under them; gone with the search session.
    private val _topicStack = MutableStateFlow<List<OpenTopic>>(emptyList())
    val openTopic: StateFlow<OpenTopic?> =
        _topicStack.map { it.lastOrNull() }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // Scroll position of the search results list, saved/restored across tab
    // switches since SearchScreen is fully disposed (not just hidden) when
    // the user navigates away — see MainActivity's `when (activeTab)`.
    private val _searchScrollIndex = MutableStateFlow(0)
    val searchScrollIndex: StateFlow<Int> = _searchScrollIndex.asStateFlow()

    private val _searchScrollOffset = MutableStateFlow(0)
    val searchScrollOffset: StateFlow<Int> = _searchScrollOffset.asStateFlow()

    fun saveSearchScrollPosition(index: Int, offset: Int) {
        _searchScrollIndex.value = index
        _searchScrollOffset.value = offset
    }

    // Whether a "return to search results" banner should be showing in the
    // Reader — set when a search result is tapped, cleared when the user
    // either returns to Search via the banner or explicitly dismisses it.
    private val _searchReturnAvailable = MutableStateFlow(false)
    val searchReturnAvailable: StateFlow<Boolean> = _searchReturnAvailable.asStateFlow()

    // Where the user was actually reading before this search detour started
    // — Reader's own position, kept separate from wherever a search result
    // jump has since taken it. Mirrors _crossReferenceSourceVerse's role for
    // cross-references: the banner's own Return button (returnToSearchResults)
    // goes to the search results list, but system back means "take me back
    // to where I was," same as it does for cross-references/lexicon — see
    // backToSearchSourceVerse. Captured once per search "session" (only if
    // not already set) so tapping a second result after already returning
    // to the list once doesn't overwrite the *original* reading position
    // with the first result's; cleared in endSearchSession, same lifetime
    // as the rest of the search-detour state.
    private val _searchSourceVerse = MutableStateFlow<ReaderScrollAnchor?>(null)

    // "book:chapter:verse" key of the last search result tapped — lets
    // SearchScreen mark that card with an accent bar on return, so the
    // user can spot which result they already visited without having to
    // remember it themselves. Cleared once the user scrolls the list
    // (SearchScreen's own scroll-watching effect) or ends the session.
    private val _searchLastTappedKey = MutableStateFlow<String?>(null)
    val searchLastTappedKey: StateFlow<String?> = _searchLastTappedKey.asStateFlow()

    fun clearSearchLastTapped() {
        _searchLastTappedKey.value = null
    }

    // A note's date, yyyy-MM-dd in the device's own time zone (see todayDateString).
    private val studyDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    // Bible data import progress (KJV download + Telugu asset load) — see BibleDataInitializer.
    val importProgress = repository.dataInitializer.progress
    val importError = repository.dataInitializer.errorMessage

    // Total verse counts for the Studied tab's OT/NT progress bars.
    // Computed once the Bible data import finishes (see init below) rather
    // than hardcoded, so it's correct even if versification data changes.
    // Default to 0 (progress bars just render empty) until then.
    private val _otTotalVerses = MutableStateFlow(0)
    val otTotalVerses: StateFlow<Int> = _otTotalVerses.asStateFlow()

    private val _ntTotalVerses = MutableStateFlow(0)
    val ntTotalVerses: StateFlow<Int> = _ntTotalVerses.asStateFlow()

    // How many verses each chapter has, by book (Genesis: 31, 25, 24…), for the Studied page's
    // progress per book and chapter. Read once the Bible data import finishes; empty until then.
    private val _chapterVerseCounts = MutableStateFlow<Map<String, List<Int>>>(emptyMap())
    val chapterVerseCounts: StateFlow<Map<String, List<Int>>> = _chapterVerseCounts.asStateFlow()

    // True once the cold-start restore below has fully landed: chapter
    // loaded (verses populated) and, if there was one, the saved verse
    // applied to focusedVerseNumber. MainActivity holds the whole app's UI
    // back (a blank frame, not any tab's content) until this flips —
    // rather than mounting Reader immediately and racing several layers of
    // seed/hide/reveal machinery to hide the gap, there's simply nothing
    // mounted yet to show a wrong position in. Reader mounting only once
    // everything is already resolved makes a cold start look, to
    // ReaderScreen, exactly like any other in-app jump to an
    // already-loaded chapter — which already works correctly.
    private val _initialRestoreComplete = MutableStateFlow(false)
    val initialRestoreComplete: StateFlow<Boolean> = _initialRestoreComplete.asStateFlow()

    init {
        val (savedBook, savedChap) = repository.getLastPosition()
        // The app opened again while the Reader's reading goes on: the Reader on the verse being read.
        val reading = readAloud.state.value.let { now -> now.verse?.takeIf { now.active && now.place == ReadingPlace.READER } }
        _currentBook.value = reading?.book ?: savedBook
        _currentChapter.value = reading?.chapter ?: savedChap
        // Resume at the exact verse the app was showing when it last went
        // to background (see saveLastReadPosition/the ProcessLifecycleOwner
        // observer below), not just the top of the saved chapter. Unblurred/
        // pinned-to-top — same as toggleTeluguInline's anchor restore — since
        // this is a silent position restore, not a "look at this verse" jump.
        //
        // Deliberately set *after* loadCurrentChapterSuspend() finishes,
        // not before — ReaderScreen's scroll-to-focus effect and its
        // "did the user scroll away" watcher both key off focusedVerseNumber
        // and verses together; setting focusedVerseNumber here before
        // ReaderScreen has even composed once meant the watcher could start
        // observing (with nothing landed yet, since verses was still empty)
        // before the scroll effect ever got a chance to run, misreading the
        // very first unscrolled frame as "the user scrolled away" and
        // clearing the target before it was used — this only ever showed up
        // on a genuine cold start (e.g. via the widget), since a normal
        // in-app jump always has verses already loaded by the time it sets
        // focusedVerseNumber on an already-mounted Reader. Sequencing it
        // after the chapter's verses are actually in _verses makes this
        // cold-start restore look like any other in-app jump to Reader,
        // instead of a special pre-mount case.
        val restoredVerse = reading?.verse ?: repository.getLastReadVerse()
        viewModelScope.launch {
            loadCurrentChapterSuspend()
            restoredVerse?.let { verse -> setJumpTarget(verse, blur = false, pinToTop = true) }
            _initialRestoreComplete.value = true
            // What the first page doesn't need, once it's had a moment to be drawn.
            delay(AFTER_FIRST_PAGE_MS)
            ReadAloudHub.recordings(appContext).wake()
            if (_teluguTogether.value) repository.readPrintedTogether()
        }

        // Runs as WorkManager foreground work (see BibleDataImportWorker)
        // instead of a plain coroutine here, so the one-time download
        // actually survives the app being backgrounded. enqueue() is safe
        // to call on every launch (KEEP policy — a finished or in-progress
        // run is left alone); awaitCompletion() below just waits for
        // whatever that run is to reach a terminal state, then does the
        // same on-screen refresh the old direct ensureImported() call did.
        BibleDataImportWorker.enqueue(appContext)
        viewModelScope.launch {
            BibleDataImportWorker.awaitCompletion(appContext)
            // Once the import finishes, refresh whatever chapter is on screen
            // so it picks up Room data (Telugu text, etc.) instead of
            // whatever the live-fetch fallback returned while it was running.
            loadCurrentChapter()

            val otBooks = BIBLE_BOOKS.take(BIBLE_BOOKS.indexOf("Matthew"))
            val ntBooks = BIBLE_BOOKS.drop(BIBLE_BOOKS.indexOf("Matthew"))
            _otTotalVerses.value = repository.getVerseCountForBooks(otBooks)
            _ntTotalVerses.value = repository.getVerseCountForBooks(ntBooks)
            _chapterVerseCounts.value = repository.getChapterVerseCounts()
            // Notes saved before the verses named in a note counted as its verses (backlog 49).
            repository.addNamedVerses()
        }
    }

    fun retryBibleDataImport() {
        BibleDataImportWorker.enqueueRetry(appContext)
        viewModelScope.launch {
            BibleDataImportWorker.awaitCompletion(appContext)
            loadCurrentChapter()
        }
    }

    // Settings' "Re-check Greek/Hebrew data" — see
    // BibleDataImportWorker.enqueueGreekHebrewReimport's doc for why this
    // is separate from retryBibleDataImport above (that one only helps a
    // step that never finished; this handles one that finished against a
    // now-stale upstream snapshot). Reloads the current chapter afterward
    // so any newly-imported words for the verse on screen show up
    // immediately, same as retryBibleDataImport does.
    fun reimportGreekAndHebrewData() {
        BibleDataImportWorker.enqueueGreekHebrewReimport(appContext)
        viewModelScope.launch {
            BibleDataImportWorker.awaitCompletion(appContext)
            loadCurrentChapter()
        }
    }

    fun selectTab(tab: NavTab) {
        finishReaderRestore()
        // Verse Scroll's cards read aloud pause once they're off screen (not when the app is: they read on),
        // to be played on back there.
        if (_activeTab.value == NavTab.VERSE_SCROLL && tab != NavTab.VERSE_SCROLL) verseScroll.leaveReading()
        if (tab != NavTab.SETTINGS) listUnderSettings = null
        if (tab != NavTab.READER && tab != _activeTab.value) pauseForSomethingElse()
        _activeTab.value = if (tab == NavTab.GREEK_WORD || tab == NavTab.HEBREW_WORD) wordPageTab(tab) else tab
    }

    // In-memory-only "where was I reading" anchor — separate from
    // repository.saveLastPosition (book/chapter, persisted to disk for
    // cold app launch): this is verse-level and only needs to survive
    // ReaderScreen being disposed and remounted within the same live app
    // session, e.g. visiting Highlighted Verses/Notes/Search/etc. and
    // pressing back without having tapped anything there. ReaderScreen
    // saves it (see its own DisposableEffect) with the top-visible verse
    // right before it's torn down, and consults it once on a fresh mount
    // when there's no explicit focusedVerseNumber jump target — otherwise
    // that mount had nothing to go on but "scroll to the top of the
    // chapter," which is the exact behavior this fixes.
    private val _readerAnchor = MutableStateFlow<ReaderScrollAnchor?>(null)
    val readerAnchor: StateFlow<ReaderScrollAnchor?> = _readerAnchor.asStateFlow()

    fun saveReaderAnchor(book: String, chapter: Int, verse: Int?) {
        _readerAnchor.value = if (verse != null) ReaderScrollAnchor(book, chapter, verse) else null
    }

    // Consumed (cleared) once used so a coincidental later revisit to the
    // same chapter within the same session doesn't keep re-applying a
    // stale anchor from a much earlier visit.
    fun consumeReaderAnchor() {
        _readerAnchor.value = null
    }

    // Continuously-updated "what verse is at the top of the Reader viewport
    // right now" — read once, synchronously, when the app actually
    // backgrounds (see persistCurrentReadingPosition/MainActivity's onStop)
    // to persist an exact resume position to disk (saveLastReadPosition).
    // Deliberately separate from readerAnchor above: that one is only
    // snapshotted at tab-switch-away time and gets consumed/cleared on use,
    // which is exactly wrong here — backgrounding the app while still on
    // the Reader tab never triggers a tab switch, so readerAnchor would
    // often be stale or null at the moment it's needed. A plain field (not
    // a StateFlow) is enough since nothing needs to observe this reactively.
    private var liveTopVerse: Int? = null

    // When the current book/chapter was last (re)entered — reset every time
    // loadChapter runs, regardless of detour state. Used only to measure
    // "how long has the user been sitting in this chapter" for
    // isPositionSettled below; irrelevant outside a detour, since saves
    // aren't gated on it then.
    private var chapterEnteredAtMillis: Long = System.currentTimeMillis()

    // Debounced disk-only save fired on every scroll update, independent of
    // any single lifecycle callback getting a chance to run — a safety net
    // alongside the onStop-triggered durable save (persistCurrentReadingPosition
    // below), for cases where onStop itself either races a fast process kill
    // or doesn't fire at all (some OEM "swipe away" implementations skip
    // Activity lifecycle callbacks entirely). Cancel-and-relaunch means only
    // the last scroll position in any given window actually hits disk.
    private var positionSaveJob: Job? = null

    fun reportLiveTopVerse(book: String, chapter: Int, verse: Int?) {
        if (book == _currentBook.value && chapter == _currentChapter.value) {
            liveTopVerse = verse
            positionSaveJob?.cancel()
            positionSaveJob = viewModelScope.launch {
                delay(POSITION_SAVE_DEBOUNCE_MS)
                // Gated the same way persistCurrentReadingPosition is (see
                // isPositionSettled's doc) — otherwise this debounced save,
                // which has no reason of its own to know about detours,
                // would silently overwrite the saved position with a
                // search/cross-reference/etc. jump the user only glanced at.
                if (isPositionSettled()) savePositionToDisk(durable = false)
            }
        }
    }

    // True while a "return to X" banner is showing (cross-reference/search/
    // lexicon/note/highlights/studied) — the user has jumped away from
    // where they were reading but hasn't decided yet whether to stay here
    // or go back. See loadChapter/the ProcessLifecycleOwner onStop
    // observer's docs for why this gates what counts as the "genuine"
    // reading position for resume/widget purposes: a search/cross-
    // reference/etc. detour a few taps deep shouldn't silently become
    // "where you were reading" just because you looked at it, only once
    // you've actually settled there (dismissed the banner via its own
    // close button rather than tapping Return) or backed all the way out.
    private fun isDetourActive(): Boolean =
        _crossReferenceReturnAvailable.value ||
            _searchReturnAvailable.value ||
            _lexiconReturnTab.value != null ||
            _noteReturnItem.value != null ||
            _highlightsReturnAvailable.value ||
            _studiedReturnAvailable.value ||
            _verseScrollReturnAvailable.value ||
            // A detour waiting below another, its banner to come back: the Reader is on its way still.
            crossReferenceDetoursBelow.isNotEmpty() ||
            searchDetoursBelow.isNotEmpty() ||
            wordPagesBelow.any { it.returnTab != null } ||
            noteDetoursBelow.isNotEmpty() ||
            highlightsDetoursBelow.isNotEmpty() ||
            studiedDetoursBelow.isNotEmpty() ||
            verseScrollDetoursBelow.isNotEmpty()

    // What actually gates every position save (durable onStop save,
    // debounced scroll save, and per-chapter-navigation save alike) — not
    // just isDetourActive() by itself. A "return to X" banner is
    // deliberately sticky now (see the scroll-away watcher in
    // ReaderScreen — it no longer auto-clears on scroll, so browsing
    // multiple search/cross-reference/etc. results doesn't kill the
    // banner), which means isDetourActive() alone could stay true for as
    // long as the user keeps reading, silently blocking their real
    // position from ever being saved even after they've clearly settled
    // into this chapter. DETOUR_SETTLE_MS is the escape hatch: once the
    // user has been sitting in the current chapter that long, treat it as
    // genuinely settled and allow saves through regardless of whether the
    // banner itself has been dismissed.
    private fun isPositionSettled(): Boolean =
        !isDetourActive() || (System.currentTimeMillis() - chapterEnteredAtMillis >= DETOUR_SETTLE_MS)

    // Persists an exact resume position, not just book/chapter
    // (saveLastPosition already covers that on every chapter navigation) —
    // liveTopVerse is kept live by ReaderScreen's own scroll-reporting
    // effect (see reportLiveTopVerse) the whole time the app is in the
    // foreground, so whatever it holds here is genuinely "where the user
    // was looking" the moment this is called, not stale.
    //
    // Called from MainActivity's own Activity-level onStop, not the
    // ProcessLifecycleOwner observer above — that one is debounced by
    // ~700ms (correct for study-time tracking, wrong here), so backgrounding
    // the app and immediately reopening it via the widget could otherwise
    // race the save and land back on whatever was saved before (or nothing,
    // on a first run), overwriting the exact verse with the top of the
    // chapter. Activity.onStop fires synchronously the moment this Activity
    // loses the foreground, closing that window.
    //
    // Skipped while a detour banner is showing and the user hasn't been
    // sitting in this chapter long enough yet to count as settled (see
    // isPositionSettled's doc) — backgrounding mid-detour, before the user
    // has decided to stay or go back, must leave whatever was already saved
    // untouched rather than silently overwriting it with a position the
    // user hasn't settled on. Once settled, goes through even with the
    // banner still technically up.
    fun persistCurrentReadingPosition() {
        if (isPositionSettled()) {
            // durable=true: this is the one guaranteed moment before Android
            // may kill the process, so it blocks briefly on a synchronous
            // write rather than risking apply()'s queued write losing the
            // race (see saveLastReadPosition's own doc). The debounced path
            // in reportLiveTopVerse above deliberately stays non-durable —
            // this is the only call site that needs the stronger guarantee.
            positionSaveJob?.cancel()
            savePositionToDisk(durable = true)
            refreshContinueReadingWidget()
        }
    }

    private fun savePositionToDisk(durable: Boolean) {
        repository.saveLastReadPosition(_currentBook.value, _currentChapter.value, liveTopVerse, durable = durable)
    }

    fun loadChapter(book: String, chapter: Int) {
        endReadingOfAnotherChapter(book, chapter)
        _currentBook.value = book
        _currentChapter.value = chapter
        // Restarts the "how long has the user been sitting here" clock
        // isPositionSettled uses — a fresh chapter (detour or not) always
        // starts at 0 elapsed, same as before this existed.
        chapterEnteredAtMillis = System.currentTimeMillis()
        // Only persist/refresh the widget for a genuine reading position —
        // swiping chapters or picking one from the Book/Chapter picker
        // (neither sets a detour flag) still does immediately, same as
        // before; a search/cross-reference/etc. jump (which does) skips
        // this until the user settles there — see isPositionSettled's doc.
        if (isPositionSettled()) {
            repository.saveLastPosition(book, chapter)
            refreshContinueReadingWidget()
        }
        loadCurrentChapter()
    }

    // The home screen widget's "Continue reading" row reads last_book/
    // last_chapter out of SharedPreferences (see saveLastPosition above)
    // each time Android calls its provideGlance(), but nothing was ever
    // asking Android to call that *now* — the manifest's updatePeriodMillis
    // (see continue_reading_widget_info.xml) is a 24-hour periodic refresh, so
    // without this the widget only picked up a new chapter on its own
    // schedule, sometimes closer to a day later than "next time you switch
    // chapters." updateAll() asks Glance to re-run provideGlance()
    // immediately; fire-and-forget on viewModelScope since it's a suspend
    // call and loadChapter isn't.
    //
    // Dispatchers.Default (not the viewModelScope default of Main.immediate):
    // loadChapter also kicks off loadCurrentChapter()'s heavier verse/xref
    // load on the same scope, and backgrounding the app right after
    // switching chapters piles on window-teardown work of its own — all of
    // that queues ahead of this on the Main thread, so the widget lagged
    // behind exactly when the user jumped straight to the home screen to
    // check it. updateAll() itself doesn't touch any UI, so it doesn't need
    // Main at all; running it on Default lets it fire as soon as the prefs
    // write lands instead of waiting for Main to clear out.
    private fun refreshContinueReadingWidget() {
        viewModelScope.launch(Dispatchers.Default) {
            try {
                com.example.mybible.widget.ContinueReadingWidget().updateAll(appContext)
                Log.d(
                    "ContinueReadingWidget",
                    "updateAll() succeeded for ${_currentBook.value} ${_currentChapter.value}"
                )
            } catch (e: Exception) {
                // Was previously a fully silent catch — a real failure here
                // (e.g. a Glance composition error, or no widget currently
                // placed on any home screen) looked identical to "nothing
                // went wrong" from Logcat, which made the "still shows
                // previous chapter after swipe" bug unreportable. Logging
                // it doesn't change behavior (a refresh failure still must
                // never affect reading/navigation) but makes a genuine
                // failure visible instead of indistinguishable from a
                // stale-read/backgrounding race.
                Log.w("ContinueReadingWidget", "updateAll() failed", e)
            }
        }
    }

    // focusVerse controls the temporary "spotlight this verse, blur the
    // rest" effect (see focusedVerseNumber / ReaderScreen's xrefFocusActive).
    // That's the right effect for "jump straight to verse X" entry points
    // (the main Book/Chapter/Verse picker, cross-reference jumps, tapping a
    // search/highlight/studied result) where the point is to land the user
    // on one specific verse. It's wrong for browse-style entry points like
    // the Studied tab's chapter verse grid, where the user is just opening
    // a chapter to review it — pass focusVerse = false there so the whole
    // chapter reads normally instead of blurring around one cell.
    fun jumpToVerse(book: String, chapter: Int, verse: Int, focusVerse: Boolean = true) {
        finishReaderRestore()
        // (To the verse being read itself, from the reading's notification, it reads on.)
        if (readAloud.state.value.verse?.let { it.book == book && it.chapter == chapter && it.verse == verse } != true) pauseForSomethingElse()
        setJumpTarget(verse, blur = focusVerse, pinToTop = false)
        loadChapter(book, chapter)
    }

    // Verse count for the picker's verse grid — see
    // BibleRepository.getVerseCount for why this isn't a plain Room count.
    suspend fun getVerseCount(book: String, chapter: Int): Int = repository.getVerseCount(book, chapter)

    suspend fun getVerseText(book: String, chapter: Int, verse: Int): String? =
        repository.getVerseText(book, chapter, verse)

    private fun loadCurrentChapter() {
        viewModelScope.launch { loadCurrentChapterSuspend() }
    }

    // Suspend variant of loadCurrentChapter(), for callers that need to
    // sequence something to run only after this chapter's verses have
    // actually landed in _verses — see init{}'s use of it below. Every
    // other call site still just fires loadCurrentChapter() and moves on.
    private suspend fun loadCurrentChapterSuspend() {
        _isLoading.value = true
        _selectedVerse.value = null

        val bookName = _currentBook.value
        val chap = _currentChapter.value
        val result = repository.getChapterVerses(bookName, chap, includeTelugu = _showTeluguInline.value)
        _verses.value = result
        _verseNumbersWithXrefs.value = repository.getCrossReferenceVerseNumbers(bookName, chap)
        _quotationSides.value = repository.quotedVerses(bookName, chap)
        _isLoading.value = false
    }

    // Swiping chapters is plain forward/backward reading, not a "jump to a
    // specific verse" action — so any leftover spotlight/blur target from
    // an earlier cross-reference jump, search result, or highlighted-verse
    // tap needs to be cleared here too (same reasoning as the pick-mode
    // entry points above). Without this, swiping could silently inherit a
    // stale focusedVerseNumber: the new chapter would land scrolled to that
    // old verse instead of the top, with it spotlighted and the rest blurred.
    fun nextChapter() {
        clearVerseFocus()
        chapterAfter(_currentBook.value, _currentChapter.value)?.let { (book, chapter) -> loadChapter(book, chapter) }
    }

    // The chapter after [book] [chapter]: the book's next, or the next book's first; none after Revelation 22.
    private fun chapterAfter(book: String, chapter: Int): Pair<String, Int>? {
        val totalChapters = BOOK_CHAPTER_COUNTS[book] ?: 1
        if (chapter < totalChapters) return book to chapter + 1
        val bookIndex = BIBLE_BOOKS.indexOf(book)
        return if (bookIndex != -1 && bookIndex < BIBLE_BOOKS.lastIndex) BIBLE_BOOKS[bookIndex + 1] to 1 else null
    }

    fun prevChapter() {
        clearVerseFocus()
        if (_currentChapter.value > 1) {
            loadChapter(_currentBook.value, _currentChapter.value - 1)
        } else {
            val bookIndex = BIBLE_BOOKS.indexOf(_currentBook.value)
            if (bookIndex > 0) {
                val prevBook = BIBLE_BOOKS[bookIndex - 1]
                val prevChapterCount = BOOK_CHAPTER_COUNTS[prevBook] ?: 1
                loadChapter(prevBook, prevChapterCount)
            }
        }
    }

    fun setTheme(theme: ThemeMode) {
        _themeMode.value = theme
        repository.saveTheme(theme)
    }

    fun setSidewaysOnTab(on: Boolean) {
        _sidewaysOnTab.value = on
        repository.setSidewaysOnTab(on)
    }

    fun setRedLetterEnabled(enabled: Boolean) {
        _redLetterEnabled.value = enabled
        repository.setRedLetterEnabled(enabled)
    }

    // anchorVerse: the verse currently at/near the top of the reader's
    // viewport, if known. loadCurrentChapter() below re-fetches _verses
    // with a new list identity (same chapter, just with/without Telugu
    // text), and ReaderScreen's scroll effect is keyed on that list — with
    // no focusedVerseNumber to land on, it falls back to scrolling to the
    // very top of the chapter, which reads as "toggling Telugu jumped me
    // back to verse 1." Setting it here (unblurred — this is a position
    // restore, not a real "jump to this verse") makes that effect land back
    // where the user already was instead. pinToTop=true is the other half
    // of that: without it, the effect *centers* the anchor verse instead of
    // leaving it flush with the top of the screen, which reads as its own
    // kind of scroll jump (the verse that was pinned at the top drifts
    // toward the middle) and compounds on every subsequent toggle, since
    // each one re-anchors off the now-wrong top verse.
    //
    // With [keepFocus], anchorVerse is instead the verse in focus (one
    // jumped to, or Blur Mode's centre verse): it lands centred again and
    // stays the focused verse, its spotlight ([blur]) kept if it still had
    // one — before, the toggle made the *top* verse the focused one, so the
    // verse being looked at lost its focus and moved.
    //
    // [offsetPx] puts the anchor that far below the top instead (pinned, not centred): reading aloud
    // turning the lines on keeps the verse being read where it was.
    fun toggleTeluguInline(anchorVerse: Int? = null, keepFocus: Boolean = false, blur: Boolean = false, offsetPx: Int = 0) {
        if (Edition.TELUGU_ONLY) return
        _showTeluguInline.value = !_showTeluguInline.value
        if (anchorVerse != null) setJumpTarget(anchorVerse, blur = blur, pinToTop = !keepFocus, offsetPx = offsetPx)
        loadCurrentChapter()
    }

    // Same anchor-preservation need as toggleTeluguInline above, and the
    // same fix — but no loadCurrentChapter() call: showInterlinear only
    // gates whether VerseComponents renders the Greek/Hebrew interlinear
    // words that are already present on every loaded Verse, so there's no
    // new data to re-fetch, just a height change per verse to restore
    // position across (setting focusedVerseNumber still re-triggers
    // ReaderScreen's scroll-restore effect on its own).
    fun toggleInterlinear(anchorVerse: Int? = null, keepFocus: Boolean = false, blur: Boolean = false) {
        _showInterlinear.value = !_showInterlinear.value
        if (anchorVerse != null) setJumpTarget(anchorVerse, blur = blur, pinToTop = !keepFocus)
    }

    fun toggleBlurMode() {
        _isBlurModeEnabled.value = !_isBlurModeEnabled.value
    }

    // Forces blur mode off — for deliberate "go read this specific verse"
    // navigation that doesn't already go through one of the wrapper
    // functions above (openSearchResult, openHighlightedVerse, the note-
    // picking/study-picking starters, navigateToCrossReference): the
    // Book/Chapter picker, tapping a reference inside a saved note or a
    // linkified verse mention, and browsing a studied verse/group. Same
    // reasoning throughout — you navigated here to read something specific,
    // blur mode would hide the very thing you came for.
    fun disableBlurModeForNavigation() {
        _isBlurModeEnabled.value = false
    }

    // Reading reminders. Actually turning notifications ON also needs the
    // POST_NOTIFICATIONS runtime permission on Android 13+, which requires
    // an Activity — that's requested by MainActivity, which calls this only
    // once permission is granted (or immediately, on older Android where no
    // such permission exists).
    private val _remindersEnabled = MutableStateFlow(ReminderScheduler.isEnabled(appContext))
    val remindersEnabled: StateFlow<Boolean> = _remindersEnabled.asStateFlow()

    fun setRemindersEnabled(enabled: Boolean) {
        ReminderScheduler.setEnabled(appContext, enabled)
        _remindersEnabled.value = enabled
    }

    // Frequency, active-hours window, and which message themes rotate —
    // all previously hardcoded (every 3 hours, 6am-9pm, all 6 themes).
    // ReminderScheduler/ReminderMessages own the actual persistence and
    // alarm-rescheduling; these StateFlows just mirror that for Settings'
    // UI, same pattern as remindersEnabled above.
    private val _reminderFrequency = MutableStateFlow(ReminderScheduler.getFrequency(appContext))
    val reminderFrequency: StateFlow<ReminderFrequency> = _reminderFrequency.asStateFlow()

    fun setReminderFrequency(frequency: ReminderFrequency) {
        ReminderScheduler.setFrequency(appContext, frequency)
        _reminderFrequency.value = frequency
    }

    // Minutes-since-midnight, null until the user has actually picked a
    // value — no silent 6am-9pm default (see ReminderScheduler.getStartMinutes's
    // doc). End is re-synced after every start change since setStartMinutes
    // may have cleared a now-too-close end time server-side.
    private val _reminderStartMinutes = MutableStateFlow(ReminderScheduler.getStartMinutes(appContext))
    val reminderStartMinutes: StateFlow<Int?> = _reminderStartMinutes.asStateFlow()

    private val _reminderEndMinutes = MutableStateFlow(ReminderScheduler.getEndMinutes(appContext))
    val reminderEndMinutes: StateFlow<Int?> = _reminderEndMinutes.asStateFlow()

    fun setReminderStartMinutes(startMinutes: Int) {
        ReminderScheduler.setStartMinutes(appContext, startMinutes)
        _reminderStartMinutes.value = startMinutes
        _reminderEndMinutes.value = ReminderScheduler.getEndMinutes(appContext)
    }

    fun setReminderEndMinutes(endMinutes: Int) {
        ReminderScheduler.setEndMinutes(appContext, endMinutes)
        _reminderEndMinutes.value = endMinutes
    }

    private val _reminderEnabledThemes = MutableStateFlow(ReminderScheduler.getEnabledThemes(appContext))
    val reminderEnabledThemes: StateFlow<Set<ReminderTheme>> = _reminderEnabledThemes.asStateFlow()

    fun setReminderThemeEnabled(theme: ReminderTheme, enabled: Boolean) {
        ReminderScheduler.setThemeEnabled(appContext, theme, enabled)
        _reminderEnabledThemes.value = ReminderScheduler.getEnabledThemes(appContext)
    }

    fun adjustFontSize(deltaSp: Int) {
        _fontSizeSp.value = (_fontSizeSp.value + deltaSp).coerceIn(repository.fontSizes)
        repository.saveFontSize(_fontSizeSp.value)
    }

    fun adjustTeluguFontSize(deltaSp: Int) {
        _teluguFontSizeSp.value = (_teluguFontSizeSp.value + deltaSp).coerceIn(12, 24)
        repository.saveTeluguFontSize(_teluguFontSizeSp.value)
    }

    fun adjustHebrewFontSize(deltaSp: Int) {
        _hebrewFontSizeSp.value = (_hebrewFontSizeSp.value + deltaSp).coerceIn(11, 22)
        repository.saveHebrewFontSize(_hebrewFontSizeSp.value)
    }

    fun adjustGreekFontSize(deltaSp: Int) {
        _greekFontSizeSp.value = (_greekFontSizeSp.value + deltaSp).coerceIn(11, 22)
        repository.saveGreekFontSize(_greekFontSizeSp.value)
    }

    fun adjustVerseSpacing(deltaDp: Int) {
        _verseSpacingDp.value = (_verseSpacingDp.value + deltaDp).coerceIn(6, 28)
        repository.saveVerseSpacing(_verseSpacingDp.value)
    }

    fun adjustEnglishLineHeight(delta: Float) {
        _englishLineHeightMultiplier.value = ((_englishLineHeightMultiplier.value + delta)
            .coerceIn(1.2f, 2.6f) * 100f).let { kotlin.math.round(it) / 100f }
        repository.saveEnglishLineHeight(_englishLineHeightMultiplier.value)
    }

    fun adjustTeluguLineHeight(delta: Float) {
        _teluguLineHeightMultiplier.value = ((_teluguLineHeightMultiplier.value + delta)
            .coerceIn(1.2f, 2.6f) * 100f).let { kotlin.math.round(it) / 100f }
        repository.saveTeluguLineHeight(_teluguLineHeightMultiplier.value)
    }

    fun setEnglishFontFamilyName(fontName: String) {
        _englishFontFamilyName.value = fontName
        repository.saveEnglishFont(fontName)
    }

    // Tapping a reference in CrossReferenceScreen: same pattern as
    // openSearchResult — this is a fresh reader position, so it flags the
    // "return to cross references" banner (rather than dismissing/clearing
    // the list, which now stays intact for that return trip) and jumps.
    fun navigateToCrossReference(targetBook: String, targetChapter: Int, targetVerse: Int) {
        // A Return to the list still putting the Reader back would take this banner down as it did.
        finishReaderRestore()
        keepCrossReferences()
        _crossReferenceReturnAvailable.value = true
        _detours.update { it.picked(Detour.CROSS_REFERENCES) }
        _crossReferenceLastTappedKey.value = "$targetBook:$targetChapter:$targetVerse"
        setJumpTarget(targetVerse, blur = true, pinToTop = false)
        // Blur mode (privacy blur, the pill toggle) would defeat the whole
        // point of following a cross-reference — you followed it to read
        // the target verse, not stare at an obscured one.
        _isBlurModeEnabled.value = false
        selectTab(NavTab.READER)
        loadChapter(targetBook, targetChapter)
    }

    // Clears just the "spotlight this verse, blur the rest" target. Called
    // when entering any pick mode (Study or Note), since pick mode is a
    // distinct interaction that should always show the chapter normally —
    // never inheriting a stale
    // focus/blur left over from an earlier cross-reference jump, search
    // result, or highlighted-verse tap that happened to land on the same
    // chapter. Also called by ReaderScreen once the user scrolls away from
    // wherever a jump landed (see its "watches for the user actually
    // moving away" effect) — without that, focusedVerseNumber stayed set
    // indefinitely, and since ReaderScreen's isFocused gives it priority
    // over isBlurModeEnabled, manually turning on Blur Mode afterward got
    // stuck spotlighting that stale jump target instead of tracking scroll
    // position, no matter how far you scrolled.
    fun clearVerseFocus() {
        _focusedVerseNumber.value = null
        _focusedVersePinToTop.value = false
    }

    // Clears every "return to X" detour flag (cross-reference/search/
    // lexicon/note/highlights/studied) plus any leftover verse focus. Two
    // callers: entry points that arrive at Reader from *outside* the app
    // (the home screen widget), and ReaderScreen's own "scrolled away from
    // the landed verse" watcher — the latter is what makes this the
    // *general* answer to "the user has settled here," not just a widget-
    // specific cleanup: without it, a detour flag set by jumping in from
    // Highlighted Verses/Studied/Search/Cross-Ref/Lexicon/Notes stayed
    // stuck true for the rest of the session unless the user happened to
    // tap that banner's own Return/dismiss button, silently blocking every
    // isDetourActive()-gated position save (including the widget's exact-
    // verse resume) from then on.
    //
    // Without this: these flags are plain in-memory state, so backgrounding
    // the app mid-detour (e.g. having followed a cross-reference, then
    // pressing Home instead of formally closing the banner) leaves them
    // set indefinitely — the process is still alive, nothing clears them.
    // Reopening later via a widget tap (which jumps straight to a chapter,
    // or just re-selects the Reader tab, neither of which touched these
    // flags before) then hit a surprising bug: the very first system back
    // press was silently hijacked by that stale detour — e.g. a leftover
    // crossReferenceReturnAvailable spotlight-jumping back to whatever
    // verse the old cross-reference session started from, which could
    // easily be a different verse in the very same chapter the widget had
    // just opened, reading as "back just replayed the same chapter" —
    // before a second back press finally exited normally.
    // clearFocus = false is used only by the widget's "Continue Reading"
    // entry point: init already seeded focusedVerseNumber/pinToTop this
    // same cold start from the persisted exact resume verse (see
    // saveLastReadPosition), and clearing it right back out here would
    // silently drop that seed, landing on the top of the chapter instead
    // of the saved verse — the exact bug this parameter exists to avoid.
    fun clearStaleReaderDetours(clearFocus: Boolean = true) {
        _crossReferenceReturnAvailable.value = false
        _searchReturnAvailable.value = false
        _lexiconReturnTab.value = null
        wordPagesBelow.clear()
        _noteReturnItem.value = null
        _highlightsReturnAvailable.value = false
        _studiedReturnAvailable.value = false
        _verseScrollReturnAvailable.value = false
        _verseScrollSourceVerse.value = null
        // And the trail of them, with the ones waiting below others.
        _detours.value = DetourTrail()
        crossReferenceDetoursBelow.clear()
        searchDetoursBelow.clear()
        noteDetoursBelow.clear()
        highlightsDetoursBelow.clear()
        studiedDetoursBelow.clear()
        verseScrollDetoursBelow.clear()
        readerRestore = null
        readerRestoreJob?.cancel()
        readerRestoreJob = null
        // Also clear the source-verse-to-restore-on-exit tracking for
        // search/highlights/studied/notes — otherwise a stale one left over
        // from before backgrounding (see this function's own doc) would
        // never get overwritten (openSearchResult/openHighlightedVerse/
        // markStudiedNavigation/setNoteReturnItem only capture a *new* one
        // when the existing slot is empty), silently restoring the wrong
        // chapter the next time that tab's detour is fully exited.
        _searchSourceVerse.value = null
        _highlightsSourceVerse.value = null
        _studiedSourceVerse.value = null
        _notesSourceVerse.value = null
        // Same for the Highlighted Verses page's filters, kept only for a
        // Return to the list that can't happen now.
        resetHighlightsPageWhenOffScreen()
        if (clearFocus) clearVerseFocus()
    }

    // baseVerse mirrors selectGreekWord/selectHebrewWord's own parameter —
    // the verse this lookup was opened from, recorded into the same
    // _lexiconBaseVerse used to save a source verse alongside a saved word
    // (see toggleSaveCurrentEnglishWord) and to jump back to it (see
    // openReaderForSavedWord). Null for callers with no verse context.
    fun openEnglishWordLookup(word: String, baseVerse: Verse? = null) {
        val cleanWord = word.lowercase().replace(Regex("[^a-z]"), "")
        if (cleanWord.isEmpty()) return
        _selectedEnglishWord.value = cleanWord
        if (baseVerse != null) _lexiconBaseVerse.value = baseVerse
        viewModelScope.launch {
            _isLoadingDictionary.value = true
            val entry = repository.lookupEnglishWord(cleanWord)
            _dictionaryEntry.value = entry
            _isLoadingDictionary.value = false
        }
    }

    fun dismissEnglishWordSheet() {
        _selectedEnglishWord.value = null
        _dictionaryEntry.value = null
        _isLoadingDictionary.value = false
    }

    // Bookmark toggle for the Save button on the English dictionary sheet
    // — see BibleRepository.toggleSavedWord's doc. Concatenates every
    // part-of-speech's definitions into one plain-text block since
    // SavedWordItem only has a single definition field (English lookups
    // never had the Greek/Hebrew lexicon's single "definition" string to
    // begin with — meanings is the closest equivalent).
    fun toggleSaveCurrentEnglishWord() {
        val word = _selectedEnglishWord.value ?: return
        val entry = _dictionaryEntry.value
        val definition = entry?.meanings.orEmpty().joinToString("\n\n") { meaning ->
            val body = meaning.definitions.joinToString("\n") { "• $it" }
            if (meaning.partOfSpeech.isNotBlank()) "${meaning.partOfSpeech}\n$body" else body
        }
        val baseVerse = _lexiconBaseVerse.value
        viewModelScope.launch {
            repository.toggleSavedWord(
                SavedWordItem(
                    language = SavedWordLanguage.ENGLISH,
                    word = word,
                    definition = definition,
                    sourceBook = baseVerse?.book.orEmpty(),
                    sourceChapter = baseVerse?.chapter ?: 0,
                    sourceVerse = baseVerse?.number ?: 0
                )
            )
        }
    }

    fun setSelectedVerse(verse: Verse?) {
        if (verse != null) pauseForSomethingElse()
        _selectedVerse.value = verse
    }

    // The verse a Greek/Hebrew word lookup was opened from — set by
    // selectGreekWord/selectHebrewWord whenever a word is tapped, read back
    // by closeGreekWordPage/closeHebrewWordPage (including via system back —
    // see MainActivity) to land back on that exact verse instead of the top
    // of the chapter. Reader's own LazyListState is fully disposed while
    // GreekWordScreen/HebrewWordScreen is showing (AnimatedContent tears
    // down the inactive tab's composable), so without this, switching back
    // to the Reader tab has nothing to restore its scroll position from.
    //
    // Stored as a full Verse (not just a verse number): a citation tapped
    // inside the definition can jump the Reader to a different book/
    // chapter entirely (see openVerseMentionPreview's "Open in Reader"),
    // so by the time closeGreekWordPage/closeHebrewWordPage runs,
    // currentBook/currentChapter no longer necessarily match the chapter this word was originally tapped in —
    // a bare verse number would silently resolve against the wrong
    // chapter's verse list.
    private val _lexiconBaseVerse = MutableStateFlow<Verse?>(null)

    // Whether the currently-open Greek/Hebrew word page was reached from
    // Saved Words (openLexiconForSavedWord) rather than Reader — its own
    // back button needs to undo that detour and land back on Saved Words,
    // not jump into Reader, the same "system back means take me back to
    // where I actually was" rule every other detour in this app already
    // follows (search, cross-references, notes, etc. — see the DETOUR_
    // SETTLE_MS doc up top). Shared by both languages since only one of
    // GreekWordScreen/HebrewWordScreen is ever open at a time.
    private val _lexiconOpenedFromSavedWords = MutableStateFlow(false)

    // Whether the open word page was opened from another's linked words (see openLinkedWord): its
    // back goes back to that page, which waits below it.
    private var lexiconOpenedFromWordPage = false

    // What the open Greek or Hebrew word page's "Find every verse with this word" will find: its
    // verses, and the other Testament's with the word in its language. Null while it's worked
    // out, or when Search can't find the word.
    private val _wordSearchPreview = MutableStateFlow<WordSearchPreview?>(null)
    val wordSearchPreview: StateFlow<WordSearchPreview?> = _wordSearchPreview.asStateFlow()
    private var wordSearchPreviewJob: Job? = null

    // How the open word page's word is used: its meaning in the verse it was tapped in among its
    // others, the King James words for it and the books it's in most (see WordStudy).
    private val _wordStudy = MutableStateFlow<WordStudy?>(null)
    val wordStudy: StateFlow<WordStudy?> = _wordStudy.asStateFlow()

    // A Greek or Hebrew word page another one was opened over, from a detour off it: a word tapped
    // in a verse its definition cites, or in its search's results. Everything it showed is kept,
    // so going back to it finds it as it was, and so is the Reader's "Return to … word" to it.
    private class WordPage(
        val greek: GreekWord?,
        val hebrew: HebrewWord?,
        val lexiconResult: LexiconLookupResult?,
        val scrollPosition: Int,
        val baseVerse: Verse?,
        val openedFromSavedWords: Boolean,
        val openedFromWordPage: Boolean,
        // Dropped when a link changes, to be worked out again when the page is back (see changeOpenWordLink).
        var searchPreview: WordSearchPreview?,
        var study: WordStudy?,
        val returnTab: NavTab?
    ) {
        val tab: NavTab get() = if (greek != null) NavTab.GREEK_WORD else NavTab.HEBREW_WORD
    }

    // Before another word's page opens: the open one goes below it. One word page is open at a time.
    private fun coverOpenWordPage() {
        val greek = _selectedGreekWord.value
        val hebrew = _selectedHebrewWord.value
        if (greek == null && hebrew == null) return
        wordPagesBelow += WordPage(
            greek = greek,
            hebrew = if (greek == null) hebrew else null,
            lexiconResult = if (greek != null) _lexiconResult.value else _hebrewLexiconResult.value,
            scrollPosition = if (greek != null) _greekWordScrollPosition.value else _hebrewWordScrollPosition.value,
            baseVerse = _lexiconBaseVerse.value,
            openedFromSavedWords = _lexiconOpenedFromSavedWords.value,
            openedFromWordPage = lexiconOpenedFromWordPage,
            searchPreview = _wordSearchPreview.value,
            study = _wordStudy.value,
            returnTab = _lexiconReturnTab.value
        )
        _selectedGreekWord.value = null
        _selectedHebrewWord.value = null
        _lexiconBaseVerse.value = null
        // Its "Return to … word", if up, waits with it (see rearmWordPageBelow): the new page has none yet.
        _lexiconReturnTab.value = null
    }

    // The word page [tab] shows: the open one, else the one below it, opened again as it was; the
    // Reader when there's neither, rather than an empty page.
    private fun wordPageTab(tab: NavTab): NavTab {
        val open = if (tab == NavTab.GREEK_WORD) _selectedGreekWord.value else _selectedHebrewWord.value
        if (open != null) return tab
        if (_selectedGreekWord.value != null || _selectedHebrewWord.value != null) return NavTab.READER
        val page = wordPagesBelow.removeLastOrNull() ?: return NavTab.READER
        lexiconLookupJob?.cancel()
        hebrewLexiconLookupJob?.cancel()
        wordSearchPreviewJob?.cancel()
        _selectedGreekWord.value = page.greek
        _selectedHebrewWord.value = page.hebrew
        if (page.greek != null) {
            _lexiconResult.value = page.lexiconResult
            _isLoadingLexicon.value = false
            _greekWordScrollPosition.value = page.scrollPosition
            if (page.lexiconResult == null) loadGreekLexicon(page.greek)
        }
        if (page.hebrew != null) {
            _hebrewLexiconResult.value = page.lexiconResult
            _isLoadingHebrewLexicon.value = false
            _hebrewWordScrollPosition.value = page.scrollPosition
            if (page.lexiconResult == null) loadHebrewLexicon(page.hebrew)
        }
        _lexiconBaseVerse.value = page.baseVerse
        _lexiconOpenedFromSavedWords.value = page.openedFromSavedWords
        lexiconOpenedFromWordPage = page.openedFromWordPage
        _wordSearchPreview.value = page.searchPreview
        _wordStudy.value = page.study
        // Covered before its search data came in, or a link changed since: worked out again.
        if (page.searchPreview == null || page.study == null) {
            loadWordSearchPreview(page.greek?.strongs ?: page.hebrew?.strongs, page.baseVerse, page.openedFromWordPage)
        }
        return page.tab
    }

    // A word page just closed, or was backed out of: the one below it, if there is one, can be
    // gone back to again by the Reader's "Return to … word" it had, or by the search it was in.
    // Those that can't any more are dropped.
    private fun rearmWordPageBelow() {
        while (true) {
            val below = wordPagesBelow.lastOrNull() ?: return
            if (below.returnTab != null) {
                _lexiconReturnTab.value = below.returnTab
                return
            }
            if (_searchFromWordPage.value == below.tab) return
            wordPagesBelow.removeAt(wordPagesBelow.lastIndex)
            _detours.update { it.left(Detour.WORD) }
        }
    }

    private fun loadGreekLexicon(word: GreekWord) {
        _isLoadingLexicon.value = true
        lexiconLookupJob = viewModelScope.launch {
            val result = repository.getLexiconEntry(word.strongs)
            _lexiconResult.value = result
            _isLoadingLexicon.value = false
        }
    }

    private fun loadHebrewLexicon(word: HebrewWord) {
        _isLoadingHebrewLexicon.value = true
        hebrewLexiconLookupJob = viewModelScope.launch {
            val result = repository.getHebrewLexiconEntry(word.strongs)
            _hebrewLexiconResult.value = result
            _isLoadingHebrewLexicon.value = false
        }
    }

    private fun loadWordSearchPreview(strongs: String?, verse: Verse?, fromWordPage: Boolean = false) {
        wordSearchPreviewJob?.cancel()
        _wordSearchPreview.value = null
        _wordStudy.value = null
        if (strongs.isNullOrBlank()) return
        wordSearchPreviewJob = viewModelScope.launch {
            _wordSearchPreview.value = repository.wordSearchPreview(strongs)
            _wordStudy.value = studyOf(strongs, verse, fromWordPage)
        }
    }

    // A word page's word study. One opened from a linked word wasn't tapped in a verse: the word as a
    // whole, not the sense its number has (H2617A) or one in the verse its page was opened from.
    private suspend fun studyOf(strongs: String, verse: Verse?, fromWordPage: Boolean): WordStudy? =
        if (fromWordPage) repository.wordStudy(linkNumber(strongs) ?: strongs, null) else repository.wordStudy(strongs, verse)

    /**
     * The word page's "Find every verse with this word": a new search for the word by its Strong's
     * number, in both Testaments, whose back arrow returns to the page. From the page's word
     * study, the search is narrowed to one book ([place]), or to one meaning: its word chips
     * picked, those of the others ([offChips], see WordUse) left to pick too.
     */
    fun findEveryVerseWithWord(query: String, place: BiblePlace = BiblePlace.WholeBible, offChips: Set<String> = emptySet()) {
        val wordPage = _activeTab.value.takeIf { it == NavTab.GREEK_WORD || it == NavTab.HEBREW_WORD } ?: return
        // Not the search before, if one was open under the Reader's "Return to search results", nor its
        // detours.
        _searchReturnAvailable.value = false
        searchDetoursBelow.clear()
        _detours.update { it.without(Detour.SEARCH) }
        endSearchSession()
        _searchPlace.value = place
        _searchFromWordPage.value = wordPage
        _searchQuery.value = query
        addToSearchHistory(query)
        // Results to read, not a keyboard.
        _suppressNextSearchAutofocus.value = true
        searchJob = viewModelScope.launch {
            if (offChips.isNotEmpty()) {
                _isSearching.value = true
                // What the meaning's verses were found by, without the others: the words to pick.
                val meaning = repository.searchBible(query, disabledSources = offChips)
                _searchPicked.value = meaning.hits.flatMapTo(HashSet()) { it.matched }
            }
            performSearch(query)
        }
        selectTab(NavTab.SEARCH)
    }

    // ---- Your links between Greek and Hebrew words (see WordLink) ----

    /**
     * Opens the page of [word], a word linked to the open page's (חֶסֶד on eleos's page), over it:
     * its back comes back to this page, as it was.
     */
    fun openLinkedWord(word: LinkedWord) {
        val base = _lexiconBaseVerse.value
        // By its main sense's number, as a word tapped in the Reader is, for its lexicon entry.
        if (word.number.startsWith("G")) {
            selectGreekWord(
                GreekWord(greek = word.word, transliteration = word.transliteration, englishGloss = word.meaning, strongs = word.senseKey),
                baseVerse = base,
                openedFromWordPage = true
            )
        } else {
            selectHebrewWord(
                HebrewWord(hebrew = word.word, transliteration = word.transliteration, englishGloss = word.meaning, strongs = word.senseKey),
                baseVerse = base,
                openedFromWordPage = true
            )
        }
    }

    // A word page opened from another's linked words: back is to that page, as it was.
    private fun backToWordPageBelow(): Boolean {
        if (!lexiconOpenedFromWordPage) return false
        val below = wordPagesBelow.lastOrNull() ?: return false
        lexiconOpenedFromWordPage = false
        selectGreekWord(null)
        selectHebrewWord(null)
        selectTab(below.tab)
        return true
    }

    /**
     * The Greek words, or Hebrew ones when [hebrew], that [query] names (by letters, transliteration,
     * Strong's number or meaning), for linking one to the open word page's word.
     */
    suspend fun wordsToLink(query: String, hebrew: Boolean): List<OriginalWordCard> = repository.wordsToLink(query, hebrew)

    /** Links the open word page's word to the word of the other language numbered [other] (H2617). */
    fun linkOpenWord(other: String) = changeOpenWordLink(other, link = true)

    /** Removes your link between the open word page's word and the word numbered [other]. */
    fun unlinkOpenWord(other: String) = changeOpenWordLink(other, link = false)

    private fun changeOpenWordLink(other: String, link: Boolean) {
        val strongs = _selectedGreekWord.value?.strongs ?: _selectedHebrewWord.value?.strongs ?: return
        val number = linkNumber(strongs) ?: return
        val (greek, hebrew) = if (number.startsWith("G")) number to other else other to number
        viewModelScope.launch {
            if (link) repository.addWordLink(greek, hebrew) else repository.removeWordLink(greek, hebrew)
            // The pages under this one show their links and searches again when they're back.
            wordPagesBelow.forEach { it.searchPreview = null; it.study = null }
            refreshWordSearchPreview()
        }
    }

    // The open word page's links and what its search finds, again, without blanking them meanwhile.
    private fun refreshWordSearchPreview() {
        val strongs = _selectedGreekWord.value?.strongs ?: _selectedHebrewWord.value?.strongs ?: return
        val verse = _lexiconBaseVerse.value
        val fromWordPage = lexiconOpenedFromWordPage
        wordSearchPreviewJob?.cancel()
        wordSearchPreviewJob = viewModelScope.launch {
            val preview = repository.wordSearchPreview(strongs)
            val study = studyOf(strongs, verse, fromWordPage)
            _wordSearchPreview.value = preview
            _wordStudy.value = study
        }
    }

    // Opens GreekWordScreen for this word — same "land on a full page,
    // fetch lazily" shape as CrossReferenceScreen/openCrossReferences.
    // Passing null instead clears the selection without switching tabs
    // (used internally by closeGreekWordPage(), and safe to leave as a
    // dedicated no-op path for any future non-navigating "just clear it"
    // caller); baseVerse is only meaningful on that real-selection path.
    fun selectGreekWord(
        greekWord: GreekWord?,
        baseVerse: Verse? = null,
        openedFromSavedWords: Boolean = false,
        openedFromWordPage: Boolean = false
    ) {
        // A word tapped on a detour from another word's page: that page waits below this one.
        if (greekWord != null) coverOpenWordPage()
        _selectedGreekWord.value = greekWord
        lexiconLookupJob?.cancel()
        _lexiconResult.value = null
        _isLoadingLexicon.value = false
        if (greekWord == null) return
        if (baseVerse != null) _lexiconBaseVerse.value = baseVerse
        _lexiconOpenedFromSavedWords.value = openedFromSavedWords
        lexiconOpenedFromWordPage = openedFromWordPage

        _greekWordScrollPosition.value = 0
        loadGreekLexicon(greekWord)
        loadWordSearchPreview(greekWord.strongs, baseVerse, openedFromWordPage)
        // Each word page a step of the trail, closed (or its banner dismissed) to go back from it.
        _detours.update { it.began(Detour.WORD) }
        selectTab(NavTab.GREEK_WORD)
    }

    // GreekWordScreen's own back button — mirrors endCrossReferenceSession()
    // + selectTab(READER) when opened from Reader (the common case), or
    // reopens Saved Words without touching Reader at all when that's where
    // this detour started (see _lexiconOpenedFromSavedWords's doc) — Search
    // is hardcoded as the tab underneath since Saved Words is only ever
    // reachable from there today.
    fun closeGreekWordPage() {
        // A Return to the page still putting the Reader back does that first.
        finishReaderRestore()
        _detours.update { it.left(Detour.WORD) }
        if (backToWordPageBelow()) return
        selectGreekWord(null)
        if (_lexiconOpenedFromSavedWords.value) {
            _lexiconOpenedFromSavedWords.value = false
            openSavedWordsScreen()
            // Search is only reactivated here as the tab underneath Saved
            // Words (see this function's doc) — same "don't steal the
            // keyboard from a screen the user isn't actually looking at"
            // reasoning as returnToSearchResults().
            _suppressNextSearchAutofocus.value = true
            selectTab(NavTab.SEARCH)
        } else {
            jumpToLexiconBaseVerse()
            selectTab(NavTab.READER)
        }
        rearmWordPageBelow()
    }

    // Bookmark toggle for GreekWordScreen's Save action — see
    // BibleRepository.toggleSavedWord's doc. sourceBook/Chapter/Verse come
    // from _lexiconBaseVerse (the verse this lookup was opened from), the
    // same anchor closeGreekWordPage uses to jump back.
    fun toggleSaveCurrentGreekWord() {
        val word = _selectedGreekWord.value ?: return
        val foundEntry = (_lexiconResult.value as? LexiconLookupResult.Found)?.entry
        val baseVerse = _lexiconBaseVerse.value
        viewModelScope.launch {
            repository.toggleSavedWord(
                SavedWordItem(
                    language = SavedWordLanguage.GREEK,
                    word = word.greek,
                    transliteration = word.transliteration,
                    gloss = word.englishGloss.ifBlank { foundEntry?.gloss.orEmpty() },
                    definition = foundEntry?.definition.orEmpty(),
                    morphology = word.morphology,
                    strongs = word.strongs,
                    sourceBook = baseVerse?.book.orEmpty(),
                    sourceChapter = baseVerse?.chapter ?: 0,
                    sourceVerse = baseVerse?.number ?: 0
                )
            )
        }
    }

    fun selectHebrewWord(
        hebrewWord: HebrewWord?,
        baseVerse: Verse? = null,
        openedFromSavedWords: Boolean = false,
        openedFromWordPage: Boolean = false
    ) {
        // See selectGreekWord.
        if (hebrewWord != null) coverOpenWordPage()
        _selectedHebrewWord.value = hebrewWord
        hebrewLexiconLookupJob?.cancel()
        _hebrewLexiconResult.value = null
        _isLoadingHebrewLexicon.value = false
        if (hebrewWord == null) return
        if (baseVerse != null) _lexiconBaseVerse.value = baseVerse
        _lexiconOpenedFromSavedWords.value = openedFromSavedWords
        lexiconOpenedFromWordPage = openedFromWordPage

        _hebrewWordScrollPosition.value = 0
        loadHebrewLexicon(hebrewWord)
        loadWordSearchPreview(hebrewWord.strongs, baseVerse, openedFromWordPage)
        // See selectGreekWord.
        _detours.update { it.began(Detour.WORD) }
        selectTab(NavTab.HEBREW_WORD)
    }

    // Bookmark toggle for HebrewWordScreen's Save action — mirrors
    // toggleSaveCurrentGreekWord above.
    fun toggleSaveCurrentHebrewWord() {
        val word = _selectedHebrewWord.value ?: return
        val foundEntry = (_hebrewLexiconResult.value as? LexiconLookupResult.Found)?.entry
        val baseVerse = _lexiconBaseVerse.value
        viewModelScope.launch {
            repository.toggleSavedWord(
                SavedWordItem(
                    language = SavedWordLanguage.HEBREW,
                    word = word.hebrew,
                    transliteration = word.transliteration,
                    gloss = word.englishGloss.ifBlank { foundEntry?.gloss.orEmpty() },
                    definition = foundEntry?.definition.orEmpty(),
                    morphology = word.morphology,
                    strongs = word.strongs,
                    sourceBook = baseVerse?.book.orEmpty(),
                    sourceChapter = baseVerse?.chapter ?: 0,
                    sourceVerse = baseVerse?.number ?: 0
                )
            )
        }
    }

    // Mirrors closeGreekWordPage's origin-aware branch above.
    fun closeHebrewWordPage() {
        finishReaderRestore()
        _detours.update { it.left(Detour.WORD) }
        if (backToWordPageBelow()) return
        selectHebrewWord(null)
        if (_lexiconOpenedFromSavedWords.value) {
            _lexiconOpenedFromSavedWords.value = false
            openSavedWordsScreen()
            // See closeGreekWordPage's matching comment.
            _suppressNextSearchAutofocus.value = true
            selectTab(NavTab.SEARCH)
        } else {
            jumpToLexiconBaseVerse()
            selectTab(NavTab.READER)
        }
        rearmWordPageBelow()
    }

    // Shared by closeGreekWordPage/closeHebrewWordPage: spotlight-jump back
    // to the verse the lookup was opened from — across book/chapter if a
    // followed citation moved the Reader elsewhere (see _lexiconBaseVerse's
    // doc) — via the same real "jump to verse X" path used by
    // cross-reference/search jumps (see jumpToVerse's doc), rather than just
    // poking focusedVerseNumber. A no-op if somehow no base verse was
    // recorded, rather than forcing a jump to nothing.
    private fun jumpToLexiconBaseVerse() {
        val base = _lexiconBaseVerse.value
        _lexiconBaseVerse.value = null
        if (base != null) {
            jumpToVerse(base.book, base.chapter, base.number)
            _isBlurModeEnabled.value = false
        }
    }

    // Which screen Cross References was opened from: Reader (a verse's
    // cross-reference marker) or Verse Scroll (its links button). Leaving
    // the page goes back there.
    private var crossReferenceOrigin = NavTab.READER

    // Reader's own position when Cross References was opened from somewhere
    // else — the source verse then isn't a place the Reader ever was, so
    // the detour restores this instead (see returnToCrossReferences).
    private val _crossReferenceReaderAnchor = MutableStateFlow<ReaderScrollAnchor?>(null)

    // Ends the session once a closed page is off screen (see
    // closeCrossReferences). Following a reference on the page before then
    // keeps the session instead (see keepCrossReferences); anything else
    // that needs what's below it ends it then and there (see
    // settleCrossReferences).
    private var crossReferenceSessionEndJob: Job? = null

    // The open list's lookup, dropped if the list is left before it's in.
    private var crossReferenceListJob: Job? = null

    // A list opened from a verse a list's banner is up on — one reached by
    // following a reference, its own references opened (backlog 65): a
    // detour of its own. The list before it waits here, newest last, as it
    // was, to be back with its banner once this one is over (see
    // endCrossReferenceSession) — so Back goes back through every list
    // followed, not just the last.
    private class CrossReferenceDetour(
        val list: List<CrossReferenceItem>?,
        val source: Verse?,
        val origin: NavTab,
        val readerAnchor: ReaderScrollAnchor?,
        val scrollIndex: Int,
        val scrollOffset: Int,
        val lastTapped: String?
    )

    // Opens CrossReferenceScreen for this verse — same shape as a search:
    // fetch the list, land on the page. Remember the verse the xrefs were
    // opened *from*, independent of _selectedVerse — the dagger marker
    // (onCrossReferenceMarkerClick) opens xrefs without ever selecting the
    // verse.
    // [known]: its list, already looked up (see followLink).
    fun openCrossReferences(verse: Verse, origin: NavTab = NavTab.READER, known: List<CrossReferenceItem>? = null) {
        finishReaderRestore()
        pauseForSomethingElse()
        settleCrossReferences()
        if (_crossReferenceReturnAvailable.value) {
            crossReferenceDetoursBelow += CrossReferenceDetour(
                list = _crossReferenceList.value,
                source = _crossReferenceSourceVerse.value,
                origin = crossReferenceOrigin,
                readerAnchor = _crossReferenceReaderAnchor.value,
                scrollIndex = _crossReferenceScrollIndex.value,
                scrollOffset = _crossReferenceScrollOffset.value,
                lastTapped = _crossReferenceLastTappedKey.value
            )
            // This list's own banner is up once a reference is followed from it.
            _crossReferenceReturnAvailable.value = false
        }
        // On two pages it opens over the list beside the chapter, which is back once it's closed; over another
        // verse's cross references with none followed, in their place.
        val over = _activeTab.value.takeIf { twoPages && it.opensBeside }
        if (over == NavTab.CROSS_REFERENCES) _detours.update { it.left(Detour.CROSS_REFERENCES) }
        if (twoPages) _selectedVerse.value = null
        _detours.update { it.began(Detour.CROSS_REFERENCES) }
        if (over != NavTab.CROSS_REFERENCES) crossReferenceOrigin = over ?: origin
        _crossReferenceReaderAnchor.value = null
        if (origin != NavTab.READER) captureReaderSourceVerseIfNeeded(_crossReferenceReaderAnchor)
        _crossReferenceSourceVerse.value = verse
        // Reset to "loading" (null) rather than leaving a previous verse's
        // list on screen — otherwise re-opening for a different verse
        // could briefly show the old list under the new source-verse
        // header until the fetch below resolves.
        _crossReferenceList.value = known
        _crossReferenceScrollIndex.value = 0
        _crossReferenceScrollOffset.value = 0
        _crossReferenceLastTappedKey.value = null
        crossReferenceListJob?.cancel()
        if (known == null) crossReferenceListJob = viewModelScope.launch {
            _crossReferenceList.value = linksOf(verse)
        }
        selectTab(NavTab.CROSS_REFERENCES)
    }

    /** The verses [verse] goes with, for its cross references, and for the page with its colors beside the chapter. */
    suspend fun linksOf(verse: Verse): List<CrossReferenceItem> =
        repository.getCrossReferences(verse.book, verse.chapter, verse.number)

    /**
     * One of [verse]'s [links] tapped under its colors, beside the chapter: gone to, with the list of them all
     * beside it from there, as if it had been tapped on that.
     */
    fun followLink(verse: Verse, links: List<CrossReferenceItem>, link: CrossReferenceItem) {
        openCrossReferences(verse, known = links)
        _crossReferenceScrollIndex.value = links.indexOf(link).coerceAtLeast(0)
        navigateToCrossReference(link.targetBook, link.targetChapter, link.targetVerse)
    }

    // Hops back to CrossReferenceScreen from the Reader's "Return to cross
    // references" banner — same scroll position, same list. Mirrors
    // returnToSearchResults(). The banner's Return button, and system back
    // (backlog 65: the list first, then the verse it was opened from).
    // See returnToStudied's doc (MainViewModel.kt) for why this restores
    // currentBook/currentChapter — same isDetourActive()/persisted-
    // resume-position bug, same fix. Doesn't consume _crossReferenceSourceVerse
    // — endCrossReferenceSession still needs it for a full exit from the
    // cross-reference session later.
    fun returnToCrossReferences() {
        settleCrossReferences()
        leaveReaderThenRestore(NavTab.CROSS_REFERENCES) {
            _crossReferenceReturnAvailable.value = false
            val anchor = _crossReferenceReaderAnchor.value
            if (anchor != null) jumpToVerse(anchor.book, anchor.chapter, anchor.verse, focusVerse = false)
            else _crossReferenceSourceVerse.value?.let { jumpToVerse(it.book, it.chapter, it.number) }
        }
    }

    // The page's own back arrow, and system back on it: back to whichever
    // screen opened it, where the list before it, if this one was opened
    // from a verse reached by that one, shows its banner again — up as the
    // Reader comes back, its list put back once this page is gone. With no
    // list before it, no banner is left behind to a list that's gone. The
    // session ends only once the page is off screen (tab changes are
    // animated) — ended first, it emptied the page while it was still
    // fading out.
    fun closeCrossReferences() {
        // Its page already going: the one tap is enough.
        if (crossReferenceSessionEndJob != null) return
        selectTab(crossReferenceOrigin)
        _detours.update { it.left(Detour.CROSS_REFERENCES) }
        _crossReferenceReturnAvailable.value = crossReferenceDetoursBelow.isNotEmpty()
        crossReferenceSessionEndJob = viewModelScope.launch {
            delay(TAB_CHANGE_MS)
            crossReferenceSessionEndJob = null
            endCrossReferenceSession()
        }
    }

    // A closed list's page still going (see closeCrossReferences): its
    // session ended now, the list before it back, for something done with that.
    private fun settleCrossReferences() {
        val job = crossReferenceSessionEndJob ?: return
        job.cancel()
        crossReferenceSessionEndJob = null
        endCrossReferenceSession()
    }

    // A reference followed on a closed list's page as it goes: that list
    // stays after all.
    private fun keepCrossReferences() {
        val job = crossReferenceSessionEndJob ?: return
        job.cancel()
        crossReferenceSessionEndJob = null
        _detours.update { it.began(Detour.CROSS_REFERENCES) }
    }

    // Ends the newest cross-reference session: list, source verse, scroll
    // position, everything reset — or, when its list was opened from a
    // verse reached by following another's, that one put back as it was,
    // banner up. Called once the user has left CrossReferenceScreen
    // (closeCrossReferences), or by a banner's Cancel (dismissDetours).
    private fun endCrossReferenceSession() {
        crossReferenceListJob?.cancel()
        crossReferenceListJob = null
        val below = crossReferenceDetoursBelow.removeLastOrNull()
        crossReferenceOrigin = below?.origin ?: NavTab.READER
        _crossReferenceReaderAnchor.value = below?.readerAnchor
        _crossReferenceList.value = below?.list
        _crossReferenceSourceVerse.value = below?.source
        _crossReferenceScrollIndex.value = below?.scrollIndex ?: 0
        _crossReferenceScrollOffset.value = below?.scrollOffset ?: 0
        _crossReferenceLastTappedKey.value = below?.lastTapped
        _crossReferenceReturnAvailable.value = below != null
    }

    fun toggleCompletedVerse(book: String, chapter: Int, verse: Int) {
        viewModelScope.launch {
            repository.toggleCompletedVerse(book, chapter, verse)
        }
    }

    /**
     * A change that can be taken back, while its message shows: to what's studied (a verse
     * unmarked by a long-press, a chapter marked or unmarked, everything cleared), or a note
     * deleted. [id] tells one from the next.
     */
    class ChangeUndo(val id: Long, val message: String, internal val undo: suspend () -> Unit)

    private val _changeUndo = MutableStateFlow<ChangeUndo?>(null)
    val changeUndo: StateFlow<ChangeUndo?> = _changeUndo.asStateFlow()
    private var changeUndoCount = 0L

    private fun offerChangeUndo(message: String, undo: suspend () -> Unit) {
        _changeUndo.value = ChangeUndo(++changeUndoCount, message, undo)
    }

    fun undoChange(id: Long) {
        val change = _changeUndo.value?.takeIf { it.id == id } ?: return
        _changeUndo.value = null
        viewModelScope.launch { change.undo() }
    }

    fun dismissChangeUndo(id: Long) {
        if (_changeUndo.value?.id == id) _changeUndo.value = null
    }

    /** The end of a chapter's "Mark … studied": the verses of it not yet studied, marked. */
    fun markChapterStudied(book: String, chapter: Int) {
        viewModelScope.launch {
            val verses = (1..repository.getVerseCount(book, chapter)).toList()
            val added = repository.markCompletedVerses(book, chapter, verses)
            if (added.isNotEmpty()) offerChangeUndo("Marked $book $chapter studied") { repository.unmarkCompletedVerses(added) }
        }
    }

    /** Every studied verse of the chapter, unmarked. */
    fun unmarkChapterStudied(book: String, chapter: Int) {
        viewModelScope.launch {
            val removed = repository.unmarkCompletedChapter(book, chapter)
            if (removed.isNotEmpty()) offerChangeUndo("Unmarked $book $chapter") { repository.restoreCompletedVerses(removed) }
        }
    }

    /** The Studied page's "Start over": no verse studied any more. */
    fun clearAllStudied() {
        viewModelScope.launch {
            val removed = repository.clearAllCompletedVerses()
            if (removed.isNotEmpty()) {
                val count = if (removed.size == 1) "1 studied verse" else "${StudiedProgress.count(removed.size)} studied verses"
                offerChangeUndo("Cleared $count") { repository.restoreCompletedVerses(removed) }
            }
        }
    }

    // A verse can be highlighted in up to three colors (see
    // data/Highlights.kt). A swatch on the verse toolbar puts its color on
    // or takes it off; the toolbar deliberately stays open — a fresh color
    // can optionally be followed by a quick note (see addHighlightQuickNote)
    // right in the same toolbar, without a separate detour into the full
    // Note Editor. Dismisses the same way any other verse-selection state
    // already does: the toolbar's own Close button, or tapping the verse
    // again.
    fun toggleHighlightColor(book: String, chapter: Int, verse: Int, colorHex: String) {
        viewModelScope.launch { repository.toggleHighlightColor(book, chapter, verse, colorHex) }
    }

    fun addHighlightColor(book: String, chapter: Int, verse: Int, colorHex: String) {
        viewModelScope.launch { repository.addHighlightColor(book, chapter, verse, colorHex) }
    }

    fun removeHighlightColor(book: String, chapter: Int, verse: Int, colorHex: String) {
        viewModelScope.launch { repository.removeHighlightColor(book, chapter, verse, colorHex) }
    }

    // Clear: every color off the verse, and the toolbar closes.
    fun clearHighlight(book: String, chapter: Int, verse: Int) {
        viewModelScope.launch {
            repository.removeHighlight(book, chapter, verse)
            _selectedVerse.value = null
        }
    }

    // "Add a quick note" row on the verse action toolbar, shown once a
    // highlight is active and the verse has no notes yet — creates a real
    // NoteItem (tagged with the highlight color's own label, linked to this
    // verse) rather than a separate, duplicate content store, and links it
    // back via HighlightItem.noteId so the Highlighted Verses browser can
    // show a preview of it. Kept out of the full Note Editor screen
    // deliberately: this is meant to stay a one-line "why did I mark this"
    // comment, not a detour into title/tags/full editor for what's usually
    // a single sentence.
    fun addHighlightQuickNote(
        book: String,
        chapter: Int,
        verse: Int,
        verseText: String,
        colorHex: String,
        colorLabel: String,
        noteText: String
    ) {
        val trimmed = noteText.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val noteId = System.currentTimeMillis()
            repository.saveNote(
                id = noteId,
                title = "",
                text = trimmed,
                noteDate = "",
                refs = listOf(NoteReference(book, chapter, verse, verseText)),
                tags = listOf("Highlighted Verse", colorLabel)
            )
            // The note belongs to that one color of the verse's highlight.
            repository.addHighlightColor(book, chapter, verse, colorHex, noteId = noteId)
        }
    }

    // Rename a highlight color's label — the one piece of the old "Manage
    // Highlight Colors" flow kept after the rest (add/delete/enable-disable)
    // was removed in favor of the fixed palette; see model/HighlightColors.kt.
    fun renameHighlightColor(colorHex: String, newLabel: String) {
        viewModelScope.launch { repository.renameHighlightColor(colorHex, newLabel) }
    }

    // Which tab NoteReaderScreen was opened from — the Notes tab (tapping a
    // note card there) or straight from Reader (the verse action toolbar's
    // "View notes", when a verse has exactly one existing note and there's
    // no need to detour through the Notes list at all). returnToNote()
    // needs this: following a verse mention out of a note that was opened
    // the second way, then coming back, previously always switched to the
    // Notes tab regardless — dropping the user somewhere they'd never
    // actually visited instead of back on Reader where they started.
    private val _noteReaderOriginTab = MutableStateFlow(NavTab.NOTES)

    fun openNoteReader(note: NoteItem, originTab: NavTab = NavTab.NOTES) {
        _noteReaderOriginTab.value = originTab
        _noteToRead.value = note
    }

    fun closeNoteReader() {
        _noteToRead.value = null
    }

    /**
     * The note page's own back (its arrow, the phone's Back, or Edit): the page closed. Over the Reader
     * or Verse Scroll, come back to by "Return to note", that's where its detour started, so it's over
     * (backlog 65): the Reader is back on the verse it went back to, and the detour before it, if any,
     * shows its banner. Over Notes, it's over once Notes is left (see backToNotesSourceVerse).
     */
    fun leaveNoteReader() {
        finishReaderRestore()
        val detourOver = _noteToRead.value != null && _noteReaderOriginTab.value != NavTab.NOTES &&
            _noteReturnItem.value == null && _notesSourceVerse.value != null
        closeNoteReader()
        if (detourOver) endNoteDetour()
    }

    // A widget shortcut lands on its own destination, so the pages that
    // slide up over the tabs close first: a note being written or read, Tags,
    // Saved Words, the book picker, a word or verse-mention preview. Left open
    // from before the app went to the background, they covered the very tab
    // the shortcut had just opened. A note being written is saved as it is
    // (closing it saves it, as Back does), with any verses picked for it so
    // far if + Verse had it picking in the Reader.
    fun closePagesOverTabs() {
        if (_readerPickMode.value != ReaderPickMode.NONE) finishPicking()
        if (_noteDraft.value != null) closeNoteEditor()
        closeNoteReader()
        closeTagsScreen()
        closeSavedWordsScreen()
        setShowBookPicker(false)
        dismissEnglishWordSheet()
        closeVerseMentionPreview()
    }

    // Opens the editor directly for a single known verse (from the verse
    // action toolbar's "Add note" / "Add another note") or an existing note
    // (edit). Mirrors Capacitor's startNewNote(b,c,v) / openNoteEditor(note).
    // There is deliberately no "no-args" fallback that guesses a verse from
    // current reader position — that was the source of the Genesis 1:1
    // default bug. Starting a note with no specific verse in mind now always
    // goes through startNotePicking() below, matching Capacitor's
    // startNewNoteFromScratch().
    fun openNoteEditor(note: NoteItem? = null, defaultVerse: Verse? = null) {
        val item = note ?: defaultVerse?.let { v ->
            NoteItem(
                id = 0,
                text = "",
                noteDate = todayDateString(),
                refs = listOf(NoteReference(v.book, v.chapter, v.number, v.text)),
                tags = emptyList()
            )
        } ?: return
        startDraft(item)
        _showNoteEditor.value = true
    }

    // How long after a change stops a note being written is saved.
    private val noteAutosaveMs = 800L
    private val draftSaving = Mutex()
    private var draftWatch: Job? = null

    // A note opened to write in, saved a moment after each change to it stops.
    private fun startDraft(item: NoteItem) {
        val draft = NoteDraft(item)
        _noteDraft.value = draft
        draftWatch?.cancel()
        draftWatch = viewModelScope.launch {
            snapshotFlow { draft.key() }.drop(1).collectLatest {
                delay(noteAutosaveMs)
                saveDraft(draft)
            }
        }
    }

    // Saves what's written, unless it's nothing or nothing's changed since the last save. A new note
    // gets its id the first time, kept for every save after.
    private suspend fun saveDraft(draft: NoteDraft) = draftSaving.withLock {
        if (draft.isEmpty()) return@withLock
        val key = draft.key()
        if (key == draft.savedKey) return@withLock
        val body = draft.body.note
        val refs = draft.refs.map { repository.resolveNoteReference(it) }
        draft.id = repository.saveNote(
            id = draft.id,
            title = draft.title,
            text = body.plainText(),
            noteDate = draft.date,
            refs = refs,
            tags = draft.tags,
            richText = body.toDocument().toJson()
        )
        draft.savedKey = key
    }

    /**
     * Back from the note being written: it's saved and the page closes. Emptied, a note there before
     * goes (with Undo), and one started now just isn't kept.
     */
    fun closeNoteEditor() {
        _showNoteEditor.value = false
        val draft = _noteDraft.value ?: return
        endDraft()
        viewModelScope.launch {
            if (!draft.isEmpty()) {
                saveDraft(draft)
                return@launch
            }
            val removed = draftSaving.withLock { if (draft.id > 0) repository.deleteNote(draft.id) else null } ?: return@launch
            if (!draft.isNew) offerChangeUndo("Empty note deleted") { repository.restoreNote(removed) }
        }
    }

    private fun endDraft() {
        draftWatch?.cancel()
        draftWatch = null
        _noteDraft.value = null
        _selectedVerse.value = null
    }

    /** The menu's Discard changes: the note back as it was opened; one started now, not kept. */
    fun discardNoteDraft() {
        _showNoteEditor.value = false
        val draft = _noteDraft.value ?: return
        endDraft()
        viewModelScope.launch {
            draftSaving.withLock {
                if (draft.isNew) {
                    if (draft.id > 0) repository.deleteNote(draft.id)
                } else {
                    repository.restoreNote(draft.original)
                }
            }
        }
    }

    /** The menu's Delete note: saved as it stands first, so Undo brings back the latest. */
    fun deleteNoteDraft() {
        _showNoteEditor.value = false
        val draft = _noteDraft.value ?: return
        endDraft()
        viewModelScope.launch {
            if (!draft.isEmpty()) saveDraft(draft)
            val removed = draftSaving.withLock { if (draft.id > 0) repository.deleteNote(draft.id) else null } ?: return@launch
            val name = removed.title.ifBlank { "Note" }
            offerChangeUndo("Deleted \u201c${name.take(40)}\u201d") { repository.restoreNote(removed) }
        }
    }

    /** A tick box on the note page ticked or unticked: the note saved with it. */
    fun toggleNoteCheck(note: NoteItem, para: Int) {
        viewModelScope.launch {
            val body = NoteEditing.toggleChecked(NoteDraft.bodyOf(note), para)
            repository.saveNote(note.id, note.title, body.plainText(), note.noteDate, note.refs, note.tags, body.toDocument().toJson())
        }
    }

    // ---- Reader "picking mode" — the banner overlay that lets the user tap
    // verses directly in the Reader instead of guessing one. Two independent
    // uses, mirroring Capacitor's pickingMode (notes) and selectMode
    // (studied), which share the same banner-over-Reader mechanic but never
    // run at the same time. ----

    private val _readerPickMode = MutableStateFlow(ReaderPickMode.NONE)
    val readerPickMode: StateFlow<ReaderPickMode> = _readerPickMode.asStateFlow()

    private val _pickBannerMessage = MutableStateFlow("")
    val pickBannerMessage: StateFlow<String> = _pickBannerMessage.asStateFlow()

    // Verses tapped so far in the current note-picking session. Held
    // separately from the note being written so Cancel can discard them without
    // touching a draft that's being resumed (see pickModeResumesEditor).
    private val _pickedNoteRefs = MutableStateFlow<List<NoteReference>>(emptyList())
    val pickedNoteRefs: StateFlow<List<NoteReference>> = _pickedNoteRefs.asStateFlow()

    // true when picking was entered from "+ Add another verse" inside an
    // already-open draft (editor hides, Reader shows, editor reopens with
    // the same title/text/tags plus the new ref) rather than from the Notes
    // tab's "+" (brand-new blank draft). Mirrors the two different
    // pickingMode entry points in Capacitor: startNewNoteFromScratch() vs
    // the neAddRef click handler.
    private var pickModeResumesEditor = false
    private var pickBannerResetJob: Job? = null

    // Session-only bookkeeping for STUDY_PICK: verses toggled ON during the
    // *current* pick-mode session. Needed because completedVerses is a
    // global DB-backed list — a verse can already be "completed" going into
    // this session (e.g. tapped previously, or long-pressed to start), so
    // checking wasCompleted alone can't tell whether THIS session still has
    // other verses selected. The banner should auto-close (matching
    // Capacitor's single-tap quick-toggle via long-press) only once this
    // session's own selection count returns to zero, not just because any
    // one previously-selected verse got unmarked while others remain.
    private val studyPickSessionVerses = mutableSetOf<Triple<String, Int, Int>>()

    private fun setPickBanner(message: String, revertTo: String) {
        _pickBannerMessage.value = message
        pickBannerResetJob?.cancel()
        pickBannerResetJob = viewModelScope.launch {
            delay(1400)
            _pickBannerMessage.value = revertTo
        }
    }

    /** Notes tab "+": a new note, open to write in, dated today; verses are added from inside it (+ Verse). */
    fun startNewNote() {
        openNoteEditor(NoteItem(id = 0, noteDate = todayDateString()))
    }

    // "+ Verse" on the note being written: the page steps aside for the Reader to pick verses in,
    // the note kept as it is (and saved now, in case the app's closed meanwhile), and comes back
    // with them added.
    fun addVerseToDraft() {
        val draft = _noteDraft.value ?: return
        viewModelScope.launch { saveDraft(draft) }
        pickBannerResetJob?.cancel()
        pickModeResumesEditor = true
        _pickedNoteRefs.value = emptyList()
        _showNoteEditor.value = false
        _pickBannerMessage.value = "Adding to note \u2014 tap a verse"
        _readerPickMode.value = ReaderPickMode.NOTE_PICK
        _isBlurModeEnabled.value = false
        clearVerseFocus()
        selectTab(NavTab.READER)
    }

    // Studied tab "+ Select" — mark verses studied by tapping them in the
    // Reader. Matches enterSelectMode().
    fun startStudyPicking() {
        studyPickSessionVerses.clear()
        _pickBannerMessage.value = "Tap verses to mark studied \u2014 tap again to unmark"
        _readerPickMode.value = ReaderPickMode.STUDY_PICK
        _isBlurModeEnabled.value = false
        clearVerseFocus()
        selectTab(NavTab.READER)
    }

    // Long-press on a verse in the Reader while readerPickMode == NONE.
    // Matches Capacitor's pointerdown-timer handler, which fires
    // enterSelectMode() + toggleSelectVerse() together as a single unit —
    // the long-pressed verse is toggled immediately, not left for a
    // follow-up tap. Mirrors onPickModeVerseTap's STUDY_PICK branch
    // (including the auto-close-on-unmark case) rather than calling it,
    // since at this point _readerPickMode hasn't been set to STUDY_PICK yet.
    fun startStudyPickingFromLongPress(verse: Verse) {
        _readerPickMode.value = ReaderPickMode.STUDY_PICK
        _pickBannerMessage.value = "Tap verses to mark studied \u2014 tap again to unmark"
        _isBlurModeEnabled.value = false
        studyPickSessionVerses.clear()
        clearVerseFocus()
        val key = Triple(verse.book, verse.chapter, verse.number)
        val wasCompleted = completedVerses.value.any {
            it.book == verse.book && it.chapter == verse.chapter && it.verse == verse.number
        }
        if (wasCompleted) {
            // Long-pressed an already-completed verse — nothing left
            // selected this session, so close immediately like a
            // single-verse quick-toggle, and say what happened, with an undo.
            _readerPickMode.value = ReaderPickMode.NONE
            viewModelScope.launch {
                val removed = repository.toggleCompletedVerse(verse.book, verse.chapter, verse.number) ?: return@launch
                offerChangeUndo("Unmarked ${verse.book} ${verse.chapter}:${verse.number}") {
                    repository.restoreCompletedVerses(listOf(removed))
                }
            }
        } else {
            toggleCompletedVerse(verse.book, verse.chapter, verse.number)
            studyPickSessionVerses.add(key)
        }
    }

    // Called by the Reader when a verse is tapped while readerPickMode != NONE.
    fun onPickModeVerseTap(verse: Verse) {
        when (_readerPickMode.value) {
            ReaderPickMode.NOTE_PICK -> {
                val alreadyOnDraft = pickModeResumesEditor &&
                    (_noteDraft.value?.refs?.any { it.book == verse.book && it.chapter == verse.chapter && it.verse == verse.number } == true)
                val alreadyPicked = _pickedNoteRefs.value.any {
                    it.book == verse.book && it.chapter == verse.chapter && it.verse == verse.number
                }
                val label = "${verse.book} ${verse.chapter}:${verse.number}"
                val revertTo = notePickHint()
                when {
                    alreadyPicked -> {
                        // Tapped again this session — unselect it.
                        _pickedNoteRefs.value = _pickedNoteRefs.value.filterNot {
                            it.book == verse.book && it.chapter == verse.chapter && it.verse == verse.number
                        }
                        setPickBanner("Removed $label", revertTo)
                    }
                    alreadyOnDraft -> {
                        // Already part of the draft from before this picking
                        // session (e.g. resumed via "+ Add another verse") —
                        // tapping it again removes it from the draft too.
                        _noteDraft.value?.let { draft ->
                            draft.refs = draft.refs.filterNot {
                                it.book == verse.book && it.chapter == verse.chapter && it.verse == verse.number
                            }
                        }
                        setPickBanner("Removed $label", revertTo)
                    }
                    else -> {
                        _pickedNoteRefs.value = _pickedNoteRefs.value +
                            NoteReference(verse.book, verse.chapter, verse.number, verse.text)
                        setPickBanner("Added $label", revertTo)
                    }
                }
            }
            ReaderPickMode.STUDY_PICK -> {
                val key = Triple(verse.book, verse.chapter, verse.number)
                val wasCompleted = completedVerses.value.any {
                    it.book == verse.book && it.chapter == verse.chapter && it.verse == verse.number
                }
                toggleCompletedVerse(verse.book, verse.chapter, verse.number)
                if (wasCompleted) {
                    // Unmarked this verse — remove it from this session's
                    // selection, and only auto-close once none of the
                    // verses picked during this session remain selected
                    // (not just because this one tap happened to unmark).
                    studyPickSessionVerses.remove(key)
                    if (studyPickSessionVerses.isEmpty()) {
                        _readerPickMode.value = ReaderPickMode.NONE
                    }
                } else {
                    studyPickSessionVerses.add(key)
                }
            }
            ReaderPickMode.NONE -> Unit
        }
    }

    // ---- A group printed together acts as one (backlog 56): [verses] are its verses, or one verse ----

    private fun rangeLabel(verses: List<Verse>): String {
        val first = verses.first()
        return "${first.book} ${first.chapter}:${first.number}" + if (verses.size > 1) "\u2013${verses.last().number}" else ""
    }

    private fun isStudied(v: Verse) = completedVerses.value.any { it.book == v.book && it.chapter == v.chapter && it.verse == v.number }

    /** A color on all of [verses], or off them all if it's on the first. */
    fun toggleHighlightColorOn(verses: List<Verse>, colorHex: String) {
        val first = verses.firstOrNull() ?: return
        if (verses.size == 1) return toggleHighlightColor(first.book, first.chapter, first.number, colorHex)
        viewModelScope.launch {
            val on = highlights.first().onVerse(first.book, first.chapter, first.number).any { it.colorHex.equals(colorHex, ignoreCase = true) }
            for (v in verses) {
                if (on) repository.removeHighlightColor(v.book, v.chapter, v.number, colorHex)
                else repository.addHighlightColor(v.book, v.chapter, v.number, colorHex)
            }
        }
    }

    /** Every color off all of [verses], and the toolbar closes. */
    fun clearHighlights(verses: List<Verse>) {
        viewModelScope.launch {
            for (v in verses) repository.removeHighlight(v.book, v.chapter, v.number)
            _selectedVerse.value = null
        }
    }

    /** A quick note on all of [verses], one note for them all, with their color. */
    fun addHighlightQuickNote(verses: List<Verse>, colorHex: String, colorLabel: String, noteText: String) {
        val first = verses.firstOrNull() ?: return
        if (verses.size == 1) return addHighlightQuickNote(first.book, first.chapter, first.number, first.text, colorHex, colorLabel, noteText)
        val trimmed = noteText.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val noteId = System.currentTimeMillis()
            repository.saveNote(
                id = noteId,
                title = "",
                text = trimmed,
                noteDate = "",
                refs = verses.map { NoteReference(it.book, it.chapter, it.number, it.text) },
                tags = listOf("Highlighted Verse", colorLabel)
            )
            for (v in verses) repository.addHighlightColor(v.book, v.chapter, v.number, colorHex, noteId = noteId)
        }
    }

    /** A new note on all of [verses]. */
    fun openNoteEditor(defaultVerses: List<Verse>) {
        if (defaultVerses.size <= 1) return openNoteEditor(defaultVerse = defaultVerses.firstOrNull())
        startDraft(
            NoteItem(
                id = 0,
                text = "",
                noteDate = todayDateString(),
                refs = defaultVerses.map { NoteReference(it.book, it.chapter, it.number, it.text) },
                tags = emptyList()
            )
        )
        _showNoteEditor.value = true
    }

    /** A long press on a group: all its verses marked studied, or, if the first was, all unmarked (with an undo). */
    fun startStudyPickingFromLongPress(verses: List<Verse>) {
        if (verses.size <= 1) return verses.firstOrNull()?.let { startStudyPickingFromLongPress(it) } ?: Unit
        _readerPickMode.value = ReaderPickMode.STUDY_PICK
        _pickBannerMessage.value = "Tap verses to mark studied \u2014 tap again to unmark"
        _isBlurModeEnabled.value = false
        studyPickSessionVerses.clear()
        clearVerseFocus()
        if (isStudied(verses.first())) {
            _readerPickMode.value = ReaderPickMode.NONE
            val label = rangeLabel(verses)
            viewModelScope.launch {
                val removed = verses.filter(::isStudied).mapNotNull { repository.toggleCompletedVerse(it.book, it.chapter, it.number) }
                if (removed.isNotEmpty()) offerChangeUndo("Unmarked $label") { repository.restoreCompletedVerses(removed) }
            }
        } else {
            for (v in verses) {
                if (!isStudied(v)) toggleCompletedVerse(v.book, v.chapter, v.number)
                studyPickSessionVerses.add(Triple(v.book, v.chapter, v.number))
            }
        }
    }

    /** A tap on a group while picking verses: all its verses added (or marked), or taken off if the first was. */
    fun onPickModeVersesTap(verses: List<Verse>) {
        if (verses.size <= 1) return verses.firstOrNull()?.let { onPickModeVerseTap(it) } ?: Unit
        fun NoteReference.isOneOf() = verses.any { it.book == book && it.chapter == chapter && it.number == verse }
        when (_readerPickMode.value) {
            ReaderPickMode.NOTE_PICK -> {
                val draftRefs = if (pickModeResumesEditor) _noteDraft.value?.refs.orEmpty() else emptyList()
                fun has(v: Verse) = (_pickedNoteRefs.value + draftRefs).any { it.book == v.book && it.chapter == v.chapter && it.verse == v.number }
                val label = rangeLabel(verses)
                val revertTo = notePickHint()
                if (has(verses.first())) {
                    _pickedNoteRefs.value = _pickedNoteRefs.value.filterNot { it.isOneOf() }
                    if (pickModeResumesEditor) _noteDraft.value?.let { draft -> draft.refs = draft.refs.filterNot { it.isOneOf() } }
                    setPickBanner("Removed $label", revertTo)
                } else {
                    _pickedNoteRefs.value = _pickedNoteRefs.value +
                        verses.filterNot(::has).map { NoteReference(it.book, it.chapter, it.number, it.text) }
                    setPickBanner("Added $label", revertTo)
                }
            }
            ReaderPickMode.STUDY_PICK -> {
                val wasStudied = isStudied(verses.first())
                for (v in verses) {
                    if (isStudied(v) == wasStudied) toggleCompletedVerse(v.book, v.chapter, v.number)
                    val key = Triple(v.book, v.chapter, v.number)
                    if (wasStudied) studyPickSessionVerses.remove(key) else studyPickSessionVerses.add(key)
                }
                if (wasStudied && studyPickSessionVerses.isEmpty()) _readerPickMode.value = ReaderPickMode.NONE
            }
            ReaderPickMode.NONE -> Unit
        }
    }

    private fun notePickHint() = if (pickModeResumesEditor) "Adding to note \u2014 tap a verse"
        else "Tap verses to add \u2014 or tap Done to write without one"

    /** The banner's Whole chapter: the chapter on the page added to the note as one passage ("John 3"), or taken off. */
    fun pickWholeChapter() {
        if (_readerPickMode.value != ReaderPickMode.NOTE_PICK) return
        val book = _currentBook.value
        val chapter = _currentChapter.value
        fun isIt(r: NoteReference) = r.book == book && r.chapter == chapter && r.verse == 0
        val draft = _noteDraft.value
        when {
            _pickedNoteRefs.value.any(::isIt) -> {
                _pickedNoteRefs.value = _pickedNoteRefs.value.filterNot(::isIt)
                setPickBanner("Removed $book $chapter", notePickHint())
            }
            pickModeResumesEditor && draft != null && draft.refs.any(::isIt) -> {
                draft.refs = draft.refs.filterNot(::isIt)
                setPickBanner("Removed $book $chapter", notePickHint())
            }
            else -> {
                _pickedNoteRefs.value = _pickedNoteRefs.value + NoteReference(book, chapter, 0)
                setPickBanner("Added $book $chapter", notePickHint())
            }
        }
    }

    // "Done" — for note-picking, commits picked refs and (re)opens the
    // editor. For study-picking, just closes the banner.
    fun finishPicking() {
        pickBannerResetJob?.cancel()
        val mode = _readerPickMode.value
        _readerPickMode.value = ReaderPickMode.NONE
        studyPickSessionVerses.clear()
        if (mode != ReaderPickMode.NOTE_PICK) return

        val picked = _pickedNoteRefs.value
        _noteDraft.value?.let { draft ->
            draft.refs = draft.refs + picked.filter { p ->
                draft.refs.none { it.book == p.book && it.chapter == p.chapter && it.verse == p.verse }
            }
            _showNoteEditor.value = true
        }
        pickModeResumesEditor = false
        _pickedNoteRefs.value = emptyList()
    }

    // "Cancel"/back — for note-picking started from an in-progress draft,
    // discard whatever was picked this session and restore the editor
    // exactly as it was. For a brand-new draft, or study-picking, just close
    // the banner with nothing committed.
    fun cancelPicking() {
        pickBannerResetJob?.cancel()
        _readerPickMode.value = ReaderPickMode.NONE
        _pickedNoteRefs.value = emptyList()
        studyPickSessionVerses.clear()
        if (pickModeResumesEditor) {
            _showNoteEditor.value = true
        }
        pickModeResumesEditor = false
    }

    private fun todayDateString(): String = studyDateFormat.format(Date())

    /** Deletes the note, with Undo to bring it back as it was. */
    fun deleteNote(noteId: Long) {
        viewModelScope.launch {
            val removed = repository.deleteNote(noteId) ?: return@launch
            val name = removed.title.ifBlank { "Note" }
            offerChangeUndo("Deleted \u201c${name.take(40)}\u201d") { repository.restoreNote(removed) }
        }
    }

    fun addTag(name: String, description: String = "") { viewModelScope.launch { repository.addTag(name, description) } }
    fun updateTag(oldName: String, newName: String, description: String) {
        viewModelScope.launch { repository.updateTag(oldName, newName, description) }
    }
    fun deleteTag(name: String) { viewModelScope.launch { repository.deleteTag(name) } }

    // ── Tags screen ──────────────────────────────────────────────────────
    // Full page pushed over Notes (opened from its top-bar tag icon),
    // rendered the same "overlay above the active tab" way as the note
    // editor/reader rather than as its own NavTab — back returns to Notes,
    // not Reader.
    private val _showTagsScreen = MutableStateFlow(false)
    val showTagsScreen: StateFlow<Boolean> = _showTagsScreen.asStateFlow()

    fun openTagsScreen() { _showTagsScreen.value = true }
    fun closeTagsScreen() { _showTagsScreen.value = false }

    // A tag row on the Tags screen tapped: back to Notes, showing the notes with that tag.
    fun openNotesFilteredByTag(tagName: String) {
        setNotesQuery(_notesQuery.value.copy(tags = listOf(tagName), allTags = false))
        _showTagsScreen.value = false
    }

    // ── Saved Words screen ──────────────────────────────────────────────
    // Full page pushed over Search (opened from its top-bar bookmark icon),
    // same "overlay above the active tab" shape as Tags above — back
    // returns to Search, not Reader.
    private val _showSavedWordsScreen = MutableStateFlow(false)
    val showSavedWordsScreen: StateFlow<Boolean> = _showSavedWordsScreen.asStateFlow()

    // Segmented language filter (English/Greek/Hebrew) — held here rather
    // than as SavedWordsScreen's own remember state because the screen is
    // fully disposed (not just hidden) every time it closes to open a
    // tapped word's lexicon/dictionary entry (openLexiconForSavedWord), the
    // same disposal SearchScreen's own doc describes. A remember-scoped
    // filter would silently reset to English on every such round trip —
    // e.g. tap a Greek word, back out of its lexicon page, and land back
    // on the English tab despite never touching the filter.
    private val _savedWordsLanguageFilter = MutableStateFlow(SavedWordLanguage.ENGLISH)
    val savedWordsLanguageFilter: StateFlow<SavedWordLanguage> = _savedWordsLanguageFilter.asStateFlow()

    fun setSavedWordsLanguageFilter(language: SavedWordLanguage) {
        _savedWordsLanguageFilter.value = language
    }

    fun openSavedWordsScreen() { _showSavedWordsScreen.value = true }
    fun closeSavedWordsScreen() { _showSavedWordsScreen.value = false }

    fun deleteSavedWord(id: Long) { viewModelScope.launch { repository.deleteSavedWord(id) } }

    // "id.toString()" key of the last Saved Words row tapped — lets
    // SavedWordsScreen mark that row with an accent bar on return, same
    // idea and lifecycle as _searchLastTappedKey/_crossReferenceLastTappedKey.
    // Cleared once the user scrolls the list (SavedWordsScreen's own
    // scroll-watching effect).
    private val _savedWordsLastTappedKey = MutableStateFlow<String?>(null)
    val savedWordsLastTappedKey: StateFlow<String?> = _savedWordsLastTappedKey.asStateFlow()

    fun clearSavedWordsLastTapped() {
        _savedWordsLastTappedKey.value = null
    }

    // Tapping a Saved Words row reopens its full lexicon/dictionary entry
    // rather than just jumping to the verse — "Open in Reader" below is
    // the separate, explicit action for that. Greek/Hebrew are full-page
    // NavTab screens layered under the Saved Words overlay, so opening one
    // closes the overlay first (otherwise it would render behind it,
    // invisible); the English sheet is a bottom sheet independent of both
    // the active tab and this overlay, so it can show right on top of
    // Saved Words without closing anything. Greek/Hebrew are opened with
    // openedFromSavedWords = true so their own back button returns here
    // (see _lexiconOpenedFromSavedWords's doc) instead of detouring into
    // Reader — the whole point of ignoring a detour is that browsing a
    // saved word's definition doesn't touch where you were actually
    // reading, the same way every other "return to X" flow in this app
    // already respects its own origin.
    fun openLexiconForSavedWord(item: SavedWordItem) {
        val sourceVerse = if (item.sourceBook.isNotBlank()) {
            Verse(book = item.sourceBook, chapter = item.sourceChapter, number = item.sourceVerse, text = "")
        } else null
        _savedWordsLastTappedKey.value = item.id.toString()
        when (item.language) {
            SavedWordLanguage.GREEK -> {
                closeSavedWordsScreen()
                selectGreekWord(
                    GreekWord(
                        greek = item.word,
                        transliteration = item.transliteration,
                        englishGloss = item.gloss,
                        strongs = item.strongs,
                        morphology = item.morphology
                    ),
                    baseVerse = sourceVerse,
                    openedFromSavedWords = true
                )
            }
            SavedWordLanguage.HEBREW -> {
                closeSavedWordsScreen()
                selectHebrewWord(
                    HebrewWord(
                        hebrew = item.word,
                        transliteration = item.transliteration,
                        englishGloss = item.gloss,
                        strongs = item.strongs,
                        morphology = item.morphology
                    ),
                    baseVerse = sourceVerse,
                    openedFromSavedWords = true
                )
            }
            SavedWordLanguage.ENGLISH -> openEnglishWordLookup(item.word, baseVerse = sourceVerse)
        }
    }

    // 3-dot menu's "Open in Reader" — jumps straight to the verse a saved
    // word came from, bypassing its lexicon/dictionary entry entirely.
    // No-op if this word has no recorded source verse (the menu item
    // itself is disabled in that case — see SavedWordsScreen).
    fun openReaderForSavedWord(item: SavedWordItem) {
        if (item.sourceBook.isBlank()) return
        closeSavedWordsScreen()
        jumpToVerse(item.sourceBook, item.sourceChapter, item.sourceVerse)
        selectTab(NavTab.READER)
    }

    fun setShowBookPicker(show: Boolean) {
        if (show) pauseForSomethingElse()
        _showBookPicker.value = show
    }

    private var searchJob: Job? = null

    fun onSearchQueryChanged(query: String) {
        // The field reports moving the cursor too, with the same text: nothing to search again,
        // and the words picked stay picked.
        if (query == _searchQuery.value) return
        _searchQuery.value = query
        _searchPicked.value = emptySet()
        runSearch()
    }

    fun setSearchCaseSensitive(enabled: Boolean) {
        _searchCaseSensitive.value = enabled
        // Its words found by other things (as typed, not "loveth"): none picked.
        _searchPicked.value = emptySet()
        runSearch()
    }

    // Search's index takes a moment to build the first time; start it as the page opens rather
    // than on the first search.
    fun prepareSearch() {
        viewModelScope.launch { repository.prepareSearch() }
    }

    // lines, label: only those lines of the topic, the ones a search named ("Paul": Intercession's
    // four that name him), for its page "Intercession › Paul" (see TopicCard.lines).
    fun openTopic(topicId: Int, section: Int? = null, lines: List<Int> = emptyList(), label: String? = null) {
        // A link to another heading of the topic on screen ("see King, above") goes there; from a
        // page of some of its lines, "All of Intercession" opens all of it.
        val top = _topicStack.value.lastOrNull()?.page
        if (lines.isEmpty() && top?.topicId == topicId && top.lines == null) {
            if (section != null) updateTopTopic { it.copy(expanded = it.expanded + section, focusSection = section) }
            return
        }
        viewModelScope.launch {
            val page = repository.topicPage(topicId, lines, label) ?: return@launch
            val sections = page.items.filterIsInstance<TopicItem.Section>().map { it.index }
            // Sections under no heading have nothing to unfold them with; a page of some lines, all open.
            val expanded = if (page.lines != null || page.referenceCount <= TOPIC_UNFOLDED_MAX) sections.toSet()
            else sections.filter { it < 0 }.toSet() + listOfNotNull(section)
            _topicStack.value = _topicStack.value + OpenTopic(page, expanded, focusSection = section)
        }
    }

    fun closeTopic() {
        _topicStack.value = _topicStack.value.dropLast(1)
        // Back on the results under it, not in the search box with the keyboard up.
        if (_topicStack.value.isEmpty()) _suppressNextSearchAutofocus.value = true
    }

    fun toggleTopicSection(index: Int) = updateTopTopic { topic ->
        topic.copy(expanded = if (index in topic.expanded) topic.expanded - index else topic.expanded + index)
    }

    fun consumeTopicFocus() = updateTopTopic { it.copy(focusSection = null) }

    // By topic, not "the one on top": a page saves its place as it goes, which may be after a
    // link has opened another topic over it, or back has closed it.
    fun saveTopicScrollPosition(topicId: Int, index: Int, offset: Int) {
        val stack = _topicStack.value
        val at = stack.indexOfLast { it.page.topicId == topicId }
        if (at < 0) return
        _topicStack.value = stack.toMutableList().also { it[at] = it[at].copy(scrollIndex = index, scrollOffset = offset) }
    }

    private fun updateTopTopic(change: (OpenTopic) -> OpenTopic) {
        val stack = _topicStack.value
        if (stack.isNotEmpty()) _topicStack.value = stack.dropLast(1) + change(stack.last())
    }

    private suspend fun performSearch(query: String) {
        _isSearching.value = true
        val typed = placeTypedIn(query)
        val words = typed?.words ?: query
        val outcome = repository.searchBible(words, caseSensitive = _searchCaseSensitive.value)
        followTypedPlace(typed)
        _searchedFor.value = words.trim()
        _searchOutcome.value = outcome
        _isSearching.value = false
    }

    private fun runSearch() {
        searchJob?.cancel()
        val query = _searchQuery.value
        if (query.trim().length < 2) {
            _isSearching.value = false
            _searchOutcome.value = SearchOutcome()
            followTypedPlace(null)
            return
        }
        searchJob = viewModelScope.launch {
            // Small debounce so fast typing doesn't fire a query per
            // keystroke now that results are uncapped.
            delay(250)
            performSearch(query)
        }
    }

    // Recent search terms, most-recent-first, deduped case-insensitively,
    // capped so the suggestion list stays short. In-memory only (ViewModel-
    // scoped) — survives tab switches and screen rotation but not a process
    // death/app restart.
    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private fun addToSearchHistory(query: String) {
        val updated = _searchHistory.value.toMutableList()
        updated.removeAll { it.equals(query, ignoreCase = true) }
        updated.add(0, query)
        _searchHistory.value = updated.take(10)
    }

    fun removeSearchHistoryItem(query: String) {
        _searchHistory.value = _searchHistory.value.filterNot { it.equals(query, ignoreCase = true) }
    }

    fun clearSearchHistory() {
        _searchHistory.value = emptyList()
    }

    // Called when the user presses the keyboard's search/return action —
    // just saves the term to history for later suggestions. Deliberately
    // does NOT touch the field text or results; pressing Enter should feel
    // like "confirm what I typed", not "clear what I typed".
    fun commitSearchToHistory() {
        val query = _searchQuery.value.trim()
        if (query.length >= 2) addToSearchHistory(query)
    }

    // "X" button on the field — an explicit, immediate wipe of both the
    // text and any results.
    fun clearSearchInput() {
        searchJob?.cancel()
        _searchQuery.value = ""
        _searchOutcome.value = SearchOutcome()
        _searchPicked.value = emptySet()
        _isSearching.value = false
        followTypedPlace(null)
        typedPlaceOff = null
    }

    // Ends the whole search session: field, results, everything reset.
    // Called when the user explicitly leaves Search (its own back button)
    // or dismisses the "Return to search results" banner — both mean "I'm
    // done with this search", so the next time they open Search it should
    // start from a blank box rather than old text with the cursor stuck at
    // position 0. NOT called when merely hopping to a result and back via
    // the banner itself — that's mid-session and should keep the query and
    // results intact for continued browsing.
    fun endSearchSession() {
        searchJob?.cancel()
        _searchQuery.value = ""
        _searchOutcome.value = SearchOutcome()
        _searchPicked.value = emptySet()
        _searchPlace.value = BiblePlace.WholeBible
        typedPlaceSet = null
        typedPlaceOff = null
        _searchFromWordPage.value = null
        _topicStack.value = emptyList()
        _isSearching.value = false
        _searchLastTappedKey.value = null
        _searchSourceVerse.value = null
    }

    // Tapping a recent-search suggestion re-runs that exact search and
    // bumps it back to the front of history. Field keeps the term (same
    // "Enter shouldn't clear it" reasoning as commitSearchToHistory).
    fun searchFromHistory(query: String) {
        searchJob?.cancel()
        _searchQuery.value = query
        _searchPicked.value = emptySet()
        typedPlaceOff = null
        addToSearchHistory(query)
        searchJob = viewModelScope.launch { performSearch(query) }
    }

    // Used by the search results list: navigating to a result is a fresh
    // reader position, so reuse jumpToVerse (clears xref history), then flag
    // the "return to search" banner so the user can hop straight back to
    // their results — same scroll position, same query — or dismiss it to
    // just keep reading.
    fun openSearchResult(verse: Verse) {
        // The verse the search goes back to: where the Reader was (readerAnchor, saved by ReaderScreen's
        // own teardown effect when leaving for the Search tab, has the exact verse if it's still fresh
        // for this book/chapter; else the chapter's top verse — the point is restoring the right
        // chapter, not necessarily the exact scroll pixel). See pickedFrom.
        pickedFrom(Detour.SEARCH, _searchReturnAvailable, _searchSourceVerse, searchDetoursBelow)
        _searchLastTappedKey.value = "${verse.book}:${verse.chapter}:${verse.number}"
        _isBlurModeEnabled.value = false
        jumpToVerse(verse.book, verse.chapter, verse.number)
        selectTab(NavTab.READER)
    }

    // When true, SearchScreen's next composition should NOT auto-focus the
    // search field / pop the keyboard. Set when hopping back via "Return to
    // search results" — the user wants to browse the existing results list,
    // not be dropped straight into retyping the query. Consumed (reset)
    // immediately by SearchScreen once read, so a normal Search-tab entry
    // (e.g. tapping the tab icon fresh) still auto-focuses as before.
    private val _suppressNextSearchAutofocus = MutableStateFlow(false)
    val suppressNextSearchAutofocus: StateFlow<Boolean> = _suppressNextSearchAutofocus.asStateFlow()

    fun consumeSuppressSearchAutofocus() {
        _suppressNextSearchAutofocus.value = false
    }

    // See returnToStudied's doc (MainViewModel.kt) for why this restores
    // currentBook/currentChapter — same isDetourActive()/persisted-
    // resume-position bug, same fix. Doesn't consume _searchSourceVerse —
    // the system-back "undo the whole search detour" path still needs it
    // for a full exit from Search later.
    fun returnToSearchResults() {
        // (On two pages the results are there already.)
        if (!twoPages) _suppressNextSearchAutofocus.value = true
        leaveReaderThenRestore(NavTab.SEARCH) {
            _searchReturnAvailable.value = false
            putReaderBack(_searchSourceVerse)
        }
    }

    /**
     * Search's back arrow and system back: back to the Greek or Hebrew word page the search came
     * from, or else to the Reader, where it was before the search (see backToSearchSourceVerse).
     * Opened again from the Reader's menu with a result's banner still up (its Return takes it
     * down), back to that verse, as it was.
     */
    fun leaveSearch() {
        finishReaderRestore()
        if (_searchReturnAvailable.value) {
            selectTab(NavTab.READER)
            return
        }
        val wordPage = _searchFromWordPage.value
        // The word page once no detour from these results waits below this one (they go back to the verse
        // they were opened again from first).
        if (wordPage != null && searchDetoursBelow.isEmpty()) {
            endSearchDetour()
            selectTab(wordPage)
        } else {
            backToSearchSourceVerse()
            selectTab(NavTab.READER)
        }
    }

    // Leaving Search for the Reader — undoes the search detour and lands
    // back on the verse reading started from (e.g. Romans 4), where the
    // detour before it, if any, shows its banner (backlog 65). Ends the
    // session too, same reasoning as a banner's Cancel (dismissDetours):
    // there's no list left to come back to once you've backed out past it —
    // unless the detour before it was from these same results, opened again.
    fun backToSearchSourceVerse() {
        val source = _searchSourceVerse.value
        endSearchDetour()
        if (source != null) {
            jumpToVerse(source.book, source.chapter, source.verse)
            _isBlurModeEnabled.value = false
        }
    }

    // The newest search detour over: the one before it, from the same results, back with its banner;
    // else the search over.
    private fun endSearchDetour() {
        if (!endDetour(Detour.SEARCH, _searchReturnAvailable, _searchSourceVerse, searchDetoursBelow)) endSearchSession()
    }

    // ---- Backup / Restore (local file + Google Drive) ----

    private val _driveAccount = MutableStateFlow(driveBackupManager.getLastSignedInAccount())
    val driveAccount: StateFlow<GoogleSignInAccount?> = _driveAccount.asStateFlow()

    private val _isDriveSyncing = MutableStateFlow(false)
    val isDriveSyncing: StateFlow<Boolean> = _isDriveSyncing.asStateFlow()

    private val _lastDriveBackupAt = MutableStateFlow(repository.getLastDriveBackupAt())
    val lastDriveBackupAt: StateFlow<Long> = _lastDriveBackupAt.asStateFlow()

    private val _lastDriveRestoreAt = MutableStateFlow(repository.getLastDriveRestoreAt())
    val lastDriveRestoreAt: StateFlow<Long> = _lastDriveRestoreAt.asStateFlow()

    private val _autoBackupEnabled = MutableStateFlow(repository.getAutoBackupEnabled())
    val autoBackupEnabled: StateFlow<Boolean> = _autoBackupEnabled.asStateFlow()

    init {
        // Re-affirm the schedule on every process start (not just when the
        // toggle changes) — WorkManager persists requests across restarts,
        // but this guards against the request ever getting silently
        // dropped (e.g. app data cleared while the pref survives).
        if (_autoBackupEnabled.value) {
            DriveSyncWorker.schedule(appContext)
        }
    }

    /** Turns the daily background Drive sync on/off. No-ops (and turns
     * itself back off) if the user isn't signed in to Drive, since there's
     * nothing for the worker to sync to. */
    fun setAutoBackupEnabled(enabled: Boolean) {
        val actuallyEnabled = enabled && _driveAccount.value != null
        repository.setAutoBackupEnabled(actuallyEnabled)
        _autoBackupEnabled.value = actuallyEnabled
        if (actuallyEnabled) {
            DriveSyncWorker.schedule(appContext)
        } else {
            DriveSyncWorker.cancel(appContext)
        }
    }

    // One-shot status messages for Settings to show as a snackbar/toast —
    // cleared by the UI right after it reads them via consumeBackupStatus().
    private val _backupStatusMessage = MutableStateFlow<String?>(null)
    val backupStatusMessage: StateFlow<String?> = _backupStatusMessage.asStateFlow()

    fun consumeBackupStatusMessage() {
        _backupStatusMessage.value = null
    }

    /** Everything the Drive sign-in flow needs to hand the launcher; the
     * Activity calls this to get the [Intent] to launch. */
    fun getDriveSignInIntent(): Intent = driveBackupManager.getSignInIntent()

    fun handleDriveSignInResult(data: Intent?) {
        when (val result = driveBackupManager.signInResultFromIntent(data)) {
            is DriveBackupManager.SignInResult.Success -> {
                _driveAccount.value = result.account
                _backupStatusMessage.value = "Signed in as ${result.account.email ?: "Google account"}"
            }
            is DriveBackupManager.SignInResult.Failure -> {
                _driveAccount.value = null
                // Surfacing the raw status code/message here (rather than a
                // flat "cancelled") is deliberate — a status 10
                // (DEVELOPER_ERROR) means the OAuth client in Google Cloud
                // Console doesn't match this app's package name + signing
                // certificate SHA-1, which looks identical to a user
                // cancelling unless this is visible.
                _backupStatusMessage.value = "Google sign-in failed: ${result.message} (code ${result.statusCode})"
            }
        }
    }

    fun signOutOfDrive() {
        driveBackupManager.signOut {
            _driveAccount.value = null
            if (_autoBackupEnabled.value) {
                setAutoBackupEnabled(false)
            }
            _backupStatusMessage.value = "Signed out of Google Drive"
        }
    }

    /** Exports the full backup and returns it for a SAF `CreateDocument`
     * launcher to write; Settings/MainActivity owns the actual file I/O
     * since the ViewModel shouldn't hold a `Uri`. */
    suspend fun exportBackupJson(): String = repository.exportBackupJson()

    /** Restores from a backup JSON string (read from a SAF `OpenDocument`
     * result by the caller). */
    fun importFromBackupJson(jsonText: String) {
        viewModelScope.launch {
            try {
                val result = repository.importFromBackup(jsonText)
                _backupStatusMessage.value = if (Edition.TELUGU_ONLY) "Restored: ${result.highlightsAdded} new highlights"
                else "Restored: ${result.notesAdded} new notes, " +
                    "${result.notesUpdated} updated, ${result.highlightsAdded} new highlights, " +
                    "${result.completedAdded} new completed verses, ${result.tagsAdded} new tags, " +
                    "${result.savedWordsAdded} new saved words, ${result.wordLinksAdded} new word links, " +
                    "${result.colorsRelabeled} colors relabeled"
            } catch (e: Exception) {
                _backupStatusMessage.value = "Couldn't read that backup file"
            }
        }
    }

    /** Backs up to Google Drive's appdata folder. If Drive needs the user
     * to re-consent to the appdata scope, [onNeedsConsent] receives the
     * intent to launch and the caller should retry after it returns.
     * Requires [driveAccount] to be signed in already.
     *
     * Downloads and merges the existing remote copy into this device
     * *before* uploading, rather than blindly overwriting it. Previously
     * this just re-uploaded whatever was on the current device — so if
     * device B had notes device A never restored, A backing up would
     * silently drop B's notes from the cloud copy, since nothing ever
     * merged them in first. Restore already merges (see
     * [BibleRepository.importFromBackup]); this makes backup use the exact
     * same merge on the way up, so the two devices actually converge
     * instead of whichever backs up last winning outright. */
    fun backupToDrive(onNeedsConsent: (Intent) -> Unit) {
        val account = _driveAccount.value ?: run {
            _backupStatusMessage.value = "Sign in to Google Drive first"
            return
        }
        viewModelScope.launch {
            _isDriveSyncing.value = true
            when (val downloadResult = driveBackupManager.downloadBackup(account)) {
                is DriveBackupManager.RestoreResult.Success -> {
                    try {
                        repository.importFromBackup(downloadResult.json)
                    } catch (e: Exception) {
                        // Remote copy is unreadable (corrupt/foreign
                        // format) — proceed with a local-only backup
                        // rather than blocking the whole operation on it.
                    }
                }
                is DriveBackupManager.RestoreResult.NeedsConsent -> {
                    onNeedsConsent(downloadResult.intent)
                    _isDriveSyncing.value = false
                    return@launch
                }
                is DriveBackupManager.RestoreResult.NotFound -> {
                    // Nothing remote yet — this is the first backup, no merge needed.
                }
                is DriveBackupManager.RestoreResult.Failure -> {
                    // Couldn't reach Drive to check the remote copy at all.
                    // Still proceed and upload local state rather than
                    // blocking the backup entirely on a transient network
                    // failure at just this one step.
                }
            }

            val json = repository.exportBackupJson()
            when (val result = driveBackupManager.uploadBackup(account, json)) {
                is DriveBackupManager.BackupResult.Success -> {
                    val now = System.currentTimeMillis()
                    repository.setLastDriveBackupAt(now)
                    _lastDriveBackupAt.value = now
                    _backupStatusMessage.value = "Backed up to Google Drive"
                }
                is DriveBackupManager.BackupResult.NeedsConsent -> onNeedsConsent(result.intent)
                is DriveBackupManager.BackupResult.Failure -> _backupStatusMessage.value =
                    "Drive backup failed: ${result.message}"
            }
            _isDriveSyncing.value = false
        }
    }

    /** Restores from Google Drive's appdata folder, merging into whatever
     * notes/highlights/etc. are already on this device (see
     * [BibleRepository.importFromBackup] for the merge rules). */
    fun restoreFromDrive(onNeedsConsent: (Intent) -> Unit) {
        val account = _driveAccount.value ?: run {
            _backupStatusMessage.value = "Sign in to Google Drive first"
            return
        }
        viewModelScope.launch {
            _isDriveSyncing.value = true
            when (val result = driveBackupManager.downloadBackup(account)) {
                is DriveBackupManager.RestoreResult.Success -> {
                    try {
                        val importResult = repository.importFromBackup(result.json)
                        val now = System.currentTimeMillis()
                        repository.setLastDriveRestoreAt(now)
                        _lastDriveRestoreAt.value = now
                        _backupStatusMessage.value = "Restored from Drive: ${importResult.notesAdded} new notes, " +
                            "${importResult.notesUpdated} updated, ${importResult.highlightsAdded} new highlights, " +
                            "${importResult.savedWordsAdded} new saved words, ${importResult.wordLinksAdded} new word links, " +
                            "${importResult.colorsRelabeled} colors relabeled"
                    } catch (e: Exception) {
                        _backupStatusMessage.value = "Couldn't read the Drive backup"
                    }
                }
                is DriveBackupManager.RestoreResult.NotFound ->
                    _backupStatusMessage.value = "No backup found on this Google account yet"
                is DriveBackupManager.RestoreResult.NeedsConsent -> onNeedsConsent(result.intent)
                is DriveBackupManager.RestoreResult.Failure -> _backupStatusMessage.value =
                    "Drive restore failed: ${result.message}"
            }
            _isDriveSyncing.value = false
        }
    }
}
