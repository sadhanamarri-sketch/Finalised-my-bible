package com.example.mybible.search

/**
 * Telugu words as they sound, so that one word's spellings come out the same or nearly: గొర్రె and గొఱ్ఱె, ప్రార్ధన and
 * ప్రార్థన, యెహోవా and ఎహొవ. Sounds are Telugu letters, as [codes] numbers them, and how far two words are from each
 * other is counted in half sounds.
 */
internal object TeluguSounds {

    // Breathed letters and plain ones, long vowels and short, and letters said alike today. ా goes: అ is in every consonant.
    private val ALIKE = mapOf(
        'ఖ' to "క", 'ఘ' to "గ", 'ఛ' to "చ", 'ఝ' to "జ", 'ఠ' to "ట", 'ఢ' to "డ", 'థ' to "త", 'ధ' to "ద", 'ఫ' to "ప", 'భ' to "బ",
        'ళ' to "ల", 'ణ' to "న", 'ఞ' to "న", 'ఙ' to "గ", 'శ' to "స", 'ష' to "స", 'ఱ' to "ర",
        'ఆ' to "అ", 'ఈ' to "ఇ", 'ఊ' to "ఉ", 'ఏ' to "ఎ", 'ఓ' to "ఒ", 'ఐ' to "అయి", 'ఔ' to "అవు", 'ఋ' to "రు",
        'ీ' to "ి", 'ూ' to "ు", 'ే' to "ె", 'ో' to "ొ", 'ై' to "యి", 'ౌ' to "వు", 'ృ' to "్రు", 'ం' to "న్",
        'ా' to "", 'ః' to "", 'ఁ' to "", 'ఽ' to ""
    )
    private const val VIRAMA = '్'
    private const val VOWEL_SIGNS = "ిుెొ"
    private val CONSONANTS = 'క'..'హ'

    /** How [word] (as [TeluguSearch.matchKey] spells it) sounds. */
    fun of(word: String): String {
        val said = StringBuilder(word.length + 2)
        for (letter in word) ALIKE[letter]?.let { said.append(it) } ?: said.append(letter)
        val out = StringBuilder(said.length)
        var i = 0
        while (i < said.length) {
            val letter = said[i]
            val joined = letter in CONSONANTS && i + 2 < said.length && said[i + 1] == VIRAMA && said[i + 2] in CONSONANTS
            when {
                // Doubled, as one with a ్ to tell it by: పెద్ద, పేద; అబద్దం, అబద్ధము.
                joined && said[i + 2] == letter -> {
                    out.append(letter)
                    if (i + 3 == said.length || said[i + 3] != VIRAMA) out.append(VIRAMA)
                    i += 3
                }
                // మ before most consonants as న, and జ్ఞ as it's said today: సమ్సోను, జ్ఞానము.
                joined && letter == 'మ' && said[i + 2] in "కగచజటడతదపబస" -> { out.append('న'); i++ }
                joined && letter == 'జ' && said[i + 2] == 'న' -> { out.append('గ'); i++ }
                else -> { out.append(letter); i++ }
            }
        }
        // యెహోవా, ఎహోవా; యిర్మీయా, ఇర్మీయా; ఫరోహ్, ఫరో.
        if (out.startsWith("యె")) out.replace(0, 2, "ఎ") else if (out.startsWith("యి")) out.replace(0, 2, "ఇ")
        if (out.length > 3 && out.endsWith("హ్")) out.setLength(out.length - 2)
        return out.toString()
    }

    /** The letters of [sound] as numbers under [LETTERS], a vowel's the same as its sign's: మీకు ఇచ్చెను is also written మీకిచ్చెను. */
    fun codes(sound: CharSequence): ByteArray = ByteArray(sound.length) { code(sound[it]).toByte() }

    const val LETTERS = 128

    private fun code(letter: Char): Int = when (letter) {
        'ఇ' -> code('ి')
        'ఉ' -> code('ు')
        'ఎ' -> code('ె')
        'ఒ' -> code('ొ')
        else -> letter.code and (LETTERS - 1)
    }

    // Said nearly alike, or changed from the Bible's Telugu to today's: half a sound apart. జ and య are names' (బెంజమిన్,
    // బెన్యామీను), య and వ verbs' (ఇయ్యుడి, ఇవ్వండి), య and ఎ the start of యహోవా; and a short vowel said or not (నెహెమియా, నెహెమ్యా).
    private val NEARLY = listOf("కగ", "చజ", "టడ", "తద", "పబ", "టత", "డద", "జయ", "యవ", "యఎ", "నమ", "ిె", "ుొ", "ి్", "ు్")

    /** Half sounds between a letter and another in its place, at a * [LETTERS] + b. */
    val CHANGED = ByteArray(LETTERS * LETTERS) { 2 }.also { cost ->
        for (a in 0 until LETTERS) cost[a * LETTERS + a] = 0
        for (pair in NEARLY) {
            cost[code(pair[0]) * LETTERS + code(pair[1])] = 1
            cost[code(pair[1]) * LETTERS + code(pair[0])] = 1
        }
    }

    /** Half sounds for a letter one word has and the other hasn't: a vowel's sign, or the lack of one, is half a sound. */
    val LEFT_OUT = ByteArray(LETTERS) { 2 }.also { cost -> for (sign in VOWEL_SIGNS + VIRAMA) cost[code(sign)] = 1 }

    /**
     * One step of counting how far a word is from the one [typed] (its [codes]): with one more [letter] of its own, how far it
     * then is from each beginning of the typed one, put in [row] from what it was [before]. The least of them.
     */
    fun step(before: IntArray, row: IntArray, typed: ByteArray, letter: Int): Int {
        val added = LEFT_OUT[letter]
        row[0] = before[0] + added
        var least = row[0]
        for (i in 1..typed.size) {
            val changed = before[i - 1] + CHANGED[letter * LETTERS + typed[i - 1]]
            row[i] = minOf(changed, before[i] + added, row[i - 1] + LEFT_OUT[typed[i - 1].toInt()])
            if (row[i] < least) least = row[i]
        }
        return least
    }

    /** How far nothing at all is from each beginning of [typed]: where [step] starts. */
    fun start(typed: ByteArray): IntArray =
        IntArray(typed.size + 1).also { for (i in 1..typed.size) it[i] = it[i - 1] + LEFT_OUT[typed[i - 1].toInt()] }

    /** Half sounds between [typed] and [word], or a beginning of it as long. */
    fun apart(typed: String, word: String): Int {
        val codes = codes(of(typed))
        var row = start(codes)
        var before = IntArray(row.size)
        var least = Int.MAX_VALUE
        codes(of(word)).forEachIndexed { i, letter ->
            row = before.also { before = row }
            step(before, row, codes, letter.toInt())
            if (i + 1 >= codes.size) least = minOf(least, row.last())
        }
        return minOf(least, row.last())
    }

    /** Whether [word] could end before its letter [at]: not between a consonant and its vowel. */
    fun couldEnd(word: String, at: Int): Boolean =
        at == word.length || word[at] !in 'ా'..'ౖ' && word[at] !in 'ఁ'..'ః' && word[at - 1] != VIRAMA
}
