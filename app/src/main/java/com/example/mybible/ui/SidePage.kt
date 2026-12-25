package com.example.mybible.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mybible.edition.Text
import com.example.mybible.model.CrossReferenceItem
import com.example.mybible.model.Verse
import com.example.mybible.ui.screens.CrossReferenceCard

/** How long the page beside the chapter takes to come in. */
const val SIDE_PAGE_MS = 220

/** The page beside the chapter on a Tab sideways, coming in from the right as [shown] goes from 0 to 1. */
@Composable
fun BoxScope.SidePage(width: Dp, shown: () -> Float, content: @Composable () -> Unit) {
    Row(
        Modifier
            .align(Alignment.CenterEnd)
            .width(width)
            .fillMaxHeight()
            .graphicsLayer { translationX = (1f - shown()) * size.width }
            .background(MaterialTheme.colorScheme.background)
            // A tap on its empty part is its own, not the chapter's as that moves over for it.
            .pointerInput(Unit) { detectTapGestures { } }
            .testTag("side_page")
    ) {
        VerticalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
        Box(Modifier.weight(1f)) { content() }
    }
}

// On a screen lower than this, a small Tab's, the verse's colors scroll away with the verses under them.
private const val COLORS_STAY_DP = 700

/** The verse tapped, beside its chapter: its [colors], and under them the verses it goes with. */
@Composable
fun VerseBeside(viewModel: MainViewModel, verse: Verse, colors: @Composable () -> Unit) = key(verse.book, verse.chapter, verse.number) {
    val links by produceState<List<CrossReferenceItem>>(emptyList()) { value = viewModel.linksOf(verse) }
    val colorsStay = LocalConfiguration.current.screenHeightDp >= COLORS_STAY_DP
    val top: @Composable () -> Unit = {
        Column {
            colors()
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        if (colorsStay) top()
        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f).testTag("verse_links")
        ) {
            if (!colorsStay) item { top() }
            if (links.isNotEmpty()) item {
                Text(
                    text = "Cross references",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = if (colorsStay) 16.dp else 6.dp)
                )
            }
            items(links) { link ->
                Box(Modifier.padding(horizontal = 16.dp)) {
                    CrossReferenceCard(link, isLastTapped = false) { viewModel.followLink(verse, links, link) }
                }
            }
        }
    }
}

/** Puts the keyboard away and takes the cursor out of its box: for a tap that leaves the typing on a page beside for the chapter. */
@Composable
fun rememberDoneTyping(): () -> Unit {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    return {
        keyboard?.hide()
        focus.clearFocus()
    }
}

/**
 * Keeps a list's place as it moves ([save]) while it's beside the chapter, and not only as it goes: there
 * another list takes its place without its page going first.
 */
@Composable
fun KeepPlaceBeside(listState: LazyListState, save: (Int, Int) -> Unit) {
    if (LocalBeside.current == null) return
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) -> save(index, offset) }
    }
}
