package com.example.mybible.data

import android.content.Context
import android.content.res.AssetManager
import androidx.core.app.NotificationManagerCompat
import androidx.work.WorkManager
import com.example.mybible.model.CrossReference
import com.example.mybible.model.DictionaryMeaning
import com.example.mybible.model.GreekWord
import com.example.mybible.model.HebrewWord
import com.example.mybible.model.LexiconEntry
import com.example.mybible.model.Verse
import com.example.mybible.ui.components.BIBLE_BOOKS
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * The Bible and what's shown beside it: the King James and the Telugu, the Greek and Hebrew words, the cross
 * references and the dictionaries. They come with the app (assets/bible, made by tools/bible) and are read where
 * they are, a chapter or an entry at a time: nothing to download, and nothing more kept on the phone.
 */
class BibleData(private val open: (name: String) -> ByteBuffer) {
    constructor(context: Context) : this({ name -> mapped(context.assets, "bible/$name.pack") })

    private val english by lazy { Pack(open("english")) }
    private val telugu by lazy { Pack(open("telugu")) }
    private val greek by lazy { Pack(open("greek")) }
    private val hebrew by lazy { Pack(open("hebrew")) }
    private val links by lazy { Pack(open("links")) }
    private val strongs by lazy { Pack(open("strongs")) }
    private val webster by lazy { Pack(open("webster")) }

    /** How many verses each chapter has, by book: Genesis to [31, 25, 24…]. */
    val verseCounts: Map<String, List<Int>> by lazy {
        BIBLE_BOOKS.zip(english.text(VERSE_COUNTS)!!.split('\n').map { book -> book.split(' ').map(String::toInt) }).toMap()
    }

    // The chapters whose English was read last: lists of verses (highlights, links) keep asking for the same few.
    private val recent = object : LinkedHashMap<Int, List<Verse>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Int, List<Verse>>) = size > 24
    }

    /** [book] [chapter]'s verses in English only; none when there's no such chapter. */
    fun english(book: String, chapter: Int): List<Verse> {
        val key = keyOf(book, chapter)
        synchronized(recent) { recent[key] }?.let { return it }
        val verses = versesOf(key, english.text(key) ?: return emptyList())
        synchronized(recent) { recent[key] = verses }
        return verses
    }

    /** [book] [chapter]'s verses in English and Telugu. */
    fun verses(book: String, chapter: Int): List<Verse> {
        val lines = telugu.text(keyOf(book, chapter))?.split('\n').orEmpty()
        return english(book, chapter).mapIndexed { i, verse -> verse.copy(teluguText = lines.getOrNull(i)?.ifEmpty { null }) }
    }

    /** [book] [chapter] as the Reader shows it, with its Greek or Hebrew words, and with its Telugu if [withTelugu]. */
    fun chapter(book: String, chapter: Int, withTelugu: Boolean): List<Verse> {
        val greek = greekWords(book, chapter)
        val hebrew = hebrewWords(book, chapter)
        return (if (withTelugu) verses(book, chapter) else english(book, chapter)).map {
            it.copy(greekWords = greek[it.number], hebrewWords = hebrew[it.number])
        }
    }

    /** Every verse in English, in Bible order. */
    fun everyVerse(): List<Verse> {
        val out = ArrayList<Verse>(31_102)
        english.forEachText { key, text -> if (key != VERSE_COUNTS) out += versesOf(key, text) }
        return out
    }

    /**
     * The verses with any of [words], or a part of one, in their Telugu, in Bible order. The invisible joiners the
     * text has in a few words (between the halves of బేత్‌హోరోను) don't count: what's typed doesn't have them.
     */
    fun teluguWith(words: List<String>): List<Verse> {
        val out = ArrayList<Verse>()
        telugu.forEachText { key, text ->
            if (!text.hasAny(words)) return@forEachText
            val verses = english(BIBLE_BOOKS[key / 256], key % 256)
            text.split('\n').forEachIndexed { i, line -> if (line.hasAny(words)) out += verses[i].copy(teluguText = line) }
        }
        return out
    }

    /** A New Testament chapter's Greek words, by verse. */
    fun greekWords(book: String, chapter: Int): Map<Int, List<GreekWord>> =
        words(greek, book, chapter) { (word, sound, gloss, strongs, form) -> GreekWord(word, sound, gloss, strongs, form) }

    /** An Old Testament chapter's Hebrew (or Aramaic) words, by verse; a psalm's title is verse 0. */
    fun hebrewWords(book: String, chapter: Int): Map<Int, List<HebrewWord>> =
        words(hebrew, book, chapter) { (word, sound, gloss, strongs, form) -> HebrewWord(word, sound, gloss, strongs, form) }

    /** The cross references of [book] [chapter]:[verse], those with most votes first. */
    fun links(book: String, chapter: Int, verse: Int): List<CrossReference> {
        val part = links.bytes(keyOf(book, chapter)) ?: return emptyList()
        val verses = part.byte(0)
        val at = (0 until verses).firstOrNull { part.byte(1 + 2 * it) == verse } ?: return emptyList()
        // The links of all the chapter's verses are in columns, one after another: this verse's come after those before.
        val counts = (0 until verses).map { part.byte(2 + 2 * it) }
        val all = counts.sum()
        val before = counts.take(at).sum()
        fun cell(column: Int, row: Int) = part.byte(1 + 2 * verses + column * all + before + row)
        return List(counts[at]) { row ->
            CrossReference(
                toBook = BIBLE_BOOKS[cell(0, row)],
                toChapter = cell(1, row),
                toVerse = cell(2, row),
                toVerseEnd = cell(2, row) + cell(3, row),
                votes = cell(4, row) + 256 * cell(5, row)
            )
        }
    }

    /** The verses of [book] [chapter] that have cross references. */
    fun versesWithLinks(book: String, chapter: Int): Set<Int> {
        val part = links.bytes(keyOf(book, chapter)) ?: return emptySet()
        return (0 until part.byte(0)).mapTo(HashSet()) { part.byte(1 + 2 * it) }
    }

    /** The dictionary's entry for a Greek or Hebrew word, by its Strong's number (G0026, H7225G), or its number's first. */
    fun lexicon(number: String): LexiconEntry? {
        val plain = Regex("^[GH]\\d+").find(number)?.value ?: return null
        val entries = strongs.text(plain.drop(1).toInt() / 100 + if (plain[0] == 'H') HEBREW else 0) ?: return null
        val cells = (entries.lineAt("$number\t") ?: entries.lineAt(plain) ?: return null).split('\t')
        return LexiconEntry(cells[1], cells[2], cells[3], cells[4].replace('\r', '\n'), cells[5].replace('\r', '\n'))
    }

    /** What Webster's 1828 dictionary says of [word], given in small letters, a to z. */
    fun webster(word: String): DictionaryMeaning? {
        if (word.isEmpty() || word.any { it !in 'a'..'z' }) return null
        val entries = webster.text((word[0] - 'a') * 27 + (word.getOrNull(1)?.let { it - 'a' + 1 } ?: 0))
        val cells = entries?.lineAt("$word\t")?.split('\t') ?: return null
        return DictionaryMeaning(partOfSpeech = cells[1], definitions = cells.drop(2))
    }

    // A chapter's part of a pack; one no pack has when there's no such book or chapter.
    private fun keyOf(book: String, chapter: Int): Int {
        val index = BIBLE_BOOKS.indexOf(book)
        return if (index < 0 || chapter !in 1..255) NO_CHAPTER else index * 256 + chapter
    }

    private fun versesOf(key: Int, text: String): List<Verse> = text.split('\n').mapIndexed { i, line ->
        Verse(BIBLE_BOOKS[key / 256], key % 256, i + 1, line.removePrefix(RED), isRedLetter = line.startsWith(RED))
    }

    private fun <T> words(pack: Pack, book: String, chapter: Int, word: (List<String>) -> T): Map<Int, List<T>> {
        val out = HashMap<Int, List<T>>()
        var verse = ArrayList<T>()
        for (line in pack.text(keyOf(book, chapter))?.split('\n').orEmpty()) {
            val cells = line.split('\t')
            if (cells.size > 1) verse += word(cells) else verse = ArrayList<T>().also { out[line.toInt()] = it }
        }
        return out
    }

    private fun ByteArray.byte(at: Int): Int = this[at].toInt() and 0xFF

    private fun String.hasAny(words: List<String>): Boolean {
        val plain = if (any { it in JOINERS }) filter { it !in JOINERS } else this
        return words.any { it in plain }
    }

    // The line of this text that starts with [start].
    private fun String.lineAt(start: String): String? {
        val at = if (startsWith(start)) 0 else indexOf("\n$start") + 1
        if (at == 0 && !startsWith(start)) return null
        return substring(at, indexOf('\n', at).let { if (it < 0) length else it })
    }

    companion object {
        private const val VERSE_COUNTS = 0
        private const val NO_CHAPTER = -2
        private const val HEBREW = 1000

        // A verse with words of Jesus starts with it.
        private const val RED = "*"
        private const val JOINERS = "\u200C\u00AD"

        // The app's own file, read where it is in the app; whole only if it had been compressed there.
        private fun mapped(assets: AssetManager, name: String): ByteBuffer = try {
            assets.openFd(name).use { file ->
                FileInputStream(file.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, file.startOffset, file.length)
            }
        } catch (e: IOException) {
            ByteBuffer.wrap(assets.open(name).use { it.readBytes() })
        }

        /**
         * Frees what the app kept when it still downloaded the Bible: 108 MB of it in a database (notes and studied
         * verses have their own, UserDatabase), the chapters kept as files until it was in, and the work and the
         * notification that brought it.
         */
        fun removeDownloaded(context: Context) {
            if (!context.getDatabasePath(OLD_DATABASE).exists()) return
            WorkManager.getInstance(context).cancelUniqueWork(OLD_WORK)
            NotificationManagerCompat.from(context).deleteNotificationChannel(OLD_WORK)
            context.cacheDir.listFiles { file -> file.name.startsWith("kjv_") }?.forEach { it.delete() }
            context.getSharedPreferences("my_bible_prefs", Context.MODE_PRIVATE).edit()
                .remove("telugu_data_version").remove("cross_reference_data_version").apply()
            // Last, so that it's all done again if the app is stopped before.
            context.deleteDatabase(OLD_DATABASE)
        }

        private const val OLD_DATABASE = "my_bible.db"
        private const val OLD_WORK = "bible_data_import"
    }
}
