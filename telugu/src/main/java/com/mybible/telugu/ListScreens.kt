package com.mybible.telugu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

val SEARCH_EXAMPLES = listOf("ప్రేమ", "విశ్వాసం", "నిత్యజీవము", "యోహాను 3:16", "కీర్తనలు 23")

@Composable
private fun bottomInset() = PaddingValues(
    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp,
)

@Composable
fun SearchScreen(bible: Bible, user: UserData, nav: Nav, vm: MainViewModel) {
    val query by vm.query.collectAsStateWithLifecycle()
    val state by vm.search.collectAsStateWithLifecycle()
    val recent by user.recentSearches.collectAsStateWithLifecycle()
    val highlights by user.highlights.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current

    fun open(verse: Int) {
        user.addRecentSearch(query)
        focus.clearFocus()
        nav.read(verse)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        TextField(
            value = query,
            onValueChange = { vm.query.value = it },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
            trailingIcon = {
                if (query.isNotEmpty()) ActionIcon(R.drawable.ic_close, R.string.clear, { vm.query.value = "" })
            },
            singleLine = true,
            shape = CircleShape,
            textStyle = MaterialTheme.typography.bodyLarge,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { user.addRecentSearch(query); focus.clearFocus() }),
            modifier = Modifier.widthIn(max = READING_WIDTH).fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp).testTag("search_field"),
        )
        val shown = state
        if (query.isBlank() || shown == null) {
            SearchStart(recent, user::clearRecentSearches) { vm.query.value = it }
        } else {
            SearchResults(bible, shown, highlights, ::open)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchStart(recent: List<String>, onClear: () -> Unit, onPick: (String) -> Unit) {
    Column(
        Modifier.widthIn(max = READING_WIDTH).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        @Composable
        fun chips(list: List<String>) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            list.forEach { SuggestionChip({ onPick(it) }, { Text(it) }) }
        }
        if (recent.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(R.string.search_recent), style = MaterialTheme.typography.titleSmall)
                TextButton(onClear) { Text(stringResource(R.string.clear)) }
            }
            chips(recent)
        }
        Text(
            stringResource(R.string.search_examples),
            Modifier.padding(top = 20.dp, bottom = 8.dp),
            style = MaterialTheme.typography.titleSmall,
        )
        chips(SEARCH_EXAMPLES)
    }
}

@Composable
private fun SearchResults(bible: Bible, state: SearchState, highlights: Map<Int, Marker>, onOpen: (Int) -> Unit) {
    val hits = state.result.hits
    // Keyed by query: a new search starts at the top with no filter, while
    // coming back from the reader keeps both.
    var filter by rememberSaveable(state.query) { mutableStateOf<Int?>(null) }
    val list = rememberSaveable(state.query, filter, saver = LazyListState.Saver) { LazyListState() }
    val books = remember(state) { hits.groupingBy { bible.ref(it.verse).book }.eachCount().toSortedMap() }
    val visible = remember(state, filter) { filter?.let { f -> hits.filter { bible.ref(it.verse).book == f } } ?: hits }
    val matchStyle = SpanStyle(color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight(600))

    LazyColumn(
        Modifier.fillMaxSize().testTag("search_results"),
        list,
        contentPadding = bottomInset(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        state.result.passage?.let { verse ->
            item { PassageResult(stringResource(R.string.go_to, state.result.passageLabel!!)) { onOpen(verse) } }
        }
        if (hits.isEmpty()) {
            if (state.result.passage == null && state.query.trim().length > 1) {
                item {
                    Text(
                        stringResource(R.string.search_none, state.query.trim()),
                        Modifier.widthIn(max = READING_WIDTH).padding(24.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            return@LazyColumn
        }
        item {
            Column(Modifier.widthIn(max = READING_WIDTH).fillMaxWidth()) {
                Text(
                    stringResource(R.string.search_count, hits.size),
                    Modifier.padding(start = 20.dp, top = 8.dp),
                    style = MaterialTheme.typography.titleSmall,
                )
                if (books.size > 1) {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterChip(filter == null, { filter = null }, { Text(stringResource(R.string.filter_all)) }) }
                        items(books.toList()) { (book, count) ->
                            FilterChip(
                                filter == book,
                                { filter = if (filter == book) null else book },
                                { Text(stringResource(R.string.filter_count, BOOKS[book].name, count)) },
                            )
                        }
                    }
                }
            }
        }
        items(visible, key = { it.verse }) { hit ->
            val text = buildAnnotatedString {
                append(bible.text(hit.verse))
                hit.matches.forEach { addStyle(matchStyle, it.first, it.last + 1) }
            }
            VerseRow(bible.label(hit.verse), text, highlights[hit.verse], { onOpen(hit.verse) }, Modifier.testTag("hit"))
        }
    }
}

@Composable
private fun PassageResult(label: String, onClick: () -> Unit) {
    Surface(
        onClick,
        Modifier.widthIn(max = READING_WIDTH).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("go_to_passage"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_menu_book), null)
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun HighlightsScreen(bible: Bible, user: UserData, nav: Nav) {
    val highlights by user.highlights.collectAsStateWithLifecycle()
    var chosen by rememberSaveable { mutableStateOf<Marker?>(null) }
    val counts = highlights.values.groupingBy { it }.eachCount()
    // The last verse of the chosen colour may have just been cleared.
    val filter = chosen?.takeIf { it in counts }
    val verses = highlights.filterValues { filter == null || it == filter }.keys.toList()
    val list = rememberLazyListState()

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Bar(
            onBack = null,
            title = { Text(stringResource(R.string.tab_highlights), style = MaterialTheme.typography.titleLarge) },
        ) {
            if (verses.isNotEmpty()) {
                TextButton({ nav.verses(verses.first(), verses) }, Modifier.testTag("scroll_highlights")) {
                    Icon(painterResource(R.drawable.ic_swipe_vertical), null, Modifier.padding(end = 8.dp).size(20.dp))
                    Text(stringResource(R.string.highlights_scroll))
                }
            }
        }
        if (highlights.isEmpty()) {
            Column(
                Modifier.widthIn(max = 420.dp).weight(1f).verticalScroll(rememberScrollState()).padding(32.dp),
                Arrangement.Center,
            ) {
                Text(stringResource(R.string.highlights_empty_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.highlights_empty_body),
                    Modifier.padding(top = 8.dp, bottom = 24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button({ nav.select(Tab.READ) }) { Text(stringResource(R.string.highlights_empty_action)) }
            }
            return@Column
        }
        if (counts.size > 1) {
            Row(
                Modifier.widthIn(max = READING_WIDTH).fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(filter == null, { chosen = null }, { Text(stringResource(R.string.filter_all)) })
                Marker.entries.filter { it in counts }.forEach { marker ->
                    FilterChip(
                        filter == marker,
                        { chosen = if (filter == marker) null else marker },
                        { Text(stringResource(R.string.filter_count, stringResource(marker.label), counts.getValue(marker))) },
                        leadingIcon = {
                            Surface(Modifier.size(14.dp), CircleShape, LocalMarkers.current.getValue(marker).swatch) {}
                        },
                    )
                }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), list,
            contentPadding = bottomInset(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(verses, key = { it }) { verse ->
                VerseRow(
                    bible.label(verse), AnnotatedString(bible.text(verse)), highlights[verse],
                    { nav.read(verse) }, Modifier.testTag("highlight_$verse"),
                )
            }
        }
    }
}

/** Longest passage shown in full in the list; the reader has the rest. */
private const val PREVIEW_VERSES = 4

@Composable
fun CrossRefsScreen(bible: Bible, user: UserData, nav: Nav, verse: Int) {
    val highlights by user.highlights.collectAsStateWithLifecycle()
    val refs = remember(verse) { bible.crossRefs(verse) }
    Column(Modifier.fillMaxSize()) {
        Bar(nav::back, { Text(stringResource(R.string.cross_references), style = MaterialTheme.typography.titleLarge) })
        LazyColumn(
            Modifier.fillMaxSize().testTag("cross_refs"),
            contentPadding = bottomInset(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Surface(
                    Modifier.widthIn(max = READING_WIDTH).fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(Modifier.clickable(role = Role.Button) { nav.read(verse) }.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(bible.label(verse), Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
                        MarkedText(AnnotatedString(bible.text(verse)), highlights[verse], readingStyle())
                    }
                }
            }
            if (refs.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.no_cross_references),
                        Modifier.padding(24.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            items(refs, key = { it.verse }) { ref ->
                VerseRow(
                    bible.label(ref.verse, ref.extra),
                    passagePreview(bible, ref),
                    highlights[ref.verse].takeIf { ref.extra == 0 },
                    { nav.read(ref.verse) },
                    Modifier.testTag("cross_ref"),
                ) {
                    // Follow the chain without going through the reader.
                    TextButton(
                        { nav.crossRefs(ref.verse) },
                        Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_link),
                            stringResource(R.string.open_cross_references_of, bible.label(ref.verse)),
                            Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun passagePreview(bible: Bible, ref: CrossRef): AnnotatedString {
    if (ref.extra == 0) return AnnotatedString(bible.text(ref.verse))
    val last = minOf(ref.extra, PREVIEW_VERSES - 1)
    val parts = (0..last).map { numbered(bible.ref(ref.verse + it).verse, bible.text(ref.verse + it)) }
    return buildAnnotatedString {
        parts.forEachIndexed { i, part ->
            if (i > 0) append("  ")
            append(part)
        }
        if (last < ref.extra) append(" …")
    }
}
