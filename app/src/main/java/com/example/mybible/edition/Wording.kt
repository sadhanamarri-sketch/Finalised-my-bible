package com.example.mybible.edition

import com.example.mybible.model.TeluguBooks
import com.example.mybible.ui.components.BIBLE_BOOKS

/**
 * The Telugu app's words for My Bible's English ones, from telugu/src/main/resources/wording.txt: a line
 * each, "English = Telugu". "{}" stands for whatever changes ("Show {} verses"), itself put into Telugu
 * and set where the Telugu's own "{}" (or "{1}", "{2}", by number) is. Capitals don't matter.
 *
 * On a Tab ([onTab]) a line's "ఫోన్" (phone) is "ట్యాబ్", unless it has one of the Tab's own, which starts
 * with "Tab: ".
 */
class Wording(lines: Sequence<String>, onTab: Boolean = false) {
    private val exact = HashMap<String, String>()
    private val patterns = ArrayList<Pair<Regex, String>>()

    init {
        for (whole in lines) {
            if (whole.isBlank() || whole.startsWith("#")) continue
            val tabsOwn = whole.startsWith(TABS_OWN)
            if (tabsOwn && !onTab) continue
            val line = whole.removePrefix(TABS_OWN)
            val at = line.indexOf(" = ")
            require(at > 0) { "Not \"English = Telugu\": $line" }
            val english = line.substring(0, at).trim()
            val telugu = line.substring(at + 3).trim().let { if (onTab && !tabsOwn) it.replace("ఫోన్", "ట్యాబ్") else it }
            if ("{}" !in english) exact[english.lowercase()] = telugu
            else patterns += Regex(english.split("{}").joinToString("(.+?)") { Regex.escape(it) }, RegexOption.IGNORE_CASE) to telugu
        }
        // The wordiest first: "{} verses that other verses point to" before "{} verses".
        patterns.sortByDescending { it.first.pattern.length }
    }

    /** [text] in Telugu; what there's no wording for stays, but for the books' names in it. */
    fun of(text: String): String {
        if (text.none(::isLatin)) return text
        val plain = text.replace('\u00A0', ' ')
        val key = plain.trim().lowercase()
        exact[key]?.let { return it }
        BOOKS[key]?.let { return it }
        for ((pattern, telugu) in patterns) {
            val found = pattern.matchEntire(plain.trim()) ?: continue
            var out = telugu
            found.groupValues.drop(1).forEachIndexed { i, part ->
                val said = of(part)
                out = if ("{${i + 1}}" in out) out.replace("{${i + 1}}", said) else out.replaceFirst("{}", said)
            }
            return out
        }
        return REFERENCE.replace(plain) { BOOKS.getValue(it.value.lowercase()) }
    }

    companion object {
        private const val TABS_OWN = "Tab: "

        private val BOOKS: Map<String, String> =
            BIBLE_BOOKS.associate { it.lowercase() to (TeluguBooks.nameOf(it) ?: it) }

        // A book's name before a chapter's number; "1 John" before "John". Not in the name of a picture's file
        // ("Genesis 1.1-2.png"), which is looked for by it.
        private val REFERENCE = Regex(
            "(?<![A-Za-z])(" + BIBLE_BOOKS.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")(?= \\d)(?! \\d+\\.\\d)",
            RegexOption.IGNORE_CASE
        )

        private fun isLatin(c: Char) = c in 'A'..'Z' || c in 'a'..'z'

        /** Whether the app's on a Tab (see isTab): set as it opens. */
        @Volatile var onTab = false

        private val phones by lazy { read(onTab = false) }
        private val tabs by lazy { read(onTab = true) }

        val bundled: Wording get() = if (onTab) tabs else phones

        private fun read(onTab: Boolean): Wording {
            val file = Wording::class.java.getResourceAsStream("/wording.txt")
            return Wording(file?.bufferedReader(Charsets.UTF_8)?.use { it.readLines() }.orEmpty().asSequence(), onTab)
        }
    }
}

/** [text] as the app shows it: as it is in My Bible, in Telugu in the Telugu app. */
fun tr(text: String): String = if (Edition.TELUGU_ONLY) Wording.bundled.of(text) else text
