package com.example.mybible.data

import android.content.Context
import com.example.mybible.data.local.NoteEntity
import com.example.mybible.data.local.StudiedVerseEntity
import com.example.mybible.data.local.UserDatabase
import com.example.mybible.model.PrintedTogether
import com.example.mybible.model.PrintedTogetherData
import com.example.mybible.model.*
import com.example.mybible.ui.components.BIBLE_BOOKS
import com.example.mybible.ui.components.BOOK_CHAPTER_COUNTS
import com.example.mybible.search.BibleIndex
import com.example.mybible.search.IndexedVerse
import com.example.mybible.search.SearchLexicon
import com.example.mybible.search.PersonSearch
import com.example.mybible.search.SmartSearch
import com.example.mybible.search.TopicBook
import com.example.mybible.search.TeluguSearch
import com.example.mybible.search.TopicSearch
import com.example.mybible.search.hasLatinLetter
import com.example.mybible.search.hasOriginalLetter
import com.example.mybible.search.hasTeluguLetter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Empirical WebView-boost compensation for the default text sizes — see
// the comment above getSavedFontSize()/etc. Capacitor's declared defaults
// are 19 / 16 / 15 (px); these are a first +15%-ish guess, easy to retune
// as one place instead of hunting through the getters.
private const val DEFAULT_FONT_SIZE = 22        // Capacitor: 19px
private const val DEFAULT_TELUGU_FONT_SIZE = 18 // Capacitor: 16px
private const val DEFAULT_GREEK_FONT_SIZE = 17  // Capacitor: 15px

// Capacitor's fixed line-height (1.85) for both English and Telugu text —
// now the *default* for each independently-adjustable slider rather than a
// hardcoded constant, so existing reading views don't shift until the user
// actually moves a slider.
private const val DEFAULT_LINE_HEIGHT_RATIO = 1.85f

// Archaic KJV verb contractions that don't follow any regular suffix
// pattern (see BibleRepository.lookupWebsterStem) — common enough in the
// text to special-case directly against their modern base form(s), tried
// in order. Not exhaustive, just the handful frequent enough to be worth
// it: "saith"/"doth"/"hath" etc. appear throughout narrative KJV prose.
private val IRREGULAR_ARCHAIC_FORMS: Map<String, List<String>> = mapOf(
    "saith" to listOf("say"),
    "sayest" to listOf("say"),
    "hath" to listOf("have"),
    "hast" to listOf("have"),
    "doth" to listOf("do"),
    "doest" to listOf("do"),
    "dost" to listOf("do"),
    "art" to listOf("are", "be"),
    "wilt" to listOf("will"),
    "shalt" to listOf("shall"),
    "wast" to listOf("was", "be"),
    "wert" to listOf("were", "be")
)

/** Outcome of [BibleRepository.getLexiconEntry] — see that function's doc. */
sealed class LexiconLookupResult {
    data class Found(val entry: LexiconEntry) : LexiconLookupResult()
    object NoStrongsNumber : LexiconLookupResult()
    object NotFound : LexiconLookupResult()
}

/**
 * One for the whole app ([getInstance]): it holds the highlights, tags and saved words as they are now, so the
 * daily backup's worker with one of its own wrote over what was changed in the app meanwhile, and the other way round.
 */
class BibleRepository private constructor(private val context: Context) {


    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private val bible = BibleData(context)

    // The verses marked studied, a row each, in the reader's own database (see UserDatabase).
    private val studiedDao = UserDatabase.getInstance(context).studiedVerseDao()

    // The notes, a row each, in the same database (see NoteEntity), kept in compact JSON.
    private val noteDao = UserDatabase.getInstance(context).noteDao()
    private val noteJson = Json { ignoreUnknownKeys = true }

    // Preferences and Persistence
    private val prefs = context.getSharedPreferences("my_bible_prefs", Context.MODE_PRIVATE)

    fun getSavedTheme(): ThemeMode {
        val themeStr = prefs.getString("theme_mode", ThemeMode.CLASSIC_DARK.name) ?: ThemeMode.CLASSIC_DARK.name
        return try { ThemeMode.valueOf(themeStr) } catch (e: Exception) { ThemeMode.CLASSIC_DARK }
    }

    fun saveTheme(theme: ThemeMode) {
        prefs.edit().putString("theme_mode", theme.name).apply()
    }

    // English reading font — was previously never persisted at all, so it
    // silently reset to "Serif" on every app restart regardless of what was
    // picked in Settings. Default is "georgia" to match Capacitor's
    // DEFAULT_FONT = 'georgia' (see ui/theme/AppFonts.kt for what "georgia"
    // actually resolves to on Android).
    fun getSavedEnglishFont(): String = prefs.getString("english_font", "georgia") ?: "georgia"

    fun saveEnglishFont(fontId: String) {
        prefs.edit().putString("english_font", fontId).apply()
    }

    // Per-language text sizes — same three independent sliders as the
    // Capacitor app (--reading-size / --telugu-size / --greek-size), same
    // min/max ranges (unchanged, so existing user customization still
    // works the same way), instead of Telugu being derived from the
    // English size and Greek being a fixed, non-adjustable value.
    //
    // DEFAULTS ONLY (this doesn't touch anyone who's already picked a size —
    // prefs.getInt only falls back to these when nothing's saved yet):
    // Capacitor's declared 19/16/15px render visibly larger on Android than
    // the same sp values in Compose, mainly because Android WebView applies
    // its own font-boosting heuristic on top of the declared CSS px (see
    // chat). There's no exact formula for that boost, so this is a first
    // empirical pass (~+15%) to get the *default* look closer — tune the
    // three EMPIRICAL_*_BUMP constants below based on side-by-side feedback
    // rather than re-deriving them.
    fun getSavedFontSize(): Int = prefs.getInt("font_size", DEFAULT_FONT_SIZE).coerceIn(15, 26)
    fun saveFontSize(size: Int) = prefs.edit().putInt("font_size", size.coerceIn(15, 26)).apply()

    fun getSavedTeluguFontSize(): Int = prefs.getInt("telugu_font_size", DEFAULT_TELUGU_FONT_SIZE).coerceIn(12, 24)
    fun saveTeluguFontSize(size: Int) = prefs.edit().putInt("telugu_font_size", size.coerceIn(12, 24)).apply()

    /** "Verses printed together" (backlog 56): a group's English verses, then its Telugu once. On by default. */
    fun getTeluguTogether(): Boolean = prefs.getBoolean("telugu_together", true)
    fun saveTeluguTogether(on: Boolean) = prefs.edit().putBoolean("telugu_together", on).apply()

    // The verses the Telugu Bible prints together, by book and chapter (assets/telugu_together.json).
    private val printedTogetherData: Map<String, Map<Int, List<PrintedTogether>>> by lazy {
        try {
            PrintedTogetherData.parse(context.assets.open("telugu_together.json").bufferedReader().use { it.readText() })
        } catch (e: Exception) {
            e.printStackTrace()
            emptyMap()
        }
    }

    /** Reads them ahead of the first time the Telugu's shown, which would wait for it. */
    suspend fun readPrintedTogether() {
        withContext(Dispatchers.IO) { printedTogetherData.size }
    }

    /** The verses of [book] [chapter] the Telugu Bible prints together, in order. */
    fun printedTogether(book: String, chapter: Int): List<PrintedTogether> = printedTogetherData[book]?.get(chapter).orEmpty()

    fun getSavedGreekFontSize(): Int = prefs.getInt("greek_font_size", DEFAULT_GREEK_FONT_SIZE).coerceIn(11, 22)
    fun saveGreekFontSize(size: Int) = prefs.edit().putInt("greek_font_size", size.coerceIn(11, 22)).apply()

    // Hebrew gets its own independent size slider too, same range/default as
    // Greek — both are the "interlinear word chip" text, just for the other
    // testament, so there's no reason for them to behave differently.
    fun getSavedHebrewFontSize(): Int = prefs.getInt("hebrew_font_size", DEFAULT_GREEK_FONT_SIZE).coerceIn(11, 22)
    fun saveHebrewFontSize(size: Int) = prefs.edit().putInt("hebrew_font_size", size.coerceIn(11, 22)).apply()

    // Line spacing (line-height multiplier of font size) — independently
    // adjustable for English and Telugu, unlike Capacitor where this was
    // fixed at 1.85 for both. Defaults match that fixed value exactly, so
    // nobody's existing reading view changes until they touch the new
    // sliders themselves.
    fun getSavedEnglishLineHeight(): Float =
        prefs.getFloat("english_line_height", DEFAULT_LINE_HEIGHT_RATIO).coerceIn(1.2f, 2.6f)
    fun saveEnglishLineHeight(ratio: Float) =
        prefs.edit().putFloat("english_line_height", ratio.coerceIn(1.2f, 2.6f)).apply()

    fun getSavedTeluguLineHeight(): Float =
        prefs.getFloat("telugu_line_height", DEFAULT_LINE_HEIGHT_RATIO).coerceIn(1.2f, 2.6f)
    fun saveTeluguLineHeight(ratio: Float) =
        prefs.edit().putFloat("telugu_line_height", ratio.coerceIn(1.2f, 2.6f)).apply()

    // Padding between verse blocks (Capacitor's "--verse-spacing"). Line-height
    // itself is fixed at 1.85, matching Capacitor, and isn't user-adjustable.
    fun getSavedVerseSpacing(): Int = prefs.getInt("verse_spacing", 14).coerceIn(6, 28)
    fun saveVerseSpacing(spacing: Int) = prefs.edit().putInt("verse_spacing", spacing.coerceIn(6, 28)).apply()

    fun getRedLetterEnabled(): Boolean {
        return prefs.getBoolean("red_letter_enabled", true)
    }

    fun setRedLetterEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("red_letter_enabled", enabled).apply()
    }

    // Highlighted Verses' order: newest first (the default) or Bible order.
    fun getHighlightsNewestFirst(): Boolean = prefs.getBoolean("highlights_newest_first", true)
    fun setHighlightsNewestFirst(newestFirst: Boolean) =
        prefs.edit().putBoolean("highlights_newest_first", newestFirst).apply()

    fun getLastPosition(): Pair<String, Int> {
        val book = prefs.getString("last_book", "Genesis") ?: "Genesis"
        val chapter = prefs.getInt("last_chapter", 1)
        return Pair(book, chapter)
    }

    fun saveLastPosition(book: String, chapter: Int) {
        prefs.edit().putString("last_book", book).putInt("last_chapter", chapter).apply()
        // Widget refresh: MainViewModel.loadChapter() (the only caller of
        // this function) explicitly calls ContinueReadingWidget().updateAll()
        // right after this, so the "Continue reading" widget row updates
        // immediately rather than waiting on its own periodic cycle. Not
        // done here because updateAll() is a suspend call and this
        // function isn't — the caller owns the coroutine scope.
    }

    // Exact verse-level resume position — separate from saveLastPosition
    // above (called on every chapter navigation) because it's written far
    // more often, on a debounce, as the user scrolls (see
    // MainViewModel.reportLiveTopVerse), plus once more, durably, when the
    // app backgrounds (see MainActivity.onStop -> persistCurrentReadingPosition).
    // Always writes book/chapter/verse together in one call so the three
    // stay consistent — reading last_verse back against a *different*
    // last_book/last_chapter (e.g. saved mid-navigation) would resume at
    // the wrong verse in the right chapter.
    fun getLastReadVerse(): Int? {
        val v = prefs.getInt("last_verse", -1)
        return if (v > 0) v else null
    }

    // durable=true (commit(), blocking) is for the one save that has to
    // survive an imminent process kill — Activity.onStop, the last
    // guaranteed moment before Android may kill the process (e.g. swiping
    // the app away in the recent-apps switcher, which can kill it fast
    // enough to beat apply()'s queued background write). onStop is already
    // synchronous, so a brief blocking write there is a non-issue against
    // silently losing it.
    //
    // durable=false (apply(), the default) is for the frequent debounced
    // saves fired while actively scrolling — blocking the main thread on
    // every one of those would be real, avoidable jank, and there's no
    // durability need in the moment: a write lost to a same-session crash
    // just gets superseded by the next debounced save moments later. This
    // path exists so the on-disk position is never more than one debounce
    // window stale, regardless of whether any particular lifecycle
    // callback gets a chance to run before the process is killed — a
    // second, independent safety net alongside the onStop save, not a
    // replacement for it.
    fun saveLastReadPosition(book: String, chapter: Int, verse: Int?, durable: Boolean = false) {
        val editor = prefs.edit().putString("last_book", book).putInt("last_chapter", chapter)
        if (verse != null) editor.putInt("last_verse", verse) else editor.remove("last_verse")
        if (durable) editor.commit() else editor.apply()
    }

    fun isFirstLaunch(): Boolean {
        return prefs.getBoolean("is_first_launch", true)
    }

    fun setFirstLaunchCompleted() {
        prefs.edit().putBoolean("is_first_launch", false).apply()
    }

    init {
        // Left by a study timer the app no longer has.
        if (prefs.contains("total_study_time_ms")) prefs.edit().remove("total_study_time_ms").apply()
    }

    /** Every note, newest first, again each time one is saved or deleted, here or by a sync. */
    val allNotes: Flow<List<NoteItem>> = flow {
        moveLegacyNotes()
        emitAll(noteDao.observeAll().map { rows -> rows.mapNotNull { it.toNoteItem() } })
    }

    private val _tagDefinitionsFlow = MutableStateFlow<List<TagDefinition>>(loadTagDefinitionsFromPrefs())
    val allTagDefinitions: Flow<List<TagDefinition>> = _tagDefinitionsFlow.asStateFlow()

    private fun loadTagDefinitionsFromPrefs(): List<TagDefinition> {
        val str = prefs.getString("tag_definitions_json", null)
        if (str != null) {
            try { return json.decodeFromString<List<TagDefinition>>(str) } catch (_: Exception) { }
        }
        // Existing notes are the source of truth for tags created before the
        // dedicated tag-definition store existed. Promote them automatically.
        return _notesFlowSafeForTags().flatMap { it.tags }.distinctBy { it.lowercase(Locale.US) }
            .map { TagDefinition(it) }
    }

    private fun _notesFlowSafeForTags(): List<NoteItem> {
        val str = prefs.getString("saved_notes_json", null) ?: return emptyList()
        return try { json.decodeFromString<List<NoteItem>>(str).map { it.normalized() } } catch (_: Exception) { emptyList() }
    }

    private fun saveTagDefinitionsToPrefs(list: List<TagDefinition>) {
        _tagDefinitionsFlow.value = list
        prefs.edit().putString("tag_definitions_json", json.encodeToString(list)).apply()
    }

    suspend fun addTag(name: String, description: String = "") {
        val cleaned = name.trim()
        if (cleaned.isBlank()) return
        val current = _tagDefinitionsFlow.value
        if (current.any { it.name.equals(cleaned, ignoreCase = true) }) return
        saveTagDefinitionsToPrefs(current + TagDefinition(cleaned, description.trim()))
        clearTombstones(listOf(tagTombstoneKey(cleaned)))
    }

    // Renames a tag and/or updates its description in one save — used by
    // the Tags screen's edit sheet, which always has both fields open at
    // once. Still propagates a name change into every note's tag list, the
    // same way the old renameTag did; a description-only edit leaves notes
    // untouched since notes never stored the description themselves.
    suspend fun updateTag(oldName: String, newName: String, description: String) {
        val cleaned = newName.trim()
        if (cleaned.isBlank()) return
        val current = _tagDefinitionsFlow.value
        if (current.any { it.name.equals(cleaned, ignoreCase = true) && !it.name.equals(oldName, ignoreCase = true) }) return
        saveTagDefinitionsToPrefs(
            current.map { if (it.name.equals(oldName, true)) it.copy(name = cleaned, description = description.trim()) else it }
        )
        if (!cleaned.equals(oldName, ignoreCase = true)) {
            // The old name is in the last backup: not to come back from it.
            recordTombstone(tagTombstoneKey(oldName))
            clearTombstones(listOf(tagTombstoneKey(cleaned)))
            updateNotes { note ->
                if (note.tags.none { it.equals(oldName, true) }) null
                else note.copy(tags = note.tags.map { if (it.equals(oldName, true)) cleaned else it }.distinct())
            }
        }
    }

    suspend fun deleteTag(name: String) {
        saveTagDefinitionsToPrefs(_tagDefinitionsFlow.value.filterNot { it.name.equals(name, true) })
        recordTombstone(tagTombstoneKey(name))
        updateNotes { note ->
            if (note.tags.none { it.equals(name, true) }) null
            else note.copy(tags = note.tags.filterNot { it.equals(name, true) })
        }
    }

    // ---- Tombstones (deletion tracking for backup/restore merges) ----
    //
    // A plain additive union merge (see importFromBackup) can't tell "never
    // existed on this device" apart from "existed here and was deleted" —
    // both look like "not present." Without a record of the deletion, a
    // stale backup or an out-of-sync device's copy resurrects the item on
    // the next restore. This is a single flat `key -> deletedAt` map
    // covering every backed-up entity type, rather than five separate
    // stores — the merge logic in importFromBackup only ever needs "is
    // this key deleted, and when." Key builders are the private
    // `*TombstoneKey` functions just below.
    private val _tombstonesFlow = MutableStateFlow(loadTombstonesFromPrefs())

    // Tombstones older than this are pruned on every save. They've long
    // since propagated to any device that was going to sync, and dropping
    // them keeps the backup file from growing forever with deletions no
    // restore will ever need to check again.
    private val TOMBSTONE_RETENTION_MS = 90L * 24 * 60 * 60 * 1000 // 90 days

    private fun loadTombstonesFromPrefs(): Map<String, Long> {
        val str = prefs.getString("tombstones_json", null) ?: return emptyMap()
        return try { json.decodeFromString<Map<String, Long>>(str) } catch (_: Exception) { emptyMap() }
    }

    private fun saveTombstonesToPrefs(map: Map<String, Long>) {
        val cutoff = System.currentTimeMillis() - TOMBSTONE_RETENTION_MS
        val pruned = map.filterValues { it >= cutoff }
        _tombstonesFlow.value = pruned
        prefs.edit().putString("tombstones_json", json.encodeToString(pruned)).apply()
    }

    private fun recordTombstone(key: String) = recordTombstones(listOf(key))

    private fun recordTombstones(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val now = System.currentTimeMillis()
        saveTombstonesToPrefs(_tombstonesFlow.value + keys.associateWith { now })
    }

    // Something deleted is back (a verse marked studied again, an undo): no longer deleted, so a
    // restore or another device's backup doesn't skip it.
    private fun clearTombstones(keys: Collection<String>) {
        val current = _tombstonesFlow.value
        if (keys.none { it in current }) return
        saveTombstonesToPrefs(current - keys.toSet())
    }

    private fun noteTombstoneKey(id: Long) = "note:$id"
    private fun completedTombstoneKey(book: String, chapter: Int, verse: Int) = "completed:$book:$chapter:$verse"
    private fun savedWordTombstoneKey(dedupeKey: String) = "savedword:$dedupeKey"

    /** Every verse marked studied, again each time one is marked or unmarked, here or by a sync. */
    val allCompletedVerses: Flow<List<CompletedVerseItem>> = flow {
        moveLegacyCompletedVerses()
        emitAll(studiedDao.observeAll().map { rows -> rows.map { it.toItem() } })
    }

    private val _highlightsFlow = MutableStateFlow<List<HighlightItem>>(loadHighlightsFromPrefs())
    val allHighlights: Flow<List<HighlightItem>> = _highlightsFlow.asStateFlow()

    private val _savedWordsFlow = MutableStateFlow<List<SavedWordItem>>(loadSavedWordsFromPrefs())
    val allSavedWords: Flow<List<SavedWordItem>> = _savedWordsFlow.asStateFlow()

    // Your links between Greek and Hebrew words (see WordLink), and the same by number for Search,
    // which reads them on each search (see SearchLexicon.ownLinks).
    private val _wordLinksFlow = MutableStateFlow<List<WordLink>>(loadWordLinksFromPrefs())
    val allWordLinks: Flow<List<WordLink>> = _wordLinksFlow.asStateFlow()
    @Volatile
    private var wordLinksByNumber: Map<String, List<String>> = _wordLinksFlow.value.byNumber()

    // Fixed set of colors now (see model/HighlightColors.kt) — no add/
    // delete/enable-disable — but a label can still be renamed, so this
    // stays a real flow: the base palette with any saved label overrides
    // applied on top.
    private val _highlightColorLabelOverridesFlow =
        MutableStateFlow<Map<String, String>>(loadHighlightColorLabelOverridesFromPrefs())
    val allHighlightColorDefs: Flow<List<HighlightColorDef>> =
        _highlightColorLabelOverridesFlow.map { overrides -> resolvedHighlightColorDefs(overrides) }

    private fun resolvedHighlightColorDefs(overrides: Map<String, String>): List<HighlightColorDef> =
        HIGHLIGHT_COLOR_DEFS.map { def -> overrides[def.colorHex]?.let { def.copy(label = it) } ?: def }

    // The note with these verses, the first kept in the old one-verse fields too.
    private fun NoteItem.withRefs(refs: List<NoteReference>): NoteItem {
        val primary = refs.firstOrNull()
        return copy(
            refs = refs,
            book = primary?.book ?: "",
            chapter = primary?.chapter ?: 0,
            verse = primary?.verse ?: 0,
            verseText = primary?.verseText ?: ""
        )
    }

    private fun NoteItem.normalized(): NoteItem {
        val normalizedRefs = if (refs.isNotEmpty()) {
            refs
        } else if (book.isNotBlank() && chapter > 0 && verse > 0) {
            listOf(NoteReference(book, chapter, verse, verseText))
        } else {
            emptyList()
        }
        val primary = normalizedRefs.firstOrNull()
        return copy(
            book = primary?.book ?: book,
            chapter = primary?.chapter ?: chapter,
            verse = primary?.verse ?: verse,
            verseText = primary?.verseText ?: verseText,
            refs = normalizedRefs,
            noteDate = noteDate.ifBlank {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(createdAt))
            }
        )
    }

    private fun NoteItem.toNoteEntity() = NoteEntity(id, createdAt, updatedAt, noteJson.encodeToString(this))

    private fun NoteEntity.toNoteItem(): NoteItem? =
        try { noteJson.decodeFromString<NoteItem>(data).normalized() } catch (_: Exception) { null }

    // Notes were once one JSON list in these preferences, rewritten whole on every save. They're
    // moved into the database the first time they're needed, and the list removed; a list that
    // can't be read is left where it is rather than lost.
    private suspend fun moveLegacyNotes() {
        if (!prefs.contains(LEGACY_NOTES_KEY)) return
        notesMutex.withLock {
            val str = prefs.getString(LEGACY_NOTES_KEY, null) ?: return
            val notes = try {
                json.decodeFromString<List<NoteItem>>(str).map { it.normalized() }
            } catch (_: Exception) {
                return
            }
            // Tags were once worked out from the notes when no tag list was kept (see
            // loadTagDefinitionsFromPrefs): kept now, before the notes leave.
            if (!prefs.contains("tag_definitions_json")) saveTagDefinitionsToPrefs(_tagDefinitionsFlow.value)
            withContext(Dispatchers.IO) { noteDao.insertNew(notes.map { it.toNoteEntity() }) }
            prefs.edit().remove(LEGACY_NOTES_KEY).apply()
        }
    }

    // Saves the notes [change] gives a new copy of (null: the note as it is), each its own row.
    private suspend fun updateNotes(change: (NoteItem) -> NoteItem?) {
        moveLegacyNotes()
        notesMutex.withLock {
            withContext(Dispatchers.IO) {
                val changed = noteDao.getAll().mapNotNull { row -> row.toNoteItem()?.let(change) }
                if (changed.isNotEmpty()) noteDao.upsert(changed.map { it.toNoteEntity() })
            }
        }
    }

    // Studied verses were once one JSON list in these preferences, rewritten whole on every mark.
    // They're moved into the database the first time they're needed, and the list removed.
    private suspend fun moveLegacyCompletedVerses() {
        if (!prefs.contains(LEGACY_COMPLETED_KEY)) return
        studiedMutex.withLock {
            val str = prefs.getString(LEGACY_COMPLETED_KEY, null) ?: return
            val items = try { json.decodeFromString<List<CompletedVerseItem>>(str) } catch (_: Exception) { emptyList() }
            withContext(Dispatchers.IO) { studiedDao.insertNew(items.map { it.toEntity() }) }
            prefs.edit().remove(LEGACY_COMPLETED_KEY).apply()
        }
    }

    // One-time wipe when upgrading into the fixed 12-color palette: old
    // highlights may reference colors (custom or the old default set) that
    // no longer exist, and there's no "Manage" flow anymore to reconcile
    // them — so rather than carrying orphaned/unlabeled highlights forward,
    // this discards everything highlighted under the old system once, the
    // first time this version runs.
    private fun loadHighlightsFromPrefs(): List<HighlightItem> {
        if (!prefs.getBoolean("highlight_palette_v2_migrated", false)) {
            prefs.edit()
                .remove("saved_highlights_json")
                .putBoolean("highlight_palette_v2_migrated", true)
                .apply()
            return emptyList()
        }
        val str = prefs.getString("saved_highlights_json", null) ?: return emptyList()
        return try { json.decodeFromString(str) } catch (e: Exception) { emptyList() }
    }

    private fun saveHighlightsToPrefs(list: List<HighlightItem>) {
        _highlightsFlow.value = list
        prefs.edit().putString("saved_highlights_json", json.encodeToString(list)).apply()
    }

    private fun loadSavedWordsFromPrefs(): List<SavedWordItem> {
        val str = prefs.getString("saved_words_json", null) ?: return emptyList()
        return try { json.decodeFromString(str) } catch (e: Exception) { emptyList() }
    }

    private fun saveSavedWordsToPrefs(list: List<SavedWordItem>) {
        _savedWordsFlow.value = list
        prefs.edit().putString("saved_words_json", json.encodeToString(list)).apply()
    }

    private fun loadWordLinksFromPrefs(): List<WordLink> {
        val str = prefs.getString("word_links_json", null) ?: return emptyList()
        return try { json.decodeFromString(str) } catch (e: Exception) { emptyList() }
    }

    private fun saveWordLinksToPrefs(list: List<WordLink>) {
        _wordLinksFlow.value = list
        wordLinksByNumber = list.byNumber()
        prefs.edit().putString("word_links_json", json.encodeToString(list)).apply()
    }

    // Keyed by colorHex (a color's fixed identity — see model/HighlightColors.kt),
    // not by the whole HighlightColorDef, since the hex/swatch itself can't
    // change anymore — only the label.
    private fun loadHighlightColorLabelOverridesFromPrefs(): Map<String, String> {
        val str = prefs.getString("highlight_color_label_overrides_json", null) ?: return emptyMap()
        return try { json.decodeFromString(str) } catch (e: Exception) { emptyMap() }
    }

    private fun saveHighlightColorLabelOverridesToPrefs(map: Map<String, String>) {
        _highlightColorLabelOverridesFlow.value = map
        prefs.edit().putString("highlight_color_label_overrides_json", json.encodeToString(map)).apply()
    }

    suspend fun renameHighlightColor(colorHex: String, newLabel: String) {
        val current = _highlightColorLabelOverridesFlow.value.toMutableMap()
        current[colorHex] = newLabel
        saveHighlightColorLabelOverridesToPrefs(current)
    }

    /** [bookName] [chapter] for the Reader, with its Greek or Hebrew words; empty when there's no such chapter. */
    suspend fun getChapterVerses(bookName: String, chapter: Int, includeTelugu: Boolean = true): List<Verse> =
        withContext(Dispatchers.IO) { bible.chapter(bookName, chapter, includeTelugu) }

    /** How many verses each chapter has, by book: Genesis to [31, 25, 24…]. */
    suspend fun getChapterVerseCounts(): Map<String, List<Int>> = withContext(Dispatchers.IO) { bible.verseCounts }

    /** One verse's words; null when there's no such verse (a highlight can be on one other Bibles have). */
    suspend fun getVerseText(bookName: String, chapter: Int, verse: Int): String? = withContext(Dispatchers.IO) {
        bible.english(bookName, chapter).getOrNull(verse - 1)?.text
    }

    /** Verses [first] to [last] of a chapter, those there are; in Telugu too if [withTelugu]. */
    suspend fun getVerseRange(bookName: String, chapter: Int, first: Int, last: Int, withTelugu: Boolean = false): List<Verse> =
        withContext(Dispatchers.IO) {
            (if (withTelugu) bible.verses(bookName, chapter) else bible.english(bookName, chapter)).filter { it.number in first..last }
        }

    // A verse's cross references, strongest first, and after them the quotations they miss (see
    // unlinkedQuotations): Verse Scroll's Links sheet and Rabbit hole pick from these.
    suspend fun getCrossReferenceRows(bookName: String, chapter: Int, verse: Int): List<CrossReference> =
        withContext(Dispatchers.IO) {
            val rows = bible.links(bookName, chapter, verse)
            rows + unlinkedQuotations(bookName, chapter, verse, rows)
        }

    // The quotations of [book] [chapter]:[verse] (either way round) that none of its cross references [rows]
    // go to, as links of their own, so each quotation is listed from both its verses: with no votes, so they
    // come after the rest (and aren't picked for a rabbit hole by themselves), listed first all the same as
    // the quotations they are.
    private fun unlinkedQuotations(book: String, chapter: Int, verse: Int, rows: List<CrossReference>): List<CrossReference> =
        quotations.unlinked(book, chapter, verse, rows.map { Quotations.Passage(it.toBook, it.toChapter, it.toVerse, it.toVerseEnd) })
            .map { CrossReference(it.book, it.chapter, it.first, it.last) }

    /** Frees what the app kept when it still downloaded the Bible (see BibleData.removeDownloaded). */
    suspend fun removeDownloadedBible() = withContext(Dispatchers.IO) { BibleData.removeDownloaded(context) }

    // Persistence mutation actions

    /** Marks the verse studied, or unmarks it if it was: then it's returned, with when it was marked. */
    suspend fun toggleCompletedVerse(book: String, chapter: Int, verse: Int): CompletedVerseItem? {
        moveLegacyCompletedVerses()
        return studiedMutex.withLock {
            val existing = withContext(Dispatchers.IO) { studiedDao.find(book, chapter, verse) }
            if (existing != null) {
                withContext(Dispatchers.IO) { studiedDao.delete(book, chapter, verse) }
                recordTombstone(completedTombstoneKey(book, chapter, verse))
                existing.toItem()
            } else {
                withContext(Dispatchers.IO) { studiedDao.upsert(listOf(StudiedVerseEntity(book, chapter, verse, System.currentTimeMillis()))) }
                clearTombstones(listOf(completedTombstoneKey(book, chapter, verse)))
                null
            }
        }
    }

    /** Marks the chapter's [verses] studied: those that weren't, which are returned. */
    suspend fun markCompletedVerses(book: String, chapter: Int, verses: List<Int>): List<CompletedVerseItem> {
        moveLegacyCompletedVerses()
        return studiedMutex.withLock {
            val now = System.currentTimeMillis()
            val rows = verses.map { StudiedVerseEntity(book, chapter, it, now) }
            val ids = withContext(Dispatchers.IO) { studiedDao.insertNew(rows) }
            val added = rows.filterIndexed { i, _ -> ids.getOrElse(i) { -1L } != -1L }.map { it.toItem() }
            clearTombstones(added.map { completedTombstoneKey(it.book, it.chapter, it.verse) })
            added
        }
    }

    /** Unmarks [items]: those that were studied, returned with when they were marked. */
    suspend fun unmarkCompletedVerses(items: List<CompletedVerseItem>): List<CompletedVerseItem> {
        moveLegacyCompletedVerses()
        return studiedMutex.withLock {
            val removed = withContext(Dispatchers.IO) {
                val found = items.mapNotNull { studiedDao.find(it.book, it.chapter, it.verse) }
                studiedDao.deleteEach(found)
                found
            }
            recordTombstones(removed.map { completedTombstoneKey(it.book, it.chapter, it.verse) })
            removed.map { it.toItem() }
        }
    }

    /** Unmarks every studied verse of the chapter: they're returned, with when they were marked. */
    suspend fun unmarkCompletedChapter(book: String, chapter: Int): List<CompletedVerseItem> {
        moveLegacyCompletedVerses()
        val studied = withContext(Dispatchers.IO) { studiedDao.inChapter(book, chapter) }
        return unmarkCompletedVerses(studied.map { it.toItem() })
    }

    /** Unmarks every studied verse, to start over: they're returned, with when they were marked. */
    suspend fun clearAllCompletedVerses(): List<CompletedVerseItem> {
        moveLegacyCompletedVerses()
        return studiedMutex.withLock {
            val all = withContext(Dispatchers.IO) {
                studiedDao.getAll().also { studiedDao.deleteAll() }
            }
            // So a backup in the cloud doesn't bring them back on the next sync.
            recordTombstones(all.map { completedTombstoneKey(it.book, it.chapter, it.verse) })
            all.map { it.toItem() }
        }
    }

    /** Marks [items] studied again as they were, with their own times: an undo. */
    suspend fun restoreCompletedVerses(items: List<CompletedVerseItem>) {
        if (items.isEmpty()) return
        moveLegacyCompletedVerses()
        studiedMutex.withLock {
            withContext(Dispatchers.IO) { studiedDao.upsert(items.map { it.toEntity() }) }
            clearTombstones(items.map { completedTombstoneKey(it.book, it.chapter, it.verse) })
        }
    }

    // A verse can be highlighted in up to MAX_VERSE_COLORS colors, each its own HighlightItem (see
    // data/Highlights.kt for the rules).

    /**
     * Adds a color to the verse's highlight (after its others; not when it already has the most it can
     * take), or, given [noteId], links that color's quick note.
     */
    suspend fun addHighlightColor(book: String, chapter: Int, verse: Int, colorHex: String, noteId: Long? = null) {
        saveHighlightsToPrefs(_highlightsFlow.value.withColor(book, chapter, verse, colorHex, noteId))
    }

    /** A color on the verse's highlight taken off, or put on (when there's room for it). */
    suspend fun toggleHighlightColor(book: String, chapter: Int, verse: Int, colorHex: String) {
        val on = _highlightsFlow.value.onVerse(book, chapter, verse).any { it.colorHex.equals(colorHex, ignoreCase = true) }
        if (on) removeHighlightColor(book, chapter, verse, colorHex) else addHighlightColor(book, chapter, verse, colorHex)
    }

    /** Takes one color off the verse's highlight. */
    suspend fun removeHighlightColor(book: String, chapter: Int, verse: Int, colorHex: String) {
        saveHighlightsToPrefs(_highlightsFlow.value.withoutColor(book, chapter, verse, colorHex))
        recordTombstone(highlightColorTombstoneKey(book, chapter, verse, colorHex))
    }

    /** Takes every color off the verse. */
    suspend fun removeHighlight(book: String, chapter: Int, verse: Int) {
        saveHighlightsToPrefs(_highlightsFlow.value.withoutVerse(book, chapter, verse))
        recordTombstone(highlightTombstoneKey(book, chapter, verse))
    }

    /** Highlights taken off put back (an undo), quick notes included — dated now, so a sync keeps them. */
    suspend fun restoreHighlights(items: List<HighlightItem>) {
        val now = System.currentTimeMillis()
        saveHighlightsToPrefs(items.fold(_highlightsFlow.value) { list, item -> list.withItem(item.copy(updatedAt = now)) })
    }

    // Bookmark toggle for the Save button on a Greek/Hebrew/English word
    // lookup — same "tap again to undo" shape as setHighlight/removeHighlight
    // above. Adding when already saved is a no-op rather than a duplicate
    // entry, keyed by SavedWordItem.dedupeKey (see its doc).
    suspend fun toggleSavedWord(item: SavedWordItem) {
        val current = _savedWordsFlow.value.toMutableList()
        val key = item.dedupeKey()
        if (current.any { it.dedupeKey() == key }) {
            current.removeAll { it.dedupeKey() == key }
            recordTombstone(savedWordTombstoneKey(key))
        } else {
            current.add(0, item.copy(id = System.currentTimeMillis()))
            clearTombstones(listOf(savedWordTombstoneKey(key)))
        }
        saveSavedWordsToPrefs(current)
    }

    suspend fun deleteSavedWord(id: Long) {
        val current = _savedWordsFlow.value.toMutableList()
        current.find { it.id == id }?.let { recordTombstone(savedWordTombstoneKey(it.dedupeKey())) }
        current.removeAll { it.id == id }
        saveSavedWordsToPrefs(current)
    }

    /** Links the Greek word numbered [greek] (G26, G0026) to the Hebrew one numbered [hebrew]. */
    suspend fun addWordLink(greek: String, hebrew: String) {
        val g = linkNumber(greek)?.takeIf { it.startsWith("G") } ?: return
        val h = linkNumber(hebrew)?.takeIf { it.startsWith("H") } ?: return
        saveWordLinksToPrefs(_wordLinksFlow.value.withLink(g, h))
        // Linked again after being removed: a restore or another phone's backup doesn't remove it.
        clearTombstones(listOf(wordLinkTombstoneKey(g, h)))
    }

    suspend fun removeWordLink(greek: String, hebrew: String) {
        val g = linkNumber(greek) ?: return
        val h = linkNumber(hebrew) ?: return
        saveWordLinksToPrefs(_wordLinksFlow.value.withoutLink(g, h))
        recordTombstone(wordLinkTombstoneKey(g, h))
    }

    suspend fun saveNote(
        id: Long,
        title: String,
        text: String,
        noteDate: String,
        refs: List<NoteReference>,
        tags: List<String>,
        richText: String = ""
    ): Long {
        moveLegacyNotes()
        val now = System.currentTimeMillis()
        val noteId = if (id > 0) id else now
        val normalizedRefs = notesVerses(refs, title, text)
        val primary = normalizedRefs.firstOrNull()
        notesMutex.withLock {
            val existing = withContext(Dispatchers.IO) { noteDao.find(noteId) }?.toNoteItem()

            val newNote = NoteItem(
                id = noteId,
                title = title.trim(),
                text = text,
                noteDate = noteDate.ifBlank { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now)) },
                refs = normalizedRefs,
                // Keep the old fields synchronized for old callers/backups and
                // for compatibility with data written by previous builds.
                book = primary?.book ?: "",
                chapter = primary?.chapter ?: 0,
                verse = primary?.verse ?: 0,
                verseText = primary?.verseText ?: "",
                tags = tags.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
                richText = richText,
                pinned = existing?.pinned ?: false,
                special = existing?.special ?: false
            )
            withContext(Dispatchers.IO) { noteDao.upsert(listOf(newNote.toNoteEntity())) }
        }
        // Saved again after a delete (its undo): no longer deleted.
        clearTombstones(listOf(noteTombstoneKey(noteId)))
        val known = _tagDefinitionsFlow.value.toMutableList()
        tags.map { it.trim() }.filter { it.isNotBlank() }.forEach { tag ->
            if (known.none { it.name.equals(tag, true) }) known.add(TagDefinition(tag))
        }
        saveTagDefinitionsToPrefs(known)
        clearTombstones(tags.map { tagTombstoneKey(it.trim()) })
        return noteId
    }

    // Compatibility overload for existing UI/callers while the richer note
    // editor is rolled out.
    /** Pins the note to the top of the notes list, or unpins it; not an edit, so it keeps its edited time. */
    suspend fun setNotePinned(id: Long, pinned: Boolean) {
        moveLegacyNotes()
        notesMutex.withLock {
            withContext(Dispatchers.IO) {
                val note = noteDao.find(id)?.toNoteItem() ?: return@withContext
                if (note.pinned != pinned) noteDao.upsert(listOf(note.copy(pinned = pinned).toNoteEntity()))
            }
        }
    }

    /** Marks the note special (purple in the notes list), or not; not an edit, so it keeps its edited time. */
    suspend fun setNoteSpecial(id: Long, special: Boolean) {
        moveLegacyNotes()
        notesMutex.withLock {
            withContext(Dispatchers.IO) {
                val note = noteDao.find(id)?.toNoteItem() ?: return@withContext
                if (note.special != special) noteDao.upsert(listOf(note.copy(special = special).toNoteEntity()))
            }
        }
    }

    fun getNotesSort(): String = prefs.getString("notes_sort", "") ?: ""
    fun saveNotesSort(sort: String) = prefs.edit().putString("notes_sort", sort).apply()

    /** Deletes the note, and gives it back as it was, for an undo ([restoreNote]). */
    suspend fun deleteNote(id: Long): NoteItem? {
        moveLegacyNotes()
        val removed = notesMutex.withLock {
            withContext(Dispatchers.IO) { noteDao.find(id)?.also { noteDao.delete(id) } }
        }
        recordTombstone(noteTombstoneKey(id))
        return removed?.toNoteItem()
    }

    /** A deleted note back as it was (an undo): no longer deleted, so a restore or a sync keeps it. */
    suspend fun restoreNote(note: NoteItem) {
        notesMutex.withLock { withContext(Dispatchers.IO) { noteDao.upsert(listOf(note.toNoteEntity())) } }
        clearTombstones(listOf(noteTombstoneKey(note.id)))
    }

    suspend fun resolveNoteReference(ref: NoteReference): NoteReference {
        val text = getVerseText(ref.book, ref.chapter, ref.verse) ?: ""
        return ref.copy(verseText = if (ref.verseText.isBlank()) text else ref.verseText)
    }

    // A note's verses (backlog 49): those added with + Verse in [refs], then those named in its
    // title or text, each with its words (kept from [refs] when it was there already).
    private suspend fun notesVerses(refs: List<NoteReference>, title: String, text: String): List<NoteReference> {
        val added = refs.filterNot { it.named }.distinctBy { Triple(it.book, it.chapter, it.verse) }
        val known = refs.associate { Triple(it.book, it.chapter, it.verse) to it.verseText }
        val named = namedRefs(title, text, chapterSizes(bible.verseCounts)).map { r ->
            known[Triple(r.book, r.chapter, r.verse)]?.takeIf { it.isNotBlank() }?.let { r.copy(verseText = it) } ?: r
        }
        return withNamed(added, withVerseText(named))
    }

    // Words for the verses without them, read a chapter at a time.
    private suspend fun withVerseText(refs: List<NoteReference>): List<NoteReference> {
        val wanted = refs.filter { it.verseText.isBlank() && it.verse > 0 }
        if (wanted.isEmpty()) return refs
        val words = HashMap<Triple<String, Int, Int>, String>()
        withContext(Dispatchers.IO) {
            wanted.map { it.book to it.chapter }.distinct().forEach { at ->
                bible.english(at.first, at.second).forEach { words[Triple(it.book, it.chapter, it.number)] = it.text }
            }
        }
        return refs.map { r -> if (r.verseText.isBlank()) words[Triple(r.book, r.chapter, r.verse)]?.let { r.copy(verseText = it) } ?: r else r }
    }

    /**
     * The verses named in each note's title or text (backlog 49), for notes saved before they
     * counted or brought in by a restore: added to the note, which keeps its edited time.
     */
    suspend fun addNamedVerses() {
        moveLegacyNotes()
        notesMutex.withLock {
            withContext(Dispatchers.IO) {
                val changed = noteDao.getAll().mapNotNull { it.toNoteItem() }.mapNotNull { note ->
                    val refs = notesVerses(note.refs, note.title, note.text)
                    if (refs == note.refs) null else note.withRefs(refs)
                }
                if (changed.isNotEmpty()) noteDao.upsert(changed.map { it.toNoteEntity() })
            }
        }
    }


    // ---- Search ----
    //
    // English searches run on SmartSearch (com.example.mybible.search): an in-memory index of
    // every verse with Search's bundled word data, built once per app run, when Search first
    // opens. So do searches for a Greek or Hebrew word (ἀγάπη, G26). A typed reference ("john 3",
    // "1 john 3:16") opens that chapter or verse instead, and a search typed in Telugu looks
    // through the Telugu text (TeluguSearch).

    // Verse search, Nave's topics and a person's own words, sharing the index and word data.
    private class SearchEngine(val verses: SmartSearch, val topics: TopicSearch, val people: PersonSearch)

    private val searchEngineMutex = Mutex()
    @Volatile
    private var searchEngineCache: SearchEngine? = null

    /** Builds Search's index ahead of the first search: called as Search opens. */
    suspend fun prepareSearch() {
        withContext(Dispatchers.Default) { searchEngine() }
    }

    private suspend fun searchEngine(): SearchEngine = searchEngineMutex.withLock {
        searchEngineCache?.let { return@withLock it }
        val open = { name: String -> context.assets.open("search/$name") }
        coroutineScope {
            // The word data and the topics are read while the verses are read and indexed.
            val lexicon = async(Dispatchers.Default) {
                SearchLexicon.load(open).apply { ownLinks = { number -> wordLinksByNumber[number].orEmpty() } }
            }
            val topics = async(Dispatchers.Default) { TopicBook.load(open) }
            val bookIndex = BIBLE_BOOKS.withIndex().associate { (i, book) -> book to i }
            val index = BibleIndex(bible.everyVerse().map {
                IndexedVerse(it.book, bookIndex.getValue(it.book), it.chapter, it.number, it.text, it.isRedLetter)
            })
            val smart = SmartSearch(index, lexicon.await())
            SearchEngine(smart, TopicSearch(topics.await(), lexicon.await(), index), PersonSearch(index, lexicon.await(), smart))
        }.also { searchEngineCache = it }
    }

    // disabledSources: the ids of the chips switched off on the Search page (see SearchSource).
    suspend fun searchBible(
        query: String,
        caseSensitive: Boolean = false,
        disabledSources: Set<String> = emptySet()
    ): SearchOutcome = withContext(Dispatchers.Default) {
        val q = query.trim()
        if (q.length < 2) return@withContext SearchOutcome()

        parseReference(q)?.let { ref ->
            val chapterVerses = getChapterVerses(ref.book, ref.chapter, includeTelugu = true)
            val verses = if (ref.verse != null) chapterVerses.filter { it.number == ref.verse } else chapterVerses
            return@withContext SearchOutcome(hits = verses.map { SearchHit(it, it.text) }, exactCount = verses.size)
        }

        if (hasTeluguLetter(q)) return@withContext teluguSearch(q, disabledSources)
        if (!hasLatinLetter(q) && !hasOriginalLetter(q)) return@withContext SearchOutcome()
        val engine = searchEngine()
        val outcome = engine.verses.search(q, caseSensitive, disabledSources)
        // Topics and a person's own words go by meaning, not spelling: none for a case-sensitive
        // search, nor for a Greek or Hebrew word.
        if (caseSensitive || outcome.originalWords.isNotEmpty()) outcome
        else engine.people.search(q, outcome, disabledSources).copy(topics = engine.topics.find(q))
    }

    /**
     * What the Greek and Hebrew word pages' "Find every verse with this word" finds for the word's
     * Strong's number: its verses, and the other Testament's with it (see OriginalSearch.preview).
     * Null when the word has no verses.
     */
    suspend fun wordSearchPreview(strongs: String?): WordSearchPreview? = withContext(Dispatchers.Default) {
        if (strongs.isNullOrBlank()) null else searchEngine().verses.preview(strongs)
    }

    /**
     * How the Greek or Hebrew word with Strong's number [strongs] is used, for its page: its
     * meaning in [verse] among its others, the King James words for it and the books it's in
     * most (see OriginalSearch.study).
     */
    suspend fun wordStudy(strongs: String?, verse: Verse?): WordStudy? = withContext(Dispatchers.Default) {
        if (strongs.isNullOrBlank()) return@withContext null
        val ref = verse?.let { v -> BIBLE_BOOKS.indexOf(v.book).takeIf { it >= 0 }?.let { BibleIndex.packRef(it, v.chapter, v.number) } }
        searchEngine().verses.study(strongs, ref)
    }

    /**
     * The Greek words, or Hebrew and Aramaic ones when [hebrew], that [query] names, for linking one
     * to the open word page's word (see OriginalSearch.wordsNamed).
     */
    suspend fun wordsToLink(query: String, hebrew: Boolean): List<OriginalWordCard> = withContext(Dispatchers.Default) {
        searchEngine().verses.wordsNamed(query, hebrew)
    }

    /** A Nave's topic's page, for Search: its headings and verses, or only [lines] of it (see TopicSearch.page). */
    suspend fun topicPage(id: Int, lines: List<Int> = emptyList(), label: String? = null): TopicPage? = withContext(Dispatchers.Default) {
        searchEngine().topics.page(id, lines, label)
    }

    // A search typed in Telugu (see TeluguSearch): the verses with its longest word anywhere,
    // then those with every word where TeluguSearch looks for it. One naming a person and a
    // subject (పౌలు ప్రార్థన) also has the subject in the person's own words (see PersonSearch).
    private suspend fun teluguSearch(q: String, disabledSources: Set<String>): SearchOutcome {
        val words = TeluguSearch.wordsOf(q)
        if (words.isEmpty()) return SearchOutcome()
        val together = getTeluguTogether()
        val outcome = teluguSearchFound(q, words, disabledSources) { letters ->
            withContext(Dispatchers.IO) { bible.teluguWith(letters) }.let { if (together) printedTogetherVerses(it) else it }
        }
        return if (together) withPrintedTogether(outcome) else outcome
    }

    // Verses the Telugu Bible prints together (backlog 56), searched as one: each group one verse,
    // numbered by its first, its English and its Telugu whole.
    private suspend fun printedTogetherVerses(verses: List<Verse>): List<Verse> {
        val seen = HashSet<Triple<String, Int, Int>>()
        return verses.mapNotNull { v ->
            val group = printedTogether(v.book, v.chapter).firstOrNull { v.number in it } ?: return@mapNotNull v
            if (!seen.add(Triple(v.book, v.chapter, group.first))) return@mapNotNull null
            val english = getVerseRange(v.book, v.chapter, group.first, group.last).joinToString(" ") { it.text }
            v.copy(number = group.first, text = english.ifEmpty { v.text }, teluguText = group.telugu)
        }
    }

    // A search's verses that are groups printed together: found as one, "Genesis 1:17–18".
    private fun withPrintedTogether(outcome: SearchOutcome): SearchOutcome = outcome.copy(
        hits = outcome.hits.map { hit ->
            val group = printedTogether(hit.verse.book, hit.verse.chapter).firstOrNull { it.first == hit.verse.number }
            if (group != null && hit.verse.teluguText == group.telugu) hit.copy(throughVerse = group.last) else hit
        }
    )

    private suspend fun teluguSearchFound(
        q: String,
        words: List<String>,
        disabledSources: Set<String>,
        versesWith: suspend (List<String>) -> List<Verse>
    ): SearchOutcome {
        val outcome = TeluguSearch.search(q, versesWith(listOf(TeluguSearch.longest(words))), disabledSources)
        val (person, subject) = PersonSearch.teluguPerson(words) ?: return outcome
        val readings = subject.map(PersonSearch::teluguReading)
        // Candidates: the verses with any reading of the subject's longest word.
        val candidates = versesWith(readings.maxBy { r -> r.maxOf { it.length } })
        val hits = PersonSearch.teluguHits(person, readings, candidates)
        return PersonSearch.merge(outcome, person, hits, PersonSearch.teluguNote(person, readings))
    }

    private data class ParsedReference(val book: String, val chapter: Int, val verse: Int?)

    // Matches a trailing " <chapter>" or " <chapter>:<verse>" and treats
    // everything before it as the book name, e.g. "1 john 3:16" ->
    // book="1 john", chapter=3, verse=16.
    private val referencePattern = Regex("""^\s*(.+?)\s+(\d{1,3})(?::(\d{1,3}))?\s*$""")

    private fun parseReference(query: String): ParsedReference? {
        val match = referencePattern.find(query) ?: return null
        val bookPart = match.groupValues[1]
        val chapter = match.groupValues[2].toIntOrNull() ?: return null
        val verse = match.groupValues[3].toIntOrNull()
        val book = matchBookName(bookPart) ?: return null
        val maxChapters = BOOK_CHAPTER_COUNTS[book] ?: return null
        if (chapter < 1 || chapter > maxChapters) return null
        return ParsedReference(book, chapter, verse)
    }

    // Case-insensitive book-name matching that tolerates missing/extra
    // spaces around a leading number ("1john" / "1 john" / "1  john" all
    // resolve to "1 John"), plus an unambiguous prefix match ("gen" ->
    // "Genesis") so partial typing still resolves as long as it's unique.
    private fun matchBookName(input: String): String? {
        val norm = input.trim().lowercase().replace(Regex("\\s+"), " ")
        if (norm.isEmpty()) return null
        val normCollapsed = norm.replace(" ", "")

        BIBLE_BOOKS.firstOrNull { it.lowercase() == norm }?.let { return it }
        BIBLE_BOOKS.firstOrNull { it.lowercase().replace(" ", "") == normCollapsed }?.let { return it }

        val prefixMatches = BIBLE_BOOKS.filter { it.lowercase().replace(" ", "").startsWith(normCollapsed) }
        if (prefixMatches.size == 1) return prefixMatches.first()

        return null
    }

    // English dictionary lookup: Noah Webster's 1828 dictionary, which still has the King James' old words.
    suspend fun lookupEnglishWord(rawWord: String): EnglishDictionaryEntry? = withContext(Dispatchers.IO) {
        val word = rawWord.lowercase().replace(Regex("[^a-z]"), "")
        bible.webster(word)?.let { EnglishDictionaryEntry(word, meanings = listOf(it)) }
            ?: baseForms(word).firstNotNullOfOrNull { base ->
                bible.webster(base)?.let { EnglishDictionaryEntry(word, meanings = listOf(it), resolvedFrom = base) }
            }
    }

    // Webster's 1828 lists base headwords only ("tribulation"), not every
    // inflected form the KJV text actually uses ("tribulations", "loveth",
    // "walkest", ...) — normal for a period dictionary, not missing data.
    // When the exact word isn't a headword, try a short list of plausible
    // base forms — most specific/likely-correct suffix first — and use
    // whichever one is, instead of reporting "no definition" for a word
    // one suffix-strip away from a real entry.
    private fun baseForms(word: String): List<String> {
        // A handful of archaic KJV verb forms are genuinely irregular
        // (contractions, not suffixed forms), so no suffix-strip rule below
        // finds them: "saith" isn't "say" + a stripped suffix, it's just a
        // different spelling. Common enough in the text to special-case
        // directly rather than leave unresolved.
        val candidates = IRREGULAR_ARCHAIC_FORMS[word].orEmpty().toMutableList()
        when {
            word.endsWith("ies") && word.length > 4 ->
                candidates += word.dropLast(3) + "y" // prophecies -> prophecy
            word.endsWith("ves") && word.length > 4 -> {
                candidates += word.dropLast(3) + "f"  // wolves -> wolf
                candidates += word.dropLast(3) + "fe" // lives -> life
            }
            word.endsWith("ches") || word.endsWith("shes") || word.endsWith("xes") || word.endsWith("sses") ->
                candidates += word.dropLast(2) // churches -> church
        }
        if (word.endsWith("s") && !word.endsWith("ss") && word.length > 2) {
            candidates += word.dropLast(1) // sins -> sin, disciples -> disciple
        }
        if (word.endsWith("eth") && word.length > 4) {
            candidates += word.dropLast(3) // walketh -> walk
            candidates += word.dropLast(2) // loveth -> love, believeth -> believe (base already ends in "e")
        }
        if (word.endsWith("est") && word.length > 4) {
            candidates += word.dropLast(3) // walkest -> walk
            candidates += word.dropLast(2) // believest -> believe (base already ends in "e")
        }
        if (word.endsWith("ed") && word.length > 3) {
            candidates += word.dropLast(2)
        }
        if (word.endsWith("ing") && word.length > 4) {
            candidates += word.dropLast(3)
        }

        return candidates.distinct()
    }

    // ---- Greek and Hebrew dictionaries (STEPBible's TBESG and TBESH), for a word tapped ----

    suspend fun getLexiconEntry(strongs: String?): LexiconLookupResult = lookUpStrongs(strongs, 'G')

    suspend fun getHebrewLexiconEntry(strongs: String?): LexiconLookupResult = lookUpStrongs(strongs, 'H')

    // By the number the word is tagged with, its letter included: two words that have nothing to do with each other
    // can share a number (G0001G is the letter alpha, G0001H "ah!"). A small letter isn't its capital: H2148V is one
    // Zechariah, H2148v another, the prophet.
    private suspend fun lookUpStrongs(strongs: String?, language: Char): LexiconLookupResult = withContext(Dispatchers.IO) {
        val number = strongs?.trim()?.takeIf { it.length > 1 && it[0] == language && it[1].isDigit() }
            ?: return@withContext LexiconLookupResult.NoStrongsNumber
        bible.lexicon(number)?.takeIf { it.definition.isNotBlank() || it.gloss.isNotBlank() }
            ?.let { LexiconLookupResult.Found(it) } ?: LexiconLookupResult.NotFound
    }

    // A verse's links for its page (openbible.info's cross references), and the quotations among them.
    suspend fun getCrossReferences(book: String, chapter: Int, verse: Int): List<CrossReferenceItem> = withContext(Dispatchers.IO) {
        val rows = getCrossReferenceRows(book, chapter, verse)
        // The quotations first, however few votes they have, each from the verse holding it (of a longer
        // passage); then the strongest 20 of the rest.
        val parts = rows.associateWith { quotations.quotedPart(book, chapter, verse, it.toBook, it.toChapter, it.toVerse, it.toVerseEnd) }
        val side = quotations.sideOf(book, chapter, verse)
        val (quotes, rest) = rows.partition { parts[it] != null }
        (quotes.map { it to parts[it]!!.first } + rest.take(20).map { it to null }).map { (row, quoted) ->
            val target = quoted ?: row.toVerse
            CrossReferenceItem(
                targetBook = row.toBook,
                targetChapter = row.toChapter,
                targetVerse = target,
                previewText = getVerseText(row.toBook, row.toChapter, target) ?: "",
                quote = side.takeIf { quoted != null }
            )
        }.distinctBy { Triple(it.targetBook, it.targetChapter, it.targetVerse) }
    }

    /** The Old Testament's quotations in the New, checked by hand (assets/quotations.tsv). */
    val quotations: Quotations by lazy {
        try {
            Quotations.parse(context.assets.open("quotations.tsv").bufferedReader().use { it.readText() })
        } catch (e: java.io.IOException) {
            Quotations.None
        }
    }

    /** The verses of [book] [chapter] that quote the Old Testament or are quoted in the New, each with its side. */
    fun quotedVerses(book: String, chapter: Int): Map<Int, QuoteSide> = quotations.sidesIn(book, chapter)

    // The verses that have links, for the reader to mark them.
    suspend fun getCrossReferenceVerseNumbers(book: String, chapter: Int): Set<Int> = withContext(Dispatchers.IO) {
        // A verse quoting or quoted has a link however its cross references miss it.
        bible.versesWithLinks(book, chapter) + quotations.versesIn(book, chapter)
    }

    // ---- Backup / Restore (local file + Google Drive appdata) ----

    private val backupTimestampFormat: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }

    /** Snapshots everything backup-worthy (notes, tags, completed verses,
     * highlights, saved words) into the shared [BackupData] envelope. Used
     * for both the local SAF export and the Google Drive appdata upload,
     * so the two paths can never drift out of sync with each other. */
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val data = BackupData(
            exportedAt = backupTimestampFormat.format(Date()),
            notes = run {
                moveLegacyNotes()
                noteDao.getAll().mapNotNull { it.toNoteItem() }
            },
            // `tags` (name-only) is kept for backups read by older builds;
            // `tagDefs` is what this build itself reads back, since it's
            // the only one that carries `description`.
            tags = _tagDefinitionsFlow.value.map { it.name },
            tagDefs = _tagDefinitionsFlow.value,
            completed = run {
                moveLegacyCompletedVerses()
                studiedDao.getAll().map { it.toItem() }
            },
            highlights = _highlightsFlow.value,
            highlightColorDefs = resolvedHighlightColorDefs(_highlightColorLabelOverridesFlow.value),
            savedWords = _savedWordsFlow.value,
            wordLinks = _wordLinksFlow.value,
            tombstones = SyncTombstones(_tombstonesFlow.value)
        )
        json.encodeToString(data)
    }

    /** Brings the backup in Google Drive up to date with this phone, for Settings and the daily backup. */
    suspend fun backUpTo(drive: DriveBackup): DriveBackupManager.BackupResult {
        val result = drive.update(bringIn = { importFromBackup(it, phoneWins = true) }, export = { exportBackupJson() })
        if (result is DriveBackupManager.BackupResult.Success) setLastDriveBackupAt(System.currentTimeMillis())
        return result
    }

    /** What [jsonText], a backup, holds. Throws as [importFromBackup] does if it can't be read. */
    suspend fun summaryOfBackup(jsonText: String): BackupSummary =
        withContext(Dispatchers.Default) { json.decodeFromString<BackupData>(jsonText).summary() }

    /** Result of merging an imported [BackupData] into what's already on
     * this device — surfaced in Settings so the user knows the restore
     * actually did something rather than silently no-op'ing. */
    data class ImportResult(
        val notesAdded: Int,
        val notesUpdated: Int,
        val tagsAdded: Int,
        val completedAdded: Int,
        val highlightsAdded: Int,
        val colorsRelabeled: Int,
        val savedWordsAdded: Int,
        val wordLinksAdded: Int = 0
    )

    // The lists kept in memory are changed on the main thread only, as the screens change them: from
    // another (the daily backup's), a change made here at the same moment could be written over.
    private suspend fun <T> changeLists(change: () -> T): T = withContext(Dispatchers.Main.immediate) { change() }

    /** Restores from a backup produced by [exportBackupJson] (this device,
     * another device, or a prior Google Drive backup). Adds to or freshens
     * what's on this device, but is no longer purely additive — a key that
     * this device has a *tombstone* for (see the Tombstones section above)
     * is treated as deleted and will not be resurrected by the incoming
     * copy, except where noted below.
     *
     * [phoneWins]: the backup is only brought in to go up again with this
     * phone's changes (see [backUpTo]), so what has no date to tell the
     * newer by — a color's name, a tag's cleared description — stays as
     * it is here, rather than going back to how it was.
     *
     *  - tombstones: unioned by key, keeping the newer `deletedAt`. Only
     *    those this device had already count against what's brought in: an
     *    item the backup itself both holds and has a tombstone for was
     *    marked or saved again after, and comes back.
     *  - notes: unioned by id; on a matching id, whichever copy has the
     *    newer `updatedAt` wins. A tombstoned id is skipped *unless* the
     *    incoming note's `updatedAt` is newer than the tombstone's
     *    `deletedAt` — that means the note was edited (or re-created)
     *    after the delete, which reads as an intentional undelete rather
     *    than stale data resurrecting.
     *  - tags: unioned by name (case-insensitive), preferring the incoming
     *    `tagDefs` (name + description) and falling back to the legacy
     *    `tags` (name-only) for backups from older builds. A tombstoned
     *    name is skipped. On a name collision where only the description
     *    differs, the incoming description fills in a blank local one
     *    (never overwrites a local description that's already set, since
     *    unlike a color relabel there's no "this was a deliberate rename"
     *    signal here).
     *  - completed verses: unioned by (book, chapter, verse). No per-item
     *    timestamp strong enough to out-rank a tombstone beyond
     *    `completedAt` itself (which restore would just overwrite with an
     *    older value anyway), so a tombstoned key is always skipped while
     *    its tombstone is live — it only ages out via the retention
     *    window. On a non-tombstoned collision the earliest `completedAt`
     *    of the two is kept since that's the true first time it was read.
     *  - highlights: unioned by (book, chapter, verse); now that
     *    HighlightItem carries `updatedAt`, a tombstoned key is skipped
     *    the same way notes are — unless the incoming `updatedAt` postdates
     *    the deletion, which reads as an intentional re-highlight after
     *    deleting. On a non-tombstoned collision, whichever copy is newer
     *    wins (not "the backup always wins" as before), so restoring an
     *    old backup can't clobber a recolor you made locally since then.
     *  - highlight color defs: unioned by colorHex (a color's identity —
     *    see model/HighlightColors.kt). The backup's label wins, so a custom
     *    rename made elsewhere and restored here actually takes effect,
     *    unless [phoneWins].
     *  - saved words: unioned by dedupeKey (see SavedWordItem's doc); a
     *    tombstoned key (unsaved or deleted since) is skipped. No
     *    per-item timestamp to compare on a non-tombstoned collision —
     *    unlike the others above, a saved word is never edited in place,
     *    only saved/unsaved, so identity alone is enough.
     *  - word links: unioned by their two words (see mergeWordLinks); one
     *    removed since is skipped, unless it was linked again after that.
     */
    suspend fun importFromBackup(jsonText: String, phoneWins: Boolean = false): ImportResult = withContext(Dispatchers.IO) {
        val data = json.decodeFromString<BackupData>(jsonText)

        val tombstones = changeLists {
            val here = _tombstonesFlow.value
            val merged = here.toMutableMap()
            for ((key, deletedAt) in data.tombstones.entries) {
                merged[key] = maxOf(deletedAt, merged[key] ?: deletedAt)
            }
            if (merged != here) saveTombstonesToPrefs(merged)
            here
        }

        // Notes: union by id, newest updatedAt wins on collision. A
        // tombstoned id is skipped unless the incoming edit postdates the
        // deletion (see doc comment above).
        // Read and written in one go under the notes' lock, so a note saved meanwhile isn't lost.
        moveLegacyNotes()
        var notesAdded = 0
        var notesUpdated = 0
        notesMutex.withLock {
            val existingNoteIds = noteDao.getAll().mapNotNull { it.toNoteItem() }.associateBy { it.id }
            val toWrite = LinkedHashMap<Long, NoteItem>()
            for (incoming in data.notes) {
                val deletedAt = tombstones[noteTombstoneKey(incoming.id)]
                if (deletedAt != null && incoming.updatedAt <= deletedAt) continue
                val existing = toWrite[incoming.id] ?: existingNoteIds[incoming.id]
                if (existing == null) {
                    toWrite[incoming.id] = incoming.normalized()
                    notesAdded++
                } else if (incoming.updatedAt > existing.updatedAt) {
                    toWrite[incoming.id] = incoming.normalized()
                    notesUpdated++
                }
            }
            if (toWrite.isNotEmpty()) noteDao.upsert(toWrite.values.map { it.toNoteEntity() })
        }
        // A note from a backup made before verses named in a note counted: those added now.
        if (notesAdded + notesUpdated > 0) addNamedVerses()

        // Prefers tagDefs (carries description) over the legacy name-only `tags`.
        val tagsAdded = changeLists {
            val incoming = data.tagDefs.ifEmpty { data.tags.map { TagDefinition(it) } }
            val (merged, added) = mergeTags(_tagDefinitionsFlow.value, incoming, tombstones, phoneWins)
            if (merged != _tagDefinitionsFlow.value) saveTagDefinitionsToPrefs(merged)
            added
        }

        // Completed verses: union by (book, chapter, verse); keep the
        // earlier completedAt on collision. A tombstoned key is skipped —
        // CompletedVerseItem has no "was this re-completed after the
        // delete" signal beyond completedAt itself, which restore would
        // just overwrite with an older value anyway, so there's nothing
        // reliable to compare against the tombstone.
        moveLegacyCompletedVerses()
        var completedAdded = 0
        studiedMutex.withLock {
            val mergedCompleted = studiedDao.getAll().associateByTo(HashMap()) { Triple(it.book, it.chapter, it.verse) }
            val changed = LinkedHashMap<Triple<String, Int, Int>, StudiedVerseEntity>()
            for (incoming in data.completed) {
                if (tombstones.containsKey(completedTombstoneKey(incoming.book, incoming.chapter, incoming.verse))) continue
                val key = Triple(incoming.book, incoming.chapter, incoming.verse)
                val existing = mergedCompleted[key]
                if (existing == null) completedAdded++
                if (existing == null || incoming.completedAt < existing.completedAt) {
                    val row = incoming.toEntity()
                    mergedCompleted[key] = row
                    changed[key] = row
                }
            }
            studiedDao.upsert(changed.values.toList())
        }

        // Highlights: union by verse and color (a verse can carry up to
        // MAX_VERSE_COLORS). A highlight cleared or a color taken off is
        // skipped unless the incoming updatedAt postdates the deletion (same
        // rule notes use), and a collision is resolved by whichever copy is
        // newer — not "the backup always wins" — so restoring an old backup
        // can't clobber a change made locally since. See mergeHighlights.
        val highlightsAdded = changeLists {
            val (merged, added) = mergeHighlights(_highlightsFlow.value, data.highlights, tombstones)
            if (merged != _highlightsFlow.value) saveHighlightsToPrefs(merged)
            added
        }

        // Highlight colors are fixed now (see model/HighlightColors.kt) —
        // only a label can still differ from the default, so this merges
        // label overrides by colorHex rather than whole defs. A hex the
        // fixed palette no longer has is dropped rather than resurrected.
        val colorsRelabeled = changeLists {
            val own = _highlightColorLabelOverridesFlow.value
            val merged = mergeColorNames(own, data.highlightColorDefs, phoneWins)
            if (merged != own) saveHighlightColorLabelOverridesToPrefs(merged)
            merged.count { (colorHex, label) -> own[colorHex] != label }
        }

        // Saved words: unioned by dedupeKey (see SavedWordItem's doc) — no
        // updatedAt to compare on a collision since a saved word is never
        // edited in place, only saved/unsaved, so there's nothing to merge
        // beyond identity. A tombstoned key (explicitly unsaved or deleted
        // since) is skipped, same "deliberate delete isn't resurrected by
        // an old backup" rule every other collection above follows.
        val savedWordsAdded = changeLists {
            val here = _savedWordsFlow.value
            val keys = here.map { it.dedupeKey() }.toHashSet()
            val new = data.savedWords.filter { savedWordTombstoneKey(it.dedupeKey()) !in tombstones && keys.add(it.dedupeKey()) }
            if (new.isNotEmpty()) saveSavedWordsToPrefs(here + new)
            new.size
        }

        val wordLinksAdded = changeLists {
            val (merged, added) = mergeWordLinks(_wordLinksFlow.value, data.wordLinks, tombstones)
            if (added > 0) saveWordLinksToPrefs(merged)
            added
        }

        ImportResult(
            notesAdded = notesAdded,
            notesUpdated = notesUpdated,
            tagsAdded = tagsAdded,
            completedAdded = completedAdded,
            highlightsAdded = highlightsAdded,
            colorsRelabeled = colorsRelabeled,
            savedWordsAdded = savedWordsAdded,
            wordLinksAdded = wordLinksAdded
        )
    }

    // Whether the sign-in page has been shown on this install's first opening (see SignInFlow).
    fun wasSignInOffered(): Boolean = prefs.getBoolean("sign_in_offered", false)
    fun setSignInOffered() = prefs.edit().putBoolean("sign_in_offered", true).apply()

    // The same for the page after it, which offers the reminders (see RemindersFlow).
    fun wereRemindersOffered(): Boolean = prefs.getBoolean("reminders_offered", false)
    fun setRemindersOffered() = prefs.edit().putBoolean("reminders_offered", true).apply()

    // Last successful Drive backup/restore timestamps, surfaced in Settings
    // so "Backup to Drive" doesn't feel like it vanished into a void.
    private val _lastDriveBackupAt = MutableStateFlow(prefs.getLong("last_drive_backup_at", 0L))
    val lastDriveBackupAt: StateFlow<Long> = _lastDriveBackupAt.asStateFlow()
    fun setLastDriveBackupAt(millis: Long) {
        _lastDriveBackupAt.value = millis
        prefs.edit().putLong("last_drive_backup_at", millis).apply()
    }

    fun getLastDriveRestoreAt(): Long = prefs.getLong("last_drive_restore_at", 0L)
    fun setLastDriveRestoreAt(millis: Long) = prefs.edit().putLong("last_drive_restore_at", millis).apply()

    // Whether the daily background Drive sync (DriveSyncWorker) should be
    // scheduled. Off by default — the user opts in from Settings, since
    // this uploads data on a schedule even when they're not in the app.
    fun getAutoBackupEnabled(): Boolean = prefs.getBoolean("auto_backup_enabled", false)
    fun setAutoBackupEnabled(enabled: Boolean) = prefs.edit().putBoolean("auto_backup_enabled", enabled).apply()

    companion object {
        @Volatile private var instance: BibleRepository? = null

        fun getInstance(context: Context): BibleRepository =
            instance ?: synchronized(this) {
                instance ?: BibleRepository(context.applicationContext).also { instance = it }
            }

        // Where studied verses were kept before the database (see moveLegacyCompletedVerses).
        private const val LEGACY_COMPLETED_KEY = "saved_completed_json"

        // Where notes were kept before the database (see moveLegacyNotes).
        private const val LEGACY_NOTES_KEY = "saved_notes_json"

        // One change to the notes at a time.
        private val notesMutex = Mutex()

        // One change to the studied verses at a time: a mark, an undo, a restore's merge.
        private val studiedMutex = Mutex()

        private fun StudiedVerseEntity.toItem() = CompletedVerseItem(book, chapter, verse, completedAt)
        private fun CompletedVerseItem.toEntity() = StudiedVerseEntity(book, chapter, verse, completedAt)
    }

}
