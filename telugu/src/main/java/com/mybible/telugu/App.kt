package com.mybible.telugu

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun App(library: Library, vm: MainViewModel) {
    val (bible, user) = library.bible to library.user
    val nav = rememberSaveable(saver = Nav.Saver) {
        Nav.start(user.readingAt, user.scrollAt ?: user.readingAt)
    }
    var showDisplay by remember { mutableStateOf(false) }
    val saved = rememberSaveableStateHolder()

    BackHandler(enabled = nav.canGoBack) { nav.back() }

    Surface {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            Row {
                if (wide && nav.isRoot) SideTabs(nav)
                Column(Modifier.weight(1f)) {
                    val bottomBar = !wide && nav.isRoot
                    AnimatedContent(
                        targetState = nav.current,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(90)) },
                        contentKey = { it.id },
                        label = "screen",
                        // The bottom bar already covers the gesture area.
                        modifier = Modifier.weight(1f).then(
                            if (bottomBar) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier,
                        ),
                    ) { screen ->
                        saved.SaveableStateProvider(screen.id) {
                            Box(
                                Modifier.fillMaxSize()
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                            ) {
                                val isRoot = remember { nav.isRoot }
                                val onBack = if (isRoot) null else nav::back
                                when (screen) {
                                    is Screen.Read -> ReadScreen(bible, user, nav, screen, onBack) { showDisplay = true }
                                    is Screen.Verses -> VerseScrollScreen(bible, user, nav, screen, onBack)
                                    is Screen.Search -> SearchScreen(bible, user, nav, vm)
                                    is Screen.Highlights -> HighlightsScreen(bible, user, nav)
                                    is Screen.CrossRefs -> CrossRefsScreen(bible, user, nav, screen.verse)
                                    is Screen.Picker -> PickerScreen(bible, nav, screen.at)
                                }
                            }
                        }
                    }
                    if (bottomBar) BottomTabs(nav)
                }
            }
        }
    }
    if (showDisplay) DisplaySheet(user) { showDisplay = false }
}

@Composable
private fun BottomTabs(nav: Nav) {
    NavigationBar {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = nav.tab == tab,
                onClick = { nav.select(tab) },
                icon = { Icon(painterResource(tab.icon), null) },
                label = { Text(stringResource(tab.label), maxLines = 1, textAlign = TextAlign.Center) },
                modifier = Modifier.testTag("tab_${tab.name}"),
            )
        }
    }
}

@Composable
private fun SideTabs(nav: Nav) {
    NavigationRail {
        Tab.entries.forEach { tab ->
            NavigationRailItem(
                selected = nav.tab == tab,
                onClick = { nav.select(tab) },
                icon = { Icon(painterResource(tab.icon), null) },
                label = { Text(stringResource(tab.label), maxLines = 1) },
                modifier = Modifier.testTag("tab_${tab.name}"),
            )
        }
    }
}

private fun Bible.shareText(verse: Int) = "${text(verse)}\n${label(verse)}"

fun shareVerse(context: Context, bible: Bible, verse: Int) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, bible.shareText(verse))
    context.startActivity(Intent.createChooser(send, null))
}

fun copyVerse(context: Context, bible: Bible, verse: Int) {
    context.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText(bible.label(verse), bible.shareText(verse)))
    // Android 13 and later show their own confirmation.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
    }
}
