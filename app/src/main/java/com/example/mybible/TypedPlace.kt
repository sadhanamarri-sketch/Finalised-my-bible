package com.example.mybible

import com.example.mybible.data.resolveBookName
import com.example.mybible.edition.Edition
import com.example.mybible.search.TeluguReference
import com.example.mybible.search.hasTeluguLetter
import com.example.mybible.ui.components.BIBLE_BOOKS
import com.example.mybible.ui.components.BOOK_CHAPTER_COUNTS

/** A search with its place typed after it: "love in psalms", "love in ps 119". */
data class TypedPlace(
    /** What's searched for: "love". */
    val words: String,
    /** Where: a book, or a chapter of one. */
    val place: BiblePlace
)

// "love" / "in" / "the book of" / "psalm" / "119". The last "in" of the search is the one.
private val TYPED_PLACE = Regex(
    """^\s*(.*\S)\s+in\s+(?:the\s+)?(?:(?:book|gospel|epistle)\s+of\s+)?(.*?\p{L})\.?(?:\s+(?:chapter\s+)?(\d{1,3}))?\s*$""",
    RegexOption.IGNORE_CASE
)
private val BOOK_NUMBER = Regex("""^(1st|2nd|3rd|first|second|third|iii|ii|i)\s+(?=\p{L})""")
private val NUMBER_OF = mapOf(
    "1st" to "1", "first" to "1", "i" to "1", "2nd" to "2", "second" to "2", "ii" to "2", "3rd" to "3", "third" to "3", "iii" to "3"
)

// Words of the King James text that are nearly a book's name ("written in Hebrew", "few in number",
// "taken in the act"): with a chapter after them they're the book.
private val WORDS_TOO = setOf("hebrew", "number", "act", "song", "judge", "king")
private const val SHORTEST_START = 3

/** The place [query] ends with, and what's searched for there; null when it doesn't end with one. */
fun typedPlace(query: String): TypedPlace? {
    if (Edition.TELUGU_ONLY && hasTeluguLetter(query)) return TeluguReference.typedPlace(query)
    val match = TYPED_PLACE.find(query) ?: return null
    val (words, name, chapterTyped) = match.destructured
    if (words.trim().length < 2) return null
    if (chapterTyped.isEmpty() && name.lowercase() in WORDS_TOO) return null
    val book = bookNamed(name) ?: return null
    if (chapterTyped.isEmpty()) return TypedPlace(words.trim(), BiblePlace.Book(book))
    val chapter = chapterTyped.toInt()
    if (chapter !in 1..(BOOK_CHAPTER_COUNTS[book] ?: 0)) return null
    return TypedPlace(words.trim(), BiblePlace.Chapter(book, chapter))
}

// By its name or a usual short form ("ps", "1 cor"), or the start of just one book's ("roman").
private fun bookNamed(typed: String): String? {
    val name = typed.lowercase().replace(BOOK_NUMBER) { NUMBER_OF.getValue(it.groupValues[1]) }.replace(Regex("[\\s.]+"), "")
    if (name == "songofsongs") return "Song of Solomon"
    fun plain(book: String) = book.lowercase().replace(" ", "")
    BIBLE_BOOKS.firstOrNull { plain(it) == name }?.let { return it }
    resolveBookName(name)?.let { return it }
    if (name.length < SHORTEST_START) return null
    return BIBLE_BOOKS.singleOrNull { plain(it).startsWith(name) }
}
