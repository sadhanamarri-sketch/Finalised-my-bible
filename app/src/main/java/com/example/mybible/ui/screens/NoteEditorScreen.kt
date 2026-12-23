@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)

package com.example.mybible.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import com.example.mybible.edition.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import com.example.mybible.edition.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mybible.model.NoteReference
import com.example.mybible.model.RefRange
import com.example.mybible.model.ThemeMode
import com.example.mybible.model.chapterSizes
import com.example.mybible.model.groupRefs
import com.example.mybible.model.PASSAGES_SHOWN_FOLDED
import com.example.mybible.model.foldedList
import com.example.mybible.model.withNamed
import com.example.mybible.ui.NoteDraft
import com.example.mybible.ui.components.bibleBookIndex
import com.example.mybible.ui.richtext.NoteBodyField
import com.example.mybible.ui.richtext.NoteFormattingBar
import com.example.mybible.ui.richtext.NoteStylesPanel
import com.example.mybible.ui.richtext.rememberNoteLook
import com.example.mybible.ui.theme.WorkSansFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The note's one page to write on: the title and the text together, with the note's verses, date
 * and tags in a strip between them. Saved as it's written (see MainViewModel.saveDraft), so Back
 * ([onClose]) just closes it; the menu has Discard changes (back to how it was opened) and Delete.
 * Over the keyboard while the text is written, the formatting toolbar (see NoteFormattingBar),
 * whose Aa swaps the keyboard for the text styles, as tall as the keyboard, so the page stays put;
 * undo and redo in the top bar.
 */
@Composable
fun NoteEditorScreen(
    draft: NoteDraft,
    themeMode: ThemeMode,
    knownTags: List<String>,
    onClose: () -> Unit,
    onDiscard: () -> Unit,
    onDelete: () -> Unit,
    onAddVerse: () -> Unit,
    onPreviewReference: (RefRange) -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
    // How many verses each chapter has, by book, to know a verse named in the note is there.
    verseCounts: Map<String, List<Int>> = emptyMap()
) {
    val look = rememberNoteLook(themeMode)
    val body = draft.body
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val imeVisible = WindowInsets.isImeVisible
    var bodyFocused by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var addingTag by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    val titleFocus = remember { FocusRequester() }
    val accent = MaterialTheme.colorScheme.primary

    // The keyboard's height above the navigation bar now, and whether it's up or on its way, in px.
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    val navBars = WindowInsets.navigationBars
    fun keyboardNow() = (ime.getBottom(density) - navBars.getBottom(density)).coerceAtLeast(0)
    fun keyboardComing() = imeTarget.getBottom(density) > navBars.getBottom(density)

    // Aa: the text styles in the keyboard's place, as tall as it was (see NoteStylesPanel).
    var stylesOpen by rememberSaveable { mutableStateOf(false) }
    var stylesHeight by rememberSaveable { mutableIntStateOf(0) }
    // The keyboard on its way back over the styles, their room shrinking as it comes up.
    var keyboardReturning by remember { mutableStateOf(false) }
    fun openStyles() {
        keyboardNow().takeIf { it > 0 }?.let { stylesHeight = it }
        stylesOpen = true
        keyboard?.hide()
    }
    fun stylesToKeyboard() {
        stylesOpen = false
        keyboardReturning = true
        keyboard?.show()
    }
    // A tap on the text brings the keyboard back, in the styles' place.
    LaunchedEffect(Unit) {
        snapshotFlow { keyboardComing() }.distinctUntilChanged().collect { coming ->
            if (coming && stylesOpen) {
                stylesOpen = false
                keyboardReturning = true
            }
        }
    }
    LaunchedEffect(keyboardReturning) {
        if (!keyboardReturning) return@LaunchedEffect
        withTimeoutOrNull(1_000) {
            snapshotFlow { keyboardComing() && keyboardNow() >= imeTarget.getBottom(density) - navBars.getBottom(density) }.first { it }
        }
        keyboardReturning = false
    }
    // Writing somewhere else (the title, a tag) puts them away; so does Back, as it does the keyboard.
    LaunchedEffect(bodyFocused) { if (!bodyFocused) stylesOpen = false }
    BackHandler(enabled = stylesOpen) { stylesOpen = false }

    // Ready to write: the cursor at the end of the text, once the page has slid up.
    LaunchedEffect(draft) {
        body.moveCursorToEnd()
        delay(320)
        runCatching { body.focusRequester.requestFocus() }
        keyboard?.show()
    }

    Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { body.undo() }, enabled = body.canUndo) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                }
                IconButton(onClick = { body.redo() }, enabled = body.canRedo) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Discard changes") },
                            enabled = draft.key() != draft.openedKey,
                            onClick = {
                                menuOpen = false
                                confirmDiscard = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete note", color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            }
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(Modifier.height(14.dp))
                TitleField(
                    value = draft.title,
                    onChange = { draft.title = it },
                    focus = titleFocus,
                    onNext = { runCatching { body.focusRequester.requestFocus() } }
                )
                Spacer(Modifier.height(10.dp))
                val named by remember(draft, verseCounts) { derivedStateOf { draft.named(chapterSizes(verseCounts)) } }
                NoteDetails(
                    draft = draft,
                    named = named,
                    onAddVerse = onAddVerse,
                    onPreviewReference = onPreviewReference,
                    onPickDate = { pickingDate = true },
                    onAddTag = { addingTag = true }
                )
                Spacer(Modifier.height(14.dp))
                NoteBodyField(
                    state = body,
                    look = look,
                    placeholder = "Start writing…",
                    onFocusChanged = { bodyFocused = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)
                )
                // Below the text: a tap there goes on writing at its end.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            body.moveCursorToEnd()
                            runCatching { body.focusRequester.requestFocus() }
                            keyboard?.show()
                        }
                )
            }

            if (bodyFocused && (imeVisible || stylesOpen || keyboardReturning)) {
                NoteFormattingBar(
                    state = body,
                    look = look,
                    stylesOpen = stylesOpen,
                    onToggleStyles = { if (stylesOpen) stylesToKeyboard() else openStyles() },
                    onPutAway = {
                        if (stylesOpen) stylesOpen = false else keyboard?.hide()
                        focusManager.clearFocus()
                    }
                )
            }
            if (bodyFocused && (stylesOpen || keyboardReturning)) {
                // As tall as the keyboard was (at most half the screen), less what of the keyboard
                // is still showing: uncovered as the keyboard goes down, covered as it comes back.
                val most = with(density) { (LocalConfiguration.current.screenHeightDp.dp * 0.5f).roundToPx() }
                val full = (if (stylesHeight > 0) stylesHeight else with(density) { 260.dp.roundToPx() }).coerceAtMost(most)
                NoteStylesPanel(
                    state = body,
                    modifier = Modifier
                        .clipToBounds()
                        .layout { measurable, constraints ->
                            val shown = (full - keyboardNow()).coerceIn(0, full)
                            val panel = measurable.measure(constraints.copy(minHeight = full, maxHeight = full))
                            layout(panel.width, shown) { panel.place(0, 0) }
                        }
                )
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = {
                Text(
                    if (draft.isNew) "This note won't be kept."
                    else "The note goes back to how it was when you opened it."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onDiscard()
                }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } }
        )
    }

    if (addingTag) {
        TagDialog(
            knownTags = knownTags.filter { k -> draft.tags.none { it.equals(k, ignoreCase = true) } },
            onAdd = { tag ->
                val name = knownTags.firstOrNull { it.equals(tag, ignoreCase = true) } ?: tag
                if (draft.tags.none { it.equals(name, ignoreCase = true) }) draft.tags = draft.tags + name
                addingTag = false
            },
            onDismiss = { addingTag = false }
        )
    }

    if (pickingDate) {
        val initial = remember(draft.date) { parseNoteDate(draft.date) ?: System.currentTimeMillis() }
        val picker = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { draft.date = storedDate(it) }
                    pickingDate = false
                }) { Text("OK", color = accent) }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = picker)
        }
    }
}

// The note's title, as the note page and the notes list show it: gold capitals, here centred under
// the top bar as it's centred in the note page's.
@Composable
private fun TitleField(value: String, onChange: (String) -> Unit, focus: FocusRequester, onNext: () -> Unit) {
    val gold = MaterialTheme.colorScheme.tertiary
    val style = TextStyle(
        fontFamily = WorkSansFontFamily,
        fontSize = 17.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
        color = gold,
        textAlign = TextAlign.Center
    )
    Box(Modifier.fillMaxWidth()) {
        if (value.isEmpty()) Text("TITLE", style = style.copy(color = gold.copy(alpha = 0.5f)), modifier = Modifier.fillMaxWidth())
        BasicTextField(
            value = value,
            // A title is one line: Enter goes on to the text.
            onValueChange = { v ->
                if ('\n' in v) onNext() else onChange(v)
            },
            textStyle = style,
            visualTransformation = Capitals,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { onNext() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus)
        )
    }
}

// Shows what's typed in capitals, a letter for a letter, so the cursor stays where it is.
private val Capitals = VisualTransformation { text ->
    TransformedText(AnnotatedString(buildString { text.text.forEach { append(it.uppercaseChar()) } }), OffsetMapping.Identity)
}

// The note's verses (a tap shows one, × takes it off), + Verse, its date, its tags, + Tag.
@Composable
private fun NoteDetails(
    draft: NoteDraft,
    named: List<NoteReference>,
    onAddVerse: () -> Unit,
    onPreviewReference: (RefRange) -> Unit,
    onPickDate: () -> Unit,
    onAddTag: () -> Unit
) {
    // Many verses fold: the first three, then "N more"; opened, all, then "Show less". Folded each
    // time the note opens (kept while it's open, a turn too).
    val ranges = groupRefs(withNamed(draft.refs, named), ::bibleBookIndex)
    var showAll by rememberSaveable(draft.id) { mutableStateOf(false) }
    val (shown, waiting) = foldedList(ranges, showAll)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.animateContentSize()
    ) {
        // Verses side by side as one passage: "John 15:1–8"; × takes off those added with + Verse.
        // One named in the text has no ×: it goes when it's taken out of the text.
        shown.forEach { range ->
            val added = draft.refs.any { range.covers(it) }
            DetailChip(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                text = range.label,
                onClick = { onPreviewReference(range) },
                removeLabel = if (added) "Remove ${range.label}" else null,
                onRemove = if (added) ({ draft.refs = draft.refs.filterNot { range.covers(it) } }) else null
            )
        }
        when {
            waiting > 0 -> DetailChip(icon = Icons.Default.ExpandMore, text = "$waiting more", onClick = { showAll = true }, quiet = true)
            ranges.size > PASSAGES_SHOWN_FOLDED -> DetailChip(icon = Icons.Default.ExpandLess, text = "Show less", onClick = { showAll = false }, quiet = true)
        }
        DetailChip(icon = Icons.Default.Add, text = "Verse", onClick = onAddVerse, quiet = true)
        DetailChip(
            icon = Icons.Default.Event,
            text = shownDate(draft.date) ?: "Date",
            onClick = onPickDate,
            quiet = draft.date.isBlank()
        )
        draft.tags.forEach { tag ->
            DetailChip(
                icon = Icons.Default.Tag,
                text = tag,
                onClick = null,
                removeLabel = "Remove tag $tag",
                onRemove = { draft.tags = draft.tags.filterNot { it == tag } }
            )
        }
        DetailChip(icon = Icons.Default.Add, text = "Tag", onClick = onAddTag, quiet = true)
    }
}

@Composable
private fun DetailChip(
    icon: ImageVector,
    text: String,
    onClick: (() -> Unit)?,
    quiet: Boolean = false,
    removeLabel: String? = null,
    onRemove: (() -> Unit)? = null
) {
    val accent = MaterialTheme.colorScheme.tertiary
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .background(if (quiet) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(start = 10.dp, end = if (onRemove != null) 2.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text,
            fontFamily = WorkSansFontFamily,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (quiet) accent else MaterialTheme.colorScheme.onSurface
        )
        if (onRemove != null) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = removeLabel, onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Close, contentDescription = removeLabel, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            }
        }
    }
}

// A tag typed, or one already used picked.
@Composable
private fun TagDialog(knownTags: List<String>, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    val matches = remember(typed, knownTags) {
        val q = typed.trim()
        (if (q.isEmpty()) knownTags else knownTags.filter { it.contains(q, ignoreCase = true) }).take(8)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a tag") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.replace("\n", "") },
                    singleLine = true,
                    placeholder = { Text("Prayer, Faith…") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (typed.isNotBlank()) onAdd(typed.trim()) })
                )
                if (matches.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        matches.forEach { tag -> AssistChip(onClick = { onAdd(tag) }, label = { Text(tag) }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(typed.trim()) }, enabled = typed.isNotBlank()) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// A note's date is kept as "2026-10-22", and shown as "22 Oct 2026".
private fun parseNoteDate(stored: String): Long? = runCatching {
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(stored)?.time
}.getOrNull()

private fun shownDate(stored: String): String? = parseNoteDate(stored)?.let {
    SimpleDateFormat("d MMM yyyy", Locale.getDefault()).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(it))
}

private fun storedDate(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))
