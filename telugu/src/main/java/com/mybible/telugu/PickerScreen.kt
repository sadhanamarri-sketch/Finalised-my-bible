package com.mybible.telugu

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Book, then chapter, then verse. */
@Composable
fun PickerScreen(bible: Bible, nav: Nav, at: Int) {
    val here = bible.ref(at)
    var book by rememberSaveable { mutableStateOf<Int?>(null) }
    var chapter by rememberSaveable { mutableStateOf<Int?>(null) }
    fun back() = when {
        chapter != null -> chapter = null
        book != null -> book = null
        else -> nav.back()
    }
    BackHandler(onBack = ::back)

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Bar(::back, {
            val title = when {
                book == null -> stringResource(R.string.choose_passage)
                chapter == null -> BOOKS[book!!].name
                else -> "${BOOKS[book!!].name} $chapter"
            }
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1)
        })
        val b = book
        val c = chapter
        when {
            b == null -> BookList(bible, here.book) { book = it }
            c == null -> NumberGrid(
                R.string.chapter_label, bible.chaptersIn(b), here.chapter.takeIf { b == here.book },
                onPick = { chapter = it },
            )
            else -> NumberGrid(
                R.string.verse_label, bible.versesIn(bible.chapterNumber(b, c)).count(), null,
                onWhole = { nav.choose(bible.indexOf(b, c)!!, focus = false) },
                onPick = { nav.choose(bible.indexOf(b, c, it)!!, focus = true) },
            )
        }
    }
}

@Composable
private fun BookList(bible: Bible, current: Int, onPick: (Int) -> Unit) {
    var testament by rememberSaveable { mutableIntStateOf(if (current < FIRST_NT_BOOK) 0 else 1) }
    PrimaryTabRow(testament) {
        listOf(R.string.old_testament, R.string.new_testament).forEachIndexed { i, label ->
            Tab(testament == i, { testament = i }, text = { Text(stringResource(label), style = MaterialTheme.typography.titleSmall) })
        }
    }
    val books = (if (testament == 0) 0 until FIRST_NT_BOOK else FIRST_NT_BOOK until BOOKS.size).toList()
    // Restarted per testament; opens with the current book in view.
    androidx.compose.runtime.key(testament) {
        val list = rememberLazyListState((books.indexOf(current) - 3).coerceAtLeast(0))
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = insets(), horizontalAlignment = Alignment.CenterHorizontally) {
            items(books) { book ->
                Row(
                    Modifier.widthIn(max = READING_WIDTH).fillMaxWidth().clickable { onPick(book) }
                        .heightIn(min = 52.dp).padding(horizontal = 24.dp).testTag("book_$book"),
                    Arrangement.SpaceBetween,
                    Alignment.CenterVertically,
                ) {
                    val on = book == current
                    Text(
                        BOOKS[book].name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (on) FontWeight(600) else null,
                        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        stringResource(R.string.chapter_count, bible.chaptersIn(book)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun NumberGrid(label: Int, count: Int, current: Int?, onWhole: (() -> Unit)? = null, onPick: (Int) -> Unit) {
    LazyVerticalGrid(
        GridCells.Adaptive(56.dp),
        Modifier.widthIn(max = READING_WIDTH).fillMaxSize(),
        contentPadding = insets(horizontal = 16),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(horizontal = 8.dp)) {
                if (onWhole != null) {
                    FilledTonalButton(onWhole, Modifier.padding(vertical = 8.dp).testTag("whole_chapter")) {
                        Text(stringResource(R.string.whole_chapter))
                    }
                }
                Text(stringResource(label), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
            }
        }
        items(count) { i ->
            val on = i + 1 == current
            Surface(
                { onPick(i + 1) },
                Modifier.heightIn(min = 52.dp).testTag("number_${i + 1}"),
                shape = MaterialTheme.shapes.medium,
                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Box(contentAlignment = Alignment.Center) { Text("${i + 1}", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
private fun insets(horizontal: Int = 0) = PaddingValues(
    start = horizontal.dp,
    end = horizontal.dp,
    top = 8.dp,
    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp,
)
