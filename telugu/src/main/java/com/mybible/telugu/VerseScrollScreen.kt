package com.mybible.telugu

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.absoluteValue

/**
 * One verse at a time, swiped vertically: the whole Bible in order, or just
 * the verses in [Screen.Verses.only]. A highlighted verse fills the screen
 * with its colour.
 */
@Composable
fun VerseScrollScreen(bible: Bible, user: UserData, nav: Nav, screen: Screen.Verses, onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val only = screen.only
    fun verseAt(page: Int) = only?.get(page) ?: page
    val pager = rememberPagerState((only?.indexOf(screen.at) ?: screen.at).coerceAtLeast(0)) { only?.size ?: bible.size }
    val highlights by user.highlights.collectAsStateWithLifecycle()
    val current = verseAt(pager.currentPage)
    val marker = highlights[current]
    val page by animateColorAsState(
        marker?.let { LocalMarkers.current.getValue(it).page } ?: MaterialTheme.colorScheme.surface,
        tween(320),
        label = "page",
    )

    LaunchedEffect(pager.settledPage) {
        if (onBack == null) user.scrollAt = verseAt(pager.settledPage)
    }

    Column(Modifier.fillMaxSize().background(page).navigationBarsPadding()) {
        Bar(
            onBack = onBack,
            color = page,
            title = {
                if (only == null) {
                    PassageButton(bible.label(current)) { nav.picker(current) }
                } else {
                    Text(
                        stringResource(R.string.highlights_scroll_title, pager.currentPage + 1, only.size),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            },
        )
        VerticalPager(pager, Modifier.weight(1f).testTag("verse_pager"), key = { it }) { index ->
            val verse = verseAt(index)
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val away = (pager.currentPage - index + pager.currentPageOffsetFraction).absoluteValue
                    alpha = 1f - away.coerceIn(0f, 1f) * 0.8f
                },
                Alignment.Center,
            ) {
                Column(
                    Modifier.widthIn(max = READING_WIDTH).verticalScroll(rememberScrollState())
                        .padding(horizontal = 28.dp, vertical = 16.dp),
                ) {
                    Text(
                        bible.text(verse),
                        style = readingStyle(scaleFor(bible.text(verse).length)),
                        modifier = Modifier.testTag("scroll_verse_$verse"),
                    )
                    if (only != null) {
                        Text(
                            bible.label(verse),
                            Modifier.padding(top = 20.dp),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Column(
            Modifier.widthIn(max = READING_WIDTH).fillMaxWidth().align(Alignment.CenterHorizontally)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            MarkerSwatches(marker, { user.setHighlight(current, it) })
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                LabelledAction(
                    R.drawable.ic_link,
                    stringResource(R.string.related_short, bible.crossRefCount(current)),
                    Modifier.weight(1f),
                ) { nav.crossRefs(current) }
                LabelledAction(R.drawable.ic_menu_book, stringResource(R.string.chapter_label), Modifier.weight(1f)) {
                    nav.read(current)
                }
                ActionIcon(R.drawable.ic_share, R.string.share, { shareVerse(context, bible, current) })
            }
        }
    }
}

/** Short verses are set larger; the longest still fit most screens. */
private fun scaleFor(length: Int): Float = when {
    length < 70 -> 1.6f
    length < 140 -> 1.4f
    length < 240 -> 1.2f
    else -> 1f
}

@Composable
private fun LabelledAction(icon: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
    TextButton(onClick, modifier, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
        Icon(painterResource(icon), null, Modifier.padding(end = 8.dp).size(20.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}
