package com.mybible.telugu

/** [aliases] are extra spellings accepted by reference search, the English name first. */
class Book(val name: String, val short: String, val aliases: List<String>) {
    /** My Bible's name for it ("Song of Solomon"): what the shared voice, photo and picture code knows it by. */
    val english: String = aliases.first().split(' ').joinToString(" ") { word ->
        if (word == "of") word else word.replaceFirstChar(Char::uppercaseChar)
    }
}

private fun book(name: String, short: String, vararg aliases: String) = Book(name, short, aliases.toList())

/** Canonical order. Positions are saved with highlights, so never reorder. */
val BOOKS: List<Book> = listOf(
    book("ఆదికాండము", "ఆది", "genesis", "gen"),
    book("నిర్గమకాండము", "నిర్గమ", "exodus", "exod", "ex"),
    book("లేవీయకాండము", "లేవీ", "leviticus", "lev"),
    book("సంఖ్యాకాండము", "సంఖ్యా", "numbers", "num"),
    book("ద్వితీయోపదేశకాండము", "ద్వితీ", "deuteronomy", "deut"),
    book("యెహోషువ", "యెహో", "joshua", "josh"),
    book("న్యాయాధిపతులు", "న్యాయా", "judges", "judg"),
    book("రూతు", "రూతు", "ruth"),
    book("1 సమూయేలు", "1 సమూ", "1 samuel", "1 sam"),
    book("2 సమూయేలు", "2 సమూ", "2 samuel", "2 sam"),
    book("1 రాజులు", "1 రాజు", "1 kings"),
    book("2 రాజులు", "2 రాజు", "2 kings"),
    book("1 దినవృత్తాంతములు", "1 దిన", "1 chronicles", "1 chr"),
    book("2 దినవృత్తాంతములు", "2 దిన", "2 chronicles", "2 chr"),
    book("ఎజ్రా", "ఎజ్రా", "ezra"),
    book("నెహెమ్యా", "నెహె", "nehemiah", "neh"),
    book("ఎస్తేరు", "ఎస్తే", "esther", "est"),
    book("యోబు", "యోబు", "job"),
    book("కీర్తనలు", "కీర్త", "psalms", "ps"),
    book("సామెతలు", "సామె", "proverbs", "prov"),
    book("ప్రసంగి", "ప్రసం", "ecclesiastes", "eccl"),
    book("పరమగీతము", "పరమ", "song of solomon", "song"),
    book("యెషయా", "యెష", "isaiah", "isa"),
    book("యిర్మీయా", "యిర్మీ", "jeremiah", "jer", "ఇర్మియా"),
    book("విలాపవాక్యములు", "విలా", "lamentations", "lam"),
    book("యెహెజ్కేలు", "యెహె", "ezekiel", "ezek"),
    book("దానియేలు", "దాని", "daniel", "dan"),
    book("హోషేయ", "హోషే", "hosea", "hos"),
    book("యోవేలు", "యోవే", "joel"),
    book("ఆమోసు", "ఆమో", "amos"),
    book("ఓబద్యా", "ఓబ", "obadiah"),
    book("యోనా", "యోనా", "jonah"),
    book("మీకా", "మీకా", "micah", "mic"),
    book("నహూము", "నహూ", "nahum", "nah"),
    book("హబక్కూకు", "హబ", "habakkuk", "hab"),
    book("జెఫన్యా", "జెఫ", "zephaniah", "zeph"),
    book("హగ్గయి", "హగ్గ", "haggai", "hag"),
    book("జెకర్యా", "జెక", "zechariah", "zech"),
    book("మలాకీ", "మలా", "malachi", "mal"),
    book("మత్తయి", "మత్త", "matthew", "matt"),
    book("మార్కు", "మార్కు", "mark"),
    book("లూకా", "లూకా", "luke"),
    book("యోహాను", "యోహా", "john", "jn"),
    book("అపొస్తలుల కార్యములు", "అపొ.కా", "acts", "అపో", "కార్యములు"),
    book("రోమీయులకు", "రోమా", "romans", "rom"),
    book("1 కొరింథీయులకు", "1 కొరిం", "1 corinthians", "1 cor"),
    book("2 కొరింథీయులకు", "2 కొరిం", "2 corinthians", "2 cor"),
    book("గలతీయులకు", "గల", "galatians", "gal"),
    book("ఎఫెసీయులకు", "ఎఫె", "ephesians", "eph"),
    book("ఫిలిప్పీయులకు", "ఫిలి", "philippians", "phil"),
    book("కొలొస్సయులకు", "కొలొ", "colossians", "col"),
    book("1 థెస్సలొనీకయులకు", "1 థెస్స", "1 thessalonians", "1 thess"),
    book("2 థెస్సలొనీకయులకు", "2 థెస్స", "2 thessalonians", "2 thess"),
    book("1 తిమోతికి", "1 తిమో", "1 timothy", "1 tim"),
    book("2 తిమోతికి", "2 తిమో", "2 timothy", "2 tim"),
    book("తీతుకు", "తీతు", "titus"),
    book("ఫిలేమోనుకు", "ఫిలే", "philemon"),
    book("హెబ్రీయులకు", "హెబ్రీ", "hebrews", "heb"),
    book("యాకోబు", "యాకో", "james", "jas"),
    book("1 పేతురు", "1 పేతు", "1 peter", "1 pet"),
    book("2 పేతురు", "2 పేతు", "2 peter", "2 pet"),
    book("1 యోహాను", "1 యోహా", "1 john", "1 jn"),
    book("2 యోహాను", "2 యోహా", "2 john", "2 jn"),
    book("3 యోహాను", "3 యోహా", "3 john", "3 jn"),
    book("యూదా", "యూదా", "jude"),
    book("ప్రకటన గ్రంథము", "ప్రక", "revelation", "rev"),
)

/** Index of మత్తయి, the first New Testament book. */
const val FIRST_NT_BOOK = 39

private val BY_ENGLISH = BOOKS.withIndex().associate { (i, book) -> book.english to i }

/** The book My Bible calls [english], as a position in [BOOKS]. */
fun bookNamed(english: String): Int? = BY_ENGLISH[english]
