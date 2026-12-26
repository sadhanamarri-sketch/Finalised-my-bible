package com.example.mybible

import com.example.mybible.model.MatchedWord
import com.example.mybible.model.SearchHit
import com.example.mybible.model.SearchOutcome
import com.example.mybible.ui.components.BIBLE_BOOKS

/**
 * A search's results in one part of the Bible: its verses there, and its sources and nearest words
 * counting what they bring there (one bringing nothing there is left out, unless it's left out of the
 * search, or is the word used). Its topics and Greek and Hebrew words stay: they're about the words
 * searched for, not where they are.
 * The sources are counted by book, so in a chapter they count what they bring to its book.
 */
fun SearchOutcome.within(place: BiblePlace, currentBook: String = "", currentChapter: Int = 0): SearchOutcome {
    if (place == BiblePlace.WholeBible) return this
    fun inPlace(book: String, chapter: Int) = place.includes(book, chapter, currentBook, currentChapter)
    val exact = hits.take(exactCount).filter { inPlace(it.verse.book, it.verse.chapter) }
    val related = hits.drop(exactCount).filter { inPlace(it.verse.book, it.verse.chapter) }
    val sourcePlace = place.bookName?.let { BiblePlace.Book(it) } ?: place
    fun sourceIn(book: String) = sourcePlace.includes(book, 0, currentBook, currentChapter)
    val counted = sources.map { source ->
        source.copy(count = source.countByBook.entries.sumOf { (book, n) -> if (sourceIn(book)) n else 0 })
    }
    val near = closest.map { word -> word.copy(verses = word.verses.filter { inPlace(it.book, it.chapter) }) }
    return copy(
        hits = exact + related,
        exactCount = exact.size,
        sources = counted.filter { it.count > 0 || !it.enabled },
        closest = near.filterIndexed { i, word -> i == 0 || word.verses.isNotEmpty() }
    )
}

/** The books a search found verses in, in Bible order, with how many each: the filter's book list. */
fun SearchOutcome.versesByBook(): List<Pair<String, Int>> =
    hits.groupingBy { it.verse.book }.eachCount().toList().sortedBy { BIBLE_BOOKS.indexOf(it.first) }

/** The chapters of [book] a search found verses in, in order, with how many each: the filter's chapters. */
fun SearchOutcome.versesByChapter(book: String): List<Pair<Int, Int>> =
    hits.filter { it.verse.book == book }.groupingBy { it.verse.chapter }.eachCount().toList().sortedBy { it.first }

/**
 * The words that found a search's verses (each verse's [SearchHit.matched]), each with how many
 * verses: the word searched for (its forms or meanings), then King James wording, then Greek and
 * Hebrew, the most verses first. The word chips on Search and in Verse Scroll.
 */
fun wordsFound(matched: Iterable<List<MatchedWord>>): List<Pair<MatchedWord, Int>> {
    val counts = LinkedHashMap<MatchedWord, Int>()
    for (words in matched) words.forEach { counts.merge(it, 1, Int::plus) }
    return counts.toList().sortedWith(compareBy({ it.first.kind.ordinal }, { -it.second }))
}

/** A search's results that one of [words] found, those with the words themselves first; none picked: all of them. */
fun SearchOutcome.foundBy(words: Set<MatchedWord>): SearchOutcome {
    if (words.isEmpty()) return this
    fun picked(hit: SearchHit) = hit.matched.any { it in words }
    val exact = hits.take(exactCount).filter(::picked)
    val related = hits.drop(exactCount).filter(::picked)
    return copy(hits = exact + related, exactCount = exact.size)
}
