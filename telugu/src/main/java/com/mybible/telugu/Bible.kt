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
 * File formats are described in tools/build-telugu-assets.py.
 */
class Bible private constructor(
    private val verses: Array<String>,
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

    fun text(verse: Int): String = verses[verse]

    fun chaptersIn(book: Int): Int = bookStart[book + 1] - bookStart[book]

    /** Global chapter number, 0..1188. */
    fun chapterNumber(book: Int, chapter: Int): Int = bookStart[book] + chapter - 1

    fun chapterOf(verse: Int): Int = floorIndex(chapterStart, verse)

    fun versesIn(globalChapter: Int): IntRange =
        chapterStart[globalChapter] until chapterStart[globalChapter + 1]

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

    fun label(verse: Int, extra: Int = 0): String {
        val from = ref(verse)
        val start = "${BOOKS[from.book].name} ${from.chapter}:${from.verse}"
        if (extra == 0) return start
        val to = ref(verse + extra)
        return if (to.chapter == from.chapter) "$start-${to.verse}" else "$start-${to.chapter}:${to.verse}"
    }

    fun crossRefCount(verse: Int): Int = refStart[verse + 1] - refStart[verse]

    /** Most relevant first. */
    fun crossRefs(verse: Int): List<CrossRef> = (refStart[verse] until refStart[verse + 1]).map {
        CrossRef(refTarget[it].code, refExtra[it].toInt() and 0xFF)
    }

    companion object {
        fun load(textFile: InputStream, refFile: InputStream): Bible {
            val bookStart = IntArray(BOOKS.size + 1)
            val chapters = ArrayList<Int>(1200)
            val verses: Array<String>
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
                verses = Array(total) { reader.readLine() }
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
            return Bible(verses, bookStart, chapters.toIntArray(), refStart, targets, extras)
        }

        private fun floorIndex(starts: IntArray, value: Int): Int {
            val found = starts.binarySearch(value)
            return if (found >= 0) found else -found - 2
        }
    }
}
