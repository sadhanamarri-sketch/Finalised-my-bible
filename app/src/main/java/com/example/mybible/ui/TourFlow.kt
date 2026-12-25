package com.example.mybible.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A stop on the tour: one thing the app does, over the page it's on ([tab]). */
enum class TourStop(val tab: NavTab) {
    READING(NavTab.READER),
    VERSES(NavTab.READER),
    READ_ALOUD(NavTab.READER),
    FOCUS_MODE(NavTab.READER),
    VERSE_SCROLL(NavTab.VERSE_SCROLL),
    SEARCH(NavTab.SEARCH),
    HIGHLIGHTS_AND_NOTES(NavTab.HIGHLIGHTS),
    TAGS(NavTab.NOTES),
    STUDIED(NavTab.STUDIED),
    SETTINGS(NavTab.SETTINGS),
    REMINDERS(NavTab.SETTINGS),
    BACKUP(NavTab.SETTINGS)
}

enum class Tour(val stops: List<TourStop>) {
    QUICK(
        listOf(
            TourStop.READING, TourStop.VERSES, TourStop.READ_ALOUD, TourStop.VERSE_SCROLL, TourStop.SEARCH,
            TourStop.HIGHLIGHTS_AND_NOTES, TourStop.SETTINGS
        )
    ),
    FULL(TourStop.entries)
}

/** What the tour's sheet is showing. */
sealed interface TourStep {
    /** Which theme they'd like. */
    data object Looks : TourStep

    /** Which tour: quick or full. */
    data object Which : TourStep

    data class Stop(val tour: Tour, val at: Int) : TourStep {
        val stop get() = tour.stops[at]
        val first get() = at == 0
        val last get() = at == tour.stops.lastIndex
    }
}

/**
 * The sheet over the app's own pages (backlog 78): the themes, once a new install's first pages are gone, and the tour,
 * from there or from Settings. The tour ends where it began.
 */
class TourFlow(private val app: App) {

    /** What it needs from the rest of the app. */
    interface App {
        fun open(stop: TourStop)
        fun backTo(tab: NavTab)

        /** They've read past the first question: it isn't asked again. */
        fun answered()
    }

    private val _step = MutableStateFlow<TourStep?>(null)

    /** Null when the sheet isn't up. */
    val step: StateFlow<TourStep?> = _step.asStateFlow()

    /** Begun as a new install opened, on the Reader; otherwise from Settings. */
    var firstOpening = false
        private set

    fun welcome() {
        firstOpening = true
        _step.value = TourStep.Looks
    }

    fun openFromSettings() {
        firstOpening = false
        _step.value = TourStep.Which
    }

    /** "Show me around" ([tour] the quick one), or one of the two picked. */
    fun start(tour: Tour) {
        if (_step.value is TourStep.Looks) app.answered()
        goTo(TourStep.Stop(tour, 0))
    }

    /** "Next", and on the last stop the end of it. */
    fun next() {
        val now = _step.value as? TourStep.Stop ?: return
        if (now.last) close() else goTo(now.copy(at = now.at + 1))
    }

    /** "Back", and the phone's: a stop back, and from the first one out of the tour. */
    fun back() {
        val now = _step.value as? TourStep.Stop
        if (now == null || now.first) close() else goTo(now.copy(at = now.at - 1))
    }

    /** "Start reading", "Skip". */
    fun close() {
        val now = _step.value ?: return
        _step.value = null
        when (now) {
            TourStep.Looks -> app.answered()
            TourStep.Which -> Unit
            is TourStep.Stop -> app.backTo(if (firstOpening) NavTab.READER else NavTab.SETTINGS)
        }
    }

    /** A widget or a notification opened a page of its own: that's the page they want. The first question waits. */
    fun interrupted() {
        if (_step.value != TourStep.Looks) _step.value = null
    }

    private fun goTo(stop: TourStep.Stop) {
        app.open(stop.stop)
        _step.value = stop
    }
}
