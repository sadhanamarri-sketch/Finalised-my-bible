package com.example.mybible.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwipeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.mybible.model.ThemeMode
import com.example.mybible.ui.MainViewModel
import com.example.mybible.ui.Tour
import com.example.mybible.ui.TourFlow
import com.example.mybible.ui.TourStep
import com.example.mybible.ui.TourStop
import com.example.mybible.ui.components.BIBLE_BOOKS
import com.example.mybible.ui.theme.FrauncesFontFamily
import com.example.mybible.ui.theme.GelasioFontFamily
import com.example.mybible.ui.theme.WorkSansFontFamily
import com.example.mybible.ui.theme.colorsOf
import kotlin.math.abs
import kotlin.math.min

private val SIDE = 20.dp

/**
 * What's on the sheet over the app's own pages (see [TourFlow]): the themes, each seen at once on the page above it as
 * it's tapped; or the tour, a stop at a time. [upright]: along the foot of the page; otherwise down its side, on
 * a phone on its side.
 */
@Composable
fun TourSheet(viewModel: MainViewModel, step: TourStep, upright: Boolean, modifier: Modifier = Modifier) {
    val tour = viewModel.tour
    Box(modifier) {
        Changing(step, Alignment.BottomCenter, kind = { it::class }) { shown ->
            when (shown) {
                TourStep.Looks -> LooksSheet(viewModel, upright)
                TourStep.Which -> WhichSheet(tour, upright)
                is TourStep.Stop -> StopSheet(viewModel, shown, upright)
            }
        }
    }
}

/** What a sheet says, scrolled where there's no room for it all, and its buttons, always in sight. */
@Composable
private fun Sheet(
    name: String,
    upright: Boolean,
    scroll: ScrollState = rememberScrollState(),
    buttons: @Composable RowScope.() -> Unit,
    words: @Composable ColumnScope.() -> Unit
) {
    Column((if (upright) Modifier else Modifier.fillMaxHeight()).fillMaxWidth().semantics { paneTitle = name }) {
        Column(
            Modifier.weight(1f, fill = !upright).verticalScroll(scroll).padding(top = 24.dp),
            content = words
        )
        Row(
            Modifier.fillMaxWidth().padding(start = SIDE, top = 16.dp, end = SIDE),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = buttons
        )
    }
}

@Composable
private fun SheetTitle(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    color = MaterialTheme.colorScheme.onSurface,
    fontFamily = FrauncesFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 23.sp,
    lineHeight = 1.2.em,
    letterSpacing = (-0.01).em,
    modifier = modifier.semantics { heading() }
)

@Composable
private fun SheetWords(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
    fontFamily = WorkSansFontFamily,
    fontSize = 15.sp,
    lineHeight = 22.sp,
    letterSpacing = 0.sp,
    modifier = modifier
)

/** The sheet's main button, and the other beside it: only its words. */
@Composable
private fun SheetButton(label: String, modifier: Modifier, main: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    PillButton(
        label,
        color = if (main) colors.onPrimary else colors.onSurface,
        fill = if (main) colors.primary else Color.Transparent,
        height = WELCOME_BUTTON_HEIGHT,
        onClick = onClick,
        modifier = modifier
    )
}

// ---- the themes ----

@Composable
private fun LooksSheet(viewModel: MainViewModel, upright: Boolean) {
    val look by viewModel.themeMode.collectAsState()
    val title = "Choose a theme"
    Sheet(
        title, upright,
        buttons = {
            SheetButton("Show me around", Modifier.weight(1f), main = false) { viewModel.tour.start(Tour.QUICK) }
            SheetButton("Start reading", Modifier.weight(1f)) { viewModel.tour.close() }
        }
    ) {
        SheetTitle(title, Modifier.padding(horizontal = SIDE))
        SheetWords("You can change it any time in Settings.", Modifier.padding(start = SIDE, top = 8.dp, end = SIDE))
        BoxWithConstraints(Modifier.padding(top = 14.dp)) {
            // All five in sight on the smallest phones too.
            val tile = if (maxWidth < 340.dp) 50.dp else 54.dp
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    // Their names in very large letters are wider than the sheet.
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = SIDE - AROUND_LOOK, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                for (each in ThemeMode.entries) Look(each, tile, chosen = each == look) { viewModel.setTheme(each) }
            }
        }
    }
}

private val TILE = RoundedCornerShape(15.dp)
private val AROUND_LOOK = 3.dp

/** One of the themes: its paper, its ink, its name. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Look(look: ThemeMode, tile: Dp, chosen: Boolean, onChoose: () -> Unit) {
    val own = colorsOf(look)
    val accent = MaterialTheme.colorScheme.primary
    val edge = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    val ring by animateFloatAsState(if (chosen) 1f else 0f, tween(180), label = "LookRing")
    val taps = remember { MutableInteractionSource() }
    val inSight = remember { BringIntoViewRequester() }
    var width by remember { mutableIntStateOf(0) }
    val side = with(LocalDensity.current) { SIDE.toPx() }
    LaunchedEffect(chosen, width) { if (chosen && width > 0) inSight.bringIntoView(Rect(-side, 0f, width + side, 1f)) }
    Column(
        Modifier
            .bringIntoViewRequester(inSight)
            .onSizeChanged { width = it.width }
            .width(IntrinsicSize.Min)
            .widthIn(min = tile + AROUND_LOOK * 2)
            .selectable(chosen, taps, indication = null, role = Role.RadioButton, onClick = onChoose),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(tile)
                .drawBehind {
                    if (ring == 0f) return@drawBehind
                    val line = 2.5.dp.toPx()
                    val out = 3.dp.toPx() + line / 2
                    drawRoundRect(
                        accent,
                        topLeft = Offset(-out, -out),
                        size = Size(size.width + 2 * out, size.height + 2 * out),
                        cornerRadius = CornerRadius(15.dp.toPx() + out),
                        style = Stroke(line),
                        alpha = ring
                    )
                }
                .clip(TILE)
                // Sepia's paper is too near Paper's to tell from it in a piece this small: a little of its darker one.
                .background(if (look == ThemeMode.SEPIA) lerp(own.background, own.surface, 0.6f) else own.background)
                .border(1.dp, edge.copy(alpha = edge.alpha * (1f - ring)), TILE)
                .indication(taps, ripple(color = own.primary)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "Aa",
                Modifier.clearAndSetSemantics { },
                color = own.primary,
                fontFamily = GelasioFontFamily,
                fontSize = with(LocalDensity.current) { 23.dp.toSp() },
                letterSpacing = 0.sp
            )
        }
        Text(
            text = look.displayLabel(),
            color = if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = WorkSansFontFamily,
            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
            letterSpacing = 0.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(start = AROUND_LOOK, top = 9.dp, end = AROUND_LOOK)
        )
    }
}

/** A letter from the Reader's bar. */
@Composable
private fun BarGlyph(letter: String, color: Color, modifier: Modifier = Modifier) = Text(
    letter,
    modifier,
    color = color,
    fontSize = 17.sp,
    lineHeight = 17.sp,
    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
)

// ---- the tour ----

@Composable
private fun WhichSheet(tour: TourFlow, upright: Boolean) {
    val title = "App tour"
    Sheet(
        title, upright,
        buttons = {
            SheetButton("Quick tour", Modifier.weight(1f), main = false) { tour.start(Tour.QUICK) }
            SheetButton("Full tour", Modifier.weight(1f)) { tour.start(Tour.FULL) }
        }
    ) {
        Box {
            Column(Modifier.padding(horizontal = SIDE)) {
                SheetTitle(title, Modifier.besideLeave("Cancel"))
                SheetWords(
                    "The quick one has ${Tour.QUICK.stops.size} stops. The full one has ${Tour.FULL.stops.size}, with " +
                        "focus mode, tags, studied chapters, reminders and backup.",
                    Modifier.padding(top = 10.dp)
                )
            }
            Leave("Cancel", Modifier.align(Alignment.TopEnd)) { tour.close() }
        }
    }
}

@Composable
private fun StopSheet(viewModel: MainViewModel, step: TourStep.Stop, upright: Boolean) {
    val tour = viewModel.tour
    val book by viewModel.currentBook.collectAsState()
    val chapter by viewModel.currentChapter.collectAsState()
    val scroll = rememberScrollState()
    LaunchedEffect(step) { scroll.scrollTo(0) }
    Sheet(
        "Tour", upright, scroll,
        buttons = {
            Dots(step.at, step.tour.stops.size, Modifier.weight(1f))
            AnimatedVisibility(!step.first, enter = fadeIn(), exit = fadeOut()) {
                SheetButton("Back", Modifier.widthIn(min = 74.dp), main = false) { tour.back() }
            }
            SheetButton(
                if (!step.last) "Next" else if (tour.firstOpening) "Start reading" else "Done",
                Modifier.animateContentSize(tween(260)).widthIn(min = 90.dp)
            ) { tour.next() }
        }
    ) {
        Box {
            Changing(step, Alignment.TopStart) { shown ->
                val says = wordsFor(shown, book, chapter)
                Column(Modifier.fillMaxWidth().padding(horizontal = SIDE).semantics { liveRegion = LiveRegionMode.Polite }) {
                    SheetTitle(says.title, Modifier.besideLeave("Skip"))
                    SheetWords(says.words, Modifier.padding(top = 10.dp))
                    WayThere(says, Modifier.padding(top = 16.dp))
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = !step.last, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopEnd)
            ) { Leave("Skip") { tour.close() } }
        }
    }
}

private val LEAVE = TextStyle(fontFamily = WorkSansFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, letterSpacing = 0.sp)

/** Keeps a title clear of the [Leave] across from it, whatever the size of the letters. */
@Composable
private fun Modifier.besideLeave(label: String): Modifier {
    val measurer = rememberTextMeasurer(1)
    return padding(end = with(LocalDensity.current) { measurer.measure(label, LEAVE).size.width.toDp() } + 16.dp)
}

/** The way out, across from the title. */
@Composable
private fun Leave(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text = label,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LEAVE,
        // Its words, not its touch, are in line with the title and the sheet's side.
        modifier = modifier
            .offset(x = (-8).dp, y = (-4).dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    )
}

/** How far along the tour is: this stop the long one. */
@Composable
private fun Dots(at: Int, of: Int, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val rest = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
    val place by animateFloatAsState(at.toFloat(), tween(300, easing = WELCOME_EASING), label = "TourDots")
    Canvas(modifier.height(6.dp).semantics { contentDescription = "Stop ${at + 1} of $of" }) {
        val dot = 6.dp.toPx()
        val long = 14.dp.toPx()
        val gap = 7.dp.toPx()
        // Smaller, all of it, if there's little room beside the buttons.
        val scale = min(1f, size.width / (of * dot + long + (of - 1) * gap))
        if (scale < 0.5f) return@Canvas
        var x = 0f
        repeat(of) { i ->
            val here = (1f - abs(i - place)).coerceAtLeast(0f)
            val width = (dot + long * here) * scale
            drawRoundRect(
                lerp(rest, accent, (place - i + 1f).coerceIn(0f, 1f)),
                topLeft = Offset(x, (size.height - dot * scale) / 2),
                size = Size(width, dot * scale),
                cornerRadius = CornerRadius(dot * scale / 2)
            )
            x += width + gap * scale
        }
    }
}

/** What a stop says, and the way to what it's about: [lead], "Find it in", then the [signs] to follow. */
private class StopWords(val title: String, val words: String, val lead: String, vararg val signs: Sign)

/** A button on the way: its icon or its letter, its name, or both. [says]: read out, where there's no name to read. */
private class Sign(
    val icon: ImageVector? = null,
    val name: String? = null,
    val letter: String? = null,
    val says: String? = name
)

private val MENU = Sign(Icons.Default.Menu, says = "the menu")
private val GEAR = Sign(Icons.Default.Settings, says = "Settings")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WayThere(stop: StopWords, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier
            .fillMaxWidth()
            .background(colors.surfaceContainerHigh, RoundedCornerShape(14.dp))
            .clearAndSetSemantics { contentDescription = "${stop.lead} ${stop.signs.joinToString { it.says.orEmpty() }}" }
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
    ) {
        val line = Modifier.align(Alignment.CenterVertically)
        Text(stop.lead, line.padding(end = 4.dp), color = colors.onSurfaceVariant, style = WAY)
        stop.signs.forEachIndexed { i, sign ->
            if (i > 0) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, line.size(16.dp), tint = colors.onSurfaceVariant)
            }
            // A button's icon and its name stay together, on a line of their own if need be.
            Row(line, Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                if (sign.icon != null) Icon(sign.icon, null, Modifier.size(21.dp), tint = colors.onSurface)
                if (sign.letter != null) BarGlyph(sign.letter, colors.onSurface)
                if (sign.name != null) Text(sign.name, color = colors.onSurface, style = WAY, fontWeight = FontWeight.Medium)
            }
        }
    }
}

private val WAY = TextStyle(fontFamily = WorkSansFontFamily, fontSize = 14.5.sp, lineHeight = 20.sp)

private fun wordsFor(step: TourStep.Stop, book: String, chapter: Int): StopWords = when (step.stop) {
    TourStop.READING -> StopWords(
        "Reading",
        "Swipe left or right for the next chapter or the one before. To go anywhere else in the Bible, tap the " +
            "chapter\u2019s name in the bar.",
        "In the bar", Sign(name = "$book $chapter")
    )
    TourStop.VERSES -> StopWords(
        "Tap a verse",
        "Tap its number to color it or add a note, a word for its meaning, or the \u2020 for its cross references. " +
            "Hold it to mark it studied.",
        "In the bar",
        if (BIBLE_BOOKS.indexOf(book) < 39) Sign(letter = "\u05D0", name = "The Hebrew words")
        else Sign(letter = "\u03B1", name = "The Greek words")
    )
    TourStop.READ_ALOUD -> StopWords(
        "Read aloud",
        "Hear the chapter in English, Telugu or both, even with the screen off. Tap any verse and it reads on from there.",
        "Find it in", MENU, Sign(Icons.Default.Headphones, "Read aloud")
    )
    TourStop.FOCUS_MODE -> StopWords(
        "Focus mode",
        "Keeps the verse you\u2019re reading sharp and blurs the rest, so nothing pulls you ahead.",
        "In the bar", Sign(Icons.Default.BlurOn, "Focus mode")
    )
    TourStop.VERSE_SCROLL -> StopWords(
        "Verse Scroll",
        "One verse at a time, full screen. Swipe up for the next, tap beside it to hear it, double-tap to highlight it.",
        "Find it in", MENU, Sign(Icons.Default.SwipeUp, "Verse Scroll")
    )
    TourStop.SEARCH -> StopWords(
        "Search",
        "Type a word, a phrase or a reference like John 3:16. It also finds other ways of saying it, and verses by topic.",
        "Find it in", MENU, Sign(Icons.Default.Search, "Search")
    )
    TourStop.HIGHLIGHTS_AND_NOTES -> StopWords(
        "Highlights and notes",
        "Every verse you highlight is here, newest first. The notes you write are in the same menu, under Notes.",
        "Find it in", MENU, Sign(Icons.Default.Highlight, "Highlighted Verses")
    )
    TourStop.TAGS -> StopWords(
        "Tags",
        "Give your notes tags, like Prayer or Promise, and later find just the ones you\u2019re after.",
        "Find it in", MENU, Sign(Icons.Default.EditNote, "Notes")
    )
    TourStop.STUDIED -> StopWords(
        "Studied",
        "Mark verses as you study them, or a whole chapter at its end, and see how far you\u2019ve come, book by book.",
        "Find it in", MENU, Sign(Icons.Default.Bookmark, "Studied")
    )
    TourStop.SETTINGS -> StopWords(
        "Settings",
        "Themes, fonts, reading aloud, reminders and backup: make the app your own." +
            if (step.tour == Tour.QUICK) " The full tour is here too, under Help." else "",
        "In the bar", Sign(Icons.Default.Settings, "Settings")
    )
    TourStop.REMINDERS -> StopWords(
        "Reminders",
        "A few short messages a day, to take you back to where you left off. How often, between which hours and what " +
            "about is up to you.",
        "Find it in", GEAR, Sign(name = "Reminders")
    )
    TourStop.BACKUP -> StopWords(
        "Backup & sync",
        "Your notes, highlights and progress, kept in your own Google Drive or in a file, so nothing\u2019s lost with " +
            "the phone.",
        "Find it in", GEAR, Sign(name = "Backup & sync")
    )
}
