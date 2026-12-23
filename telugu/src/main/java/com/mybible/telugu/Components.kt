package com.mybible.telugu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

/** Longest comfortable line; wider screens get margins instead. */
val READING_WIDTH = 640.dp

@Composable
fun ActionIcon(icon: Int, label: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier) { Icon(painterResource(icon), stringResource(label)) }
}

@Composable
fun Bar(
    onBack: (() -> Unit)?,
    title: @Composable () -> Unit,
    scroll: TopAppBarScrollBehavior? = null,
    color: Color = MaterialTheme.colorScheme.surface,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = title,
        navigationIcon = { if (onBack != null) ActionIcon(R.drawable.ic_arrow_back, R.string.back, onBack) },
        actions = actions,
        scrollBehavior = scroll,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = color, scrolledContainerColor = color),
    )
}

/** Shows where you are; opens the passage picker. */
@Composable
fun PassageButton(label: String, onClick: () -> Unit) {
    val action = stringResource(R.string.choose_passage)
    Row(
        Modifier.clickable(onClickLabel = action, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).testTag("passage"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(painterResource(R.drawable.ic_keyboard_arrow_down), null, Modifier.padding(start = 4.dp).size(20.dp))
    }
}

/** Text with a highlighter stroke behind each line when [marker] is set. */
@Composable
fun MarkedText(
    text: AnnotatedString,
    marker: Marker?,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val ink = marker?.let { LocalMarkers.current.getValue(it).ink }
    Text(
        text = text,
        style = style,
        maxLines = maxLines,
        onTextLayout = { layout = it },
        modifier = modifier.drawBehind {
            val lines = layout
            if (ink == null || lines == null) return@drawBehind
            val em = style.fontSize.toPx()
            val overhang = 4.dp.toPx()
            for (i in 0 until lines.lineCount) {
                val top = lines.getLineBaseline(i) - em * 0.98f
                val left = lines.getLineLeft(i) - overhang
                drawRoundRect(
                    color = ink,
                    topLeft = Offset(left, top),
                    size = Size(lines.getLineRight(i) + overhang - left, em * 1.42f),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
            }
        },
    )
}

/** A verse led by its number, as in a printed Bible. */
@Composable
fun numbered(number: Int, text: String): AnnotatedString {
    val span = SpanStyle(
        color = MaterialTheme.colorScheme.tertiary,
        fontFamily = MaterialTheme.typography.labelLarge.fontFamily,
        fontWeight = FontWeight(600),
        fontSize = 0.72.em,
    )
    return buildAnnotatedString {
        withStyle(span) { append("$number\u00A0\u00A0") }
        append(text)
    }
}

/** One result: reference, then text. Used by search, highlights and cross-references. */
@Composable
fun VerseRow(
    label: String,
    text: AnnotatedString,
    marker: Marker?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier.widthIn(max = READING_WIDTH).clickable(onClick = onClick)) {
        Row(Modifier.padding(start = 20.dp, top = 14.dp, bottom = 16.dp, end = if (trailing == null) 20.dp else 4.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                MarkedText(text, marker, readingStyle(0.88f))
            }
            trailing?.invoke()
        }
        HorizontalDivider(Modifier.padding(horizontal = 20.dp))
    }
}

@Composable
fun MarkerSwatches(current: Marker?, onPick: (Marker?) -> Unit, modifier: Modifier = Modifier, labels: Boolean = false) {
    val clear = stringResource(R.string.remove_highlight)
    Row(modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
        Marker.entries.forEach { marker ->
            val selected = marker == current
            val label = stringResource(marker.label)
            Column(
                Modifier.weight(1f)
                    .selectable(selected, role = Role.RadioButton) { onPick(if (selected) null else marker) }
                    .semantics { contentDescription = if (selected) "$label, $clear" else label }
                    .testTag("marker_${marker.name}")
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val ring = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent
                Box(
                    Modifier.size(40.dp).border(2.dp, ring, CircleShape).padding(5.dp)
                        .background(LocalMarkers.current.getValue(marker).swatch, CircleShape),
                    Alignment.Center,
                ) {
                    if (selected) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), Color.Black)
                }
                if (labels) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Sheet(onClose: () -> Unit, scrim: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        scrimColor = if (scrim) Color.Black.copy(alpha = 0.25f) else Color.Transparent,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding(), content = content)
    }
}

/** Everything that can be done with one verse. */
@Composable
fun VerseSheet(bible: Bible, user: UserData, nav: Nav, verse: Int, onClose: () -> Unit) {
    val context = LocalContext.current
    val highlights by user.highlights.collectAsStateWithLifecycle()
    fun then(action: () -> Unit): () -> Unit = { onClose(); action() }
    Sheet(onClose) {
        Text(bible.label(verse), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLarge)
        MarkerSwatches(
            highlights[verse],
            { user.setHighlight(verse, it); onClose() },
            Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            labels = true,
        )
        HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        SheetAction(
            R.drawable.ic_link,
            stringResource(R.string.cross_references_count, bible.crossRefCount(verse)),
            then { nav.crossRefs(verse) },
        )
        SheetAction(R.drawable.ic_swipe_vertical, stringResource(R.string.open_in_scroll), then { nav.verses(verse) })
        SheetAction(R.drawable.ic_content_copy, stringResource(R.string.copy), then { copyVerse(context, bible, verse) })
        SheetAction(R.drawable.ic_share, stringResource(R.string.share), then { shareVerse(context, bible, verse) })
        Spacer(Modifier.size(12.dp))
    }
}

@Composable
private fun SheetAction(icon: Int, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(20.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** No scrim, so changes show in the passage behind the sheet as they are made. */
@Composable
fun DisplaySheet(user: UserData, onClose: () -> Unit) {
    val display by user.display.collectAsStateWithLifecycle()
    Sheet(onClose, scrim = false) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Setting(R.string.text_size) {
                Slider(
                    value = display.size.toFloat(),
                    onValueChange = { user.setDisplay(display.copy(size = it.roundToInt())) },
                    valueRange = UserData.TEXT_SIZES.first.toFloat()..UserData.TEXT_SIZES.last.toFloat(),
                    modifier = Modifier.testTag("text_size"),
                )
            }
            Setting(R.string.line_spacing) {
                Slider(
                    value = display.spacing,
                    onValueChange = { user.setDisplay(display.copy(spacing = it)) },
                    valueRange = UserData.LINE_SPACINGS,
                )
            }
            Setting(R.string.typeface) {
                Choices(ReadingFont.entries, display.typeface, { user.setDisplay(display.copy(typeface = it)) }) {
                    // The faces differ in height; hold them to one so the buttons line up.
                    val height = with(LocalDensity.current) { 24.sp.toDp() }
                    Text(
                        it.label,
                        Modifier.height(height).wrapContentHeight(unbounded = true),
                        fontFamily = it.family,
                        maxLines = 1,
                    )
                }
            }
            Setting(R.string.theme) {
                Choices(ThemeChoice.entries, display.theme, { user.setDisplay(display.copy(theme = it)) }) {
                    Text(stringResource(it.label), maxLines = 1)
                }
            }
            Text(
                stringResource(R.string.credits),
                Modifier.padding(top = 20.dp, bottom = 20.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Setting(label: Int, control: @Composable () -> Unit) {
    Text(stringResource(label), Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall)
    control()
}

@Composable
private fun <T> Choices(options: List<T>, selected: T, onSelect: (T) -> Unit, label: @Composable (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                icon = {},
            ) { label(option) }
        }
    }
}
