package com.example.mybible.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Slider
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.mybible.audio.VoiceDepths
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.mybible.audio.EngineOption
import com.example.mybible.audio.ReadAloud
import com.example.mybible.audio.ReadAloudSettings
import com.example.mybible.audio.ReadAloudState
import com.example.mybible.audio.ReadLanguage
import com.example.mybible.audio.ReadUntil
import com.example.mybible.audio.ReadingPlace
import com.example.mybible.audio.Recordings
import com.example.mybible.audio.SleepTimer
import com.example.mybible.audio.VoiceOption
import com.example.mybible.ui.theme.WorkSansFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The Reader's reading-aloud bar, over its bottom pill while a chapter is read aloud: previous (held, back
 * to the chapter's first verse), play or pause, next, the verse being read (tap it to go to it), what else
 * there is ([more], over it: the language it's read in, a tap changing it, the sleep timer, the time left
 * while one's set, and the settings), and stop.
 *
 * Given [drawnIn] (over the pill; not with a verse's sheet), it's drawn in as far as that says, from 0, in full,
 * to 1, a mini pill at its right: play or pause and the verse ("3:16"), a gold edge going round it as the chapter's read
 * ([progress], 0 to 1), the bar laid across the whole width ([modifier]'s) for it. A tap on the verse asks for
 * the full bar ([onOpen]), as a video player's controls; [elsewhere], another chapter being on screen, it
 * says which it is ("John 3:16") and goes back to it ([onBack]). [onUsed] is told of each touch on the full
 * bar, and [onMenu] whether the sleep timer's menu is open, so it's kept while it's in use.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReadAloudBar(
    state: ReadAloudState,
    language: ReadLanguage,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onChapterStart: () -> Unit,
    onOpenVerse: () -> Unit,
    onLanguage: () -> Unit,
    onSettings: () -> Unit,
    onStop: () -> Unit,
    sleepLeft: () -> Long?,
    onSleepIn: (Int) -> Unit,
    onSleepAtChapterEnd: () -> Unit,
    onCancelSleep: () -> Unit,
    more: Boolean,
    onMore: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    drawnIn: (() -> Float)? = null,
    progress: Float = 0f,
    elsewhere: Boolean = false,
    onOpen: () -> Unit = {},
    onBack: () -> Unit = {},
    onUsed: () -> Unit = {},
    onMenu: (Boolean) -> Unit = {}
) {
    val playing = state.status == ReadAloudState.Status.PLAYING
    val haptics = LocalHapticFeedback.current
    val ink = MaterialTheme.colorScheme.onSurface
    val color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)
    val controls: @Composable () -> Unit = {
        Column(modifier = Modifier.width(IntrinsicSize.Max).padding(horizontal = 6.dp)) {
            AnimatedVisibility(
                visible = more,
                enter = expandVertically(tween(MORE_MS), expandFrom = Alignment.Top) + fadeIn(tween(MORE_MS)),
                exit = shrinkVertically(tween(MORE_MS), shrinkTowards = Alignment.Top) + fadeOut(tween(MORE_MS))
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ReadLanguageButton(language, ink, onLanguage)
                        SleepTimerButton(state, sleepLeft, onSleepIn, onSleepAtChapterEnd, onCancelSleep, onMenu = onMenu)
                        IconButton(onClick = onSettings, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Default.Tune, contentDescription = "Reading aloud settings", tint = ink, modifier = Modifier.size(20.dp))
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), modifier = Modifier.padding(horizontal = 6.dp))
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().height(BAR_HEIGHT)
            ) {
                // Previous: the verse again, or early in it the one before; held, the chapter from its first verse.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp, BAR_HEIGHT)
                        .clip(CircleShape)
                        .combinedClickable(
                            role = Role.Button,
                            onClickLabel = "Previous verse",
                            onLongClickLabel = "Read from the start of the chapter",
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onChapterStart()
                            },
                            onClick = onPrevious
                        )
                ) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous verse", tint = ink, modifier = Modifier.size(22.dp))
                }
                IconButton(onClick = onPlayPause, modifier = Modifier.size(34.dp, BAR_HEIGHT).testTag("read_aloud_play")) {
                    Icon(
                        imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = playPauseLabel(playing),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(34.dp, BAR_HEIGHT)) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next verse", tint = ink, modifier = Modifier.size(22.dp))
                }
                // The verse being read gives way first on a narrow screen.
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .widthIn(max = 176.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenVerse)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = state.verse?.label ?: state.title,
                        fontFamily = WorkSansFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        lineHeight = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = ink
                    )
                    // What's heard now: in both languages, the one this part of the verse is in.
                    Text(
                        text = when {
                            !playing -> "Paused"
                            state.recording -> if (state.telugu) "Telugu recording" else "English recording"
                            state.telugu -> "Telugu"
                            // Both languages, but no Telugu voice on the phone.
                            state.noTeluguVoice -> "No Telugu voice"
                            else -> "English"
                        },
                        fontFamily = WorkSansFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onMore(!more) }, modifier = Modifier.size(34.dp, BAR_HEIGHT).testTag("read_aloud_more")) {
                    Icon(
                        imageVector = if (more) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                        contentDescription = if (more) "Fewer controls" else "Language, sleep timer and settings",
                        tint = ink,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(onClick = onStop, modifier = Modifier.size(34.dp, BAR_HEIGHT)) {
                    Icon(Icons.Default.Close, contentDescription = "Stop reading aloud", tint = ink, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    if (drawnIn == null) {
        Surface(shape = RoundedCornerShape(BAR_CORNER), color = color, shadowElevation = 8.dp, modifier = modifier) { controls() }
    } else {
        val ring by animateFloatAsState(progress.coerceIn(0f, 1f), tween(600), label = "readingRing")
        BarOrMini(
            drawnIn, onUsed, color, controls,
            mini = { MiniReadingPill(state, playing, elsewhere, { ring }, onPlayPause, if (elsewhere) onBack else onOpen) },
            modifier
        )
    }
}

private fun playPauseLabel(playing: Boolean) = if (playing) "Pause reading aloud" else "Go on reading aloud"

/** How long the bar takes to draw in to its mini pill, or out again: as long as the pill's slide. */
const val BAR_MORPH_MS = 280

/** How long the row of the other controls takes to open over the bar. */
private const val MORE_MS = 180

/** The bar's height (its one row) and corners, with more rows the same corners. */
private val BAR_HEIGHT = 42.dp
private val BAR_CORNER = 21.dp

/** The mini pill's height, and its room from the right edge. */
private val MINI_HEIGHT = 34.dp
private val MINI_MARGIN = 16.dp

/** The height that takes a tap, for the mini pill and what's offered beside it: past their edges, above and below. */
private val TOUCH_HEIGHT = 44.dp

/** As far past the mini pill's left edge a tap on its play or pause is taken. */
private val MINI_REACH = 8.dp

/**
 * The bar across the width given, centred, or drawn in to the [mini] pill near the right ([drawnIn]): its
 * body narrowing in from the left to the pill's size, the controls in it fading first (cut to it as it
 * narrows), the mini pill's own fading in as it lands. Only what shows takes a tap; each touch on the bar
 * is [onUsed].
 */
@Composable
private fun BarOrMini(
    drawnIn: () -> Float,
    onUsed: () -> Unit,
    color: Color,
    controls: @Composable () -> Unit,
    mini: @Composable () -> Unit,
    modifier: Modifier
) {
    // Time through the change, evenly: 0 the bar, 1 the mini pill. The body moves along it eased.
    val time = drawnIn()
    val used by rememberUpdatedState(onUsed)
    val shape = remember { BarShape() }
    Layout(
        content = {
            Surface(shape = RoundedCornerShape(BAR_CORNER), color = color, shadowElevation = 6.dp) {}
            Box(
                Modifier
                    // Each touch on the bar, whatever it lands on, without taking it from what it's for.
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) used()
                            }
                        }
                    }
                    .graphicsLayer { alpha = (1f - time / 0.3f).coerceIn(0f, 1f) }
                    .drawWithContent {
                        val body = shape.body(FastOutSlowInEasing.transform(time)).translate(-shape.bar.left, -shape.bar.top)
                        val corner = minOf(body.height / 2f, BAR_CORNER.toPx())
                        val path = Path().apply { addRoundRect(RoundRect(body, CornerRadius(corner))) }
                        clipPath(path) { this@drawWithContent.drawContent() }
                    }
            ) { controls() }
            Box(Modifier.graphicsLayer { alpha = ((time - 0.6f) / 0.4f).coerceIn(0f, 1f) }) { mini() }
        },
        modifier = modifier.fillMaxWidth()
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val bar = measurables[1].measure(loose)
        val pill = measurables[2].measure(loose)
        val width = constraints.maxWidth
        val touch = TOUCH_HEIGHT.roundToPx()
        val height = maxOf(bar.height, touch)
        // The bar and the mini pill on one line, whichever's taller; more rows go up from it.
        val barLeft = (width - bar.width) / 2f
        val barBottom = height - (touch - BAR_HEIGHT.toPx()) / 2f
        shape.bar = Rect(barLeft, barBottom - bar.height, barLeft + bar.width, barBottom)
        val pillLeft = width - MINI_MARGIN.roundToPx() - pill.width
        val pillEdge = (touch - MINI_HEIGHT.toPx()) / 2f
        shape.mini = Rect(pillLeft + MINI_REACH.toPx(), height - touch + pillEdge, (pillLeft + pill.width).toFloat(), height - pillEdge)
        val body = shape.body(FastOutSlowInEasing.transform(time))
        val outline = measurables[0].measure(
            Constraints.fixed(body.width.roundToInt().coerceAtLeast(0), body.height.roundToInt().coerceAtLeast(0))
        )
        layout(width, height) {
            outline.place(body.left.roundToInt(), body.top.roundToInt())
            if (time < 0.3f) bar.place(shape.bar.left.roundToInt(), shape.bar.top.roundToInt())
            if (time > 0.6f) pill.place(pillLeft, height - touch)
        }
    }
}

/** Where the bar and its mini pill go, as last laid out, and the body between them (see [body]). */
private class BarShape {
    var bar = Rect.Zero
    var mini = Rect.Zero

    /** The body [s] of the way from the bar (0, centred) to the mini pill (1, at the right). */
    fun body(s: Float) = Rect(
        left = lerp(bar.left, mini.left, s),
        top = lerp(bar.top, mini.top, s),
        right = lerp(bar.right, mini.right, s),
        bottom = lerp(bar.bottom, mini.bottom, s)
    )
}

/**
 * What's in the bar drawn in: play or pause, and the verse being read, a small moon after it while a sleep
 * timer's set, in an edge the gold of which goes round as far as the chapter's been read ([progress], read
 * as it's drawn). Another chapter on screen ([elsewhere]), a turned arrow and the verse in full. A tap on
 * the verse is [onVerse]. Laid out [MINI_REACH] past the pill's left edge and a little over and under it,
 * for a finger; the pill itself is drawn behind it (see [BarOrMini]).
 */
@Composable
private fun MiniReadingPill(
    state: ReadAloudState,
    playing: Boolean,
    elsewhere: Boolean,
    progress: () -> Float,
    onPlayPause: () -> Unit,
    onVerse: () -> Unit
) {
    val track = MaterialTheme.colorScheme.outline.copy(alpha = 0.27f)
    val gold = MaterialTheme.colorScheme.tertiary
    val ink = MaterialTheme.colorScheme.onSurface
    val verse = state.verse
    val label = when {
        verse == null -> state.title
        elsewhere -> verse.label
        else -> "${verse.chapter}:${verse.verse}"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(TOUCH_HEIGHT)
            .drawBehind {
                val stroke = 1.5.dp.toPx()
                val inset = (size.height - MINI_HEIGHT.toPx()) / 2f + stroke / 2f
                val edge = Rect(MINI_REACH.toPx() + stroke / 2f, inset, size.width - stroke / 2f, size.height - inset)
                val round = edgeOf(edge)
                drawPath(round, track, style = Stroke(stroke))
                val measure = PathMeasure().apply { setPath(round, false) }
                val read = Path()
                if (measure.getSegment(0f, measure.length * progress(), read)) drawPath(read, gold, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            .testTag("read_aloud_mini")
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxHeight()
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onPlayPause)
                .padding(start = MINI_REACH + 9.dp, end = 4.dp)
        ) {
            Icon(
                imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = playPauseLabel(playing),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxHeight()
                .clickable(
                    remember { MutableInteractionSource() }, indication = null, role = Role.Button,
                    onClickLabel = if (elsewhere) "Back to the verse being read" else "Reading aloud controls",
                    onClick = onVerse
                )
                .padding(start = 3.dp, end = 13.dp)
        ) {
            if (elsewhere) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Back to", tint = ink, modifier = Modifier.size(15.dp))
            }
            Text(
                text = label,
                fontFamily = WorkSansFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = ink,
                modifier = Modifier.widthIn(max = 190.dp)
            )
            if (state.sleep != null) {
                Icon(Icons.Outlined.Bedtime, contentDescription = "Sleep timer on", tint = gold, modifier = Modifier.size(13.dp))
            }
        }
    }
}

/** The mini pill's edge, from the middle of its top round to the right. */
private fun edgeOf(pill: Rect) = Path().apply {
    val across = pill.height
    moveTo(pill.center.x, pill.top)
    lineTo(pill.right - across / 2f, pill.top)
    arcTo(Rect(pill.right - across, pill.top, pill.right, pill.bottom), -90f, 180f, false)
    lineTo(pill.left + across / 2f, pill.bottom)
    arcTo(Rect(pill.left, pill.top, pill.left + across, pill.bottom), 90f, 180f, false)
    close()
}

/**
 * The language a reading's in, on a key a tap moves on (English, Telugu, Both, round again): A, అ, or the
 * two together. [size] is the button's, [tint] the key's.
 */
@Composable
fun ReadLanguageButton(
    language: ReadLanguage,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Reading in ${readLanguageName(language)}: tap to change" }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .heightIn(min = 22.dp)
                .widthIn(min = 22.dp)
                .border(1.5.dp, tint, RoundedCornerShape(6.dp))
                .padding(horizontal = 4.dp)
        ) {
            Text(
                text = buildAnnotatedString {
                    if (language != ReadLanguage.TELUGU) append("A")
                    // The Telugu letter a size up, to stand as tall as the A.
                    if (language != ReadLanguage.ENGLISH) withStyle(SpanStyle(fontSize = 18.sp)) { append("అ") }
                },
                color = tint,
                fontFamily = WorkSansFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false,
                // One height for the key whichever letters it shows.
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeight = 14.sp,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
                )
            )
        }
    }
}

/** A reading's language, as said: "English", "Telugu", "English and Telugu". */
fun readLanguageName(language: ReadLanguage): String = when (language) {
    ReadLanguage.ENGLISH -> "English"
    ReadLanguage.TELUGU -> "Telugu"
    ReadLanguage.BOTH -> "English and Telugu"
}

/**
 * The reading's sleep timer on its bar: a moon, and while one's set the time left under it ("Chapter", set
 * for the chapter's end). A tap opens its choices: so many minutes, the end of this chapter
 * ([onChapterEnd], in the Reader), or off.
 */
@Composable
fun SleepTimerButton(
    state: ReadAloudState,
    sleepLeft: () -> Long?,
    onSleepIn: (Int) -> Unit,
    onChapterEnd: (() -> Unit)?,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onMenu: (Boolean) -> Unit = {}
) {
    val sleep = state.sleep
    val left = rememberSleepLeft(sleep, sleepLeft)
    var open by remember { mutableStateOf(false) }
    // Whether its menu is open, told as it opens and closes, and as the button goes with it open.
    val menuChanged by rememberUpdatedState(onMenu)
    DisposableEffect(open) {
        menuChanged(open)
        onDispose { if (open) menuChanged(false) }
    }
    Box(modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .height(38.dp)
                .widthIn(min = 38.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = if (sleep == null) "Sleep timer" else "Sleep timer: ${sleepLeftLabel(sleep, left)}" }
                .padding(horizontal = 4.dp)
        ) {
            if (sleep == null) {
                Icon(Icons.Outlined.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(21.dp))
            } else {
                // Narrow, to leave the verse being read its room.
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(17.dp))
                    Text(
                        text = sleepLeftLabel(sleep, left),
                        fontFamily = WorkSansFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        SleepTimerMenu(open, { open = false }, state, left, onSleepIn, onChapterEnd, onCancel)
    }
}

/**
 * A sleep timer's choices, dropping down from what opened them: so many minutes, the end of this chapter
 * ([onChapterEnd], in the Reader), and while one's set, when it stops and Cancel timer.
 */
@Composable
fun SleepTimerMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    state: ReadAloudState,
    left: Long?,
    onSleepIn: (Int) -> Unit,
    onChapterEnd: (() -> Unit)?,
    onCancel: () -> Unit
) {
    val sleep = state.sleep
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text(
            text = when {
                sleep == null -> "Sleep timer: stop reading in"
                sleep.atChapterEnd -> "Stops at the end of ${state.title}"
                else -> "Stops in ${sleepLeftLabel(sleep, left)}"
            },
            fontFamily = WorkSansFontFamily,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        if (sleep != null) {
            DropdownMenuItem(text = { Text("Cancel timer") }, onClick = { onDismiss(); onCancel() })
        }
        for (minutes in ReadAloudSettings.SLEEP_CHOICES) {
            DropdownMenuItem(text = { Text(sleepChoiceLabel(minutes)) }, onClick = { onDismiss(); onSleepIn(minutes) })
        }
        if (onChapterEnd != null) {
            DropdownMenuItem(text = { Text("End of this chapter") }, onClick = { onDismiss(); onChapterEnd() })
        }
    }
}

/** The sleep timer's time left, in milliseconds, kept up a second at a time while one's set for so many minutes. */
@Composable
fun rememberSleepLeft(sleep: SleepTimer?, sleepLeft: () -> Long?): Long? {
    val left by produceState(sleepLeft(), sleep) {
        value = sleepLeft()
        while (sleep?.at != null) {
            delay(1_000)
            value = sleepLeft()
        }
    }
    return left
}

/** The time a sleep timer has left, short: "23 min", "40 s", or "Chapter" (set for the chapter's end). */
fun sleepLeftLabel(sleep: SleepTimer, left: Long?): String = when {
    sleep.atChapterEnd -> "Chapter"
    left == null -> "${sleep.minutesLeft ?: sleep.minutes} min"
    left < 60_000 -> "${(left + 999) / 1000} s"
    else -> "${(left + 59_999) / 60_000} min"
}

private fun sleepChoiceLabel(minutes: Int): String = when (minutes) {
    60 -> "1 hour"
    90 -> "1\u00bd hours"
    else -> "$minutes minutes"
}

/**
 * What the reading bar offers for now, in the middle: a small button ("Undo", "Next chapter"). As tall to a
 * finger as the mini pill beside it, a little past its edge.
 */
@Composable
fun ReadAloudOffer(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val touches = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(TOUCH_HEIGHT)
            .clickable(touches, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
            shadowElevation = 6.dp
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.heightIn(min = 30.dp).indication(touches, LocalIndication.current).padding(horizontal = 13.dp)
            ) {
                Text(
                    label,
                    fontFamily = WorkSansFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

// How far in the bar's drawn when it has left the middle, for what's offered there to come down beside it.
private const val MIDDLE_CLEAR = 0.7f

/**
 * The reading [bar] (while [reading]) and what it offers for now, in the middle: Undo, after a tap moved the
 * reading, and Next chapter, once one's been read through. Undo is over the bar in full, and comes down
 * level with the mini pill only once the bar, drawing in ([drawnIn]), has left the middle; opening, it's up
 * again before the bar gets there. Over a mini pill naming another chapter's verse too ([elsewhere]), which
 * needs the room. Next chapter waits for the bar to have gone.
 */
@Composable
fun ReadingBarAndOffers(
    reading: Boolean,
    drawnIn: () -> Float,
    elsewhere: Boolean,
    onUndo: (() -> Unit)?,
    onNextChapter: (() -> Unit)?,
    onBarHeight: (Int) -> Unit,
    bar: @Composable () -> Unit
) {
    var barHeight by remember { mutableIntStateOf(0) }
    val keptUp by animateFloatAsState(if (elsewhere) 1f else 0f, tween(BAR_MORPH_MS), label = "offerKeptUp")
    Box(contentAlignment = Alignment.BottomCenter, modifier = Modifier.fillMaxWidth()) {
        // Coming as a reading starts, and, as it stops, fading and dropping away as it was.
        AnimatedVisibility(
            visible = reading,
            enter = fadeIn(tween(BAR_GONE_MS)) + slideInVertically(tween(BAR_GONE_MS)) { it / 2 },
            exit = fadeOut(tween(BAR_GONE_MS)) + slideOutVertically(tween(BAR_GONE_MS)) { it / 2 }
        ) {
            // Its height as it's laid out, so Undo moves with it, not a frame behind.
            Box(Modifier.onSizeChanged { barHeight = it.height; onBarHeight(it.height) }) { bar() }
        }
        if (reading && onUndo != null) {
            ReadAloudOffer("Undo", onUndo, Modifier.offset {
                val up = maxOf(1f - ((drawnIn() - MIDDLE_CLEAR) / (1f - MIDDLE_CLEAR)).coerceIn(0f, 1f), keptUp)
                IntOffset(0, -(barHeight * up).roundToInt())
            })
        }
        AnimatedVisibility(
            visible = !reading && onNextChapter != null,
            enter = fadeIn(tween(BAR_GONE_MS, delayMillis = BAR_GONE_MS)),
            exit = fadeOut(tween(100))
        ) {
            ReadAloudOffer("Next chapter", { onNextChapter?.invoke() })
        }
    }
}

/** How long the bar takes to come as a reading starts, and to go as it stops. */
private const val BAR_GONE_MS = 200

/** A line of help over the reading bar, shown once: "Tap a verse to hear it · Pause for highlights and notes". */
@Composable
fun ReadAloudHint(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        modifier = modifier
    ) {
        Text(
            text = text,
            fontFamily = WorkSansFontFamily,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

/**
 * Reading aloud's settings, laid out like the app's Settings: the language, then for each language read
 * whether it's played from its recording on the phone (the folder it's in, and what was found there) or
 * read by the phone's voice, with its own speech engine, speed, pitch and voice (each tried as it's
 * changed), the phone's speech settings, and, from Verse Scroll ([inVerseScroll]), whether to go on to
 * the next card by itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadAloudSheet(
    readAloud: ReadAloud,
    settings: ReadAloudSettings,
    inVerseScroll: Boolean,
    onDismiss: () -> Unit,
    // The book on screen (the Reader's, or Verse Scroll's card's): what "Just for Psalms" is for when
    // nothing is being read; null where there's none (the app's Settings).
    book: String? = null
) {
    val context = LocalContext.current
    val state by readAloud.state.collectAsState()
    // The book a speed can be just for (backlog 64): the one being read, else the one on screen.
    val bookNow = state.verse?.book?.takeIf { state.active } ?: book
    // The recordings on the phone (none in tests), what's been found of each, and the folder picker.
    val recordings = readAloud.recordings as? Recordings
    val noRecordings = remember { MutableStateFlow(emptyMap<Boolean, Recordings.Status>()) }
    val recordingStatus by (recordings?.status ?: noRecordings).collectAsState()
    var pickingFor by remember { mutableStateOf<Boolean?>(null) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        val telugu = pickingFor
        pickingFor = null
        if (folder != null && telugu != null && recordings != null) {
            recordings.choose(telugu, folder)
            settings.updateRecording(telugu, true)
        }
    }
    val depthChanges by readAloud.voiceDepthChanges.collectAsState()
    val measuring by readAloud.measuringVoices.collectAsState()
    // Back from the phone's settings (voices added there, say): its voices again.
    var resumed by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumed++ }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // The phone's speech engines (an AI voice app like VoxSherpa, installed since, too).
    val engines by produceState(readAloud.engines(), resumed) { value = readAloud.engines() }
    // An engine chosen for a language and since uninstalled: the phone's usual one again.
    LaunchedEffect(engines) {
        if (engines.isEmpty()) return@LaunchedEffect
        for (telugu in listOf(false, true)) {
            val chosen = settings.engine(telugu)
            if (chosen != null && engines.none { it.name == chosen }) settings.updateEngine(telugu, null)
        }
    }
    // Each language's engine's voices, once it has started (on first use, so it can take a moment; an
    // AI voice app, longer), the deepest of the usual engine's first as they're measured.
    val voices by produceState(PhoneVoices.of(readAloud), depthChanges, resumed, settings.englishEngine, settings.teluguEngine) {
        value = PhoneVoices.of(readAloud)
        repeat(80) {
            if (value.known) return@produceState
            delay(250)
            value = PhoneVoices.of(readAloud)
        }
    }
    // Each of the usual engine's voices measured once, while nothing is being said.
    LaunchedEffect(voices.known, state.status, resumed, settings.englishEngine, settings.teluguEngine) {
        if (voices.known && state.status != ReadAloudState.Status.PLAYING) readAloud.measureVoices()
    }
    val englishVoices = voices.english
    val teluguVoices = voices.telugu
    val noTeluguVoice = voices.hasTelugu == false || state.noTeluguVoice
    // The voices measured: the usual engine's.
    val measured = (if (settings.englishEngine == null) englishVoices else emptyList()) +
        (if (settings.teluguEngine == null) teluguVoices else emptyList())

    // A language's voice, speed or pitch changed while it's being read applies at once (the other's as
    // it comes up); with nothing being read, a few words let you hear it.
    fun changed(telugu: Boolean) {
        when {
            !state.active -> readAloud.trySpeaking(if (telugu) TELUGU_SAMPLE else ENGLISH_SAMPLE, telugu, book = bookNow)
            state.telugu == telugu -> readAloud.refresh()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // The page's own color, as the app's Settings: its controls and dividers show against it.
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
        ) {
            Text(
                text = "Reading aloud",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 18.dp)
            )
            if (state.noVoice) {
                DsNote(
                    "This phone has no voice to read with. Google's Speech Services, from the Play Store, adds one.",
                    modifier = Modifier.padding(bottom = 18.dp)
                )
            }

            DsSectionLabel("Read in", isFirst = true)
            DsSegmentedRow(
                options = ReadLanguage.entries,
                selected = settings.language,
                label = { it.label },
                onSelect = { language ->
                    settings.updateLanguage(language)
                    // Being read, the verse starts again in the new language at once.
                    if (state.active) readAloud.restartVerse()
                }
            )
            DsNote(
                when (settings.language) {
                    ReadLanguage.ENGLISH -> "The King James text, verse by verse."
                    ReadLanguage.TELUGU -> "The Telugu Bible's text, verse by verse."
                    ReadLanguage.BOTH -> "Each verse in English, then in Telugu."
                },
                modifier = Modifier.padding(top = 10.dp)
            )
            // How far a reading in the Reader goes.
            if (!inVerseScroll) {
                DsSectionDivider()
                DsSectionLabel("Read until")
                DsSegmentedRow(
                    options = ReadUntil.entries,
                    selected = settings.readUntil,
                    label = { it.label },
                    onSelect = settings::updateReadUntil
                )
                DsNote(
                    when (settings.readUntil) {
                        ReadUntil.CHAPTER -> "A reading in the Reader stops at the end of its chapter."
                        ReadUntil.BOOK -> "A reading in the Reader goes on from chapter to chapter, to the end of the book."
                        ReadUntil.CONTINUOUS -> "A reading in the Reader goes on from chapter to chapter and book to book, to the end of Revelation."
                    },
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            // While something's read: a sleep timer for it.
            if (state.place != null) {
                DsSectionDivider()
                DsSectionLabel("Sleep timer")
                SleepTimerChoices(
                    state = state,
                    sleepLeft = readAloud::sleepLeftMs,
                    onSleepIn = readAloud::sleepIn,
                    onChapterEnd = if (state.place == ReadingPlace.READER) readAloud::sleepAtChapterEnd else null,
                    onCancel = readAloud::cancelSleep
                )
            }
            // Each language read, with its own speed, pitch and voice.
            val read = when (settings.language) {
                ReadLanguage.ENGLISH -> listOf(false)
                ReadLanguage.TELUGU -> listOf(true)
                ReadLanguage.BOTH -> listOf(false, true)
            }
            for (telugu in read) {
                key(telugu) {
                    DsSectionDivider()
                    LanguageSettings(
                        language = if (telugu) "Telugu" else "English",
                        settings = settings,
                        telugu = telugu,
                        book = bookNow,
                        recording = recordingStatus[telugu],
                        onReadWith = { fromRecording ->
                            settings.updateRecording(telugu, fromRecording)
                            // Being read, the verse starts again the new way.
                            if (state.active) readAloud.restartVerse()
                        },
                        onChooseFolder = {
                            pickingFor = telugu
                            pickFolder.launch(null)
                        },
                        onLookAgain = { recordings?.checkAgain(telugu) },
                        engines = engines,
                        voices = if (telugu) teluguVoices else englishVoices,
                        selected = readAloud.voiceFor(telugu),
                        measuring = measuring,
                        noVoice = telugu && noTeluguVoice,
                        onChanged = { changed(telugu) },
                        onPlay = { voice -> readAloud.previewVoice(if (telugu) TELUGU_SAMPLE else ENGLISH_SAMPLE, telugu, voice = voice.name, book = bookNow) },
                        onGetVoices = { openVoiceInstaller(context, engine = settings.engine(telugu)) }
                    )
                }
            }
            when {
                measuring -> DsNote("Listening to each voice to sort them from the deepest…", modifier = Modifier.padding(top = 12.dp))
                state.status == ReadAloudState.Status.PLAYING && readAloud.voicesUnmeasured(measured) ->
                    DsNote("Pause the reading to sort the voices from the deepest.", modifier = Modifier.padding(top = 12.dp))
            }

            DsSectionDivider()
            DsSectionLabel("More voices")
            DsNote(
                "Google's speech engine has more voices to download, some of them men's. An AI voice app, like " +
                    "VoxSherpa TTS with its Piper voices, installs as another speech engine to choose for a language. " +
                    "Get more voices, under a language, opens its engine's own voices."
            )
            DsOutlineAccentButton(text = "Phone speech settings", onClick = { openSpeechSettings(context) }, modifier = Modifier.padding(top = 14.dp))

            if (inVerseScroll) {
                DsSectionDivider()
                DsSectionLabel("Verse Scroll")
                DsToggleRow(
                    label = "Continue reading",
                    subLabel = if (settings.continueReading) "Once a verse has been read, Verse Scroll moves on to the next card and reads it, hands-free, until you pause."
                    else "Each card is read as it comes up; swipe on for the next.",
                    checked = settings.continueReading,
                    onCheckedChange = settings::updateContinueReading
                )
                if (settings.continueReading) {
                    PauseBetweenCardsRow(settings.pauseBetweenCards, settings::updatePauseBetweenCards, Modifier.padding(top = 14.dp))
                }
            }
            DsSectionDivider()
            DsNote(
                "Read by your phone's speech engines, or played from recordings kept on your phone; offline either way. It keeps reading with the screen off; pause, skip or stop it from the notification or your earbuds (next and previous go a verse on or back, in Verse Scroll a card). In the Reader, hold the previous button to go back to the chapter's first verse.",
                modifier = Modifier.padding(top = 14.dp)
            )
        }
    }
}

/**
 * Verse Scroll reading on by itself (Continue reading): how long it waits with a card once it's been
 * read, before the next slides up. Off, or a few seconds.
 */
@Composable
fun PauseBetweenCardsRow(seconds: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        SettingName("Pause between cards")
        DsNote("A moment with each verse once it's been read, before the next card slides up.", modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
        DsSegmentedRow(
            options = ReadAloudSettings.PAUSE_CHOICES,
            selected = seconds,
            label = { if (it == 0) "Off" else "$it s" },
            onSelect = onSelect
        )
    }
}

// The sleep timer in the reading-aloud settings: off or so many minutes, side by side, and in the Reader
// ([onChapterEnd]) the end of this chapter; a note says when it stops.
@Composable
private fun SleepTimerChoices(
    state: ReadAloudState,
    sleepLeft: () -> Long?,
    onSleepIn: (Int) -> Unit,
    onChapterEnd: (() -> Unit)?,
    onCancel: () -> Unit
) {
    val sleep = state.sleep
    val left = rememberSleepLeft(sleep, sleepLeft)
    DsSegmentedRow(
        options = listOf(0) + ReadAloudSettings.SLEEP_CHOICES,
        selected = when {
            sleep == null -> 0
            sleep.atChapterEnd -> -1
            else -> sleep.minutes ?: -1
        },
        label = { if (it == 0) "Off" else "$it" },
        onSelect = { if (it == 0) onCancel() else onSleepIn(it) }
    )
    if (onChapterEnd != null) {
        DsToggleRow(
            label = "End of this chapter",
            subLabel = "Stops once ${state.title} has been read.",
            checked = sleep?.atChapterEnd == true,
            onCheckedChange = { if (it) onChapterEnd() else onCancel() },
            modifier = Modifier.padding(top = 10.dp)
        )
    }
    DsNote(
        when {
            sleep == null -> "Minutes until the reading stops, fading out at the end. Paused, the timer still runs."
            sleep.atChapterEnd -> "The reading stops at the end of ${state.title}."
            else -> "The reading stops in ${sleepLeftLabel(sleep, left)}, fading out at the end. Paused, the timer still runs."
        },
        modifier = Modifier.padding(top = 10.dp)
    )
}

// Each language's engine's voices, and whether there's a Telugu one: null until the engines have started.
private class PhoneVoices(
    val english: List<VoiceOption>,
    val telugu: List<VoiceOption>,
    val hasTelugu: Boolean?,
    private val englishReady: Boolean?
) {
    val known: Boolean get() = hasTelugu != null && englishReady != null

    companion object {
        fun of(readAloud: ReadAloud) = PhoneVoices(
            readAloud.voices(telugu = false),
            readAloud.voices(telugu = true),
            readAloud.hasTeluguVoice(),
            readAloud.englishReady()
        )
    }
}

/**
 * Asks once, on Android 13 and later, to show notifications: with the screen off, reading aloud is
 * paused and stopped from its notification. Call it as a reading starts.
 */
@Composable
fun rememberReadAloudNotificationAsk(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return remember(context, launcher) {
        ask@{
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@ask
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return@ask
            val prefs = context.getSharedPreferences(ReadAloudSettings.PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getBoolean(KEY_ASKED_NOTIFICATIONS, false)) return@ask
            prefs.edit().putBoolean(KEY_ASKED_NOTIFICATIONS, true).apply()
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

private const val KEY_ASKED_NOTIFICATIONS = "asked_notifications"


/**
 * Where a speech engine's voices are added ([engine] its package; null, the phone's usual one): an AI
 * voice app's own app, where its voices are downloaded and chosen, or an engine's page for voices
 * (Google's lists its languages); failing those, the phone's text-to-speech settings. Never left to
 * Android to choose an engine, which may pick one whose page has nothing to choose.
 */
fun openVoiceInstaller(context: Context, engine: String? = null) {
    val named = engine ?: try {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.TTS_DEFAULT_SYNTH)
    } catch (e: Exception) {
        null
    }
    val tries = listOfNotNull(
        named?.let { context.packageManager.getLaunchIntentForPackage(it) },
        named?.let { Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(it) },
        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
        Intent("com.android.settings.TTS_SETTINGS")
    )
    for (intent in tries) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: Exception) {
            // Not on this phone: the next.
        }
    }
}

/** The phone's text-to-speech settings: its speech engine, and its pitch and speed for other apps. */
fun openSpeechSettings(context: Context) {
    val tries = listOf(
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
        Intent(Settings.ACTION_SETTINGS)
    )
    for (intent in tries) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: Exception) {
            // Not on this phone: the next.
        }
    }
}

// One language's own settings, a section of their own: whether it's played from its recording on the
// phone ([recording], what's known of that; null: recordings aren't to be had) or read by the phone's
// voice; then the recording's folder and speed, or the speech engine it's read with (when the phone has
// more than one), its speed, its pitch and its voice. Without a voice for it ([noVoice]), a way to get
// one instead.
@Composable
private fun LanguageSettings(
    language: String,
    settings: ReadAloudSettings,
    telugu: Boolean,
    book: String?,
    recording: Recordings.Status?,
    onReadWith: (Boolean) -> Unit,
    onChooseFolder: () -> Unit,
    onLookAgain: () -> Unit,
    engines: List<EngineOption>,
    voices: List<VoiceOption>,
    selected: String?,
    measuring: Boolean,
    noVoice: Boolean,
    onChanged: () -> Unit,
    onPlay: (VoiceOption) -> Unit,
    onGetVoices: () -> Unit
) {
    // The engine chosen, while it's still on the phone; else the usual one (null).
    val chosen = settings.engine(telugu)?.takeIf { name -> engines.isEmpty() || engines.any { it.name == name } }
    val engineName = engines.firstOrNull { it.name == chosen }?.label
    DsSectionLabel(language)
    if (recording != null) {
        DsSegmentedRow(
            options = listOf(true, false),
            selected = settings.recording(telugu),
            label = { if (it) "Recording" else "Phone's voice" },
            onSelect = onReadWith,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        if (settings.recording(telugu)) {
            RecordingSettings(language, settings, telugu, book, recording, onChooseFolder, onLookAgain, onChanged)
            return
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (engines.size > 1 || chosen != null) {
            EngineChoice(
                engines = engines,
                chosen = chosen,
                onPick = { engine ->
                    settings.updateEngine(telugu, if (engine.usual) null else engine.name)
                    onChanged()
                }
            )
        }
        if (noVoice) {
            Column {
                DsNote(
                    when {
                        chosen != null -> "${engineName ?: "This speech engine"} has no Telugu voice: choose another speech engine above."
                        settings.language == ReadLanguage.BOTH -> "This phone has no Telugu voice yet, so only the English is read."
                        else -> "This phone has no Telugu voice yet, so nothing can be read in Telugu."
                    }
                )
                DsOutlineAccentButton(text = "Get a Telugu voice", onClick = onGetVoices, modifier = Modifier.padding(top = 14.dp))
            }
        } else {
            SpeedAndPitch(language, settings, telugu, book, onChanged)
            Column {
                if (voices.isNotEmpty()) {
                    VoiceList(
                        title = "Voice",
                        voices = voices,
                        selected = selected,
                        measuring = measuring && chosen == null,
                        nothingChosen = if (chosen == null) "Read in the phone's usual voice until the voices are measured."
                        else "Read in ${engineName ?: "the app"}'s own voice unless you pick one.",
                        onPick = { voice ->
                            settings.updateVoice(telugu, name = voice.name)
                            onChanged()
                        },
                        onPlay = onPlay
                    )
                }
                DsOutlineAccentButton(text = "Get more voices", onClick = onGetVoices, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

// A language's recording on the phone: which one it is, the folder it's in and what was found there,
// and its speed (the narrator's own voice and pitch, whatever the speed).
@Composable
private fun RecordingSettings(
    language: String,
    settings: ReadAloudSettings,
    telugu: Boolean,
    book: String?,
    status: Recordings.Status,
    onChooseFolder: () -> Unit,
    onLookAgain: () -> Unit,
    onChanged: () -> Unit
) {
    val checking = status.checking
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DsNote(recordingNote(telugu, status))
            when {
                status.folder == null -> DsNote("Choose the folder they're in on your phone. They're played from there, never copied.")
                // Before it's known which recording's files to look over, how many isn't.
                checking != null && checking.second == 0 -> DsNote("Looking over the files in ${status.folder}\u2026")
                checking != null -> DsNote("Looking over the files in ${status.folder}: ${checking.first} of ${checking.second}\u2026")
                status.lost -> DsNote("${status.folder} can't be opened any more. Choose it again.")
                else -> {
                    Text(
                        text = "${status.folder}: ${count(status.chapters)} of ${count(status.chaptersInAll)} chapters ready",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 15.sp
                    )
                    if (status.chapters == 0) {
                        DsNote("None of ${if (telugu) "the recording's" else "either recording's"} files are in this folder. Choose the one they're in.")
                    }
                    if (status.missing.isNotEmpty() && status.chapters > 0) {
                        DsNote("Not in the folder, so read by the phone's voice: ${briefly(status.missing)}.")
                    }
                    if (status.unlike.isNotEmpty()) {
                        DsNote("Damaged, or not this recording (another length), so read by the phone's voice: ${briefly(status.unlike)}.")
                    }
                    if (status.failed.isNotEmpty()) {
                        DsNote("Couldn't be opened just now: ${briefly(status.failed)}. Moved? Look over the folder again.")
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DsOutlineAccentButton(
                text = if (status.folder == null || status.lost) "Choose folder" else "Choose another folder",
                onClick = onChooseFolder,
                enabled = checking == null
            )
            if (status.folder != null && !status.lost && checking == null) {
                DsOutlineAccentButton(text = "Look over the folder again", onClick = onLookAgain)
            }
        }
        Column {
            SliderSetting(
                label = "Speed",
                description = "$language recording speed",
                value = settings.speed(telugu, book),
                range = ReadAloudSettings.MIN_SPEED..ReadAloudSettings.MAX_SPEED,
                usual = ReadAloudSettings.DEFAULT_SPEED,
                ends = "Slower" to "Faster",
                onChange = { speed ->
                    settings.updateSpeed(telugu, speed, book)
                    onChanged()
                }
            )
            BookSpeedCheck(settings, telugu, book, onChanged)
        }
    }
}

// Under a language's Speed: "Just for Psalms", the slider then setting that book's speed (all its
// chapters) in that language; unticked, the book is read at the usual speed again (backlog 64).
@Composable
private fun BookSpeedCheck(settings: ReadAloudSettings, telugu: Boolean, book: String?, onChanged: () -> Unit) {
    if (book == null) return
    val own = settings.hasBookSpeed(telugu, book)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .toggleable(value = own, role = Role.Checkbox) { on ->
                settings.setBookSpeed(telugu, book, on)
                onChanged()
            }
            .padding(end = 10.dp)
    ) {
        Checkbox(checked = own, onCheckedChange = null, modifier = Modifier.padding(10.dp))
        Text(
            text = "Just for $book",
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = FontFamily.SansSerif,
            fontSize = 14.sp
        )
    }
}

// "1,189".
private fun count(n: Int): String = String.format(java.util.Locale.US, "%,d", n)

// The first few of a list of chapters, and how many more.
private fun briefly(chapters: List<String>): String =
    if (chapters.size <= BRIEF) chapters.joinToString(", ") else chapters.take(BRIEF).joinToString(", ") + " and ${chapters.size - BRIEF} more"

private const val BRIEF = 8

// Which recording a language's is: the one found in its folder, else the ones it can be.
private fun recordingNote(telugu: Boolean, status: Recordings.Status): String =
    when (status.recording.takeIf { status.checking == null && status.chapters > 0 }) {
        Recordings.Recording.KJV_DRAMATIZED -> KJV_DRAMATIZED
        Recordings.Recording.KJV_NARRATED -> KJV_NARRATED
        Recordings.Recording.KJV_AUDIOBOOK -> KJV_AUDIOBOOK
        else -> if (telugu) TELUGU_RECORDING else ENGLISH_RECORDINGS
    }

private const val ENGLISH_RECORDINGS = "The King James Version, any of three recordings, its files kept just as they came: the KJV " +
    "Dramatized Audio from the Internet Archive (one MP4 a book), Faith Comes By Hearing's (one MP3 a chapter: ENGKJVO1DA and " +
    "ENGKJVN1DA), or the KJV audiobook with read-along text (one M4A a book)."
private const val KJV_DRAMATIZED = "The KJV Dramatized Audio from the Internet Archive: one MP4 a book, kept just as they came."
private const val KJV_NARRATED = "The King James Version from Faith Comes By Hearing: one MP3 a chapter (ENGKJVO1DA and ENGKJVN1DA), kept just as they came."
private const val KJV_AUDIOBOOK = "The King James Version audiobook with read-along text: one M4A a book (Hosea to Malachi, Romans to " +
    "Hebrews and James to Jude each in one), kept just as they came, names and all."
private const val TELUGU_RECORDING = "The Telugu Audio Bible from YGFM: one file a book (Psalms in two), kept just as they came."

// The phone's speech engines to read a language with, its usual one marked so. An AI voice app's
// voices sound more natural, but it can take a moment to start.
@Composable
private fun EngineChoice(engines: List<EngineOption>, chosen: String?, onPick: (EngineOption) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SettingName("Speech engine")
        for (engine in engines) {
            val picked = if (chosen == null) engine.usual else engine.name == chosen
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .selectable(selected = picked, role = Role.RadioButton, onClick = { onPick(engine) })
                    .padding(start = 2.dp)
            ) {
                RadioButton(selected = picked, onClick = null)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp, top = 6.dp, bottom = 6.dp)
                ) {
                    Text(engine.label, color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.SansSerif, fontSize = 15.sp)
                    if (engine.usual) {
                        Text("The phone's usual one", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.SansSerif, fontSize = 13.sp)
                    }
                }
            }
        }
        if (chosen != null) DsNote("An AI voice app can take a moment to start, and may not change the pitch.")
    }
}

// A language's speed and pitch, each a slider.
@Composable
private fun SpeedAndPitch(language: String, settings: ReadAloudSettings, telugu: Boolean, book: String?, onChanged: () -> Unit) {
    Column {
        SliderSetting(
            label = "Speed",
            description = "$language speed",
            value = settings.speed(telugu, book),
            range = ReadAloudSettings.MIN_SPEED..ReadAloudSettings.MAX_SPEED,
            usual = ReadAloudSettings.DEFAULT_SPEED,
            ends = "Slower" to "Faster",
            onChange = { speed ->
                settings.updateSpeed(telugu, speed, book)
                onChanged()
            }
        )
        BookSpeedCheck(settings, telugu, book, onChanged)
    }
    SliderSetting(
        label = "Pitch",
        description = "$language pitch",
        value = settings.pitch(telugu),
        range = ReadAloudSettings.MIN_PITCH..ReadAloudSettings.MAX_PITCH,
        usual = ReadAloudSettings.DEFAULT_PITCH,
        ends = "Deeper" to "Higher",
        onChange = { pitch ->
            settings.updatePitch(telugu, pitch)
            onChanged()
        }
    )
}

// A language's voices, the deepest first, each with how it sounds and a button to hear it; the one
// read in is marked. Past a few, the rest behind "All N voices".
@Composable
private fun VoiceList(
    title: String,
    voices: List<VoiceOption>,
    selected: String?,
    measuring: Boolean,
    nothingChosen: String,
    onPick: (VoiceOption) -> Unit,
    onPlay: (VoiceOption) -> Unit
) {
    var all by remember(voices.size) { mutableStateOf(false) }
    val shown = if (all || voices.size <= SHOWN_VOICES + 1) voices else {
        voices.filterIndexed { i, voice -> i < SHOWN_VOICES || voice.name == selected }
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SettingName(title)
        for (voice in shown) {
            VoiceRow(voice, selected = voice.name == selected, measuring = measuring, onPick = { onPick(voice) }, onPlay = { onPlay(voice) })
        }
        if (shown.size < voices.size) {
            Text(
                text = "All ${voices.size} voices",
                color = MaterialTheme.colorScheme.primary,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { all = true }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
        if (selected == null || voices.none { it.name == selected }) DsNote(nothingChosen)
    }
}

@Composable
private fun VoiceRow(voice: VoiceOption, selected: Boolean, measuring: Boolean, onPick: () -> Unit, onPlay: () -> Unit) {
    val about = listOfNotNull(
        voice.depth?.let(VoiceDepths::describe) ?: if (measuring && !voice.online) "Measuring…" else null,
        if (voice.online) "needs internet" else null
    ).joinToString(" · ")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onPick)
            .padding(start = 2.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 6.dp, top = 6.dp, bottom = 6.dp)
        ) {
            Text(voice.label, color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.SansSerif, fontSize = 15.sp)
            if (about.isNotEmpty()) {
                Text(about, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.SansSerif, fontSize = 13.sp)
            }
        }
        IconButton(onClick = onPlay) {
            Icon(Icons.Default.PlayArrow, contentDescription = "Hear ${voice.label}", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

// Voices shown before "All N voices".
private const val SHOWN_VOICES = 4

// A setting along a range ([usual] in it): dragged in steps of 0.05, set as it's let go, its value
// shown beside its name ("1.25×"), with Reset when it's moved off the usual. [description] names it
// for a screen reader.
@Composable
private fun SliderSetting(
    label: String,
    description: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    usual: Float,
    ends: Pair<String, String>,
    onChange: (Float) -> Unit
) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    val shown = dragged ?: value
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingName(label)
            Text(
                text = timesLabel(shown),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.SansSerif,
                fontSize = 14.5.sp,
                modifier = Modifier.padding(start = 10.dp)
            )
            Spacer(modifier = Modifier.weight(1f))
            if (kotlin.math.abs(shown - usual) > 0.001f) {
                Text(
                    text = "Reset",
                    color = MaterialTheme.colorScheme.primary,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            dragged = null
                            onChange(usual)
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
        Slider(
            value = shown,
            onValueChange = { dragged = (kotlin.math.round(it / SLIDER_STEP) * SLIDER_STEP).coerceIn(range) },
            onValueChangeFinished = {
                dragged?.let(onChange)
                dragged = null
            },
            valueRange = range,
            modifier = Modifier.semantics { contentDescription = description }
        )
        Row {
            Text(ends.first, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.SansSerif, fontSize = 12.5.sp)
            Spacer(modifier = Modifier.weight(1f))
            Text(ends.second, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.SansSerif, fontSize = 12.5.sp)
        }
    }
}

private const val SLIDER_STEP = 0.05f

// "1×", "1.25×", "0.85×".
private fun timesLabel(value: Float): String = String.format(java.util.Locale.US, "%.2f", value).trimEnd('0').trimEnd('.') + "×"

// A setting's name, as the app's Settings names its switches.
@Composable
private fun SettingName(text: String) {
    Text(text, fontSize = 17.sp, fontFamily = FontFamily.Serif, color = MaterialTheme.colorScheme.onSurface)
}

private const val ENGLISH_SAMPLE = "For God so loved the world."
private const val TELUGU_SAMPLE = "దేవుడు లోకమును ఎంతో ప్రేమించెను."
