package com.example.mybible.model

import kotlinx.serialization.Serializable

@Serializable
data class DictionaryMeaning(
    val partOfSpeech: String,
    val definitions: List<String>
)

@Serializable
data class EnglishDictionaryEntry(
    val word: String,
    val phonetic: String? = null,
    val meanings: List<DictionaryMeaning> = emptyList(),
    // Set when the lookup word itself isn't a Webster 1828 headword but a
    // suffix-stripped base form is (e.g. "tribulations" -> "tribulation",
    // "loveth" -> "love") — see BibleRepository.lookupEnglishWord. Null for
    // a direct headword match. Lets the UI note which word the shown
    // definition actually belongs to.
    val resolvedFrom: String? = null
)

@Serializable
data class LexiconEntry(
    val lemma: String,
    val transliteration: String = "",
    val morphology: String = "",
    val gloss: String,
    val definition: String
)

@Serializable
data class GreekWord(
    val greek: String,
    val transliteration: String,
    val englishGloss: String,
    val strongs: String? = null,
    val morphology: String = ""
)

@Serializable
data class HebrewWord(
    val hebrew: String,
    val transliteration: String,
    val englishGloss: String,
    val strongs: String? = null,
    val morphology: String = ""
)

enum class SavedWordLanguage { GREEK, HEBREW, ENGLISH }

// A word bookmarked from a Greek/Hebrew interlinear lookup or an English
// dictionary lookup (see BibleRepository.toggleSavedWord) — a personal
// glossary the user builds up over time, browsed from Search (see
// SavedWordsScreen), the same way Tags are managed from Notes. Part of
// BackupData (see exportBackupJson/importFromBackup), merged by dedupeKey
// the same tombstone-aware way as every other collection there.
//
// dedupeKey identifies "the same word" for toggling save/unsave: language
// plus the word text and transliteration, lowercased. Not Strong's number
// alone, since an English lookup has none and two genuinely different
// words can share a Strong's number in this data (see the dropped
// Strong's-based related-words feature's doc in git history for why that
// number alone isn't a safe identity to key on).
@Serializable
data class SavedWordItem(
    val id: Long = 0,
    val language: SavedWordLanguage,
    val word: String,
    val transliteration: String = "",
    val gloss: String = "",
    val definition: String = "",
    val morphology: String = "",
    val strongs: String? = null,
    val sourceBook: String = "",
    val sourceChapter: Int = 0,
    val sourceVerse: Int = 0,
    val savedAt: Long = System.currentTimeMillis()
) {
    fun dedupeKey(): String = "$language|${word.lowercase()}|${transliteration.lowercase()}"
}

@Serializable
data class Verse(
    val book: String,
    val chapter: Int,
    val number: Int,
    val text: String,
    val isRedLetter: Boolean = false,
    val teluguText: String? = null,
    val greekWords: List<GreekWord>? = null,
    val hebrewWords: List<HebrewWord>? = null
)

/**
 * One verse a search found. [text] is what its card shows: the verse's English, or its Telugu
 * for a search typed in Telugu; [highlights] are the parts of it that matched.
 */
data class SearchHit(
    val verse: Verse,
    val text: String,
    val highlights: List<IntRange> = emptyList(),
    /**
     * True when the verse says it in other words: King James wording for a word of today
     * ("careful" for worry), or the same Greek or Hebrew word. [reasons] say which.
     */
    val related: Boolean = false,
    val reasons: List<String> = emptyList(),
    /** What found it, for Verse Scroll's chips and its filter when the results are scrolled through. */
    val matched: List<MatchedWord> = emptyList(),
    /** Verses the Telugu Bible prints together, found as one (backlog 56): the last of them, [verse] the first. */
    val throughVerse: Int? = null
)

/**
 * What found a search's verse: the word searched for, in the form the verse has it ("loveth");
 * the King James wording for it ("charity"); or a Greek or Hebrew word with its meaning ("Greek
 * agapaō"). For a word searched in Greek or Hebrew: its meaning in the verse ("forgive") when it
 * has several, or the word ("Greek agapē"), and the other Testament's word ("Hebrew ahavah").
 */
data class MatchedWord(val label: String, val kind: Kind) {
    enum class Kind {
        /** The word searched for: one of its forms, or of its meanings. */
        WORD,
        /** The King James wording for a word of today. */
        WORDING,
        /** A Greek or Hebrew word with the same meaning. */
        ORIGINAL
    }
}

/**
 * Something a search also matched besides the words as typed, with the verses it adds: the words'
 * other forms, a King James wording, or a Greek or Hebrew word (several small ones share one,
 * hence [ids]). A search can leave it out by its [ids], as a Greek or Hebrew word's page does to
 * find one meaning's verses; Search itself narrows its results with [SearchHit.matched] instead.
 */
data class SearchSource(
    val ids: List<String>,
    val label: String,
    /** Verses it adds. */
    val count: Int,
    val enabled: Boolean,
    /** [count] by book, for counting them in one part of the Bible (see SearchFilters). */
    val countByBook: Map<String, Int> = emptyMap()
)

/**
 * BibleRepository.searchBible's result. [hits] holds the verses with the words themselves first
 * ([exactCount] of them), then the ones that say it in other words. Not @Serializable: search
 * results are always freshly computed, never saved.
 */
data class SearchOutcome(
    val hits: List<SearchHit> = emptyList(),
    val exactCount: Int = 0,
    val sources: List<SearchSource> = emptyList(),
    /** A spelling the Bible has, offered only when nothing was found ("fiath" → "faith"). */
    val suggestion: String? = null,
    /** No verse has every word: [hits] are the verses with all but one. */
    val closeMatches: Boolean = false,
    /** Nave's topics the search names, shown above the verses. */
    val topics: List<TopicCard> = emptyList(),
    /** For a search typed in Greek or Hebrew, or by Strong's number: the words it found. */
    val originalWords: List<OriginalWordCard> = emptyList(),
    /** What the hits past [exactCount] are. */
    val relatedKind: RelatedKind = RelatedKind.SAME_MEANING,
    /** A sentence on why they're here, under their heading: which Hebrew word a Greek one stands for. */
    val relatedNote: String? = null,
    /** Their heading, for [RelatedKind.PERSON]: "In Paul's letters". */
    val relatedHeading: String? = null,
    /** Nothing found with every word: each word on its own, with how many verses it finds. */
    val eachWord: List<WordCount> = emptyList(),
    /** The Telugu app's, when nothing has the words as typed: the nearest to them in the Bible, that [hits] are for; then the next nearest. */
    val closest: List<ClosestWord> = emptyList()
) {
    val relatedCount: Int get() = hits.size - exactCount
}

/** A word of a search, and how many verses it finds on its own. */
data class WordCount(val word: String, val count: Int)

/** A word of the Telugu Bible's, or several, near to what was typed (అబ్రాహాము for అబ్రహం), or a verse's name; and what it finds. */
data class ClosestWord(val text: String, val verses: List<Verse>)

enum class RelatedKind {
    /** Verses that say it in other words: King James wording, the same Greek or Hebrew word. */
    SAME_MEANING,
    /** A search in Telugu: verses with a word only inside a longer one (యేసు in క్రీస్తుయేసు). */
    INSIDE_LONGER_WORDS,
    /** A search for a Greek word: the Old Testament verses with the Hebrew word it stands for. */
    OLD_TESTAMENT,
    /** A search for a Hebrew word: the New Testament verses with the Greek word for it. */
    NEW_TESTAMENT,
    /** A person and a subject: the subject in the person's own words ("Paul intercession": his letters' prayers). */
    PERSON
}

/**
 * What the Greek and Hebrew word pages' "Find every verse with this word" will find: the search it
 * runs (the word's Strong's number, G26), its verses, and the other Testament's verses with the
 * word in its language (35 in the Old Testament with אַהֲבָה, ahavah).
 */
data class WordSearchPreview(
    val query: String,
    val verseCount: Int,
    val otherVerseCount: Int = 0,
    /** "Old Testament" or "New Testament". */
    val otherTestament: String = "",
    /** The other Testament's words for it: "אַהֲבָה (ahavah)". */
    val otherWords: List<String> = emptyList(),
    /** The words of the other language it's linked to, for its page: the Septuagint's and your own. */
    val linked: List<LinkedWord> = emptyList()
)

/** Why two words, one Greek and one Hebrew, are linked. */
enum class WordLinkKind {
    /** The Septuagint, the Greek Old Testament, translates the Hebrew with the Greek. */
    SEPTUAGINT,
    /** The Greek word comes from the Hebrew one: amēn, Messias. */
    ORIGIN,
    /** You linked them (see WordLink). */
    YOURS
}

/** A word of the other language a word page's word is linked to: חֶסֶד (chesed) on eleos's page. */
data class LinkedWord(
    /** Its Strong's number, without a sense: H2617. */
    val number: String,
    /** Its sense in the most verses, as the lexicon and the Reader number it: H2617A, "kindness". */
    val senseKey: String,
    /** Greek, Hebrew or Aramaic. */
    val language: String,
    val word: String,
    val transliteration: String,
    /** What it means most: "kindness". */
    val meaning: String,
    val verseCount: Int,
    val kind: WordLinkKind
)

/**
 * A link you made between a Greek word and a Hebrew one, by their Strong's numbers without a sense
 * (G0026, H2617): shown on both words' pages beside the Septuagint's, and searched with them by
 * "Find every verse with this word". Part of BackupData.
 */
@Serializable
data class WordLink(
    val greek: String,
    val hebrew: String,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * How a Greek or Hebrew word is used, for its page: what it means in the verse the page was opened
 * from, its meanings, the King James words for it and the books it's in most. From the same data as
 * Search (see OriginalSearch.study).
 */
data class WordStudy(
    /** The search for every verse with it: its Strong's number, G863. */
    val query: String,
    /** Its meaning in the verse its page was opened from, when it has several. */
    val meaningHere: String? = null,
    /** Its meanings, each with how many verses: the most used first. Empty when it has one. */
    val meanings: List<WordUse> = emptyList(),
    /** The King James words for it, each with the % of its verses that use it. */
    val kingJames: List<WordUse> = emptyList(),
    /** The books it's in most, each with how many verses. */
    val books: List<WordUse> = emptyList(),
    /** How many books it's in. */
    val bookCount: Int = 0
)

/**
 * A line of a [WordStudy]: a meaning, a King James word or a book, with how many (verses, or a %).
 * For a meaning, [offChips] are the search's sources (see SearchSource) to leave out for its verses alone.
 */
data class WordUse(val label: String, val count: Int, val offChips: Set<String> = emptySet())

/** A Greek or Hebrew word a search names (ἀγάπη, "agape", G26), shown above its verses. */
data class OriginalWordCard(
    /** Greek, Hebrew or Aramaic. */
    val language: String,
    val word: String,
    val transliteration: String,
    /** Its Strong's number as people write it: G26, H2617. */
    val number: String,
    /** What it means, its senses' meanings from the most used: to release, forgive, permit. */
    val meanings: List<String>,
    /** The King James words most often found where it is: love, charity. */
    val kingJames: List<String>,
    val verseCount: Int,
    /** Another word the same letters can be, after the likelier one (חסד: chasad after chesed). */
    val alternative: Boolean = false
)

/** The topic books Search has (backlog 55): what each is called, and what its pages credit. */
enum class TopicSource(val title: String, val short: String, val credit: String) {
    NAVES(
        "Nave\u2019s Topical Bible", "Nave\u2019s",
        "Nave\u2019s Topical Bible (public domain), as structured by BibleData, Brady Stephenson (CC BY 4.0)."
    ),
    TORREY(
        "Torrey\u2019s New Topical Textbook", "Torrey\u2019s",
        "R. A. Torrey\u2019s New Topical Textbook (1897, public domain), from the Bible Foundation\u2019s text as The SWORD Project publishes it."
    )
}

/** A topic a search found (Nave's or Torrey's: [source]), as a card above the verses. */
data class TopicCard(
    val topicId: Int,
    val name: String,
    /** The part of it the search named ("Of enemies" for "forgive enemies"), which it opens at. */
    val section: Int? = null,
    val sectionLabel: String? = null,
    /** The topic the search actually named, when that one only says "see" this: Anxiety for Care. */
    val via: String? = null,
    /** Its references; for a heading or [lines], theirs alone. */
    val referenceCount: Int,
    /** Its first few headings: "Worldly · Remedy for · Instances of"; or the [lines]. */
    val summary: String,
    /**
     * The lines below its main headings that the search named (their places in the topic), when
     * it's those that found it: Intercession's four that name Paul. Opened, they're shown alone.
     */
    val lines: List<Int> = emptyList(),
    val source: TopicSource = TopicSource.NAVES
)

/**
 * A topic as its page shows it: its sections, each a heading that can fold, and "see" links.
 * With [lines], only those lines of it (see TopicCard.lines), each a section, and a link to all of it.
 */
data class TopicPage(
    val topicId: Int,
    val name: String,
    val items: List<TopicItem>,
    val lines: List<Int>? = null,
    val source: TopicSource = TopicSource.NAVES
) {
    val referenceCount: Int get() = items.sumOf { (it as? TopicItem.Section)?.referenceCount ?: 0 }
}

sealed interface TopicItem {
    /**
     * One of Nave's main headings ("Worldly", "Remedy for") with everything under it. [index] is
     * its place among them, what a link's section means; negative for verses under no heading.
     */
    data class Section(val index: Int, val label: String, val referenceCount: Int, val rows: List<TopicRow>) : TopicItem

    data class Link(val text: String, val topicId: Int, val section: Int?) : TopicItem
}

sealed interface TopicRow {
    /** Nave's indent: 0 for a main heading's own verses, then 1 to 3 for those under a subheading. */
    val level: Int

    data class Heading(override val level: Int, val label: String) : TopicRow

    /** A verse or passage ("Matthew 6:25–34"), with its first verse's text. */
    data class Reference(override val level: Int, val label: String, val preview: String, val verse: Verse) : TopicRow

    data class Link(override val level: Int, val text: String, val topicId: Int, val section: Int?) : TopicRow
}

@Serializable
data class NoteReference(
    val book: String,
    val chapter: Int,
    // 0 for a whole chapter ("John 3").
    val verse: Int,
    val verseText: String = "",
    // Named in the note's title or text (John 3:16, linked as it's written) rather than added with
    // + Verse: one of the note's verses for as long as it's named there (see namedRefs).
    val named: Boolean = false
)

@Serializable
data class TagDefinition(
    val name: String,
    // Optional free-text note shown under the tag name on the Tags screen
    // (e.g. "Verses about God's faithfulness in hard seasons"). Defaulted
    // so existing saved tags (and any old JSON without this field) decode
    // cleanly as "no description" rather than failing to parse.
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class NoteItem(
    val id: Long = 0,
    // Legacy primary-reference fields are retained for backwards-compatible
    // decoding of notes created by older Kotlin builds. New notes also store
    // their references in `refs`, which supports multiple Bible references.
    val book: String = "",
    val chapter: Int = 0,
    val verse: Int = 0,
    val verseText: String = "",
    val text: String = "",
    val title: String = "",
    val noteDate: String = "",
    val refs: List<NoteReference> = emptyList(),
    val tags: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    // JSON-encoded NoteDocument (see model/RichText.kt) carrying this note's
    // formatting — heading levels, bold/italic/underline, highlight,
    // blockquote, lists, indent, alignment. Blank for every note saved
    // before the rich text editor existed, and for any note never reopened
    // in it since; `text` above stays the plain-text rendition either way
    // (kept in sync on every save) so old code paths — list previews,
    // search, backup — never need to know richText exists.
    val richText: String = "",
    // Kept at the top of the notes list.
    val pinned: Boolean = false,
    // Marked special: purple in the notes list, whose filter can show these alone.
    val special: Boolean = false
)

@Serializable
data class CompletedVerseItem(
    val book: String,
    val chapter: Int,
    val verse: Int,
    val completedAt: Long = System.currentTimeMillis()
)

// A user-editable, labeled highlight color (e.g. "Key Verse", gold).
// Identity is the hex value itself, not a separate id — see
// model/HighlightColors.kt for why, and HighlightItem below stays
// unchanged (still stores colorHex directly), so nothing about existing
// saved highlights needs migrating when this is introduced.
//
// `enabled` lets the user hide a color from the picker (Manage Highlight
// Colors) without deleting it or losing any verses already highlighted
// with it — those verses still render with their color, they just can't
// be picked again while disabled. Defaults to true so old saved JSON
// (encoded before this field existed) decodes every color as enabled.
@Serializable
data class HighlightColorDef(
    val label: String,
    val colorHex: String,
    val enabled: Boolean = true
)

@Serializable
data class HighlightItem(
    val book: String,
    val chapter: Int,
    val verse: Int,
    val colorHex: String,
    // Added so highlight tombstones can be compared by recency the same
    // way notes are (see BibleRepository.importFromBackup) — a re-highlight
    // that happened after a delete should survive a merge as an intentional
    // undelete, not get silently blocked forever just because a tombstone
    // exists. Defaults to "now" for any HighlightItem built before this
    // field existed (both in code and in already-saved/backed-up JSON).
    val updatedAt: Long = System.currentTimeMillis(),
    // Links this highlight to the optional "quick note" comment created
    // alongside it (e.g. "doubt", "prayer point") — a real NoteItem, found
    // by id in the same notes list, not a duplicate content store. Null for
    // every highlight created before this existed, and for any highlight
    // the user chose not to comment on.
    val noteId: Long? = null
)

@Serializable
data class CrossReferenceItem(
    val targetBook: String,
    val targetChapter: Int,
    val targetVerse: Int,
    val previewText: String,
    /** One of the Old Testament's quotations in the New (see Quotations), seen from this side. */
    val quote: QuoteSide? = null
)

/** Which side of one of the Old Testament's quotations in the New a verse is on, and so its links. */
enum class QuoteSide {
    /** The New Testament's verse, quoting: its link goes to the verse it quotes ("Quotes", purple). */
    QUOTES,

    /** The Old Testament's verse, quoted: its link goes to the verse quoting it ("Quoted in", teal). */
    QUOTED_IN
}

enum class ThemeMode {
    PAPER,        // Classic warm paper #F6F3EC
    SEPIA,        // Warm sepia #F5EBE0
    LIGHT,        // Clean light #FFFFFF
    DARK,         // Night mode #1C1A17
    CLASSIC_DARK  // Capacitor app's original dark theme, warm terracotta accent #E0836F
}

// A record that something was deleted, so a later merge (restore from an
// older backup, or sync from a device that never got the delete) doesn't
// silently resurrect it. `key` identifies the deleted item within its own
// entity type (see BibleRepository's *TombstoneKey builders — e.g.
// "note:1234", "highlight:Genesis:1:1", "color:#ff0000"); `deletedAt` is
// used both to decide which side wins when the same key is deleted on two
// devices, and to prune tombstones once they're old enough that keeping
// them forever isn't worth the growing backup size.
@Serializable
data class SyncTombstones(
    val entries: Map<String, Long> = emptyMap()
)

@Serializable
data class BackupData(
    val app: String = "my-bible-android",
    val backupVersion: Int = 1,
    val exportedAt: String = "",
    val notes: List<NoteItem> = emptyList(),
    // Legacy, name-only tag list — kept so a backup taken by an older
    // build of this app (before `tagDefs` existed) still decodes. Newer
    // backups populate both this and `tagDefs`; import prefers `tagDefs`
    // when present since it's the only one that carries `description`.
    val tags: List<String> = emptyList(),
    val tagDefs: List<TagDefinition> = emptyList(),
    val completed: List<CompletedVerseItem> = emptyList(),
    val highlights: List<HighlightItem> = emptyList(),
    // Defaults to empty so older backups (from before this field existed)
    // still decode fine — kotlinx.serialization fills in the default for
    // any field missing from the JSON instead of failing to parse.
    val highlightColorDefs: List<HighlightColorDef> = emptyList(),
    // Same "defaults to empty for older backups" reasoning as
    // highlightColorDefs above — added after saved words existed.
    val savedWords: List<SavedWordItem> = emptyList(),
    // Your links between Greek and Hebrew words; empty in backups from before they existed.
    val wordLinks: List<WordLink> = emptyList(),
    val tombstones: SyncTombstones = SyncTombstones()
)
