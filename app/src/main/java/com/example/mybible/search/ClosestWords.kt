package com.example.mybible.search

import kotlin.math.log10
import kotlin.math.min

/**
 * The Telugu Bible's words by their sound, for the Telugu app's searches that find nothing as they're typed or said:
 * అబ్రహం is its అబ్రాహాము, స్తుతించండి its స్తుతించుడి, గొర్రెలు its గొఱ్ఱెలు. [to] gives what sounds nearest.
 *
 * Made from the text of every verse, once per app run (see BibleRepository.closestWords).
 */
class ClosestWords(verses: List<String>) {

    // The Bible's different words, in order: word w is spelled[w], there times[w + 1] - times[w] times. Its sound is
    // sounds[at[w] until at[w + 1]], the first shared[w] letters of it as in the word before it.
    private val spelled: Array<String>
    private val times: IntArray
    private val sounds: ByteArray
    private val at: IntArray
    private val shared: IntArray
    // The words of verse v, in its order: said[from[v] until from[v + 1]].
    private val said: IntArray
    private val from = IntArray(verses.size + 1)

    init {
        val numbers = HashMap<String, Int>(1 shl 17)
        var all = IntArray(1 shl 19)
        var n = 0
        verses.forEachIndexed { v, text ->
            for (word in TeluguSearch.wordsIn(text)) {
                if (n == all.size) all = all.copyOf(n * 2)
                all[n++] = numbers.getOrPut(word) { numbers.size }
            }
            from[v + 1] = n
        }
        spelled = numbers.keys.sorted().toTypedArray()
        val inOrder = IntArray(spelled.size)
        for (w in spelled.indices) inOrder[numbers.getValue(spelled[w])] = w
        said = IntArray(n) { inOrder[all[it]] }
        times = IntArray(spelled.size + 1)
        for (w in said) times[w + 1]++
        for (w in spelled.indices) times[w + 1] += times[w]
        val letters = StringBuilder(spelled.size * 10)
        at = IntArray(spelled.size + 1)
        for (w in spelled.indices) at[w + 1] = letters.append(TeluguSounds.of(spelled[w])).length
        sounds = TeluguSounds.codes(letters)
        shared = IntArray(spelled.size) { w ->
            if (w == 0) 0 else (0 until min(at[w] - at[w - 1], at[w + 1] - at[w])).firstOrNull { sounds[at[w - 1] + it] != sounds[at[w] + it] }
                ?: min(at[w] - at[w - 1], at[w + 1] - at[w])
        }
    }

    /** Something of the Bible's near to what was typed: [words], [off] half sounds from it, of [size] sounds; there [times] times. The least [rank] is the nearest. */
    internal class Near(val words: List<String>, val off: Int, val size: Int, val rank: Double, val times: Int) {
        val text get() = words.joinToString(" ")
        val isNear get() = off <= size * if (size < LONG) FURTHEST else FURTHEST_LONG
    }

    /** What's nearest to [query] in the Bible, and what's nearly as near, [MOST] at most. None when nothing's near. */
    fun to(query: String): List<String> = near(query).map { it.text }

    /** Each word of [query] by itself, as the Bible has it or as the nearest it has; not those that nothing's near. */
    fun each(query: String): List<String> =
        TeluguSearch.wordsOf(query).take(MOST_TYPED).mapNotNull { word -> if (own(word).isEmpty()) best(one(word)).firstOrNull()?.text else word }.distinct()

    internal fun near(query: String): List<Near> {
        val words = TeluguSearch.wordsIn(query)
        val typed = words.distinct().take(MOST_TYPED)
        if (typed.isEmpty()) return emptyList()
        if (typed.size == 1) {
            val one = one(typed[0])
            val nearest = one.firstOrNull { it.isNear }
            if (nearest?.off == 0) return best(one)
            // Or what the Bible has as two words (తీర్పుతీర్చకండి), when that's nearer.
            return best(one + rows(listOf(Typed(typed[0]))).filter { nearest == null || it.rank < nearest.rank && it.off < nearest.off })
        }
        val each = typed.map(::Typed)
        val found = best(together(each, 0) + rows(words.map { word -> each.firstOrNull { it.word == word } ?: Typed(word) }))
        return if (found.isNotEmpty() || typed.size < 3) found else best(together(each, typed.size / 3))
    }

    // The nearest of [found], and the next, those nearly as near: no other forms of a word that's there already (అబ్రాహామునకు), nor
    // the same words parted otherwise.
    private fun best(found: List<Near>): List<Near> {
        val out = ArrayList<Near>()
        for (next in found.sortedBy { it.rank }) {
            if (!next.isNear) continue
            val same = out.indexOfFirst { stem(next).startsWith(stem(it)) || stem(it).startsWith(stem(next)) }
            if (same >= 0) out[same] = withForm(out[same], next)
            else if (out.isEmpty() || out.size < MOST && next.rank <= out[0].rank + NEARLY_AS_NEAR) out += next
        }
        return out
    }

    // The sound of all of [near]; of one word, without its last letter, a vowel mostly: దావీదు, దావీదా.
    private fun stem(near: Near): String {
        val sound = near.words.joinToString("") { TeluguSounds.of(it) }
        return if (near.words.size == 1 && sound.length > 3) sound.dropLast(1) else sound
    }

    // A word there only a few times, with others as near that a search for it wouldn't find (గబ్రియేలూ, గబ్రియేలును): what they both begin with.
    private fun withForm(near: Near, form: Near): Near {
        if (near.words.size > 1 || form.words.size > 1 || near.times >= RARE || form.off != near.off) return near
        val both = near.text.commonPrefixWith(form.text)
        val times = timesOf(both)
        return if (times < 2 * near.times || both.endsWith('్') || !TeluguSounds.of(both).startsWith(stem(near))) near
        else Near(listOf(both), near.off, near.size, near.rank, times)
    }

    // ---- the words ----

    private fun firstFrom(word: String): Int = spelled.binarySearch(word).let { if (it < 0) -it - 1 else it }

    // The words that start with [start].
    private fun startingWith(start: String): IntRange = firstFrom(start) until firstFrom(start + '\uFFFF')

    private fun timesOf(start: String): Int = startingWith(start).let { if (it.isEmpty()) 0 else times[it.last + 1] - times[it.first] }

    // [word] as typed, when words of the Bible start with it, and what it's told to be, that last: what an ordinary search finds it by.
    private fun own(word: String): List<String> =
        (TeluguSearch.formsOf(word) + listOfNotNull(TodaysTelugu.told(word))).filter { !startingWith(it).isEmpty() }

    /**
     * Calls [found] with each of the Bible's words that starts within [limit] half sounds of [sound], how many it is
     * off by, and how many more sounds it has. What words start with alike is worked out once, and those that start too
     * differently are passed over.
     */
    private inline fun eachNear(sound: String, limit: Int, found: (w: Int, off: Int, left: Int) -> Unit) {
        val typed = TeluguSounds.codes(sound)
        val m = typed.size
        // table[d][i]: how far the word's first d sounds are from the first i typed.
        val table = ArrayList<IntArray>()
        table += TeluguSounds.start(typed)
        var ready = 0
        var tooFar = false
        for (w in spelled.indices) {
            if (shared[w] < ready) {
                ready = shared[w]
                tooFar = false
            }
            val length = at[w + 1] - at[w]
            while (!tooFar && ready < length) {
                val before = table[ready]
                if (table.size == ++ready) table += IntArray(m + 1)
                tooFar = TeluguSounds.step(before, table[ready], typed, sounds[at[w] + ready - 1].toInt()) > limit
            }
            var off = Int.MAX_VALUE
            var left = 0
            for (d in maxOf(1, m - limit)..min(ready, length)) {
                val cost = table[d][m]
                if (cost <= limit && (off == Int.MAX_VALUE || cost + min(length - d, MOST_LEFT) <= off + min(left, MOST_LEFT))) {
                    off = cost
                    left = length - d
                }
            }
            if (off != Int.MAX_VALUE) found(w, off, left)
        }
    }

    // Word [w] for [typed], or as much of it as was typed when only its ending wasn't: when that much is a word too (యోసేపు of
    // యోసేపునకు), or is the same but for its spelling and ends alike (అపోస్తలుడు, the అపొస్తలుడు of అపొస్తలుడును).
    private fun asTyped(w: Int, typed: String, off: Int, left: Int): String {
        val word = spelled[w]
        if (left == 0) return word
        val length = at[w + 1] - at[w] - left
        for (end in 2 until word.length) if (TeluguSounds.couldEnd(word, end)) {
            val start = word.substring(0, end)
            if (TeluguSounds.of(start).length == length) return if (off == 0 && start.last() == typed.last() || spelled.binarySearch(start) >= 0) start else word
        }
        return word
    }

    // ---- one word ----

    private fun one(word: String): List<Near> {
        TodaysTelugu.told(word)?.let { return listOf(Near(listOf(it), 0, 1, 0.0, timesOf(it))) }
        val nearest = HashMap<String, Near>()
        for (way in TodaysTelugu.waysOf(word)) {
            val size = way.sound.length
            if (size < SHORTEST) continue
            eachNear(way.sound, if (way.exactly) EXACTLY else (size * FURTHEST).toInt()) { w, off, left ->
                if (left > size * MOST_ADDED) return@eachNear
                val text = asTyped(w, word, off, left)
                // Of words that sound the same, the one spelled more like it (వడ్డీ: వడ్డి, not వాడి).
                val spelling = if (off == 0) SPELLING * lettersApart(way.word, text) / text.length else 0.0
                val times = timesOf(text)
                val rank = 8.0 * (off + way.off + min(left, MOST_LEFT)) / size + spelling - COMMON * log10(times.toDouble())
                if (rank < (nearest[text]?.rank ?: Double.MAX_VALUE)) nearest[text] = Near(listOf(text), off + way.off, size, rank, times)
            }
        }
        return nearest.values.sortedBy { it.rank }.take(MOST_RANKED)
    }

    // How many letters are to be changed, added or taken out to make [a] of [b].
    private fun lettersApart(a: String, b: String): Int {
        val row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var corner = row[0]
            row[0] = i
            for (j in 1..b.length) {
                val above = row[j]
                row[j] = min(corner + (if (a[i - 1] == b[j - 1]) 0 else 1), min(above, row[j - 1]) + 1)
                corner = above
            }
        }
        return row[b.length]
    }

    // ---- several words, anywhere in a verse ----

    // One of several words typed.
    private inner class Typed(val word: String) {
        val own = own(word)
        private val ways = TodaysTelugu.waysOf(word)
        /**
         * How far each of the Bible's words is from it, its ending counted; [NOT_NEAR] for most. When the Bible has it as it is,
         * that, what sounds the same (కర్ర, కఱ్ఱ) and its other cases (శిష్యులు, శిష్యులను) only.
         */
        val far = ByteArray(spelled.size) { NOT_NEAR }
        /** As the Bible would have it, as near as can be told. */
        var likely = own.lastOrNull() ?: ways.last { it.off == 0 }.word
            private set
        val sound get() = TeluguSounds.of(likely)

        init {
            for (way in ways) if (way.sound.length >= SHORTEST) {
                val limit = if (own.isNotEmpty()) (if (way.exactly || way.sound.length < LONG_ENOUGH) 0 else 1) else if (way.exactly) EXACTLY else (way.sound.length * FURTHEST).toInt()
                eachNear(way.sound, limit) { w, off, left ->
                    val cost = (off + way.off) * 2 + min(left, MOST_LEFT) + (if (own.isEmpty()) 0 else 1)
                    if (cost < far[w]) far[w] = cost.toByte()
                    if (own.isEmpty() && off + way.off == 0) likely = way.word
                }
            }
            for (start in own) {
                if (start.length >= TeluguSearch.MIN_INSIDE_LENGTH) for (w in spelled.indices) if (far[w] > INSIDE && spelled[w].indexOf(start) > 0) far[w] = INSIDE
                for (w in startingWith(start)) far[w] = min(spelled[w].length - start.length, MOST_LEFT).toByte()
            }
        }

        /** What to look for when the Bible's word [w] is to stand for it, and how far off that is. */
        fun textFor(w: Int): Pair<String, Int> {
            own.firstOrNull { it in spelled[w] }?.let { return it to 0 }
            var best: Pair<String, Int>? = null
            var least = Int.MAX_VALUE
            for (way in ways) {
                val (off, left) = distance(TeluguSounds.codes(way.sound), w)
                val cost = (off + way.off) * 2 + min(left, MOST_LEFT)
                if (cost < least) {
                    least = cost
                    best = asTyped(w, word, off, left) to off + way.off
                }
            }
            return best!!
        }
    }

    // The Bible's words standing for those typed, -1 for one that's missing.
    private class Picked(val words: IntArray) {
        override fun equals(other: Any?) = other is Picked && words.contentEquals(other.words)
        override fun hashCode() = words.fold(0) { hash, w -> (hash xor w) * -1640531527 }
    }

    // All of the typed words in one verse, but for [missing] of them at most, each that the Bible hasn't as one near it:
    // "మోషె ప్రార్థన" is మోషే ... ప్రార్థన.
    private fun together(typed: List<Typed>, missing: Int): List<Near> {
        val size = typed.map { it.sound.length }
        val picked = IntArray(typed.size)
        // How far off the words are, and in how many verses.
        val found = HashMap<Picked, IntArray>()
        verse@ for (v in 0 until from.size - 1) {
            var cost = 0
            var without = 0
            for (i in typed.indices) {
                val far = typed[i].far
                var least = NOT_NEAR
                for (k in from[v] until from[v + 1]) if (far[said[k]] < least) {
                    least = far[said[k]]
                    picked[i] = said[k]
                }
                if (least == NOT_NEAR) {
                    if (++without > missing) continue@verse
                    picked[i] = -1
                    cost += size[i] * 4
                } else cost += least
            }
            found.getOrPut(Picked(picked.copyOf())) { intArrayOf(cost, 0) }[1]++
        }
        fun rank(cost: Int, times: Int) = 4.0 * cost / size.sum() - COMMON_TOGETHER * log10(times.toDouble())
        val texts = LinkedHashMap<List<String>, Near>()
        for ((one, it) in found.entries.sortedBy { (_, it) -> rank(it[0], it[1]) }.take(MOST_RANKED)) {
            val used = typed.indices.filter { i -> one.words[i] >= 0 }
            val each = used.map { i -> typed[i].textFor(one.words[i]) }
            val words = each.map { it.first }
            val rank = rank(it[0], it[1]) + spelledOff(used.map { i -> typed[i].likely }, words)
            texts.putIfAbsent(words, Near(words, each.sumOf { it.second }, used.sumOf { i -> size[i] }, rank, it[1]))
        }
        return texts.values.toList()
    }

    // Of words as near by their sound, those spelled more like the ones typed first.
    private fun spelledOff(typed: List<String>, words: List<String>): Double =
        words.joinToString(" ").let { SPELLING_TOGETHER * lettersApart(typed.joinToString(" "), it) / it.length }

    // How far word [w]'s start is from [typed], and how many more sounds it has.
    private fun distance(typed: ByteArray, w: Int): Pair<Int, Int> {
        var row = TeluguSounds.start(typed)
        var before = IntArray(typed.size + 1)
        val length = at[w + 1] - at[w]
        var off = Int.MAX_VALUE
        var left = 0
        for (d in 1..length) {
            row = before.also { before = row }
            TeluguSounds.step(before, row, typed, sounds[at[w] + d - 1].toInt())
            val cost = row[typed.size]
            if (off == Int.MAX_VALUE || cost + min(length - d, MOST_LEFT) <= off + min(left, MOST_LEFT)) {
                off = cost
                left = length - d
            }
        }
        return off to left
    }

    // ---- words in a row, however they're parted ----

    // The words in a row, of any verse, that sound nearest to all that was typed, spaces aside: "నిత్య జీవం", "తీర్పుతీర్చకండి".
    private fun rows(typed: List<Typed>): List<Near> {
        val sound = TeluguSounds.codes(typed.joinToString("") { it.sound }.take(LONGEST))
        if (sound.size < SHORTEST_ROW) return emptyList()
        val likely = typed.map { it.likely }
        return nearestVerses(sound).map { rowIn(it, sound) }.groupBy { it.words }.map { (words, same) ->
            Near(words, same[0].off, sound.size, same[0].rank - COMMON_TOGETHER * log10(same.size.toDouble()), same.size)
        }.sortedBy { it.rank }.take(MOST_RANKED).map { Near(it.words, it.off, it.size, it.rank + spelledOff(likely, it.words), it.times) }
    }

    // The verses with something nearest to [typed] in them, counting each letter changed, added or missing as one (Myers' way of
    // doing that for 64 letters at once): more of them than are wanted, for [rowIn] to look at closely.
    private fun nearestVerses(typed: ByteArray): List<Int> {
        val masks = LongArray(TeluguSounds.LETTERS)
        for (i in typed.indices) masks[typed[i].toInt()] = masks[typed[i].toInt()] or (1L shl i)
        val top = 1L shl (typed.size - 1)
        val score = IntArray(from.size - 1)
        for (v in score.indices) {
            var up = -1L
            var down = 0L
            var now = typed.size
            var least = now
            for (k in from[v] until from[v + 1]) for (s in at[said[k]] until at[said[k] + 1]) {
                val same = masks[sounds[s].toInt()]
                val x = same or down
                val h = (((same and up) + up) xor up) or same
                var more = down or (h or up).inv()
                var less = up and h
                if (more and top != 0L) now++ else if (less and top != 0L) now--
                if (now < least) least = now
                more = more shl 1
                less = less shl 1
                up = less or (x or more).inv()
                down = more and x
            }
            score[v] = least
        }
        val byScore = Array(typed.size + 1) { ArrayList<Int>() }
        for (v in score.indices) byScore[score[v]].let { if (it.size < CLOSELY) it += v }
        return byScore.asSequence().flatten().take(CLOSELY).toList()
    }

    private class Row(val words: List<String>, val off: Int, val rank: Double)

    // The words in a row of verse [v] nearest to [typed].
    private fun rowIn(v: Int, typed: ByteArray): Row {
        val m = typed.size
        var best = Int.MAX_VALUE
        var off = 0
        var first = 0
        var last = 0
        // For the first i letters typed: how far off, and the word it starts in.
        val row = TeluguSounds.start(typed)
        val starts = IntArray(m + 1) { from[v] }
        for (k in from[v] until from[v + 1]) {
            val word = said[k]
            for (s in at[word] until at[word + 1]) {
                val letter = sounds[s].toInt()
                val added = TeluguSounds.LEFT_OUT[letter]
                // Nothing typed yet: it may start here, best where a word does.
                var corner = if (s == at[word]) 0 else INSIDE_A_WORD
                var cornerStart = k
                row[0] = INSIDE_A_WORD
                starts[0] = k
                for (i in 1..m) {
                    val above = row[i]
                    val aboveStart = starts[i]
                    val changed = corner + TeluguSounds.CHANGED[letter * TeluguSounds.LETTERS + typed[i - 1]]
                    val extra = above + added
                    val missing = row[i - 1] + TeluguSounds.LEFT_OUT[typed[i - 1].toInt()]
                    when {
                        changed <= extra && changed <= missing -> { row[i] = changed; starts[i] = cornerStart }
                        extra <= missing -> row[i] = extra
                        else -> { row[i] = missing; starts[i] = starts[i - 1] }
                    }
                    corner = above
                    cornerStart = aboveStart
                }
                val cost = row[m] * 2 + min(at[word + 1] - 1 - s, MOST_LEFT)
                if (cost < best) {
                    best = cost
                    off = row[m]
                    first = starts[m]
                    last = k
                }
            }
        }
        return Row((first..last).map { spelled[said[it]] }, off, 4.0 * best / m)
    }

    companion object {
        /** The most it gives: the nearest, and the next two, when they're nearly as near. */
        const val MOST = 3
        private const val NEARLY_AS_NEAR = 2.5
        private const val MOST_RANKED = 20
        private const val MOST_TYPED = 8

        // How far off is still near, in half sounds for each sound typed: a third, and more in a long phrase, which wouldn't be
        // that near by chance.
        private const val FURTHEST = 0.33
        private const val FURTHEST_LONG = 0.42
        private const val LONG = 18
        // And for a beginning the Bible may have for the one typed (TodaysTelugu): as it is, or next to it.
        private const val EXACTLY = 1
        private const val SHORTEST = 2
        private const val SHORTEST_ROW = 4
        private const val LONG_ENOUGH = 5
        private const val LONGEST = 64

        // What a word has besides what was typed (its ending) counts less than a change, and how often it's in the Bible a little.
        private const val MOST_LEFT = 6
        private const val MOST_ADDED = 0.7
        private const val COMMON = 0.7
        private const val COMMON_TOGETHER = 0.3
        private const val SPELLING = 1.5
        private const val SPELLING_TOGETHER = 3.0
        private const val RARE = 5
        private const val INSIDE_A_WORD = 3
        private const val INSIDE: Byte = 8
        private const val NOT_NEAR: Byte = 127
        // How many verses to look at closely for a row of words.
        private const val CLOSELY = 150
    }
}
