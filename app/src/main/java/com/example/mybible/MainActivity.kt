package com.example.mybible

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import com.example.mybible.edition.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mybible.audio.ReadAloudService
import com.example.mybible.model.SavedWordItem
import com.example.mybible.model.SavedWordLanguage
import com.example.mybible.model.ThemeMode
import com.example.mybible.ui.LocalBeside
import com.example.mybible.ui.LocalRoom
import com.example.mybible.ui.MainViewModel
import com.example.mybible.ui.NavTab
import com.example.mybible.ui.ReaderPickMode
import com.example.mybible.ui.Room
import com.example.mybible.ui.noWider
import com.example.mybible.ui.opensBeside
import com.example.mybible.ui.roomOf
import com.example.mybible.edition.Edition
import com.example.mybible.edition.Wording
import com.example.mybible.edition.isTab
import com.example.mybible.edition.staysSideways
import com.example.mybible.ui.TourMode
import com.example.mybible.ui.components.*
import com.example.mybible.ui.screens.*
import com.example.mybible.ui.theme.MyBibleTheme
import com.example.mybible.ui.versescroll.VerseScrollScreen
import com.example.mybible.widget.WidgetActionKeys
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// To and from Verse Scroll, tabs dissolve: the new one fades in over the old
// over this long (see the tab AnimatedContent below).
private const val VERSE_SCROLL_DISSOLVE_MS = 300

class MainActivity : ComponentActivity() {

    // Same instance the composable `viewModel()` call inside setContent
    // resolves to (both go through this Activity's ViewModelStore) — held
    // here too so onStop below can reach it without being inside Compose.
    private val viewModel: MainViewModel by viewModels()

    // The page a widget shortcut is opening the app on, while it does: that
    // page is simply there — no tab change animation, and pages it closed
    // over the tabs don't slide away first — instead of the page left open
    // being drawn again and animating away. Cleared a few frames after it's
    // on screen, so later navigation animates as usual. Compose-observable,
    // since it's set from outside composition (see openFromWidget).
    private var instantNavigationTo by mutableStateOf<NavTab?>(null)

    // MainActivity is singleTask (see the manifest), so a second widget tap
    // while the app is already running arrives here instead of creating a
    // fresh Activity.
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    // Resolves widget-launch extras into nav state — here, as the intent
    // arrives (onCreate before setContent, or onNewIntent before the app is
    // back on screen), so the first frame drawn already shows the page asked
    // for. Resolved from Compose instead, it landed a frame or more later,
    // after the page left open had been drawn again.
    private fun handleLaunchIntent(intent: android.content.Intent) {
        // Reading aloud's notification: the Reader at the verse being read (Verse Scroll's reading, the
        // app as it was), nothing to clear.
        if (intent.getBooleanExtra(ReadAloudService.EXTRA_FROM_READ_ALOUD, false)) {
            viewModel.openReadingFromNotification()
            return
        }

        // Continue Reading is checked first and handled on its own:
        // it still needs the other five detour flags cleared (same
        // "stale banner hijacks the first back press" reasoning as
        // every other widget entry point below), but NOT verse
        // focus — init already seeded focusedVerseNumber/pinToTop
        // this same cold start from the persisted exact resume
        // verse (see MainViewModel.saveLastReadPosition), and the
        // blanket clearStaleReaderDetours() below would silently
        // wipe that seed right back out, landing on the top of the
        // chapter instead of the saved verse.
        if (intent.getBooleanExtra(WidgetActionKeys.EXTRA_CONTINUE_READING, false)) {
            viewModel.clearStaleReaderDetours(clearFocus = false)
            openFromWidget(NavTab.READER)
            return
        }

        // Every other widget entry point arrives at the app from
        // outside it — any cross-reference/search/lexicon/note/
        // highlights/studied "return" flag left dangling from
        // before the app was backgrounded (these are plain in-
        // memory state, so pressing Home mid-detour instead of
        // formally closing it leaves them set indefinitely) needs
        // clearing here, or the very first system back press after
        // one of these taps gets silently hijacked by that stale
        // detour instead of acting on the widget tap's own
        // destination. See MainViewModel.clearStaleReaderDetours's doc.
        viewModel.clearStaleReaderDetours()

        // Quick-action icon row on the widget (Highlights/Studied/
        // Notes/Search) — jumps straight to that tab.
        val openTabName = intent.getStringExtra(WidgetActionKeys.EXTRA_OPEN_TAB)
        if (!openTabName.isNullOrEmpty()) {
            val tab = try { NavTab.valueOf(openTabName) } catch (e: IllegalArgumentException) { null }
            if (tab != null) openFromWidget(tab)
        }
    }

    private fun openFromWidget(tab: NavTab) {
        // Or a note left open over the tabs would cover it.
        viewModel.closePagesOverTabs()
        // (Verse Scroll in its chosen mode, not a search's verses left from earlier.)
        viewModel.openPage(tab)
        instantNavigationTo = tab
    }

    // Fires synchronously the moment this Activity loses the foreground —
    // unlike MainViewModel's ProcessLifecycleOwner observer (used for
    // study-time tracking), which debounces by ~700ms to ignore brief
    // transitions. Persisting the exact reading position here instead
    // closes the race where backgrounding the app and immediately
    // reopening it via the widget could otherwise land back on a stale (or
    // absent) saved verse. See MainViewModel.persistCurrentReadingPosition.
    override fun onStop() {
        super.onStop()
        viewModel.persistCurrentReadingPosition()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Wording.onTab = isTab(this)
        // A Tab's screen turns sideways for the app, however it's held; turned off in Settings, the app turns with it.
        if (Edition.TELUGU_ONLY) viewModel.sidewaysOnTab.onEach { on ->
            requestedOrientation = if (on && staysSideways(this)) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }.launchIn(lifecycleScope)
        enableEdgeToEdge()
        // Only on a fresh start. Rebuilt (a rotation, a dark-mode switch),
        // the activity gets back the intent it was first started with —
        // handled already, and handling it again jumped back to a widget
        // shortcut's tab from wherever the user had gone since.
        if (savedInstanceState == null) handleLaunchIntent(intent)

        setContent {
            val viewModel: MainViewModel = viewModel()
            val context = LocalContext.current
            // A phone's page, a Tab's, or on a Tab sideways two of them side by side.
            val room = roomOf(LocalConfiguration.current)
            SideEffect { viewModel.twoPages = room == Room.WIDE }

            // POST_NOTIFICATIONS (Android 13+) is required for the reminder
            // notifications to actually display; ReminderScheduler.setEnabled
            // itself doesn't request it since that needs an Activity. Alarms
            // still get scheduled either way — if permission is denied here,
            // they'll just silently not show until the user grants it later
            // (e.g. from system Settings), no re-toggle needed.
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { _ -> viewModel.setRemindersEnabled(true) }

            val coroutineScope = rememberCoroutineScope()

            // ---- Backup & Sync: local file (SAF) + Google Drive ----

            val exportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/json")
            ) { uri ->
                if (uri != null) {
                    coroutineScope.launch {
                        val backupJson = viewModel.exportBackupJson()
                        try {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                out.write(backupJson.toByteArray(Charsets.UTF_8))
                            }
                        } catch (e: Exception) {
                            // Nothing more actionable to do — the file picker itself
                            // already handles permission/cancel cases before this runs.
                        }
                    }
                }
            }

            val importLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    coroutineScope.launch {
                        val text = try {
                            context.contentResolver.openInputStream(uri)
                                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        } catch (e: Exception) {
                            null
                        }
                        if (text != null) viewModel.importFromBackupJson(text)
                    }
                }
            }

            // A consent (or re-consent) prompt for the drive.appdata scope can
            // interrupt either backup or restore; whichever one triggered it is
            // stashed here and re-run once the user grants access, so the retry
            // is indistinguishable from having granted it up front.
            var pendingDriveRetry by remember { mutableStateOf<(() -> Unit)?>(null) }

            val driveConsentLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { _ ->
                val retry = pendingDriveRetry
                pendingDriveRetry = null
                retry?.invoke()
            }

            val driveSignInLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { result -> viewModel.handleDriveSignInResult(result.data) }

            fun runDriveBackup() {
                viewModel.backupToDrive(onNeedsConsent = { intent ->
                    pendingDriveRetry = ::runDriveBackup
                    driveConsentLauncher.launch(intent)
                })
            }

            fun runDriveRestore() {
                viewModel.restoreFromDrive(onNeedsConsent = { intent ->
                    pendingDriveRetry = ::runDriveRestore
                    driveConsentLauncher.launch(intent)
                })
            }

            val onToggleReminders: (Boolean) -> Unit = onToggle@{ enabled ->
                if (!enabled) {
                    viewModel.setRemindersEnabled(false)
                    return@onToggle
                }
                val needsRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                if (needsRuntimePermission) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.setRemindersEnabled(true)
                }
            }

            val themeMode by viewModel.themeMode.collectAsState()
            val activeTab by viewModel.activeTab.collectAsState()
            val initialRestoreComplete by viewModel.initialRestoreComplete.collectAsState()

            // See instantNavigationTo: a few frames after a widget
            // shortcut's page is on screen, navigation animates again.
            val instantTo = instantNavigationTo
            LaunchedEffect(instantTo) {
                if (instantTo != null) {
                    repeat(3) { withFrameNanos { } }
                    instantNavigationTo = null
                }
            }
            // Pages over the tabs slide down as they close — except ones a
            // widget shortcut closed on its way in, which just go.
            fun pageExit(durationMillis: Int): ExitTransition =
                if (instantNavigationTo != null) ExitTransition.None
                else slideOutVertically(
                    animationSpec = tween(durationMillis),
                    targetOffsetY = { fullHeight -> fullHeight }
                )

            val showBookPicker by viewModel.showBookPicker.collectAsState()
            val currentBook by viewModel.currentBook.collectAsState()
            val selectedEnglishWord by viewModel.selectedEnglishWord.collectAsState()
            val dictionaryEntry by viewModel.dictionaryEntry.collectAsState()
            val isLoadingDictionary by viewModel.isLoadingDictionary.collectAsState()
            val showNoteEditor by viewModel.showNoteEditor.collectAsState()
            val showTagsScreen by viewModel.showTagsScreen.collectAsState()
            val showSavedWordsScreen by viewModel.showSavedWordsScreen.collectAsState()
            val savedWords by viewModel.savedWords.collectAsState(initial = emptyList())
            val noteDraft by viewModel.noteDraft.collectAsState()
            val chapterVerseCounts by viewModel.chapterVerseCounts.collectAsState()
            val allNotes by viewModel.notes.collectAsState(initial = emptyList())
            val noteToRead by viewModel.noteToRead.collectAsState()
            val readerPickMode by viewModel.readerPickMode.collectAsState()
            val tagDefinitions by viewModel.tagDefinitions.collectAsState(initial = emptyList())
            val tourMode by viewModel.tourMode.collectAsState()
            val tourStepIndex by viewModel.tourStepIndex.collectAsState()
            val tourJustFinishedCurated by viewModel.tourJustFinishedCurated.collectAsState()
            val importProgress by viewModel.importProgress.collectAsState()
            val importError by viewModel.importError.collectAsState()

            // Hardware/gesture back returns to Reader from most destination
            // screens, instead of backgrounding the app — Reader is "home"
            // now that there's no persistent tab bar to tap back with.
            // Greek/Hebrew word lookup pages are excluded here and get
            // their own handlers below: they need to land back on the verse
            // the lookup was opened from (closeGreekWordPage/
            // closeHebrewWordPage), not just switch tabs and leave Reader
            // scrolled to the top of the chapter — its list state was fully
            // disposed while the lookup page was showing.
            BackHandler(enabled = activeTab != NavTab.READER && activeTab != NavTab.GREEK_WORD && activeTab != NavTab.HEBREW_WORD) {
                // Search's own back-arrow ends the session (clears the typed
                // query/results) before returning to Reader — system back
                // used to skip that and just switch tabs, silently leaving
                // the old query/results behind. Search history already
                // preserves past searches separately, so there's nothing to
                // lose by keeping this consistent with the arrow.
                //
                // backToSearchSourceVerse() (not plain endSearchSession())
                // so backing all the way out of a search detour — banner's
                // Return to the results list, then back again from there —
                // lands on the verse Reader was actually showing before the
                // search started (e.g. Romans 4), not wherever the last-
                // viewed result happened to leave currentBook/currentChapter
                // (e.g. Genesis 22). Same reasoning for Highlights/Studied/
                // Notes: exiting one of those tabs entirely restores
                // wherever Reader actually was before, rather than wherever
                // the last jump left it — where the detour before it, if
                // any, shows its banner (backlog 65). Opened again from the
                // Reader's menu with its banner still up, back to that verse
                // as it was.
                //
                // On two pages (a Tab sideways) the list is beside the
                // Reader, which is where it was already: only the list goes.
                if (viewModel.twoPages && activeTab.opensBeside) {
                    viewModel.closeListBeside()
                    return@BackHandler
                }
                when (activeTab) {
                    // Back to the word page the search came from ("Find every verse with
                    // this word"), else to the Reader by backToSearchSourceVerse, as above.
                    NavTab.SEARCH -> {
                        viewModel.leaveSearch()
                        return@BackHandler
                    }
                    NavTab.HIGHLIGHTS -> viewModel.backToHighlightsSourceVerse()
                    NavTab.STUDIED -> viewModel.backToStudiedSourceVerse()
                    NavTab.NOTES -> viewModel.backToNotesSourceVerse()
                    // Same as the page's own back arrow: back to whichever
                    // screen opened it (Reader, or Verse Scroll's links
                    // button), ending the cross-reference session.
                    NavTab.CROSS_REFERENCES -> {
                        viewModel.closeCrossReferences()
                        return@BackHandler
                    }
                    // Back to whatever opened it: the Reader, or Search's results for "Scroll these".
                    NavTab.VERSE_SCROLL -> {
                        viewModel.closeVerseScroll()
                        return@BackHandler
                    }
                    NavTab.SETTINGS -> {
                        viewModel.leaveSettings()
                        return@BackHandler
                    }
                    else -> {}
                }
                viewModel.selectTab(NavTab.READER)
            }
            BackHandler(enabled = activeTab == NavTab.GREEK_WORD) {
                viewModel.closeGreekWordPage()
            }
            BackHandler(enabled = activeTab == NavTab.HEBREW_WORD) {
                viewModel.closeHebrewWordPage()
            }

            // While Reader shows a "Return to X" banner (followed a cross-
            // reference, search result, lexicon citation, note's verse
            // mention, highlighted or studied verse, or Verse Scroll's Read
            // into the Reader), system back should act instead of falling
            // through to the default Activity back behavior
            // (backgrounding/exiting the app) — activeTab == READER
            // disables the blanket handler above.
            //
            // It goes back along the trail of detours taken (backlog 65),
            // whatever their kinds, newest first: to the list the banner's
            // detour was picked from, as the banner's Return does; Back on
            // that list then goes to the verse it was opened from, where the
            // detour before it shows its banner, and so on back to where the
            // reading started. See MainViewModel.backFromDetour.
            val shownDetour by viewModel.shownDetour.collectAsState()
            BackHandler(enabled = activeTab == NavTab.READER && shownDetour != null) {
                viewModel.backFromDetour()
            }

            // Note editor/reader are now full pages pushed over the Notes
            // list (see below) instead of bottom sheets, so — like the
            // Book/Chapter picker — they need their own back handling.
            // These are registered after the tab handler above, which
            // gives them priority while visible: back closes the note
            // page first and returns to the Notes list, only falling
            // through to "back to Reader" once no note page is open.
            BackHandler(enabled = showNoteEditor) {
                viewModel.closeNoteEditor()
            }
            BackHandler(enabled = showTagsScreen) {
                viewModel.closeTagsScreen()
            }
            BackHandler(enabled = showSavedWordsScreen) {
                viewModel.closeSavedWordsScreen()
            }
            BackHandler(enabled = noteToRead != null) {
                viewModel.leaveNoteReader()
            }

            // Picking mode (note-verse picking or studied-verse picking)
            // takes over the Reader with a banner — back cancels it the
            // same way tapping the banner's own Cancel/Done would, rather
            // than backgrounding the app or falling through to some other
            // handler. Registered after the note editor/reader handlers
            // above since picking mode and the editor are never both
            // visible at once, but ordering keeps intent explicit.
            BackHandler(enabled = readerPickMode != ReaderPickMode.NONE) {
                viewModel.cancelPicking()
            }

            MyBibleTheme(themeMode = themeMode) {
                // Status/navigation bar icons default to the system's own
                // dark/light setting (via enableEdgeToEdge() above), not
                // this app's own theme choice — so picking a light theme
                // (Paper/Sepia/Light) while the phone itself is in system
                // dark mode left white status bar icons invisible against
                // the app's light background, and vice versa. Recompute
                // icon color from the *actual* resolved background every
                // time the theme changes instead.
                val view = LocalView.current
                val isLightBackground = MaterialTheme.colorScheme.background.luminance() > 0.5f
                SideEffect {
                    val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
                    val insetsController = WindowCompat.getInsetsController(window, view)
                    insetsController.isAppearanceLightStatusBars = isLightBackground
                    insetsController.isAppearanceLightNavigationBars = isLightBackground
                }

                // No Scaffold topBar/bottomBar at the app level anymore.
                // Reader supplies its own floating pill and owns the full
                // screen edge-to-edge (see ReaderScreen) — there's no bar
                // height for a Scaffold to reserve space for, which is what
                // caused the leftover whitespace when bars auto-hid before.
                // Notes/Studied/Search/Settings each carry their own small
                // back-arrow top bar (BackTopBar) since they're destinations
                // you drill into from Reader's pill, not sibling tabs.
                CompositionLocalProvider(LocalRoom provides room) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    // On two pages, a list is no page of its own but beside the Reader. (Asked of the view
                    // model whenever the tab or the detour changes: each comes from its own flow, and by
                    // those, a moment apart, the list would go and come back.)
                    val list = if (room == Room.WIDE) remember(activeTab, shownDetour) { viewModel.listOpenNow() } else null
                    val page = if (list != null) NavTab.READER else activeTab
                    // The Reader keeps it as it goes, for another page to come.
                    val readersList = remember { arrayOfNulls<NavTab>(1) }
                    if (page == NavTab.READER) readersList[0] = list
                    // Holds Reader back until MainViewModel's cold-start
                    // restore has fully landed (chapter loaded, saved verse
                    // applied). A blank themed background for that one brief
                    // window beats mounting Reader before it has real data
                    // to show, which is what forced ReaderScreen into
                    // fragile seed/hide/reveal timing to avoid a visible
                    // wrong-position flash. See
                    // MainViewModel.initialRestoreComplete's own doc. The
                    // other tabs don't depend on that restore, so a widget
                    // shortcut to one of them shows it straight away rather
                    // than that blank background first.
                    if (initialRestoreComplete || page != NavTab.READER) {
                    AnimatedContent(
                        targetState = page,
                        transitionSpec = {
                            if (instantNavigationTo != null) {
                                // Opened from a widget shortcut: its page is simply there.
                                EnterTransition.None togetherWith ExitTransition.None
                            } else if (initialState == NavTab.VERSE_SCROLL || targetState == NavTab.VERSE_SCROLL) {
                                // Verse Scroll is a full-screen photo: it dissolves in over the
                                // tab it came from (and that tab back over it), the old one
                                // staying put underneath until the new one is all the way in.
                                // The usual fade out, pause and zoom in from 92% made it jump.
                                fadeIn(tween(VERSE_SCROLL_DISSOLVE_MS)) togetherWith
                                    fadeOut(snap(delayMillis = VERSE_SCROLL_DISSOLVE_MS))
                            } else {
                                // Compose's default for AnimatedContent.
                                (fadeIn(tween(220, delayMillis = 90)) + scaleIn(tween(220, delayMillis = 90), initialScale = 0.92f)) togetherWith
                                    fadeOut(tween(90))
                            }
                        },
                        label = "TabTransition"
                    ) { tab ->
                        // Each page on its own background, so the one coming in covers the one going
                        // out as it fades in. The Reader draws none of its own: without this, coming
                        // from Verse Scroll its words faded in over the photo, and its page appeared
                        // all at once, when the photo was taken away at the end.
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                        ) {
                        when (tab) {
                            NavTab.READER -> ReaderScreen(
                                viewModel = viewModel,
                                beside = readersList[0]?.let { open -> { ListBeside(viewModel, open, themeMode) } }
                            )
                            NavTab.STUDIED -> StudiedScreen(viewModel = viewModel)
                            NavTab.NOTES -> NotesScreen(viewModel = viewModel)
                            NavTab.SEARCH -> SearchScreen(viewModel = viewModel, themeMode = themeMode)
                            NavTab.CROSS_REFERENCES -> CrossReferenceScreen(viewModel = viewModel)
                            NavTab.GREEK_WORD -> GreekWordScreen(viewModel = viewModel)
                            NavTab.HEBREW_WORD -> HebrewWordScreen(viewModel = viewModel)
                            NavTab.VERSE_SCROLL -> VerseScrollScreen(viewModel = viewModel)
                            NavTab.HIGHLIGHTS -> HighlightedVersesScreen(
                                viewModel = viewModel,
                                themeMode = themeMode,
                                onOpenVerse = { viewModel.openHighlightedVerse(it) },
                                onClose = {
                                    viewModel.backToHighlightsSourceVerse()
                                    viewModel.selectTab(NavTab.READER)
                                }
                            )
                            NavTab.SETTINGS -> SettingsScreen(
                                viewModel = viewModel,
                                onShowTour = { viewModel.startTour() },
                                onToggleReminders = onToggleReminders,
                                onExportLocal = {
                                    val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                    exportLauncher.launch("${if (Edition.TELUGU_ONLY) "naa_bible" else "mybible"}_backup_$stamp.json")
                                },
                                onImportLocal = { importLauncher.launch(arrayOf("application/json")) },
                                onDriveSignIn = { driveSignInLauncher.launch(viewModel.getDriveSignInIntent()) },
                                onDriveBackup = { runDriveBackup() },
                                onDriveRestore = { runDriveRestore() }
                            )
                        }
                        }
                    }
                    }

                    // Bible data import banner — bundled/downloaded Telugu
                    // + KJV text loading into Room on first launch.
                    val progress = importProgress
                    if (progress != null) {
                        BibleDataImportBanner(
                            modifier = Modifier.align(Alignment.BottomCenter).noWider(560.dp),
                            label = progress.label,
                            detail = progress.detail,
                            done = progress.done,
                            total = progress.total
                        )
                    } else if (importError != null) {
                        BibleDataImportErrorBanner(
                            modifier = Modifier.align(Alignment.BottomCenter).noWider(560.dp),
                            message = importError!!,
                            onRetry = { viewModel.retryBibleDataImport() }
                        )
                    }

                    // Book/Chapter Picker — full-screen, matching Capacitor's
                    // #picker (a fixed, full-viewport panel that slides up
                    // over everything, not a partial-height sheet).
                    AnimatedVisibility(
                        visible = showBookPicker,
                        enter = slideInVertically(
                            animationSpec = tween(340),
                            initialOffsetY = { fullHeight -> fullHeight }
                        ),
                        exit = pageExit(340)
                    ) {
                        BookChapterPickerSheet(
                            currentBook = currentBook,
                            onDismiss = { viewModel.setShowBookPicker(false) },
                            onSelectBookAndChapter = { book, chap ->
                                // Clears any stale "spotlight this verse"
                                // target from an earlier jump so a plain
                                // book/chapter browse (no specific verse)
                                // doesn't inherit it — see clearVerseFocus()'s
                                // doc for what that broke previously.
                                viewModel.clearVerseFocus()
                                viewModel.disableBlurModeForNavigation()
                                viewModel.loadChapter(book, chap)
                                viewModel.setShowBookPicker(false)
                            },
                            onSelectVerse = { book, chap, verse ->
                                viewModel.disableBlurModeForNavigation()
                                viewModel.jumpToVerse(book, chap, verse)
                                viewModel.setShowBookPicker(false)
                            },
                            getVerseCount = { book, chap -> viewModel.getVerseCount(book, chap) }
                        )
                    }

                    // English Dictionary Sheet
                    if (selectedEnglishWord != null) {
                        val isWordSaved = savedWords.any {
                            it.dedupeKey() == SavedWordItem(language = SavedWordLanguage.ENGLISH, word = selectedEnglishWord!!).dedupeKey()
                        }
                        EnglishDictionarySheet(
                            word = selectedEnglishWord!!,
                            entry = dictionaryEntry,
                            isLoading = isLoadingDictionary,
                            onDismiss = { viewModel.dismissEnglishWordSheet() },
                            isSaved = isWordSaved,
                            onToggleSave = { viewModel.toggleSaveCurrentEnglishWord() }
                        )
                    }

                    // Verse-mention preview sheet — opened by tapping a
                    // linkified reference inside note text (Notes list card
                    // or Note Reader body). Matches Capacitor's
                    // #verseTextSheet: shows the verse without leaving the
                    // note; "Open in Reader" is a separate explicit tap
                    // that also closes any open note screen, matching
                    // vtsOpenReader's onclick clearing closeNotesList()/
                    // closeNoteEditor() before loading the chapter.
                    val verseMentionPreview by viewModel.verseMentionPreview.collectAsState()
                    if (verseMentionPreview != null) {
                        val preview = verseMentionPreview!!
                        VerseMentionPreviewSheet(
                            book = preview.book,
                            chapter = preview.chapter,
                            verse = preview.verse,
                            verseText = preview.text,
                            toVerse = preview.toVerse,
                            onInsert = if (preview.quotable) {
                                { viewModel.insertPreviewInNote() }
                            } else null,
                            onOpenInReader = {
                                val lexiconOriginTab = preview.lexiconOriginTab
                                val mentionNoteReturnItem = preview.noteReturnItem
                                viewModel.closeVerseMentionPreview()
                                if (lexiconOriginTab != null) {
                                    viewModel.setLexiconReturnTab(lexiconOriginTab)
                                } else {
                                    if (mentionNoteReturnItem != null) viewModel.setNoteReturnItem(mentionNoteReturnItem)
                                    viewModel.closeNoteReader()
                                    viewModel.closeNoteEditor()
                                }
                                viewModel.disableBlurModeForNavigation()
                                // A whole chapter opens at its top.
                                if (preview.verse == 0) viewModel.jumpToVerse(preview.book, preview.chapter, 1, focusVerse = false)
                                else viewModel.jumpToVerse(preview.book, preview.chapter, preview.verse)
                                viewModel.selectTab(NavTab.READER)
                            },
                            onDismiss = { viewModel.closeVerseMentionPreview() }
                        )
                    }

                    // Note Reader — full page, slides up over Notes just
                    // like the Book/Chapter picker does over Reader.
                    // `lastReadNote` keeps the most recent non-null note
                    // around through the exit animation — `noteToRead`
                    // itself flips to null the instant close is requested,
                    // and without this the page would blank out mid-slide
                    // instead of sliding away with its content intact.
                    // Updated synchronously during composition (not via
                    // LaunchedEffect) so NoteReaderScreen never composes even
                    // one frame with a stale note — LaunchedEffect runs after
                    // composition commits, which was late enough to flash the
                    // previous note's content before this one.
                    var lastReadNote by remember { mutableStateOf(noteToRead) }
                    if (noteToRead != null) {
                        lastReadNote = noteToRead
                    }
                    AnimatedVisibility(
                        visible = noteToRead != null,
                        enter = slideInVertically(
                            animationSpec = tween(300),
                            initialOffsetY = { fullHeight -> fullHeight }
                        ),
                        exit = pageExit(300)
                    ) {
                        val opened = lastReadNote
                        // As it's saved now (a tick box ticked on it), not as it was opened.
                        val note = opened?.let { o -> allNotes.firstOrNull { it.id == o.id } ?: o }
                        if (note != null) {
                            NoteReaderScreen(
                                noteItem = note,
                                themeMode = themeMode,
                                onBack = { viewModel.leaveNoteReader() },
                                // Matches Capacitor's nrEditPage.onclick:
                                // closeNoteReader(); closeNotesList();
                                // openNoteEditor(n) — this app's Notes tab
                                // has no separate "list" overlay to close,
                                // so just close the reader and open the
                                // editor for this note.
                                onEdit = {
                                    viewModel.leaveNoteReader()
                                    viewModel.openNoteEditor(note)
                                },
                                onOpenVerseMention = { book, chapter, verse ->
                                    viewModel.openVerseMentionPreview(book, chapter, verse, noteReturnItem = note)
                                },
                                onOpenRefs = { range ->
                                    viewModel.openVerseMentionPreview(range.book, range.chapter, range.from, noteReturnItem = note, toVerse = range.to)
                                },
                                onToggleCheck = { para -> viewModel.toggleNoteCheck(note, para) }
                            )
                        }
                    }

                    // Note Editor — the one page a note is written on, new or opened to edit. The
                    // draft it shows is kept through the exit animation (it's cleared the moment the
                    // page closes), updated during composition so the page never shows an old one.
                    var lastDraft by remember { mutableStateOf(noteDraft) }
                    if (showNoteEditor && noteDraft != null) {
                        lastDraft = noteDraft
                    }
                    AnimatedVisibility(
                        visible = showNoteEditor && noteDraft != null,
                        enter = slideInVertically(
                            animationSpec = tween(300),
                            initialOffsetY = { fullHeight -> fullHeight }
                        ),
                        // Closed by a widget shortcut on its way in: just gone, as the other pages.
                        exit = pageExit(300)
                    ) {
                        val draft = lastDraft
                        if (draft != null) {
                            NoteEditorScreen(
                                draft = draft,
                                themeMode = themeMode,
                                knownTags = tagDefinitions.map { it.name },
                                onClose = { viewModel.closeNoteEditor() },
                                onDiscard = { viewModel.discardNoteDraft() },
                                onDelete = { viewModel.deleteNoteDraft() },
                                onAddVerse = { viewModel.addVerseToDraft() },
                                onPreviewReference = { range ->
                                    viewModel.openVerseMentionPreview(range.book, range.chapter, range.from, toVerse = range.to, quotable = true)
                                },
                                verseCounts = chapterVerseCounts
                            )
                        }
                    }

                    // Tags screen — full page pushed over Notes, same
                    // slide-up treatment as the Note editor/reader above.
                    // Unlike those, it has no per-item "current tag" state
                    // to preserve across the exit animation, so it doesn't
                    // need the lastValue-during-composition trick.
                    AnimatedVisibility(
                        visible = showTagsScreen,
                        enter = slideInVertically(
                            animationSpec = tween(300),
                            initialOffsetY = { fullHeight -> fullHeight }
                        ),
                        exit = pageExit(300)
                    ) {
                        TagsScreen(viewModel = viewModel)
                    }

                    // Saved Words screen — full page pushed over Search,
                    // same slide-up treatment as Tags above.
                    AnimatedVisibility(
                        visible = showSavedWordsScreen,
                        enter = slideInVertically(
                            animationSpec = tween(300),
                            initialOffsetY = { fullHeight -> fullHeight }
                        ),
                        exit = pageExit(300)
                    ) {
                        SavedWordsScreen(viewModel = viewModel)
                    }

                    // Guided app tour — see MainViewModel's TourMode doc and
                    // ui/components/GuidedTourComponents.kt for the step
                    // content/overlay UI. Switches the real active tab to
                    // match the current step (see the LaunchedEffect below)
                    // so the tour walks the user to each feature's actual
                    // location instead of just describing it.
                    when (tourMode) {
                        TourMode.CHOOSING -> TourChoiceDialog(
                            onChooseCurated = { viewModel.chooseTourVariant(TourMode.CURATED) },
                            onChooseEverything = { viewModel.chooseTourVariant(TourMode.FULL) },
                            onDismiss = { viewModel.finishTour() }
                        )
                        TourMode.CURATED, TourMode.FULL -> {
                            val steps = if (tourMode == TourMode.FULL) FULL_TOUR_STEPS else CURATED_TOUR_STEPS
                            val clampedIndex = tourStepIndex.coerceIn(0, steps.lastIndex)
                            LaunchedEffect(clampedIndex, tourMode) {
                                viewModel.selectTab(steps[clampedIndex].tab)
                            }
                            GuidedTourOverlay(
                                steps = steps,
                                stepIndex = clampedIndex,
                                onBack = { viewModel.setTourStepIndex((clampedIndex - 1).coerceAtLeast(0)) },
                                onNext = {
                                    if (clampedIndex == steps.lastIndex) viewModel.finishTour()
                                    else viewModel.setTourStepIndex(clampedIndex + 1)
                                },
                                onSkip = { viewModel.finishTour() }
                            )
                        }
                        TourMode.NONE -> {}
                    }

                    if (tourJustFinishedCurated) {
                        TourCuratedEndDialog(onDismiss = { viewModel.dismissTourCuratedEndNote() })
                    }

                    // A change with a way to take it back: "Unmarked John 3:16", "Marked John 3
                    // studied", "Cleared 1,234 studied verses", "Deleted “Prayer list”" (see
                    // MainViewModel.changeUndo). Over whichever page is showing; on the Reader,
                    // above its bar.
                    val changeUndo by viewModel.changeUndo.collectAsState()
                    val undoSnackbar = remember { SnackbarHostState() }
                    LaunchedEffect(changeUndo?.id) {
                        val change = changeUndo ?: return@LaunchedEffect
                        val result = undoSnackbar.showSnackbar(change.message, actionLabel = "Undo", duration = SnackbarDuration.Long)
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoChange(change.id)
                        else viewModel.dismissChangeUndo(change.id)
                    }
                    SnackbarHost(
                        hostState = undoSnackbar,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = if (activeTab == NavTab.READER) 84.dp else 16.dp)
                    ) { data ->
                        // The page's ink and paper the other way round, and "Undo" in gold, not
                        // Material's default purple-gray (the themes don't set its inverse colors).
                        val inkIsDark = MaterialTheme.colorScheme.onBackground.luminance() < 0.5f
                        Snackbar(
                            snackbarData = data,
                            containerColor = MaterialTheme.colorScheme.onBackground,
                            contentColor = MaterialTheme.colorScheme.background,
                            actionColor = if (inkIsDark) PickerDarkGold else Color(0xFF6B5218)
                        )
                    }
                }
                }
            }
        }
    }
}

/** [list] beside the chapter, on two pages (see MainViewModel.listOpenNow): its own page, closed by its ×. */
@Composable
private fun ListBeside(viewModel: MainViewModel, list: NavTab, themeMode: ThemeMode) {
    CompositionLocalProvider(LocalBeside provides viewModel::closeListBeside) {
        when (list) {
            NavTab.SEARCH -> SearchScreen(viewModel = viewModel, themeMode = themeMode)
            NavTab.HIGHLIGHTS -> HighlightedVersesScreen(
                viewModel = viewModel,
                themeMode = themeMode,
                onOpenVerse = { viewModel.openHighlightedVerse(it) },
                onClose = viewModel::closeListBeside
            )
            else -> {
                // One verse's list can take another's place, and starts from its own.
                val source by viewModel.crossReferenceSourceVerse.collectAsState()
                key(source?.let { Triple(it.book, it.chapter, it.number) }) { CrossReferenceScreen(viewModel = viewModel) }
            }
        }
    }
}
