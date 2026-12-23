package com.example.mybible.versescroll

import com.example.mybible.edition.Edition
import com.example.mybible.model.TeluguBooks
import kotlin.random.Random

/** A verse as the app's database names it, e.g. Isaiah 41:10. */
data class VerseRef(val book: String, val chapter: Int, val verse: Int) {
    val key: String get() = "$book $chapter:$verse"
}

/** One verse of a card, with its Telugu translation when the app has it. */
data class VerseLine(val number: Int, val text: String, val telugu: String?)

/** What a verse card shows: the verse (or a short passage) and its link count. */
data class VerseCardContent(
    val ref: VerseRef,
    val lines: List<VerseLine>,
    val linkCount: Int
) {
    val refs: List<VerseRef> get() = lines.map { VerseRef(ref.book, ref.chapter, it.number) }
    val wordCount: Int get() = lines.sumOf { line -> line.text.split(' ').count { it.isNotBlank() } }

    /** "Isaiah 41:10", or "Isaiah 40:29–31" for a passage. */
    val label: String get() = labelOf(refs)

}

sealed interface FeedCard {
    /** Unique within a feed, so the same verse shown twice gets two cards. */
    val uid: Long
}

data class VerseFeedCard(
    override val uid: Long,
    val content: VerseCardContent,
    val sceneId: String?,
    /** On a Rabbit hole: which thread, and the index of the card it started from. */
    val threadId: Int? = null,
    val rootIndex: Int? = null,
    /** On a Rabbit hole: the verse this one is linked from. */
    val from: LinkedFrom? = null,
    /** The first card of a fresh thread, started because the last one ran out of links to follow. */
    val newThread: Boolean = false,
    /** Its own picture from the pictures folder (the picture's uri), shown in place of the nature photo. */
    val picture: String? = null
) : FeedCard

/** "Linked from Isaiah 41:10 · 2 of 3". */
data class LinkedFrom(val ref: VerseRef, val label: String, val nth: Int, val of: Int)

/**
 * A pause every [CHECK_IN_EVERY] verses: how far you've come, and an offer to read a chapter slowly.
 * Inside a Rabbit hole it also offers the way back to Discover.
 */
data class CheckInFeedCard(override val uid: Long, val threadId: Int? = null, val rootIndex: Int? = null) : FeedCard

/** The end of a book or chapter read in order ([label] says which): start again, or pick other verses. */
data class EndFeedCard(override val uid: Long, val label: String) : FeedCard

enum class FeedMode { DISCOVER, RABBIT_HOLE }

/**
 * Asks the screen to move to a card (after following a link, or on leaving a Rabbit hole); [gentle], the
 * reading going on by itself to the next card, with a slower, eased slide.
 */
data class ScrollRequest(val index: Int, val id: Long, val gentle: Boolean = false)

/** A label for a verse or short passage: "Isaiah 41:10", "Isaiah 40:29–31". */
fun labelOf(refs: List<VerseRef>): String =
    if (refs.size > 1) "${refs.first().key}\u2013${refs.last().verse}" else refs.first().key

/** A card's reference in its parts: "Romans", "8:28" ("40:29\u201331" for a passage), and the book's Telugu name. */
data class ReferenceParts(val book: String, val numbers: String, val teluguBook: String?)

fun referencePartsOf(refs: List<VerseRef>): ReferenceParts {
    val book = refs.first().book
    return ReferenceParts(book, labelOf(refs).removePrefix(book).trim(), TeluguBooks.nameOf(book))
}

/** A reference as it reads on a card, and where in it the book's Telugu name is. */
data class ReferenceLine(val text: String, val telugu: IntRange?)

/**
 * "ROMANS 8:28"; with the Telugu, "ROMANS \u00b7 \u0c30\u0c4b\u0c2e\u0c40\u0c2f\u0c41\u0c32\u0c15\u0c41 8:28", the numbers once, after the Telugu name (backlog 61). The
 * names and numbers keep together, so a long one breaks onto a second line only after the dot.
 */
fun referenceLineOf(parts: ReferenceParts, withTelugu: Boolean): ReferenceLine {
    fun together(text: String) = text.replace(' ', '\u00A0')
    if (Edition.TELUGU_ONLY) {
        val name = together(parts.teluguBook ?: parts.book)
        return ReferenceLine("$name\u00A0${parts.numbers}", name.indices)
    }
    val english = together(parts.book.uppercase())
    val telugu = parts.teluguBook?.takeIf { withTelugu } ?: return ReferenceLine("$english\u00A0${parts.numbers}", null)
    val before = "$english\u00A0\u00B7 "
    val name = together(telugu)
    return ReferenceLine("$before$name\u00A0${parts.numbers}", before.length until before.length + name.length)
}

const val CHECK_IN_EVERY = 20

/**
 * Verses longer than this get the easier-reading treatment: a soft panel behind them, no moving touches.
 * Telugu says in under half as many words what the King James does, so fewer make a long verse.
 */
val LONG_VERSE_WORDS = if (Edition.TELUGU_ONLY) 22 else 40

/** One of Discover's verses. [familiar] marks the best known: two cards in three in Full, all of Focused. */
data class DiscoverEntry(val ref: VerseRef, val weight: Double, val familiar: Boolean = true)

/**
 * Reads assets/verse_scroll/discover.tsv: book, chapter, verse, weight and tier (1 familiar, 2 the rest)
 * per line, "#" for comments.
 */
fun parseDiscoverPool(tsv: String): List<DiscoverEntry> =
    tsv.lineSequence()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 4) return@mapNotNull null
            val chapter = p[1].toIntOrNull() ?: return@mapNotNull null
            val verse = p[2].toIntOrNull() ?: return@mapNotNull null
            val weight = p[3].toDoubleOrNull() ?: return@mapNotNull null
            DiscoverEntry(VerseRef(p[0], chapter, verse), weight, familiar = p.getOrNull(4)?.trim() != "2")
        }
        .toList()

/**
 * Discover's supply of verses: every verse other verses link to, bar fragments. Two cards in three
 * ([familiarShare]) come from the best known, the rest from everything else; within each, the better
 * linked come up sooner. Each verse is used once per round through its tier, and never again until
 * [recentLimit] other verses have been shown (the recent list is kept between visits by the caller).
 */
class DiscoverPool(
    entries: List<DiscoverEntry>,
    private val random: Random = Random.Default,
    private val recentLimit: Int = 400,
    private val familiarShare: Double = 2.0 / 3
) {
    private val familiar = Tier(entries.filter { it.familiar })
    private val others = Tier(entries.filterNot { it.familiar })
    private val recent = ArrayDeque<String>()

    val isEmpty: Boolean get() = familiar.isEmpty && others.isEmpty

    /** How many verses: in all (Full), and of the best known alone (Focused). */
    val size: Int = entries.size
    val familiarSize: Int = entries.count { it.familiar }

    fun restoreRecent(keys: List<String>) {
        recent.clear()
        keys.takeLast(recentLimit).forEach { recent.addLast(it) }
        familiar.clear()
        others.clear()
    }

    fun recentKeys(): List<String> = recent.toList()

    /** The next verse: from either tier, or with [familiarOnly] (Focused) from the best known alone. */
    fun next(familiarOnly: Boolean = false): VerseRef? {
        val tier = when {
            familiarOnly && !familiar.isEmpty -> familiar
            others.isEmpty -> familiar
            familiar.isEmpty -> others
            random.nextDouble() < familiarShare -> familiar
            else -> others
        }
        val picked = tier.next(random) { recent.toHashSet() } ?: return null
        recent.addLast(picked.ref.key)
        while (recent.size > recentLimit) recent.removeFirst()
        return picked.ref
    }

    /** One tier's verses, and what's left of them this round. */
    private class Tier(private val entries: List<DiscoverEntry>) {
        private val pool = mutableListOf<DiscoverEntry>()

        val isEmpty: Boolean get() = entries.isEmpty()

        fun clear() = pool.clear()

        fun next(random: Random, recent: () -> Set<String>): DiscoverEntry? {
            if (entries.isEmpty()) return null
            if (pool.isEmpty()) {
                val avoid = recent()
                pool.addAll(entries.filter { it.ref.key !in avoid })
                if (pool.isEmpty()) pool.addAll(entries)
            }
            val total = pool.sumOf { it.weight }
            var r = random.nextDouble() * total
            var i = 0
            while (i < pool.size - 1) {
                r -= pool[i].weight
                if (r <= 0) break
                i++
            }
            return pool.removeAt(i)
        }
    }
}
