package com.mybible.telugu

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Scroll through a chapter; swipe sideways for the next one. */
@Composable
fun ReadScreen(
    bible: Bible,
    user: UserData,
    nav: Nav,
    screen: Screen.Read,
    onBack: (() -> Unit)?,
    onDisplay: () -> Unit,
) {
    val pager = rememberPagerState(bible.chapterOf(screen.at)) { bible.chapterCount }
    val highlights by user.highlights.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var topVerse by rememberSaveable { mutableIntStateOf(screen.at) }
    val bar = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val scope = rememberCoroutineScope()

    fun chapterLabel(chapter: Int) = bible.ref(bible.versesIn(chapter).first).run { "${BOOKS[book].name} ${this.chapter}" }

    // Bring the bar back on a new chapter, so the title is there to confirm it.
    LaunchedEffect(pager.currentPage) { bar.state.heightOffset = 0f }

    Column(Modifier.fillMaxSize().nestedScroll(bar.nestedScrollConnection)) {
        Bar(
            onBack = onBack,
            title = { PassageButton(chapterLabel(pager.currentPage)) { nav.picker(topVerse) } },
            scroll = bar,
        ) { ActionIcon(R.drawable.ic_format_size, R.string.display_settings, onDisplay) }

        HorizontalPager(pager, Modifier.weight(1f).testTag("chapters"), key = { it }) { chapter ->
            Chapter(
                bible = bible,
                chapter = chapter,
                target = screen.at.takeIf { bible.chapterOf(it) == chapter },
                focus = screen.focus,
                isCurrent = pager.settledPage == chapter,
                highlights = highlights,
                selected = selected,
                onSelect = { selected = it },
                onTopVerse = {
                    topVerse = it
                    // A passage opened from search or a cross-reference is a
                    // side trip; only the reading tab moves the bookmark.
                    if (onBack == null) user.readingAt = it
                },
                nextLabel = if (chapter + 1 < bible.chapterCount) chapterLabel(chapter + 1) else null,
                onNext = { scope.launch { pager.animateScrollToPage(chapter + 1) } },
            )
        }
    }
    selected?.let { VerseSheet(bible, user, nav, it) { selected = null } }
}

@Composable
private fun Chapter(
    bible: Bible,
    chapter: Int,
    target: Int?,
    focus: Boolean,
    isCurrent: Boolean,
    highlights: Map<Int, Marker>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    onTopVerse: (Int) -> Unit,
    nextLabel: String?,
    onNext: () -> Unit,
) {
    val verses = bible.versesIn(chapter)
    val first = bible.ref(verses.first)
    // Item 0 is the opening: the book's name on chapter 1, a spacer otherwise.
    val list = rememberLazyListState(if (target == null || target == verses.first) 0 else target - verses.first + 1)
    var landed by rememberSaveable { mutableStateOf(false) }
    val glow = remember { Animatable(0f) }
    val peek = with(LocalDensity.current) { 88.dp.roundToPx() }

    LaunchedEffect(Unit) {
        if (target == null || landed) return@LaunchedEffect
        landed = true
        if (!focus) return@LaunchedEffect
        // Leave a little of the previous verse in view for context.
        if (target != verses.first) list.scrollToItem(target - verses.first + 1, -peek)
        glow.snapTo(1f)
        delay(1600)
        glow.animateTo(0f, tween(900))
    }
    if (isCurrent) {
        LaunchedEffect(Unit) {
            snapshotFlow { list.firstVisibleItemIndex }.distinctUntilChanged()
                .collect { onTopVerse((verses.first + it - 1).coerceIn(verses)) }
        }
    }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize().testTag("chapter_$chapter"),
        contentPadding = PaddingValues(bottom = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Box(Modifier.widthIn(max = READING_WIDTH).fillMaxWidth()) {
                if (first.chapter == 1) {
                    Text(
                        BOOKS[first.book].name,
                        Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 20.dp),
                        style = readingStyle(1.7f).copy(color = MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
        items(verses.count(), key = { verses.first + it }) { i ->
            val verse = verses.first + i
            val tint = when {
                verse == selected -> 1f
                verse == target -> glow.value
                else -> 0f
            }
            Box(
                Modifier.widthIn(max = READING_WIDTH).fillMaxWidth().padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f * tint))
                    .clickable { onSelect(verse) }
                    .testTag("verse_$verse")
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                MarkedText(numbered(i + 1, bible.text(verse)), highlights[verse], readingStyle())
            }
        }
        if (nextLabel != null) {
            item {
                FilledTonalButton(onNext, Modifier.padding(top = 28.dp)) { Text(nextLabel) }
            }
        }
    }
}
