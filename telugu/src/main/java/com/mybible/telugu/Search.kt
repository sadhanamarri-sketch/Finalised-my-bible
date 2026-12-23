package com.mybible.telugu

data class SearchHit(val verse: Int, val matches: List<IntRange>)

data class SearchResult(
    /** Set when the query names a passage, e.g. "యోహాను 3:16". */
    val passage: Int?,
    val passageLabel: String?,
    val hits: List<SearchHit>,
)

private const val ZWNJ = '\u200C'
private const val ZWJ = '\u200D'

/** Invisible marks that only say how letters join; the same word is spelled with and without them. */
private fun isJoiner(c: Char) = c == ZWNJ || c == ZWJ

private const val VIRAMA = '\u0C4D'
private const val ANUSVARA = '\u0C02'

/** Shortest word that may match across a stray space; below this, false matches dominate. */
private const val MIN_SPLIT_WORD = 4

/**
 * Finds verses containing every word of [query].
 *
 * Two quirks of this text matter:
 *  - Modern spelling ends many nouns in -ం (విశ్వాసం) where this translation has
 *    -ము (విశ్వాసము, విశ్వాసమును), so a final ం also matches మ.
 *  - Some words are printed with a space inside them (చీక టిని). Verses that
 *    only match once such a space is ignored come after exact ones.
 */
fun Bible.search(query: String): SearchResult {
    val q = query.trim().map { if (it in '౦'..'౯') '0' + (it - '౦') else it }
        .joinToString("").filterNot(::isJoiner)
    val passage = findPassage(q)
    val words = q.split(Regex("[\\s,.;:!?\"“”()]+")).filter { it.isNotEmpty() }.map(::forms)
    // One consonant matches nearly everything; wait for more.
    if (words.isEmpty() || words.sumOf { it[0].length } < 2 || words.all { w -> w[0].all(Char::isDigit) }) {
        return SearchResult(passage?.first, passage?.second, emptyList())
    }

    val exact = ArrayList<SearchHit>()
    val split = ArrayList<SearchHit>()
    for (v in 0 until size) {
        // Verses printed as one are searched as one.
        if (first(v) != v) continue
        val text = text(v)
        matchAll(text, words, allowSplit = false)?.let { exact += SearchHit(v, it) }
            ?: matchAll(text, words, allowSplit = true)?.let { split += SearchHit(v, it) }
    }
    return SearchResult(passage?.first, passage?.second, exact + split)
}

private fun forms(word: String): List<String> =
    if (word.length > 2 && word.last() == ANUSVARA) listOf(word, word.dropLast(1) + "మ") else listOf(word)

private fun matchAll(text: String, words: List<List<String>>, allowSplit: Boolean): List<IntRange>? {
    val found = ArrayList<IntRange>()
    for (forms in words) {
        var any = false
        for (word in forms) {
            var from = 0
            while (true) {
                val match = findWord(text, word, from, allowSplit && word.length >= MIN_SPLIT_WORD) ?: break
                found += match
                from = match.last + 1
                any = true
            }
        }
        if (!any) return null
    }
    return found.sortedBy { it.first }
}

/** Finds [word] from [from], ignoring joiners and, if [allowSplit], one space inside it. */
private fun findWord(text: String, word: String, from: Int, allowSplit: Boolean): IntRange? {
    var start = text.indexOf(word[0], from)
    while (start >= 0) {
        var i = start + 1
        var w = 1
        var spaces = if (allowSplit) 1 else 0
        while (w < word.length && i < text.length) {
            val c = text[i]
            if (c == word[w]) w++ else if (c == ' ' && spaces > 0) spaces-- else if (!isJoiner(c)) break
            i++
        }
        if (w == word.length) return start until endOfLetter(text, i)
        start = text.indexOf(word[0], start + 1)
    }
    return null
}

/** Extends [end] so a match never stops in the middle of a written letter. */
private fun endOfLetter(text: String, end: Int): Int {
    var i = end
    while (i < text.length) {
        val c = text[i]
        val attached = when (Character.getType(c)) {
            Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt() -> true
            else -> isJoiner(c) || (text[i - 1] == VIRAMA && c.isLetter())
        }
        if (!attached) break
        i++
    }
    return i
}

private val PASSAGE = Regex("""^(.+?)\s*(\d{1,3})(?:\s*[:.\s]\s*(\d{1,3}))?(?:\s*-\s*\d*)?$""")

private fun Bible.findPassage(query: String): Pair<Int, String>? {
    PASSAGE.find(query)?.let { m ->
        val book = findBook(m.groupValues[1], allowPrefix = true) ?: return@let
        val chapter = m.groupValues[2].toInt()
        val verse = m.groupValues[3].toIntOrNull()
        val index = indexOf(book, chapter, verse ?: 1) ?: return null
        return first(index) to if (verse != null) label(index) else "${BOOKS[book].name} $chapter"
    }
    val book = findBook(query, allowPrefix = false) ?: return null
    return indexOf(book, 1)!! to BOOKS[book].name
}

private fun findBook(input: String, allowPrefix: Boolean): Int? {
    fun key(s: String) = s.lowercase().filterNot { it.isWhitespace() || it == '.' || isJoiner(it) }
    val wanted = key(input)
    if (wanted.isEmpty()) return null
    val keys = BOOKS.map { b -> (b.aliases + b.name + b.short).map(::key) }
    val exact = keys.indexOfFirst { wanted in it }
    if (exact >= 0 || !allowPrefix || wanted.length < 2) return exact.takeIf { it >= 0 }
    return keys.indexOfFirst { names -> names.any { it.startsWith(wanted) } }.takeIf { it >= 0 }
}
