package com.mybible.telugu

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Stored by name, so the entries can be reordered but not renamed. */
enum class Marker(val label: Int) {
    KEY(R.string.color_key),
    PROMISE(R.string.color_promise),
    PRAYER(R.string.color_prayer),
    COMMAND(R.string.color_command),
    PRAISE(R.string.color_praise),
}

enum class ThemeChoice(val label: Int) {
    SYSTEM(R.string.theme_system), LIGHT(R.string.theme_light), DARK(R.string.theme_dark)
}

data class Display(
    val typeface: ReadingFont = ReadingFont.NOTO,
    val size: Int = 20,
    val spacing: Float = 1.7f,
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
)

/** Highlights, display settings and reading position, in Android-backed-up preferences. */
class UserData(context: Context, private val bible: Bible) {
    private val marks: SharedPreferences = context.getSharedPreferences("highlights", Context.MODE_PRIVATE)
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _highlights = MutableStateFlow(loadHighlights())
    /** Verse to colour, in canonical order. */
    val highlights: StateFlow<Map<Int, Marker>> = _highlights

    private val _display = MutableStateFlow(loadDisplay())
    val display: StateFlow<Display> = _display

    private val _recent = MutableStateFlow(prefs.getString("recent", "")!!.split('\n').filter { it.isNotEmpty() })
    val recentSearches: StateFlow<List<String>> = _recent

    var readingAt: Int
        get() = prefs.getInt("reading_at", 0).coerceIn(0, bible.size - 1)
        set(value) = prefs.edit().putInt("reading_at", value).apply()

    /** Null until the verse scroll has been used once. */
    var scrollAt: Int?
        get() = prefs.getInt("scroll_at", -1).takeIf { it in 0 until bible.size }
        set(value) = prefs.edit().putInt("scroll_at", value ?: -1).apply()

    fun setHighlight(verse: Int, marker: Marker?) {
        val editor = marks.edit()
        if (marker == null) editor.remove(key(verse)) else editor.putString(key(verse), marker.name)
        editor.apply()
        val next = _highlights.value.toMutableMap()
        if (marker == null) next.remove(verse) else next[verse] = marker
        _highlights.value = next.toSortedMap()
    }

    fun setDisplay(display: Display) {
        _display.value = display
        prefs.edit()
            .putString("font", display.typeface.name)
            .putInt("size", display.size)
            .putFloat("spacing", display.spacing)
            .putString("theme", display.theme.name)
            .apply()
    }

    fun addRecentSearch(query: String) {
        val q = query.trim().replace('\n', ' ')
        if (q.length < 2) return
        saveRecent((listOf(q) + (_recent.value - q)).take(8))
    }

    fun clearRecentSearches() = saveRecent(emptyList())

    private fun saveRecent(list: List<String>) {
        _recent.value = list
        prefs.edit().putString("recent", list.joinToString("\n")).apply()
    }

    // Saved as book.chapter.verse, not as a position, so highlights stay on the
    // right verse if a later text edition splits or merges verses.
    private fun key(verse: Int): String = bible.ref(verse).run { "$book.$chapter.$verse" }

    private fun loadHighlights(): Map<Int, Marker> = marks.all.mapNotNull { (key, value) ->
        val parts = key.split('.').mapNotNull { it.toIntOrNull() }
        val marker = Marker.entries.find { it.name == value }
        if (parts.size != 3 || marker == null) return@mapNotNull null
        bible.indexOf(parts[0], parts[1], parts[2])?.let { it to marker }
    }.toMap().toSortedMap()

    private fun loadDisplay(): Display {
        val default = Display()
        return Display(
            typeface = ReadingFont.entries.find { it.name == prefs.getString("font", null) } ?: default.typeface,
            size = prefs.getInt("size", default.size).coerceIn(TEXT_SIZES),
            spacing = prefs.getFloat("spacing", default.spacing).coerceIn(LINE_SPACINGS),
            theme = ThemeChoice.entries.find { it.name == prefs.getString("theme", null) } ?: default.theme,
        )
    }

    companion object {
        val TEXT_SIZES = 15..34
        val LINE_SPACINGS = 1.4f..2.2f
    }
}
