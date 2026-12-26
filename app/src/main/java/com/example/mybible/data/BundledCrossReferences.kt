package com.example.mybible.data

import com.example.mybible.data.local.CrossReferenceEntity
import com.example.mybible.ui.components.BIBLE_BOOKS

/**
 * The cross references the Telugu app carries (its assets/cross_references.bin, made by
 * tools/telugu_cross_references.py), read straight from the [file]: they're there from the first opening, with
 * no internet and nothing to wait for. My Bible downloads the same ones into Room (see [CrossReferenceImporter]).
 *
 * The file is numbers alone, in the Bible's order: how many chapters each book has, how many verses each chapter,
 * how many links each verse (a byte each); then, of every verse's links, the strongest first, the verse each goes
 * to (two bytes, its place in the Bible from 0), how many verses more it takes in (a byte), and its votes (two bytes).
 */
class BundledCrossReferences(private val file: ByteArray) {
    private var read = 0

    // The first chapter of each book, verse of each chapter and link of each verse; and at the end, how many there are.
    private val firstChapter = starts(BIBLE_BOOKS.size)
    private val firstVerse = starts(firstChapter.last())
    private val firstLink = starts(firstVerse.last())

    val size: Int = firstLink.last()
    private val targets = read
    private val more = targets + 2 * size
    private val votes = more + size

    init {
        require(file.size == votes + 2 * size) { "cross_references.bin: ${file.size} bytes, not ${votes + 2 * size}" }
    }

    private fun starts(count: Int) = IntArray(count + 1).also { for (i in 0 until count) it[i + 1] = it[i] + byte(read++) }

    private fun byte(at: Int) = file[at].toInt() and 0xFF
    private fun twoBytes(at: Int) = byte(at) shl 8 or byte(at + 1)

    /** The links from [book] [chapter]:[verse], strongest first. */
    fun from(book: String, chapter: Int, verse: Int): List<CrossReferenceEntity> {
        val at = versesOf(book, chapter).let { if (verse in 1..it.count()) it.first + verse - 1 else return emptyList() }
        return (firstLink[at] until firstLink[at + 1]).map { link ->
            val target = twoBytes(targets + 2 * link)
            val toChapter = holding(firstVerse, target)
            val toBook = holding(firstChapter, toChapter)
            val toVerse = target - firstVerse[toChapter] + 1
            CrossReferenceEntity(
                book, chapter, verse,
                BIBLE_BOOKS[toBook], toChapter - firstChapter[toBook] + 1, toVerse, toVerse + byte(more + link),
                votes = twoBytes(votes + 2 * link)
            )
        }
    }

    /** The verses of [book] [chapter] that have any. */
    fun versesIn(book: String, chapter: Int): Set<Int> {
        val verses = versesOf(book, chapter)
        return verses.filter { firstLink[it + 1] > firstLink[it] }.mapTo(HashSet()) { it - verses.first + 1 }
    }

    /** The places in the Bible of [book] [chapter]'s verses: none, if there's no such chapter. */
    private fun versesOf(book: String, chapter: Int): IntRange {
        val b = BIBLE_BOOKS.indexOf(book)
        if (b < 0 || chapter !in 1..firstChapter[b + 1] - firstChapter[b]) return IntRange.EMPTY
        val c = firstChapter[b] + chapter - 1
        return firstVerse[c] until firstVerse[c + 1]
    }

    /** Which of those starting at [starts] has [place] in it. */
    private fun holding(starts: IntArray, place: Int): Int = starts.binarySearch(place).let { if (it >= 0) it else -it - 2 }
}
