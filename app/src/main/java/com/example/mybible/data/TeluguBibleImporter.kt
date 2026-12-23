package com.example.mybible.data

import android.content.Context
import com.example.mybible.data.local.BibleDao
import com.example.mybible.data.local.VerseEntity
import com.example.mybible.ui.components.BIBLE_BOOKS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The Telugu app's Bible: the bundled Telugu text (assets/telugu) as the verses themselves, where My Bible
 * has the King James. Nothing is downloaded. The words of Christ come from assets/red_letter.txt, made
 * from the King James file's marking by tools/telugu_red_letters.py.
 */
object TeluguBibleImporter {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun importInto(
        context: Context,
        dao: BibleDao,
        onBookImported: (bookName: String, booksDone: Int, booksTotal: Int) -> Unit = { _, _, _ -> }
    ) = withContext(Dispatchers.IO) {
        val red = redLetters(context)
        BIBLE_BOOKS.forEachIndexed { index, book ->
            val verses = ArrayList<VerseEntity>()
            for ((chapter, texts) in read(context, book)) for ((number, text) in texts) {
                // Both columns: the pages show a verse's text, the Telugu search looks in its Telugu.
                verses += VerseEntity(book, chapter, number, text, text, "$book $chapter:$number" in red)
            }
            dao.insertVerses(verses)
            onBookImported(book, index + 1, BIBLE_BOOKS.size)
        }
    }

    /** [book]'s bundled verses: chapter, then verse, to its words. */
    fun read(context: Context, book: String): Map<Int, Map<Int, String>> {
        val root = json.parseToJsonElement(context.assets.open("telugu/$book.json").bufferedReader().use { it.readText() })
        return root.jsonObject.getValue("chapters").jsonArray.associate { c ->
            c.jsonObject.getValue("chapter").jsonPrimitive.content.toInt() to c.jsonObject.getValue("verses").jsonArray.associate { v ->
                v.jsonObject.getValue("verse").jsonPrimitive.content.toInt() to v.jsonObject.getValue("text").jsonPrimitive.content
            }.filterValues { it.isNotBlank() }
        }
    }

    // "Matthew 5:3-12,14" a line: every verse with words of Christ in it.
    private fun redLetters(context: Context): Set<String> {
        val out = HashSet<String>()
        context.assets.open("red_letter.txt").bufferedReader().forEachLine { line ->
            val chapter = line.substringBefore(':')
            for (run in line.substringAfter(':').split(',')) {
                val first = run.substringBefore('-').toInt()
                for (n in first..run.substringAfter('-').toInt()) out += "$chapter:$n"
            }
        }
        return out
    }
}
