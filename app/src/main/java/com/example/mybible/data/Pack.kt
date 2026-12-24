package com.example.mybible.data

import java.nio.Buffer
import java.nio.ByteBuffer
import java.util.zip.Inflater

/**
 * A file cut in parts, each compressed on its own, so one is read without the rest: a chapter, or a dictionary's
 * words with the same first letters. tools/bible/make_bible_data.py writes them, and tells how they're laid out.
 * Safe to read from several threads at once.
 */
class Pack(private val file: ByteBuffer) {
    // The text's characters: the first 248 are a byte in it, the others two.
    private val letters: CharArray
    private val keys: IntArray
    private val sizes: IntArray
    private val starts: IntArray

    // The text's commonest words and phrases, which its parts are compressed against.
    private val wordList: ByteArray?

    init {
        val head = file.duplicate()
        require(head.int == MAGIC) { "Not a pack" }
        val parts = head.int
        letters = CharArray(head.int) { head.char }
        keys = IntArray(parts)
        sizes = IntArray(parts)
        starts = IntArray(parts + 1)
        for (i in 0 until parts) {
            keys[i] = head.int
            sizes[i] = head.int
            starts[i] = head.int
        }
        starts[parts] = file.limit()
        wordList = if (keys.firstOrNull() == WORD_LIST) unpacking { it.unpack(0, null) } else null
    }

    /** Part [key]'s text; null when there's no such part. */
    fun text(key: Int): String? = bytes(key)?.let(::decode)

    /** Part [key] as it is, in a pack of bytes; null when there's no such part. */
    fun bytes(key: Int): ByteArray? {
        val at = keys.binarySearch(key)
        return if (at < 0) null else unpacking { it.unpack(at, wordList) }
    }

    /** Every part's text, in order of its key. */
    fun forEachText(action: (key: Int, text: String) -> Unit) = unpacking { inflater ->
        for (at in keys.indices) {
            if (keys[at] != WORD_LIST) action(keys[at], decode(inflater.unpack(at, wordList)))
        }
    }

    private inline fun <T> unpacking(use: (Inflater) -> T): T {
        val inflater = Inflater()
        try {
            return use(inflater)
        } finally {
            inflater.end()
        }
    }

    private fun Inflater.unpack(at: Int, words: ByteArray?): ByteArray {
        val packed = ByteArray(starts[at + 1] - starts[at])
        val from = file.duplicate()
        // As a Buffer: ByteBuffer has a position() of its own only from Android 9 on.
        (from as Buffer).position(starts[at])
        from.get(packed)
        val out = ByteArray(sizes[at])
        reset()
        setInput(packed)
        var done = 0
        while (done < out.size) {
            val more = inflate(out, done, out.size - done)
            if (more == 0) {
                check(words != null && needsDictionary()) { "Part ${keys[at]} can't be read" }
                setDictionary(words)
            }
            done += more
        }
        return out
    }

    private fun decode(bytes: ByteArray): String {
        val chars = CharArray(bytes.size)
        var length = 0
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i++].toInt() and 0xFF
            chars[length++] = letters[if (b >= 8) b - 8 else ONE_BYTE + b * 256 + (bytes[i++].toInt() and 0xFF)]
        }
        return String(chars, 0, length)
    }

    private companion object {
        const val MAGIC = 0x5041434B    // "PACK"
        const val WORD_LIST = -1
        const val ONE_BYTE = 248
    }
}
