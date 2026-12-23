package com.mybible.telugu

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver

/** [id] keys saved UI state (scroll position and so on), so it is unique per visit. */
sealed interface Screen {
    val id: Int

    data class Read(override val id: Int, val at: Int, val focus: Boolean) : Screen
    /** [only] limits the scroll to these verses; null means the whole Bible. */
    data class Verses(override val id: Int, val at: Int, val only: List<Int>? = null) : Screen
    data class Search(override val id: Int) : Screen
    data class Highlights(override val id: Int) : Screen
    data class CrossRefs(override val id: Int, val verse: Int) : Screen
    /** Chooses a passage for the screen beneath it. */
    data class Picker(override val id: Int, val at: Int) : Screen
}

enum class Tab(val label: Int, val icon: Int) {
    READ(R.string.tab_read, R.drawable.ic_menu_book),
    VERSES(R.string.tab_verses, R.drawable.ic_swipe_vertical),
    SEARCH(R.string.tab_search, R.drawable.ic_search),
    HIGHLIGHTS(R.string.tab_highlights, R.drawable.ic_ink_highlighter),
}

/**
 * One back stack: the bottom entry is a tab, anything above it was opened from
 * there. Opening a search result therefore returns to the results on Back.
 */
class Nav private constructor(private var nextId: Int, roots: List<Screen>, entries: List<Screen>) {
    /** Remembered so each tab keeps its state while another is showing. */
    private val roots = roots.toMutableList()
    private val stack = mutableStateListOf<Screen>().apply { addAll(entries) }

    val current: Screen get() = stack.last()
    val isRoot: Boolean get() = stack.size == 1
    val tab: Tab
        get() = when (stack.first()) {
            is Screen.Verses -> Tab.VERSES
            is Screen.Search -> Tab.SEARCH
            is Screen.Highlights -> Tab.HIGHLIGHTS
            else -> Tab.READ
        }
    val canGoBack: Boolean get() = !isRoot || tab != Tab.READ

    fun select(tab: Tab) {
        stack.clear()
        stack.add(roots[tab.ordinal])
    }

    fun back() {
        if (isRoot) select(Tab.READ) else stack.removeAt(stack.lastIndex)
    }

    fun read(verse: Int) = push { Screen.Read(it, verse, focus = true) }
    fun verses(at: Int, only: List<Int>? = null) = push { Screen.Verses(it, at, only) }
    fun crossRefs(verse: Int) = push { Screen.CrossRefs(it, verse) }
    fun picker(at: Int) = push { Screen.Picker(it, at) }

    /** Closes the picker and moves the screen beneath it to [verse]. */
    fun choose(verse: Int, focus: Boolean) {
        stack.removeAt(stack.lastIndex)
        val next = when (current) {
            is Screen.Verses -> Screen.Verses(nextId++, verse)
            else -> Screen.Read(nextId++, verse, focus)
        }
        if (isRoot) roots[tab.ordinal] = next
        stack[stack.lastIndex] = next
    }

    private fun push(make: (Int) -> Screen) {
        stack.add(make(nextId++))
    }

    companion object {
        fun start(readingAt: Int, scrollAt: Int): Nav {
            val roots = listOf(
                Screen.Read(0, readingAt, focus = false),
                Screen.Verses(1, scrollAt),
                Screen.Search(2),
                Screen.Highlights(3),
            )
            return Nav(4, roots, roots.take(1))
        }

        val Saver: Saver<Nav, Any> = listSaver(
            save = { nav -> listOf("${nav.nextId}") + (nav.roots + nav.stack).map(::encode) },
            restore = { saved ->
                val screens = saved.drop(1).map(::decode)
                Nav(saved[0].toInt(), screens.take(4), screens.drop(4))
            },
        )

        private fun encode(s: Screen): String = when (s) {
            is Screen.Read -> "read|${s.id}|${s.at}|${s.focus}"
            is Screen.Verses -> "verses|${s.id}|${s.at}|${s.only?.joinToString(",").orEmpty()}"
            is Screen.Search -> "search|${s.id}"
            is Screen.Highlights -> "highlights|${s.id}"
            is Screen.CrossRefs -> "refs|${s.id}|${s.verse}"
            is Screen.Picker -> "picker|${s.id}|${s.at}"
        }

        private fun decode(s: String): Screen {
            val p = s.split('|')
            val id = p[1].toInt()
            return when (p[0]) {
                "read" -> Screen.Read(id, p[2].toInt(), p[3].toBoolean())
                "verses" -> Screen.Verses(
                    id, p[2].toInt(), p[3].takeIf { it.isNotEmpty() }?.split(',')?.map { it.toInt() },
                )
                "search" -> Screen.Search(id)
                "highlights" -> Screen.Highlights(id)
                "refs" -> Screen.CrossRefs(id, p[2].toInt())
                else -> Screen.Picker(id, p[2].toInt())
            }
        }
    }
}
