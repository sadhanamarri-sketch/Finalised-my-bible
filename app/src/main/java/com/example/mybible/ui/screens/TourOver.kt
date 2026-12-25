package com.example.mybible.ui.screens

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import com.example.mybible.ui.MainViewModel
import com.example.mybible.ui.TourFlow
import com.example.mybible.ui.TourStep
import kotlin.math.roundToInt

private val CORNER = 28.dp
private val SHADE = 34.dp

/**
 * Where the tour's sheet is, and so how much of the pages is in sight: along their foot, or on a phone on its side
 * (not [upright]) down one side of them.
 */
@Stable
class TourPlace internal constructor(
    internal val upright: Boolean,
    private val up: State<Float>,
    private val raised: State<Float>
) {
    internal var sheet by mutableStateOf(IntSize.Zero)
    internal var beside by mutableStateOf(false)

    /** From 0, out of sight, to 1, up. */
    internal val shown: Float get() = up.value

    /** How much of the page's foot, in pixels, is behind the sheet, where what's on the page is to be above it. */
    val foot: Int get() = if (upright) (sheet.height * up.value * raised.value).roundToInt() else 0

    /** Keeps what's on a page in sight. With [runsOn], a page that goes on behind the sheet's foot, only beside it. */
    @Composable
    fun inSight(runsOn: Boolean): Modifier {
        val phoneBar = WindowInsets.navigationBars
        val farSide = WindowInsets.safeDrawing.only(WindowInsetsSides.End)
        val fitted = Modifier.layout { measurable, constraints ->
            // The page keeps clear of the phone's own bar by itself.
            val foot = if (runsOn) 0 else (foot - phoneBar.getBottom(this)).coerceAtLeast(0)
            val side = if (beside) sheet.width else 0
            val page = measurable.measure(Constraints.fixed(constraints.maxWidth - side, constraints.maxHeight - foot))
            layout(constraints.maxWidth, constraints.maxHeight) { page.placeRelative(0, 0) }
        }
        // The sheet's at that side of it now, not the edge of the phone.
        return if (beside) fitted.consumeWindowInsets(farSide) else fitted
    }
}

/** For what's on a page that goes on behind the sheet's foot ([TourPlace.foot]). */
val LocalTourPlace = staticCompositionLocalOf<TourPlace?> { null }

/**
 * The app's [pages], and the tour's sheet over them while it has a [step] to show (see [TourFlow]). They answer
 * nothing then: not a touch, nor Back, nor a screen reader. A stop is about what's on the page, so the page is raised
 * above it, bar and all; the looks are seen on the page as it is.
 */
@Composable
fun TourOver(viewModel: MainViewModel, step: TourStep?, pages: @Composable (TourPlace) -> Unit) {
    val tour = viewModel.tour
    var last by remember { mutableStateOf(step) }
    if (step != null) last = step
    val window = LocalConfiguration.current
    val upright = window.screenHeightDp >= 480 || window.screenHeightDp >= window.screenWidthDp
    val move = tween<Float>(420, easing = WELCOME_EASING)
    val up = animateFloatAsState(if (step != null) 1f else 0f, move, label = "TourUp")
    val raised = animateFloatAsState(if (last is TourStep.Stop) 1f else 0f, move, label = "TourRaised")
    val place = remember(upright) { TourPlace(upright, up, raised) }
    // At once: the page's lines are set anew for the width it has.
    place.beside = step != null && !upright

    val owner = checkNotNull(LocalOnBackPressedDispatcherOwner.current)
    val nobody = remember(owner) { NeverBack(owner) }
    CompositionLocalProvider(
        LocalOnBackPressedDispatcherOwner provides if (step != null) nobody else owner,
        LocalTourPlace provides place
    ) {
        Box(Modifier.fillMaxSize().then(if (step != null) Modifier.clearAndSetSemantics { } else Modifier)) { pages(place) }
    }

    Box(Modifier.fillMaxSize()) {
        if (step != null) {
            BackHandler { tour.back() }
            Box(
                Modifier.fillMaxSize().pointerInput(step == TourStep.Which) {
                    if (step == TourStep.Which) detectTapGestures { tour.close() }
                }
            )
        }
        val inSight by remember(place) { derivedStateOf { place.shown > 0f } }
        last?.takeIf { step != null || inSight }?.let { Sheet(viewModel, it, place) }
    }
}

/** For the pages under the sheet: Back never comes. */
private class NeverBack(owner: LifecycleOwner) : OnBackPressedDispatcherOwner, LifecycleOwner by owner {
    override val onBackPressedDispatcher = OnBackPressedDispatcher()
}

@Composable
private fun BoxScope.Sheet(viewModel: MainViewModel, step: TourStep, place: TourPlace) {
    val upright = place.upright
    val corners = if (upright) RoundedCornerShape(topStart = CORNER, topEnd = CORNER)
    else RoundedCornerShape(topStart = CORNER, bottomStart = CORNER)
    Box(
        // Never all of the page: what it's about is behind it.
        if (upright) Modifier.fillMaxHeight(0.85f).fillMaxWidth().align(Alignment.BottomCenter)
        else Modifier.fillMaxHeight().fillMaxWidth(0.5f).align(Alignment.CenterEnd),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { place.sheet = it }
                .graphicsLayer {
                    val away = 1f - place.shown
                    if (upright) translationY = away * (size.height + SHADE.toPx())
                    else translationX = away * (size.width + SHADE.toPx())
                }
                .drawBehind { shade(upright) }
                .background(MaterialTheme.colorScheme.surface, corners)
                .pointerInput(Unit) {}
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        if (upright) WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                        else WindowInsetsSides.End + WindowInsetsSides.Vertical
                    )
                )
                .padding(bottom = 12.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            TourSheet(viewModel, step, upright, Modifier.widthIn(max = 560.dp))
        }
    }
}

// The page darkens softly up to the sheet's edge, and in its rounded corners.
private fun DrawScope.shade(upright: Boolean) {
    val far = SHADE.toPx()
    val corner = CORNER.toPx()
    val dark = Color.Black
    val stops = arrayOf(0f to dark.copy(alpha = 0f), 0.35f to dark.copy(alpha = 0.04f), 0.7f to dark.copy(alpha = 0.13f), 1f to dark.copy(alpha = 0.26f))
    if (upright) {
        drawRect(Brush.verticalGradient(*stops, startY = -far, endY = 0f), Offset(0f, -far), Size(size.width, far + corner))
    } else {
        drawRect(Brush.horizontalGradient(*stops, startX = -far, endX = 0f), Offset(-far, 0f), Size(far + corner, size.height))
    }
}
