package com.mybible.telugu

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream

/** Zero-based book; one-based chapter and verse. */
data class Ref(val book: Int, val chapter: Int, val verse: Int)

/** A passage of [extra] + 1 consecutive verses starting at [verse]. */
data class CrossRef(val verse: Int, val extra: Int)

/**
 * The whole Bible, held in memory. A verse is identified everywhere by its
 * position in canonical order (0..31100); [ref] and [indexOf] translate.
 *
 * The Telugu prints some verses as one (Genesis 1:17–18). The app shows, marks,
 * finds and reads such a group as a single verse, known by its [first]; [text],
 * [label] and [crossRefs] of any verse in it are the whole group's.
 *
 * File formats are described in tools/build-telugu-assets.py.
 */
class Bible private constructor(
    private val verses: Array<String>,
    /** For each verse, how far back the first of its group is, and how far on the last. */
    private val back: ByteArray,
    private val on: ByteArray,
    /** First chapter (global number) of each book, plus a final end marker. */
    private val bookStart: IntArray,
    /** First verse of each chapter (global number), plus a final end marker. */
    private val chapterStart: IntArray,
    private val refStart: IntArray,
    private val refTarget: CharArray,
    private val refExtra: ByteArray,
) {
    val size: Int get() = verses.size
    val chapterCount: Int get() = chapterStart.size - 1

    fun first(verse: Int): Int = verse - back[verse]

    fun last(verse: Int): Int = verse + on[verse]

    fun text(verse: Int): String = verses[first(verse)]

    fun chaptersIn(book: Int): Int = bookStart[book + 1] - bookStart[book]

    /** Global chapter number, 0..1188. */
    fun chapterNumber(book: Int, chapter: Int): Int = bookStart[book] + chapter - 1

    fun chapterOf(verse: Int): Int = floorIndex(chapterStart, verse)

    fun versesIn(globalChapter: Int): IntRange =
        chapterStart[globalChapter] until chapterStart[globalChapter + 1]

    /** The verses of a chapter as the app shows them: a group once, by its first. */
    fun shownIn(globalChapter: Int): List<Int> = versesIn(globalChapter).filter { back[it].toInt() == 0 }

    fun shownIn(verses: IntRange): List<Int> = verses.filter { back[it].toInt() == 0 || it == verses.first }

    fun ref(verse: Int): Ref {
        val chapter = chapterOf(verse)
        val book = floorIndex(bookStart, chapter)
        return Ref(book, chapter - bookStart[book] + 1, verse - chapterStart[chapter] + 1)
    }

    fun indexOf(book: Int, chapter: Int, verse: Int = 1): Int? {
        if (book !in BOOKS.indices || chapter !in 1..chaptersIn(book)) return null
        val range = versesIn(chapterNumber(book, chapter))
        return (range.first + verse - 1).takeIf { verse >= 1 && it in range }
    }

    /** "యోహాను 3". */
    fun chapterLabel(globalChapter: Int): String =
        ref(chapterStart[globalChapter]).run { "${BOOKS[book].name} $chapter" }

    /** The number printed beside a verse: "16", or a group's "17–18". */
    fun number(verse: Int): String {
        val from = ref(first(verse)).verse
        val count = last(verse) - first(verse)
        return if (count == 0) "$from" else "$from–${from + count}"
    }

    /** "యోహాను 3:16"; for a passage or a group, "యోహాను 3:16–18". */
    fun label(verse: Int, extra: Int = 0): String {
        val from = ref(first(verse))
        val start = "${BOOKS[from.book].name} ${from.chapter}:${from.verse}"
        val end = last(verse + extra)
        if (end == first(verse)) return start
        val to = ref(end)
        return if (to.chapter == from.chapter) "$start–${to.verse}" else "$start–${to.chapter}:${to.verse}"
    }

    fun crossRefCount(verse: Int): Int = first(verse).let { refStart[it + 1] - refStart[it] }

    /** Most relevant first. */
    fun crossRefs(verse: Int): List<CrossRef> = first(verse).let { v ->
        (refStart[v] until refStart[v + 1]).map { CrossRef(refTarget[it].code, refExtra[it].toInt() and 0xFF) }
    }

    companion object {
        fun load(textFile: InputStream, refFile: InputStream): Bible {
            val bookStart = IntArray(BOOKS.size + 1)
            val chapters = ArrayList<Int>(1200)
            val verses: Array<String>
            val back: ByteArray
            val on: ByteArray
            var total = 0
            textFile.bufferedReader(Charsets.UTF_8).use { reader ->
                for (b in BOOKS.indices) {
                    bookStart[b] = chapters.size
                    for (count in reader.readLine().split(',')) {
                        chapters += total
                        total += count.toInt()
                    }
                }
                bookStart[BOOKS.size] = chapters.size
                chapters += total
                back = ByteArray(total)
                on = ByteArray(total)
                verses = Array(total) { v ->
                    val line = reader.readLine()
                    val tab = line.indexOf('\t')
                    if (tab < 0) return@Array line
                    val count = line.substring(tab + 1).toInt()
                    for (i in 0 until count) {
                        back[v + i] = i.toByte()
                        on[v + i] = (count - 1 - i).toByte()
                    }
                    line.substring(0, tab)
                }
            }

            val refStart = IntArray(total + 1)
            val targets: CharArray
            val extras: ByteArray
            DataInputStream(BufferedInputStream(refFile, 1 shl 16)).use { data ->
                for (v in 0 until total) refStart[v + 1] = refStart[v] + data.readUnsignedShort()
                targets = CharArray(refStart[total])
                extras = ByteArray(refStart[total])
                for (i in targets.indices) {
                    targets[i] = data.readChar()
                    extras[i] = data.readByte()
                }
            }
            return Bible(verses, back, on, bookStart, chapters.toIntArray(), refStart, targets, extras)
        }

        private fun floorIndex(starts: IntArray, value: Int): Int {
            val found = starts.binarySearch(value)
            return if (found >= 0) found else -found - 2
        }
    }
}
