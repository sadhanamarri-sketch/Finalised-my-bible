package com.example.mybible.ui.versescroll

import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.example.mybible.ui.LocalRoom
import com.example.mybible.ui.Room
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

// How long after the last touch they go faint, how slowly, and how quickly they're back.
private const val AFTER_MS = 3000
private const val GOING_MS = 900
private const val BACK_MS = 160

// How much of them is left, on a dark page and on a light one.
private const val LEFT_ON_DARK = 0.36f
private const val LEFT_ON_LIGHT = 0.5f

/**
 * Verse Scroll's title and buttons on a Tab held sideways: they go faint a while after the last touch, for the verse
 * alone to stand out, and are back at the next, anywhere on the page. Faint, they work as ever.
 */
internal class FaintBars {
    private val shown = Animatable(1f)
    private var touches by mutableIntStateOf(0)
    private var held by mutableStateOf(false)

    /** For the whole page: sees every touch on it, and leaves it to what it's for. */
    val page = Modifier.pointerInput(this) {
        awaitPointerEventScope {
            while (true) {
                val down = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
                if (down && !held) touches++
                held = down
            }
        }
    }

    /** For the title and the buttons. */
    val bars = Modifier.graphicsLayer { alpha = shown.value }

    suspend fun follow(stay: Boolean, left: Float, context: Context) = snapshotFlow { touches to held }.collectLatest { (_, held) ->
        if (shown.value < 1f) shown.animateTo(1f, tween(BACK_MS))
        if (!stay && !held) {
            delay(after(context))
            shown.animateTo(left, tween(GOING_MS))
        }
    }

    /** Longer where the Tab's set to give more time, and never while a screen reader's on. */
    private fun after(context: Context): Long {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        return when {
            manager.isTouchExplorationEnabled -> Long.MAX_VALUE
            Build.VERSION.SDK_INT >= 29 -> manager.getRecommendedTimeoutMillis(AFTER_MS, AccessibilityManager.FLAG_CONTENT_CONTROLS or AccessibilityManager.FLAG_CONTENT_TEXT).toLong()
            else -> AFTER_MS.toLong()
        }
    }
}

/** On a Tab held sideways, and null anywhere else. [stay] while they're not to go; they're back at any change of [again] too. */
@Composable
internal fun faintBars(stay: Boolean, dark: Boolean, again: Any?): FaintBars? {
    if (LocalRoom.current != Room.WIDE) return null
    val context = LocalContext.current
    val bars = remember { FaintBars() }
    LaunchedEffect(stay, dark, again) { bars.follow(stay, if (dark) LEFT_ON_DARK else LEFT_ON_LIGHT, context) }
    return bars
}
