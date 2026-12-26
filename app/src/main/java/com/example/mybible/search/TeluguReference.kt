package com.example.mybible.search

import com.example.mybible.BiblePlace
import com.example.mybible.TypedPlace
import com.example.mybible.model.TeluguBooks
import com.example.mybible.ui.components.BOOK_CHAPTER_COUNTS

/**
 * References typed or said in Telugu, for the Telugu app's Search: "యోహాను 3:16", "యోహాను మూడు పదహారు",
 * "మొదటి కొరింథీయులకు 13వ అధ్యాయం"; and a place to look in: "కీర్తనలలో ప్రేమ", "ప్రేమ యోహాను 15లో",
 * or only its name beside the words, "ప్రేమ కీర్తనలు". Books go by their names, everyday spellings of them, or a name's beginning.
 */
object TeluguReference {

    // First: the lists below are made with it.
    private val SOUNDS_LIKE = mapOf(
        'ీ' to 'ి', 'ూ' to 'ు', 'ే' to 'ె', 'ో' to 'ొ', 'ఈ' to 'ఇ', 'ఊ' to 'ఉ', 'ఏ' to 'ఎ', 'ఓ' to 'ఒ',
        'థ' to 'త', 'ధ' to 'ద', 'భ' to 'బ', 'ఖ' to 'క', 'ఘ' to 'గ', 'ఛ' to 'చ', 'ఠ' to 'ట', 'ఫ' to 'ప'
    )

    /** [chapter] may be no chapter of [book]: 316, the voice typing's way of writing 3:16 (see [splits]). */
    data class Reference(val book: String, val chapter: Int, val verse: Int?)

    fun parse(query: String): Reference? = reference(query, ::bookStarting)

    /**
     * As [parse], for one that's null because the book is spelled another way, or called by its English name: యోహన్ 3:16,
     * 1 కొరింధీయులకు 13, జాన్ 3:16. The book that sounds nearest, if any is near.
     */
    fun nearest(query: String): Reference? = reference(query, ::bookNearest)

    private fun reference(query: String, book: (name: String, volume: Int?) -> String?): Reference? {
        val (name, numbers) = bookAndNumbers(tokensOf(query), book) ?: return null
        return if (numbers.size in 1..2) Reference(name, numbers[0], numbers.getOrNull(1)) else null
    }

    /** Which of what the voice typing may have [heard], likeliest first, to search for: one that's a reference, if any is. */
    fun bestHeard(heard: List<String>): String? = heard.firstOrNull { parse(it) != null } ?: heard.firstOrNull { it.isNotBlank() }

    /** What a chapter and verse run together can be: 316 in John is 3:16 (it has no chapter 31). */
    fun splits(reference: Reference): List<Reference> {
        val digits = reference.chapter.toString()
        val chapters = BOOK_CHAPTER_COUNTS[reference.book] ?: 0
        if (reference.verse != null || reference.chapter in 1..chapters) return emptyList()
        return (1 until digits.length).mapNotNull { at ->
            if (digits[at] == '0') return@mapNotNull null
            Reference(reference.book, digits.take(at).toInt(), digits.drop(at).toInt()).takeIf { it.chapter in 1..chapters }
        }
    }

    /** The book, or chapter of one, that [query] says to look in ("…లో", or only its name), at its start or its end. */
    fun typedPlace(query: String): TypedPlace? {
        val tokens = tokensOf(query)
        for (at in tokens.indices) {
            val stem = withoutIn(tokens[at].text) ?: continue
            val named = tokens.subList(0, at + 1).dropLast(1) + listOfNotNull(tokens[at].copy(text = stem).takeIf { stem.isNotEmpty() })
            val starts = if (at == tokens.lastIndex) 0..at else 0..0
            for (start in starts) {
                val place = placeOf(named.drop(start)) ?: continue
                val words = (query.substring(0, tokens[start].start) + " " + query.substring(tokens[at].end)).trim()
                if (words.length >= 2) return TypedPlace(words, place)
            }
        }
        return if (parse(query) != null) null else placeBeside(query, tokens)
    }

    // The place whose name alone is beside the words: "ప్రేమ కీర్తనలు", "యోహాను 15 ప్రేమ".
    private fun placeBeside(query: String, tokens: List<Token>): TypedPlace? {
        for (atStart in listOf(true, false)) for (length in tokens.size downTo 1) {
            val named = if (atStart) tokens.take(length) else tokens.takeLast(length)
            val (book, numbers) = bookAndNumbers(named, ::bookNamed) ?: continue
            if (!isSurelyABook(named, book, numbers)) continue
            val rest = if (atStart) tokens.drop(length) else tokens.dropLast(length)
            // Only the book ("ప్రకటన గ్రంథము"), a verse of it ("యోహాను 3:16 ప్రేమ"), or numbers beside it: no place to look in.
            if (numbers.size > 1 || rest.none { t -> !t.text[0].isDigit() && fold(t.text) !in ABOUT_A_BOOK + BESIDE_A_NUMBER }) return null
            val place = when {
                numbers.isEmpty() -> BiblePlace.Book(book)
                numbers[0] in 1..(BOOK_CHAPTER_COUNTS[book] ?: 0) -> BiblePlace.Chapter(book, numbers[0])
                else -> return null
            }
            val words = if (atStart) query.substring(rest.first().start) else query.substring(0, rest.last().end)
            return words.trim().takeIf { it.length >= 2 }?.let { TypedPlace(it, place) }
        }
        return null
    }

    // Many books' names are people's, and are searched for as those: యోహాను ప్రేమ. Without "లో" one is the
    // book when it's called a book ("యోహాను సువార్త"), has a chapter or its own number ("1 యోహాను"), or is
    // no one's name; and that one whole: "క్రొత్త కీర్తన" is a new song, "దేవుని కార్యములు" his works.
    private fun isSurelyABook(named: List<Token>, book: String, numbers: List<Int>): Boolean {
        val words = named.map { fold(it.text) }
        if (words.first() in ABOUT_A_BOOK) return false
        if (words.any { it in A_BOOK }) return true
        if (numbers.isNotEmpty()) return named.last().text[0].isDigit() || words.any { it in A_CHAPTER } || book in ONLY_BOOKS
        val volume = BOOKS.first { it.name == book }.volume
        if (volume == null && book !in ONLY_BOOKS) return false
        val name = named.drop(if (volume == null) 0 else 1).joinToString("") { it.text }
        val whole = TeluguBooks.nameOf(book)!!.dropWhile { it.isDigit() }.replace(" ", "")
        return fold(name) in setOf(whole, whole.replace(Regex("లకు$"), "లు")).map(::fold)
    }

    // The books whose names are no person's, nor a word used as often: not న్యాయాధిపతులు nor ప్రకటన.
    private val ONLY_BOOKS = setOf(
        "Genesis", "Exodus", "Leviticus", "Numbers", "Deuteronomy", "Psalms", "Proverbs", "Ecclesiastes", "Song of Solomon",
        "Lamentations", "Acts", "Romans", "Galatians", "Ephesians", "Philippians", "Colossians", "Hebrews"
    )

    // "కీర్తనల" of "కీర్తనలలో" and "కీర్తనల్లో"; "" of the "లో" after a number.
    private fun withoutIn(word: String): String? =
        listOf("లోని", "లో").firstOrNull { word.endsWith(it) }?.let { word.removeSuffix(it).trimEnd('్') }

    private fun placeOf(tokens: List<Token>): BiblePlace? {
        val (book, numbers) = bookAndNumbers(tokens, ::bookNamed) ?: return null
        return when {
            numbers.isEmpty() -> BiblePlace.Book(book).takeIf { book !in WORDS_TOO }
            numbers.size == 1 && numbers[0] in 1..(BOOK_CHAPTER_COUNTS[book] ?: 0) -> BiblePlace.Chapter(book, numbers[0])
            else -> null
        }
    }

    // Judah, and judges, as often as the books: those only with a chapter.
    private val WORDS_TOO = setOf("Jude", "Judges")

    private data class Token(val text: String, val start: Int, val end: Int)

    private val TOKEN = Regex("[0-9]+|[\\u0C00-\\u0C65\\u0C70-\\u0C7F\\u200C\\u200D\\u00AD]+|[^\\s0-9\\u0C00-\\u0C7F:.,–—-]+")

    private fun tokensOf(query: String): List<Token> {
        val plain = query.map { if (it in '౦'..'౯') '0' + (it - '౦') else it }.joinToString("")
        return TOKEN.findAll(plain).map { Token(TeluguSearch.matchKey(it.value), it.range.first, it.range.last + 1) }.filter { it.text.isNotEmpty() }.toList()
    }

    // The book [tokens] start with, as [named] tells it by its name and volume, and the numbers after it; null when they're
    // anything else as well.
    private fun bookAndNumbers(tokens: List<Token>, named: (String, Int?) -> String?): Pair<String, List<Int>>? {
        var words = tokens.map { it.text }
        // "యోహాను వ్రాసిన మొదటి పత్రిక": which letter, said after its name.
        val letter = words.indexOfFirst { fold(it) in LETTER }
        if (letter > 1) numberAt(words, letter - 1)?.takeIf { it.first in 1..3 }?.let {
            words = listOf(words[letter - 1]) + words.take(letter - 1) + words.drop(letter)
        }
        words = words.filter { fold(it) !in ABOUT_A_BOOK }
        // The volume first ("1", "మొదటి"), when the book has one.
        val volume = words.firstOrNull()?.let { numberAt(words, 0) }?.takeIf { it.second == 1 && it.first in 1..3 }?.first
        val rest = if (volume == null) words else words.drop(1)
        for (length in minOf(LONGEST_NAME, rest.size) downTo 1) {
            val name = rest.take(length)
            if (name.any { it[0].isDigit() }) continue
            val numbers = numbersIn(rest.drop(length)) ?: continue
            return (named(name.joinToString(""), volume) ?: continue) to numbers
        }
        return null
    }

    // ---- books ----

    private const val LONGEST_NAME = 3
    private const val SHORTEST_START = 3
    // How many half sounds off a book's name may be, for each sound of it.
    private const val FURTHEST = 0.3

    private val LETTER = setOf("పత్రిక", "పత్రికలొ").map(::fold).toSet()
    private val A_BOOK = setOf("గ్రంథము", "గ్రంధము", "పుస్తకము", "సువార్త", "పత్రిక").map(::fold).toSet()
    private val ABOUT_A_BOOK = A_BOOK + setOf("వ్రాసిన", "రాసిన").map(::fold)

    private val A_CHAPTER = setOf("అధ్యాయము", "వ").map(::fold).toSet()

    // Names the books also go by, besides the Telugu Bible's own; English ones that are people's are in TodaysTelugu.
    private val ALSO = mapOf(
        "Romans" to listOf("రోమా", "రోమన్లకు", "రోమన్లు", "రోమన్స్"),
        "Acts" to listOf("కార్యములు", "అపోస్తలుల కార్యములు", "యాక్ట్స్"),
        "Song of Solomon" to listOf("పరమగీతములు"),
        "Zechariah" to listOf("జకర్యా"),
        "Isaiah" to listOf("ఇషయా"),
        "Jeremiah" to listOf("జెర్మియా"),
        "Revelation" to listOf("ప్రకటనలు", "రెవెలేషన్"),
        "Genesis" to listOf("జెనెసిస్"),
        "Exodus" to listOf("ఎక్సోడస్"),
        "Psalms" to listOf("సామ్స్"),
        "Proverbs" to listOf("ప్రోవెర్బ్స్"),
        "1 Corinthians" to listOf("కొరింథియన్స్"),
        "2 Corinthians" to listOf("కొరింథియన్స్"),
        "Galatians" to listOf("గలతియన్స్"),
        "Ephesians" to listOf("ఎఫెసియన్స్"),
        "Philippians" to listOf("ఫిలిప్పియన్స్"),
        "Colossians" to listOf("కొలొస్సియన్స్"),
        "1 Thessalonians" to listOf("థెస్సలొనియన్స్"),
        "2 Thessalonians" to listOf("థెస్సలొనియన్స్"),
        "Hebrews" to listOf("హెబ్రూస్")
    )

    private class Book(val name: String, val volume: Int?, val keys: Set<String>)

    private val BOOKS: List<Book> by lazy {
        TeluguBooks.books.map { english ->
            val telugu = TeluguBooks.nameOf(english)!!
            val volume = telugu.takeIf { it[0].isDigit() }?.substringBefore(' ')?.toInt()
            val names = listOf(if (volume == null) telugu else telugu.substringAfter(' ')) + ALSO[english].orEmpty()
            Book(english, volume, names.flatMap { withoutEndings(it) }.map(::fold).toSet())
        }
    }

    // A name as said without what's added to it: రోమీయులకు, రోమీయులు, రోమీయుల, రోమీయు; కీర్తన; ప్రకటన.
    // Not ఆది nor సంఖ్య, "beginning" and "number": those only as a name's start, before a chapter.
    private fun withoutEndings(name: String): Set<String> {
        val whole = name.replace(" ", "")
        val out = linkedSetOf(whole, whole.removeSuffix("గ్రంథము"), whole.removeSuffix("ము"))
        val bare = whole.removeSuffix("కు").removeSuffix("కి")
        out += bare
        for (plural in listOf("లు", "ల")) if (bare.endsWith(plural)) {
            val one = bare.removeSuffix(plural)
            out += listOf(one, one + "లు", one + "ల")
        }
        return out
    }

    private fun bookNamed(typed: String, volume: Int?): String? =
        fold(typed).let { key -> BOOKS.firstOrNull { it.volume == volume && key in it.keys }?.name }

    // By its name, or the beginning of only one's.
    private fun bookStarting(typed: String, volume: Int?): String? {
        bookNamed(typed, volume)?.let { return it }
        val key = fold(typed)
        if (key.length < SHORTEST_START) return null
        return BOOKS.singleOrNull { b -> b.volume == volume && b.keys.any { it.startsWith(key) } }?.name
    }

    // By its sound, its English name's too.
    private fun bookNearest(typed: String, volume: Int?): String? {
        TodaysTelugu.told(typed)?.let { told -> bookNamed(told, volume)?.let { return it } }
        val (book, off) = BOOKS.filter { it.volume == volume }.map { b -> b to b.keys.minOf { TeluguSounds.apart(typed, it) } }.minBy { it.second }
        return book.name.takeIf { off <= TeluguSounds.of(typed).length * FURTHEST }
    }

    /** Spellings that sound alike made one: long and short vowels, థ and త, యె and ఎ, అధ్యాయం and అధ్యాయము. */
    private fun fold(word: String): String {
        val old = TeluguSearch.formsOf(TeluguSearch.matchKey(word)).last()
        val plain = old.map { SOUNDS_LIKE[it] ?: it }.joinToString("")
        val start = when {
            plain.startsWith("యి") -> "ఇ" + plain.drop(2)
            plain.startsWith("యె") -> "ఎ" + plain.drop(2)
            else -> plain
        }
        return if (start.length > 2) start.removeSuffix("ా") else start
    }

    // ---- numbers ----

    private val BESIDE_A_NUMBER = setOf("అధ్యాయము", "వచనము", "వచనములు", "వ").map(::fold).toSet()

    // The numbers in [words], "అధ్యాయం" and "వచనం" beside them aside; null when there's anything else.
    private fun numbersIn(words: List<String>): List<Int>? {
        val numbers = ArrayList<Int>()
        var i = 0
        while (i < words.size) {
            val number = numberAt(words, i)
            if (number != null) {
                numbers += number.first
                i += number.second
            } else if (numbers.isNotEmpty() && fold(words[i]) in BESIDE_A_NUMBER) i++ else return null
        }
        return numbers
    }

    // The number at [at], in figures or words, with how many words it takes: ఇరవై మూడు, నూట పందొమ్మిది.
    private fun numberAt(words: List<String>, at: Int): Pair<Int, Int>? {
        val word = words[at]
        if (word[0].isDigit()) return if (word.length <= 6) word.toInt() to 1 else null
        val stem = stemOf(word)
        if (stem == HUNDRED_AND) {
            val rest = if (at + 1 < words.size && !words[at + 1][0].isDigit()) numberAt(words, at + 1) else null
            return if (rest != null && rest.first < 100) 100 + rest.first to 1 + rest.second else 100 to 1
        }
        NUMBERS[stem]?.let { first ->
            if (first !in TENS || at + 1 >= words.size || words[at + 1][0].isDigit()) return first to 1
            val unit = NUMBERS[stemOf(words[at + 1])]
            return if (unit != null && unit < 10) first + unit to 2 else first to 1
        }
        // Said as one word: ఇరవైమూడు.
        for (i in 3 until word.length - 1) {
            val tens = NUMBERS[stemOf(word.take(i))]?.takeIf { it in TENS } ?: continue
            val unit = NUMBERS[stemOf(word.drop(i))]?.takeIf { it < 10 } ?: continue
            return tens + unit to 1
        }
        return null
    }

    private val TENS = 20..90 step 10

    // మూడు, మూడవ and మూడో, all మూడ.
    private fun stemOf(word: String): String {
        val key = fold(word)
        val short = if (key.length > 2 && key.endsWith("వ")) key.dropLast(1) else key
        return if (short.length > 2 && short.last() in "ుిొె") short.dropLast(1) else short
    }

    private val HUNDRED_AND = stemOf("నూట")

    private val NUMBERS: Map<String, Int> = buildMap {
        listOf(
            "ఒకటి మొదటి ఒకటో", "రెండు", "మూడు", "నాలుగు నాల్గు", "ఐదు అయిదు", "ఆరు", "ఏడు", "ఎనిమిది", "తొమ్మిది", "పది",
            "పదకొండు పదకొండో", "పన్నెండు పండ్రెండు", "పదమూడు", "పద్నాలుగు పదునాలుగు", "పదిహేను పదునైదు", "పదహారు పదునారు",
            "పదిహేడు పదునేడు", "పద్దెనిమిది పదునెనిమిది", "పంతొమ్మిది పందొమ్మిది"
        ).forEachIndexed { i, words -> words.split(' ').forEach { put(stemOf(it), i + 1) } }
        listOf(
            "ఇరవై ఇరవయ్య", "ముప్పై ముప్పయ్య", "నలభై నలభయ్య", "యాభై యాభయ్య ఏభై", "అరవై అరవయ్య", "డెబ్బై డెబ్బయ్య", "ఎనభై ఎనభయ్య", "తొంభై తొంభయ్య"
        ).forEachIndexed { i, words -> words.split(' ').forEach { put(stemOf(it), (i + 2) * 10) } }
        put(stemOf("వంద"), 100)
        put(stemOf("నూరు"), 100)
    }
}
