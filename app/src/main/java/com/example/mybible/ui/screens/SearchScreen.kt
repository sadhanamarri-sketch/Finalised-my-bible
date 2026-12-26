package com.example.mybible.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwipeUp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import com.example.mybible.edition.Icon
import com.example.mybible.edition.Edition
import com.example.mybible.edition.Text
import com.example.mybible.edition.labelFont
import com.example.mybible.edition.tr
import com.example.mybible.search.TeluguReference
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mybible.BiblePlace
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.example.mybible.bookName
import com.example.mybible.versesByChapter
import com.example.mybible.ui.components.BOOK_CHAPTER_COUNTS
import com.example.mybible.FilterSummary
import com.example.mybible.SheetChip
import com.example.mybible.label
import com.example.mybible.model.ClosestWord
import com.example.mybible.model.MatchedWord
import com.example.mybible.model.OriginalWordCard
import com.example.mybible.model.RelatedKind
import com.example.mybible.model.WordCount
import com.example.mybible.model.SearchHit
import com.example.mybible.model.SearchOutcome
import com.example.mybible.model.TopicCard
import com.example.mybible.model.TopicSource
import com.example.mybible.model.ThemeMode
import com.example.mybible.ui.KeepPlaceBeside
import com.example.mybible.ui.LocalBeside
import com.example.mybible.ui.LocalRoom
import com.example.mybible.ui.MainViewModel
import com.example.mybible.ui.Room
import com.example.mybible.ui.rememberTurned
import com.example.mybible.ui.components.BackTopBar
import com.example.mybible.ui.components.DsSwitch
import com.example.mybible.ui.components.NeSectionLabel
import com.example.mybible.ui.theme.WorkSansFontFamily
import com.example.mybible.versescroll.VerseRef
import com.example.mybible.versesByBook
import com.example.mybible.within
import com.example.mybible.wordsFound
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    viewModel: MainViewModel,
    themeMode: ThemeMode,
    modifier: Modifier = Modifier
) {
    // A Nave's topic opened from the results covers them, with its own back; the results keep
    // their place underneath (saved as they leave, like a trip to the Reader).
    val openTopic by viewModel.openTopic.collectAsState()
    val topic = openTopic
    if (topic != null) {
        TopicScreen(topic, viewModel, modifier)
    } else {
        SearchPage(viewModel, themeMode, modifier)
    }
}

@Composable
private fun SearchPage(
    viewModel: MainViewModel,
    themeMode: ThemeMode,
    modifier: Modifier
) {
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchedFor by viewModel.searchedFor.collectAsState()
    val outcome by viewModel.searchOutcome.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val caseSensitive by viewModel.searchCaseSensitive.collectAsState()
    val savedScrollIndex by viewModel.searchScrollIndex.collectAsState()
    val savedScrollOffset by viewModel.searchScrollOffset.collectAsState()
    val searchHistory by viewModel.searchHistory.collectAsState()
    val lastTappedKey by viewModel.searchLastTappedKey.collectAsState()
    val place by viewModel.searchPlace.collectAsState()
    val outcomeAll by viewModel.searchOutcomeAll.collectAsState()
    val outcomeInPlace by viewModel.searchOutcomeInPlace.collectAsState()
    val picked by viewModel.searchPicked.collectAsState()
    val words = remember(outcomeInPlace, picked) { wordChips(outcomeInPlace, picked) }
    val readerBook by viewModel.currentBook.collectAsState()
    var showFilterSheet by rememberTurned(false, key = "search_filter")

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = savedScrollIndex,
        initialFirstVisibleItemScrollOffset = savedScrollOffset
    )

    // Marks the last-tapped result with an accent bar on return, so the
    // user can spot which one they already visited — cleared on the first
    // scroll after landing (same "scroll to clear" idea as Reader's
    // xrefFocusActive), not on a timer or tap, since scrolling is the
    // natural signal that they've moved on to browsing something else.
    //
    // Beside the chapter (a Tab sideways) it stays: it's the one shown there.
    val beside = LocalBeside.current != null
    LaunchedEffect(lastTappedKey, beside) {
        if (lastTappedKey == null || beside) return@LaunchedEffect
        val landedIndex = listState.firstVisibleItemIndex
        val landedOffset = listState.firstVisibleItemScrollOffset
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (idx, offset) ->
                if (idx != landedIndex || kotlin.math.abs(offset - landedOffset) > 4) {
                    viewModel.clearSearchLastTapped()
                }
            }
    }

    // Auto-focus the search field and pop the keyboard the moment this
    // screen appears (e.g. tapping Search on the home screen widget) —
    // otherwise the user lands here and has to manually tap the field
    // before they can type. Skipped when arriving via "Return to search
    // results" (see suppressNextSearchAutofocus), since that flow is meant
    // to drop the user back into browsing their existing results, not
    // straight into the keyboard.
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val suppressAutofocus by viewModel.suppressNextSearchAutofocus.collectAsState()

    // The field is driven by a local TextFieldValue (not the raw String
    // from the ViewModel) so the cursor position can be controlled
    // explicitly. With the plain-String OutlinedTextField overload, a
    // fresh composable instance always starts with an internal selection
    // of (0,0) — so returning to Search with a query already in it (e.g.
    // after backing out to Reader and back) and calling requestFocus()
    // below would drop the cursor before the first character instead of
    // after the last one.
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(text = searchQuery, selection = TextRange(searchQuery.length)))
    }
    // Keeps the field in sync when the query changes from outside typing
    // (e.g. tapping a "recent search" chip) — cursor goes to the end in
    // that case too, matching how a real search field behaves.
    LaunchedEffect(searchQuery) {
        if (textFieldValue.text != searchQuery) {
            textFieldValue = TextFieldValue(text = searchQuery, selection = TextRange(searchQuery.length))
        }
    }

    // Search's index takes a moment to build the first time: start on it now, while the user types.
    LaunchedEffect(Unit) { viewModel.prepareSearch() }

    // Another place in the filter is another list: from its top. (Not on coming back to the page.)
    var shownPlace by remember { mutableStateOf(place) }
    LaunchedEffect(place) {
        if (place != shownPlace) {
            shownPlace = place
            listState.scrollToItem(0)
        }
    }

    // The nearest word's line is the first thing in the list, which else keeps its place by its verses: up to it.
    val nearest = outcome.closest.firstOrNull()?.let { searchedFor to it.text }
    var shownNearest by remember { mutableStateOf(nearest) }
    LaunchedEffect(nearest) {
        if (nearest != shownNearest) {
            shownNearest = nearest
            if (nearest != null) listState.scrollToItem(0)
        }
    }

    // On a Tab, only when it's opened to search (see searchFocusAsked).
    val onTab = LocalRoom.current != Room.PHONE
    val focusAsked by viewModel.searchFocusAsked.collectAsState()
    LaunchedEffect(if (onTab) focusAsked else Unit) {
        val asked = focusAsked != viewModel.searchFocusGiven
        viewModel.searchFocusGiven = focusAsked
        if (suppressAutofocus) {
            viewModel.consumeSuppressSearchAutofocus()
        } else if (asked || !onTab) {
            // The field sits in Scaffold's content, which is composed as the
            // page is first laid out. When Search is in the app's very first
            // frame (a widget shortcut opening it), this can run before that
            // and requestFocus() throws; a frame later the field is there.
            withFrameNanos { }
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    KeepPlaceBeside(listState, viewModel::saveSearchScrollPosition)
    // SearchScreen is fully disposed (not just hidden) when the user
    // switches tabs — save scroll position on the way out so "return to
    // search results" lands back in the same spot.
    DisposableEffect(Unit) {
        onDispose {
            viewModel.saveSearchScrollPosition(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }

    Scaffold(
        topBar = {
            BackTopBar(
                title = "Search",
                onBack = {
                    // Same "hide before navigating away" as the field's own
                    // search action below — otherwise a focused field's
                    // keyboard state stays dangling on a screen the user
                    // has already left, and can resurface later (e.g. once
                    // a sheet opened from a still-composed screen closes).
                    keyboardController?.hide()
                    focusManager.clearFocus()
                    viewModel.leaveSearch()
                },
                actions = {
                    // Like Highlighted Verses' filter button: coral, with a dot, while a place is picked.
                    val narrowed = place != BiblePlace.WholeBible
                    IconButton(onClick = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        showFilterSheet = true
                    }) {
                        Box {
                            Icon(
                                Icons.Default.FilterList,
                                contentDescription = if (narrowed) "Filter results, filter on" else "Filter results",
                                tint = if (narrowed) MaterialTheme.colorScheme.primary else LocalContentColor.current
                            )
                            if (narrowed) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-3).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                    }
                    if (!Edition.TELUGU_ONLY) IconButton(onClick = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        viewModel.openSavedWordsScreen()
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = "Saved Words"
                        )
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(16.dp)
    ) {
        OutlinedTextField(
            value = textFieldValue,
            onValueChange = {
                textFieldValue = it
                viewModel.onSearchQueryChanged(it.text)
            },
            label = { Text("Search in the Bible") },
            leadingIcon = { Icon(imageVector = Icons.Default.Search, contentDescription = "Search") },
            trailingIcon = {
                Row {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.clearSearchInput() }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                    if (Edition.TELUGU_ONLY) {
                        VoiceSearchButton(
                            onOpen = {
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            },
                            onHeard = viewModel::searchFromHistory
                        )
                    }
                }
            },
            shape = RoundedCornerShape(8.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    viewModel.commitSearchToHistory()
                    keyboardController?.hide()
                    focusManager.clearFocus()
                }
            ),
            // Coral focus ring instead of Material's default primary blue —
            // matches the flat/line-bordered look the rest of the app's
            // inputs use (see NeTextField) rather than the stock Material
            // outlined-field treatment.
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedLabelColor = MaterialTheme.colorScheme.primary,
                cursorColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(searchFocusRequester)
                .testTag("search_input_field")
        )

        if (place != BiblePlace.WholeBible) {
            FilterSummary(
                text = place.label(readerBook, 0),
                onOpen = { showFilterSheet = true },
                onClear = viewModel::clearSearchPlace,
                modifier = Modifier.padding(top = 10.dp)
            )
        }

        // Recent searches — only worth showing once there's nothing typed
        // and nothing already found; once results are on screen the
        // suggestions would just be clutter above them.
        if (searchHistory.isNotEmpty() && searchQuery.isBlank() && outcome.hits.isEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent searches",
                    fontSize = 12.5.sp,
                    fontFamily = WorkSansFontFamily,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Clear",
                    fontSize = 12.5.sp,
                    fontFamily = WorkSansFontFamily,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { viewModel.clearSearchHistory() }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(searchHistory) { term ->
                    // Bordered pill instead of Material's default filled
                    // AssistChip — matches the neutral chip look used for
                    // note references (see NoteEditorScreen's ref-chip)
                    // rather than a solid Material surface-tint fill.
                    AssistChip(
                        onClick = { viewModel.searchFromHistory(term) },
                        label = { Text(term, fontSize = 13.sp, fontFamily = WorkSansFontFamily, letterSpacing = 0.sp) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.History,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remove from recent searches",
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { viewModel.removeSearchHistoryItem(term) }
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            leadingIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            trailingIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = AssistChipDefaults.assistChipBorder(
                            enabled = true,
                            borderColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            val narrowed = picked.isNotEmpty() && !isSearching && searchQuery.trim().length >= 2
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        isSearching -> " "
                        searchQuery.trim().length < 2 -> " "
                        narrowed -> "${outcome.hits.size} of " + if (outcomeInPlace.hits.size == 1) "1 verse" else "${outcomeInPlace.hits.size} verses"
                        else -> countLine(outcome)
                    },
                    fontSize = 13.sp,
                    fontFamily = WorkSansFontFamily,
                    letterSpacing = 0.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // With word chips picked: all of the verses again. Up here, it's there whichever
                // chips the row has in view.
                if (narrowed) {
                    Text(
                        text = "Show all",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = WorkSansFontFamily,
                        letterSpacing = 0.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = viewModel::clearSearchWords)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
            // The results as a Verse Scroll, one verse at a time, shuffled: all of them, with the
            // words picked still picked there.
            if (!isSearching && searchQuery.trim().length >= 2 && outcome.hits.isNotEmpty()) {
                ScrollTheseButton {
                    val hits = outcomeInPlace.hits
                    val refs = hits.map { VerseRef(it.verse.book, it.verse.chapter, it.verse.number) }
                    viewModel.scrollVerses(
                        title = scrollTitle(searchedFor, outcome),
                        from = "Search",
                        refs = refs,
                        matched = refs.zip(hits) { ref, hit -> ref.key to hit.matched }.toMap(),
                        only = picked
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (!Edition.TELUGU_ONLY) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Case-sensitive",
                fontSize = 13.sp,
                fontFamily = WorkSansFontFamily,
                letterSpacing = 0.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(6.dp))
            DsSwitch(
                checked = caseSensitive,
                onCheckedChange = { viewModel.setSearchCaseSensitive(it) },
                modifier = Modifier.testTag("search_case_sensitive_toggle")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (isSearching) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                CircularProgressIndicator()
            }
        } else if (searchQuery.trim().length < 2) {
            SearchHelp()
        } else {
            // Elevated Cards, not flat/hairline-divided rows — the one
            // place in this pass keeping Material's card-with-shadow look
            // rather than the flat-bordered treatment used elsewhere
            // (Cross References/Highlighted Verses), by request.
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (outcome.closest.isNotEmpty()) {
                    item(key = "closest") {
                        NearestWords(searchedFor, outcome.closest, themeMode, onSearch = { viewModel.searchInstead(it) })
                    }
                }
                if (outcome.originalWords.isNotEmpty()) {
                    item(key = "words") { OriginalWordCards(outcome.originalWords) }
                }
                if (outcome.topics.isNotEmpty()) {
                    item(key = "topics") {
                        TopicCards(outcome.topics, onOpen = { viewModel.openTopic(it.topicId, it.section, it.lines, it.sectionLabel.takeIf { _ -> it.lines.isNotEmpty() }) })
                    }
                }
                if (words.isNotEmpty()) {
                    item(key = "found-by") {
                        WordChips(words, picked, themeMode, onPick = viewModel::toggleSearchWord)
                    }
                }
                outcome.suggestion?.let { suggestion ->
                    item(key = "suggestion") {
                        DidYouMean(suggestion, onClick = { viewModel.searchInstead(suggestion) })
                    }
                }
                if (outcome.hits.isEmpty() && outcome.suggestion == null) {
                    item(key = "none") {
                        if (outcomeAll.hits.isEmpty() && outcomeAll.eachWord.isNotEmpty()) {
                            EachWord(outcomeAll.eachWord, themeMode, onSearch = { viewModel.searchInstead(it) })
                        } else {
                            Text(
                                text = when {
                                    outcomeAll.hits.isNotEmpty() -> "None in ${place.label(readerBook, 0)}"
                                    else -> "No matching verses found"
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = WorkSansFontFamily,
                                letterSpacing = 0.sp,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(top = 24.dp).fillMaxWidth(),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                if (outcome.closeMatches) {
                    item(key = "close-heading") { ResultsHeading("No verse has every word. These have all but one:", spaced = false) }
                }
                val card: @Composable (SearchHit) -> Unit = { hit ->
                    SearchResultCard(
                        hit = hit,
                        isLastTapped = hit.key() == lastTappedKey,
                        onClick = {
                            if (beside) {
                                // The page stays, but the typing's done.
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            }
                            viewModel.openSearchResult(hit.verse)
                        }
                    )
                }
                items(outcome.hits.subList(0, outcome.exactCount), key = { it.key() }) { card(it) }
                if (outcome.relatedCount > 0 && !outcome.closeMatches) {
                    item(key = "related-heading") {
                        Column {
                            ResultsHeading(
                                when (outcome.relatedKind) {
                                    RelatedKind.SAME_MEANING -> "Same meaning, other words"
                                    RelatedKind.INSIDE_LONGER_WORDS -> "Inside longer words"
                                    RelatedKind.OLD_TESTAMENT -> "In the Old Testament"
                                    RelatedKind.NEW_TESTAMENT -> "In the New Testament"
                                    RelatedKind.PERSON -> outcome.relatedHeading ?: "In their own words"
                                }
                            )
                            // Which Hebrew word a Greek one stands for, and how we know.
                            outcome.relatedNote?.let { note ->
                                Text(
                                    text = note,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    fontFamily = WorkSansFontFamily,
                                    letterSpacing = 0.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                        }
                    }
                }
                items(outcome.hits.subList(outcome.exactCount, outcome.hits.size), key = { it.key() }) { card(it) }
            }
        }
    }
    }

    if (showFilterSheet) {
        SearchFilterSheet(
            all = outcomeAll,
            place = place,
            readerBook = readerBook,
            themeMode = themeMode,
            onPlaceChange = viewModel::setSearchPlace,
            onDismiss = { showFilterSheet = false }
        )
    }
}

/**
 * Searches for what's said in Telugu, heard by the phone's own voice typing (Google's, on most), which asks for the
 * microphone itself. That needs the internet, on any phone without Telugu voice typing of its own: closed with nothing
 * heard and no internet, that's said, in Telugu.
 */
@Composable
private fun VoiceSearchButton(onOpen: () -> Unit, onHeard: (String) -> Unit) {
    val context = LocalContext.current
    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            if (!context.isOnline()) Toast.makeText(context, tr("Voice search needs the internet. Type the words instead."), Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        TeluguReference.bestHeard(heard)?.let(onHeard)
    }
    IconButton(
        onClick = {
            onOpen()
            try {
                listen.launch(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "te-IN")
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "te-IN")
                        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, tr("Say a word, or a verse: “John 3:16”"))
                )
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(context, tr("This phone has no voice typing"), Toast.LENGTH_LONG).show()
            }
        },
        modifier = Modifier.testTag("search_voice")
    ) {
        Icon(Icons.Default.Mic, contentDescription = "Search by voice", tint = MaterialTheme.colorScheme.primary)
    }
}

private fun Context.isOnline(): Boolean {
    val networks = getSystemService(ConnectivityManager::class.java)
    return networks.getNetworkCapabilities(networks.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
}

// Same "book:chapter:verse" as MainViewModel's searchLastTappedKey.
private fun SearchHit.key() = "${verse.book}:${verse.chapter}:${verse.number}"

// What Verse Scroll's top bar calls a search's verses: the words searched for, or the nearest to them they
// have; or, for a Greek or Hebrew word searched by its number ("Find every verse with this word"), the word:
// "agápē", not "G26".
private fun scrollTitle(query: String, outcome: SearchOutcome): String {
    val word = outcome.originalWords.singleOrNull()?.takeIf { it.number.equals(query, ignoreCase = true) }
    return "\u201c${word?.transliteration ?: outcome.closest.firstOrNull()?.text ?: query}\u201d"
}

/** "Scroll these": a list's verses in Verse Scroll (Search's results, a topic's references). */
@Composable
internal fun ScrollTheseButton(onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
    ) {
        Icon(
            Icons.Default.SwipeUp,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "Scroll these",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = WorkSansFontFamily,
            letterSpacing = 0.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 6.dp)
        )
    }
}

// Shaped like Highlighted Verses' filter sheet: where to look, each choice with how many of the
// results it has; changes apply as they're tapped, and the button closes the sheet.
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SearchFilterSheet(
    all: SearchOutcome,
    place: BiblePlace,
    readerBook: String,
    themeMode: ThemeMode,
    onPlaceChange: (BiblePlace) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val byBook = remember(all) { all.versesByBook() }
    fun count(choice: BiblePlace) = all.within(choice).hits.size

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Filter Results", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (place != BiblePlace.WholeBible) {
                    Text(
                        text = "Clear",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { onPlaceChange(BiblePlace.WholeBible) }
                            .padding(vertical = 6.dp)
                    )
                }
            }

            // A long list of chapters scrolls, the button under it always in view.
            Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                NeSectionLabel("Show")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // The book being read, when the results have it, then any other book they have.
                    val reading = BiblePlace.Book(readerBook).takeIf { byBook.any { it.first == readerBook } || place.bookName == readerBook }
                    listOfNotNull(BiblePlace.WholeBible, BiblePlace.OldTestament, BiblePlace.NewTestament, reading).forEach { choice ->
                        SheetChip(
                            text = choice.label(readerBook, 0),
                            count = count(choice),
                            selected = place == choice || (choice is BiblePlace.Book && place.bookName == choice.name),
                            themeMode = themeMode,
                            onClick = { onPlaceChange(choice) }
                        )
                    }
                    Box {
                        var menuOpen by remember { mutableStateOf(false) }
                        val chosen = place.bookName?.let { BiblePlace.Book(it) }?.takeIf { it != reading }
                        SheetChip(
                            text = chosen?.name ?: "Other book",
                            count = chosen?.let { count(it) },
                            selected = chosen != null,
                            themeMode = themeMode,
                            trailing = Icons.Default.ArrowDropDown,
                            onClick = { menuOpen = true }
                        )
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (byBook.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("No verses found", fontFamily = WorkSansFontFamily, letterSpacing = 0.sp) },
                                    enabled = false,
                                    onClick = {}
                                )
                            }
                            byBook.forEach { (book, n) ->
                                DropdownMenuItem(
                                    text = { Text(book, fontFamily = WorkSansFontFamily, letterSpacing = 0.sp) },
                                    trailingIcon = {
                                        Text(
                                            text = "$n",
                                            fontFamily = WorkSansFontFamily,
                                            letterSpacing = 0.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onPlaceChange(BiblePlace.Book(book))
                                    }
                                )
                            }
                        }
                    }
                }

                // A chapter of the book picked: those the results are in (and the one picked), with how many.
                place.bookName?.takeIf { (BOOK_CHAPTER_COUNTS[it] ?: 1) > 1 }?.let { book ->
                    val chapters = remember(all, book) { all.versesByChapter(book) }
                    val picked = (place as? BiblePlace.Chapter)?.number
                    val shownChapters = if (picked == null || chapters.any { it.first == picked }) chapters
                    else (chapters + (picked to 0)).sortedBy { it.first }
                    if (shownChapters.isNotEmpty()) {
                        NeSectionLabel("Chapter")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SheetChip(
                                text = "All of $book",
                                count = count(BiblePlace.Book(book)),
                                selected = picked == null,
                                themeMode = themeMode,
                                onClick = { onPlaceChange(BiblePlace.Book(book)) }
                            )
                            shownChapters.forEach { (chapter, n) ->
                                SheetChip(
                                    text = "$chapter",
                                    count = n,
                                    selected = chapter == picked,
                                    themeMode = themeMode,
                                    onClick = { onPlaceChange(BiblePlace.Chapter(book, chapter)) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            val shown = count(place)
            Button(
                onClick = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    when (shown) {
                        0 -> "No matching verses"
                        1 -> "Show 1 verse"
                        else -> "Show $shown verses"
                    }
                )
            }
        }
    }
}

private fun countLine(outcome: SearchOutcome): String {
    fun verses(n: Int) = if (n == 1) "1 verse" else "$n verses"
    val related = when (outcome.relatedKind) {
        RelatedKind.SAME_MEANING -> "with the same meaning"
        RelatedKind.INSIDE_LONGER_WORDS -> "inside longer words"
        RelatedKind.OLD_TESTAMENT -> "in the Old Testament"
        RelatedKind.NEW_TESTAMENT -> "in the New Testament"
        // "in Paul's letters"
        RelatedKind.PERSON -> outcome.relatedHeading?.replaceFirstChar { it.lowercase() } ?: "in their own words"
    }
    return when {
        outcome.hits.isEmpty() -> "No verses found"
        outcome.closeMatches -> verses(outcome.hits.size) + " with all but one word"
        outcome.relatedCount == 0 -> verses(outcome.exactCount)
        outcome.exactCount == 0 -> verses(outcome.relatedCount) + " " + related
        else -> verses(outcome.exactCount) + " · ${outcome.relatedCount} more " + related
    }
}

// The chips to pick from: what found the verses in the filter's place, with how many. One picked
// stays, at 0, when none of its verses are there, so it can be unpicked. None when there'd be one.
private fun wordChips(inPlace: SearchOutcome, picked: Set<MatchedWord>): List<Pair<MatchedWord, Int>> {
    val found = wordsFound(inPlace.hits.map { it.matched })
    val chips = found + picked.filter { word -> found.none { it.first == word } }.map { it to 0 }
    return if (chips.size < 2 && picked.isEmpty()) emptyList() else chips
}

// What found the verses — the word in each of its forms, King James wording, Greek and Hebrew
// words — none picked at first, which is all of them. Picking some shows only theirs (Show all, by
// the count above, all of them again). As in Verse Scroll's choice of verses.
@Composable
private fun WordChips(
    words: List<Pair<MatchedWord, Int>>,
    picked: Set<MatchedWord>,
    themeMode: ThemeMode,
    onPick: (MatchedWord) -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(words, key = { (word, _) -> "${word.kind}:${word.label}" }) { (word, count) ->
            SheetChip(
                // Not a form of the word itself: "KJV: charity".
                text = if (word.kind == MatchedWord.Kind.WORDING) "KJV: ${word.label}" else word.label,
                selected = word in picked,
                themeMode = themeMode,
                count = count,
                onClick = { onPick(word) }
            )
        }
    }
}

// The topics the search names, Nave's and Torrey's: the first few, the rest a tap away.
@Composable
private fun TopicCards(topics: List<TopicCard>, onOpen: (TopicCard) -> Unit) {
    var showAll by remember(topics) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ResultsHeading("Topics")
        for (topic in if (showAll) topics else topics.take(TOPICS_SHOWN)) TopicCardRow(topic) { onOpen(topic) }
        if (!showAll && topics.size > TOPICS_SHOWN) {
            Text(
                text = "More topics (${topics.size - TOPICS_SHOWN})",
                fontSize = 13.5.sp,
                fontFamily = WorkSansFontFamily,
                letterSpacing = 0.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable { showAll = true }
                    .padding(vertical = 4.dp)
            )
        }
    }
}

private const val TOPICS_SHOWN = 3

@Composable
private fun TopicCardRow(topic: TopicCard, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = topic.name + (topic.sectionLabel?.let { " › $it" } ?: ""),
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = WorkSansFontFamily,
                    letterSpacing = 0.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                // "Anxiety: see Care" — why a search for anxiety shows Care. Torrey's say so, Nave's
                // being the book the topics have always come from.
                val about = topic.via?.let { "$it: see ${topic.name}" } ?: topic.summary
                val detail = if (topic.source == TopicSource.TORREY) listOf(topic.source.short, about).filter { it.isNotBlank() }.joinToString(" · ") else about
                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        fontSize = 13.sp,
                        fontFamily = WorkSansFontFamily,
                        letterSpacing = 0.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = "${topic.referenceCount}",
                fontSize = 13.sp,
                fontFamily = WorkSansFontFamily,
                letterSpacing = 0.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// The Greek or Hebrew word a search named (ἀγάπη, "agape", G26): what it means and what the
// King James calls it, above its verses.
@Composable
private fun OriginalWordCards(words: List<OriginalWordCard>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (word in words) if (word.alternative) AlternativeWordCard(word) else OriginalWordCardView(word)
    }
}

// Another word the same letters can be (חסד: chasad, "to be kind", after chesed): smaller, so
// the likelier one and the verses stay in view.
@Composable
private fun AlternativeWordCard(word: OriginalWordCard) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Or ${word.language} · ${word.number}".uppercase(),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = WorkSansFontFamily,
                    letterSpacing = 0.5.sp,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (word.verseCount == 1) "1 verse" else "${word.verseCount} verses",
                    fontSize = 12.sp,
                    fontFamily = WorkSansFontFamily,
                    letterSpacing = 0.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row {
                Text(
                    text = word.word,
                    fontSize = 18.sp,
                    fontFamily = FontFamily.Serif,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.alignByBaseline()
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = word.transliteration + "  " + word.meanings.joinToString(" · ") { "“$it”" },
                    fontSize = 13.5.sp,
                    fontFamily = WorkSansFontFamily,
                    letterSpacing = 0.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignByBaseline()
                )
            }
        }
    }
}

@Composable
private fun OriginalWordCardView(word: OriginalWordCard) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${word.language} · ${word.number}".uppercase(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = WorkSansFontFamily,
                    letterSpacing = 0.5.sp,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (word.verseCount == 1) "1 verse" else "${word.verseCount} verses",
                    fontSize = 12.5.sp,
                    fontFamily = WorkSansFontFamily,
                    letterSpacing = 0.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row {
                // The system serif: it has Greek and Hebrew, as the Reader's interlinear words use.
                Text(
                    text = word.word,
                    fontSize = 24.sp,
                    fontFamily = FontFamily.Serif,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.alignByBaseline()
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = word.transliteration,
                    fontSize = 15.sp,
                    fontStyle = FontStyle.Italic,
                    fontFamily = FontFamily.Serif,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline()
                )
            }
            Text(
                text = word.meanings.joinToString(" · ") { "“$it”" },
                fontSize = 15.sp,
                fontFamily = WorkSansFontFamily,
                letterSpacing = 0.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (word.kingJames.isNotEmpty()) {
                Text(
                    text = "King James: " + word.kingJames.joinToString(", "),
                    fontSize = 13.sp,
                    fontFamily = WorkSansFontFamily,
                    letterSpacing = 0.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

// The Telugu app's, when the Bible hasn't the words as they were typed: the nearest to them it has, which these verses are
// for; and the next nearest, each a tap to search for it.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NearestWords(typed: String, closest: List<ClosestWord>, themeMode: ThemeMode, onSearch: (String) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search_closest")
    ) {
        val used = closest[0].text
        val line = tr("Nothing for “$typed”. The nearest to it: “$used”")
        val usedAt = line.lastIndexOf(used)
        Text(
            text = buildAnnotatedString {
                append(line)
                if (usedAt >= 0) {
                    addStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold), usedAt, usedAt + used.length)
                }
            },
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontFamily = labelFont(WorkSansFontFamily),
            letterSpacing = 0.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (closest.size > 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Or:",
                    fontSize = 14.sp,
                    fontFamily = WorkSansFontFamily,
                    letterSpacing = 0.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                for (word in closest.drop(1)) {
                    SheetChip(
                        text = word.text,
                        selected = false,
                        themeMode = themeMode,
                        count = word.verses.size,
                        wraps = true,
                        onClick = { onSearch(word.text) }
                    )
                }
            }
        }
    }
}

// No verse has every word: each on its own, with how many verses it finds, a tap to search for it.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EachWord(words: List<WordCount>, themeMode: ThemeMode, onSearch: (String) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .testTag("search_each_word")
    ) {
        Text(
            text = if (words.size == 2) "No verse has both words. Search for one of them:" else "No verse has all these words. Search for one of them:",
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontFamily = WorkSansFontFamily,
            letterSpacing = 0.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (word in words) {
                SheetChip(
                    text = word.word,
                    selected = false,
                    themeMode = themeMode,
                    count = word.count,
                    onClick = { onSearch(word.word) }
                )
            }
        }
    }
}

@Composable
private fun DidYouMean(suggestion: String, onClick: () -> Unit) {
    Text(
        text = buildAnnotatedString {
            append("Did you mean ")
            withStyle(
                SpanStyle(
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = TextDecoration.Underline
                )
            ) {
                append("“$suggestion”")
            }
            append("?")
        },
        fontSize = 14.sp,
        fontFamily = WorkSansFontFamily,
        letterSpacing = 0.sp,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
    )
}

// spaced: a short label, letter-spaced like "Recent searches"; else a plain sentence.
@Composable
private fun ResultsHeading(text: String, spaced: Boolean = true) {
    Text(
        text = text,
        fontSize = if (spaced) 12.5.sp else 13.sp,
        fontFamily = WorkSansFontFamily,
        letterSpacing = if (spaced) 1.sp else 0.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
    )
}

// Before anything is typed: what Search does, and where its Greek and Hebrew comes from.
@Composable
private fun SearchHelp() {
    Column(modifier = Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).fillMaxWidth()) {
            Text(
                text = if (Edition.TELUGU_ONLY) "Type or say a Telugu word or phrase, a reference, or a book to look in" else "Type a word or a phrase (“worry”, “love one another”) or a reference (“John 3”, “John 3:16”). " +
                    "Add a book or a chapter to look only there: “love in psalms”, “love in john 15”. " +
                    "Search finds other forms of your words, how the King James says them, verses with the same Greek or Hebrew word, " +
                    "and topics from Nave’s Topical Bible and Torrey’s New Topical Textbook.\n\nSearch in Telugu too (“ప్రేమ”), or look up a Greek or Hebrew word itself: ἀγάπη, “agape”, or its Strong’s number, G26.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = WorkSansFontFamily,
                letterSpacing = 0.sp,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
        }
        if (!Edition.TELUGU_ONLY) Text(
            text = "Greek and Hebrew meanings: STEPBible.org, Tyndale House (CC BY 4.0). " +
                "King James renderings: Strong’s, via Open Scriptures (CC BY-SA). " +
                "Septuagint words: Abbott-Smith’s lexicon, via STEPBible. " +
                "Topics: Nave’s Topical Bible, structured by BibleData (CC BY 4.0); " +
                "Torrey’s New Topical Textbook (public domain), from The SWORD Project.",
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            fontFamily = WorkSansFontFamily,
            letterSpacing = 0.sp,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
    }
}

// Extracted from the results list into its own composable for readability.
@Composable
private fun SearchResultCard(
    hit: SearchHit,
    isLastTapped: Boolean,
    onClick: () -> Unit
) {
    val verse = hit.verse
    // Gold, like the reference above it: primary is near-black in the light themes, a grey wash.
    val highlight = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.28f)
    val text = remember(hit, highlight) {
        buildAnnotatedString {
            append(hit.text)
            for (range in hit.highlights) {
                if (range.first >= 0 && range.last < hit.text.length) {
                    addStyle(SpanStyle(background = highlight), range.first, range.last + 1)
                }
            }
        }
    }
    // A search typed in Telugu shows the Telugu it matched, in the system's Telugu font (see
    // VerseComponents) rather than the English serif.
    val inTelugu = Edition.TELUGU_ONLY || hit.text != verse.text
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        // Same left-edge accent bar as Reader's highlight style (idea #1)
        // — height(Min) is required for the bar's fillMaxHeight to have
        // anything bounded to fill, since this Row sits in a wrap-content
        // Card. Unlike the verse-reader card, this row's content (a
        // reference line + a single Text of verse text) doesn't have
        // dynamically-wrapping interlinear chips, so it isn't at risk of
        // the same intrinsic-height clipping bug fixed there.
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            // Fades out slowly rather than an instant on/off — appears
            // immediately on landing (enter = None) but eases out over a
            // full second once cleared (see clearSearchLastTapped's
            // caller), giving the eye time to register which card it was
            // before it's gone.
            AnimatedVisibility(
                visible = isLastTapped,
                enter = EnterTransition.None,
                exit = fadeOut(animationSpec = tween(durationMillis = 1000))
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            Column(modifier = Modifier.weight(1f).padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ("${verse.book} ${verse.chapter}:${verse.number}" + (hit.throughVerse?.let { "\u2013$it" } ?: "")).uppercase(),
                        fontSize = 13.sp,
                        fontFamily = com.example.mybible.ui.theme.WorkSansFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowForward,
                        contentDescription = "Navigate",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = text,
                    fontSize = if (inTelugu) 16.sp else 17.sp,
                    fontFamily = if (inTelugu) null else com.example.mybible.ui.theme.SourceSerif4FontFamily,
                    lineHeight = if (inTelugu) 27.sp else 29.07.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                // Why a verse without the words themselves is here: "KJV wording: “careful”",
                // "Greek merimnaō, meaning “to worry”".
                if (hit.reasons.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        // Other wording gets a "translation" mark; a close match's "Without “set”" doesn't.
                        if (hit.related) {
                            Icon(
                                imageVector = Icons.Outlined.Translate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp).size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = hit.reasons.joinToString(" · "),
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            fontFamily = WorkSansFontFamily,
                            letterSpacing = 0.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
