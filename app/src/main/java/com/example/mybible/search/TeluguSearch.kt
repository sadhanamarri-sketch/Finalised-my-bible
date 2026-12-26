package com.example.mybible.search

import com.example.mybible.edition.Edition
import com.example.mybible.model.MatchedWord
import com.example.mybible.model.RelatedKind
import com.example.mybible.model.SearchHit
import com.example.mybible.model.SearchOutcome
import com.example.mybible.model.SearchSource
import com.example.mybible.model.Verse

/**
 * Search in the Telugu text. Telugu joins endings onto its words, so each word of the query is
 * looked for where a word starts: దేవ finds దేవుడు and దేవుని, but దయ ("mercy") isn't found inside
 * హృదయము ("heart"). A longer word is also looked for inside longer ones (యేసు in క్రీస్తుయేసు),
 * and verses with it only so come after the rest, a chip that switches them off. Verses with the
 * words as typed, one after another, come first.
 *
 * The Telugu app also looks for the Bible's older form of a word typed (or said) as it's spoken today:
 * సమాధానం finds సమాధానము (see [formsOf]).
 */
object TeluguSearch {

    /** Id of the "Inside longer words" chip. */
    const val INSIDE = "telugu:inside"
    private const val INSIDE_LABEL = "Inside longer words"
    /** Words shorter than this (in Unicode characters) are only looked for where a word starts. */
    const val MIN_INSIDE_LENGTH = 4

    /** The query's different Telugu words, as [matchKey] spells them. */
    fun wordsOf(query: String): List<String> = wordsIn(query).distinct()

    /** The Telugu words of [text] in their order, so spelled. */
    internal fun wordsIn(text: String): List<String> = tokensOf(text).map { it.key }.filter { it.isNotEmpty() }

    /**
     * [word] (as [matchKey] spells it) and, in the Telugu app, how the Telugu Bible would write it, last:
     * సమాధానం as సమాధానము, సమాధానంతో as సమాధానముతో, పాపాలు as పాపములు. Itself only, when that's no different.
     */
    fun formsOf(word: String, spoken: Boolean = Edition.TELUGU_ONLY): List<String> {
        if (!spoken || word.length < SHORTEST_SPOKEN) return listOf(word)
        for ((today, old) in SPOKEN) if (word.endsWith(today) && word.length > today.length + 1) return listOf(word, word.removeSuffix(today) + old)
        return listOf(word)
    }

    private const val SHORTEST_SPOKEN = 3
    private val SPOKEN = listOf(
        "ం" to "ము", "ంలో" to "ములో", "ంతో" to "ముతో", "ంగా" to "ముగా", "ంపై" to "ముపై",
        "ాలు" to "ములు", "ాల" to "ముల", "ాలను" to "ములను", "ాలలో" to "ములలో", "ాలకు" to "ములకు",
        "ాన్ని" to "మును", "ానికి" to "మునకు"
    )

    /** The longest of [words], what to find candidate verses by. */
    fun longest(words: List<String>): String = words.maxBy { it.length }

    /**
     * [verses] (each with its Telugu text, in Bible order) that have every word of [query]:
     * those with each where a word starts, the ones with them in a row first; then, unless
     * [disabled] holds [INSIDE], those with some only inside a longer word.
     */
    fun search(query: String, verses: List<Verse>, disabled: Set<String> = emptySet()): SearchOutcome {
        val words = wordsOf(query)
        if (words.isEmpty()) return SearchOutcome()
        val forms = words.map { formsOf(it) }
        // What found each verse, for the word chips: the words as typed, or inside longer ones.
        val asTyped = listOf(MatchedWord(words.joinToString(" "), MatchedWord.Kind.WORD))
        val insideLonger = listOf(MatchedWord(INSIDE_LABEL, MatchedWord.Kind.WORD))
        val inRow = ArrayList<SearchHit>()
        val atStart = ArrayList<SearchHit>()
        val inside = ArrayList<SearchHit>()
        for (verse in verses) {
            val text = verse.teluguText ?: continue
            val tokens = tokensOf(text)
            val starts = forms.map { w -> tokens.filter { t -> w.any { t.key.startsWith(it) } } }
            if (starts.all { it.isNotEmpty() }) {
                val hit = SearchHit(verse, text, starts.flatten().distinct().sortedBy { it.start }.map { it.start until it.end }, matched = asTyped)
                if (words.size > 1 && hasRun(tokens, forms)) inRow += hit else atStart += hit
                continue
            }
            val within = forms.map { all ->
                val long = all.filter { it.codePointCount(0, it.length) >= MIN_INSIDE_LENGTH }
                tokens.filter { t -> long.any { it in t.key } && all.none { t.key.startsWith(it) } }
            }
            if (words.indices.all { starts[it].isNotEmpty() || within[it].isNotEmpty() }) {
                val marked = (starts.flatten() + within.flatten()).distinct().sortedBy { it.start }
                val longer = within.flatten().map { text.substring(it.start, it.end) }.distinct().take(2)
                inside += SearchHit(verse, text, marked.map { it.start until it.end }, reasons = longer.map { "Inside “$it”" }, matched = insideLonger)
            }
        }
        val exact = inRow + atStart
        val sources = if (inside.isEmpty()) emptyList() else {
            val byBook = inside.groupingBy { it.verse.book }.eachCount()
            listOf(SearchSource(listOf(INSIDE), INSIDE_LABEL, inside.size, INSIDE !in disabled, byBook))
        }
        val hits = if (INSIDE in disabled) exact else exact + inside
        return SearchOutcome(hits = hits, exactCount = exact.size, sources = sources, relatedKind = RelatedKind.INSIDE_LONGER_WORDS)
    }

    // A word of the text: where it is, and its letters without the invisible joiners and soft
    // hyphens the text has here and there (ఆమేన్‌), which a query won't.
    private class Token(val start: Int, val end: Int, val key: String)

    private fun tokensOf(text: String): List<Token> {
        val out = ArrayList<Token>()
        var i = 0
        while (i < text.length) {
            if (!isTelugu(text[i])) {
                i++
                continue
            }
            val start = i
            while (i < text.length && (isTelugu(text[i]) || text[i] in INVISIBLE)) i++
            out += Token(start, i, matchKey(text.substring(start, i)))
        }
        return out
    }

    /** Where in [text] a word starts with one of [starts] (as [matchKey] spells them). */
    fun wordStarts(text: String, starts: List<String>): List<IntRange> =
        tokensOf(text).filter { t -> starts.any { t.key.startsWith(it) } }.map { it.start until it.end }

    /** [word] as matched: without zero-width joiners and soft hyphens. */
    fun matchKey(word: String): String = word.filterNot { it in INVISIBLE }

    private fun isTelugu(c: Char) = c in 'ఀ'..'౿'

    // The query's words in a row, each where a word starts: దేవుడు లోకమును, "God ... the world".
    private fun hasRun(tokens: List<Token>, words: List<List<String>>): Boolean {
        for (i in 0..tokens.size - words.size) {
            if (words.indices.all { k -> words[k].any { tokens[i + k].key.startsWith(it) } }) return true
        }
        return false
    }

    private const val INVISIBLE = "‌‍­"
}

/** True when [text] has a Telugu letter: a search in the Telugu text. */
internal fun hasTeluguLetter(text: String) = text.any { it in 'ఀ'..'౿' }
