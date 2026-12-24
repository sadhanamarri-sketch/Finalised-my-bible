package com.example.mybible.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the reminders page is showing. */
enum class RemindersStep {
    /** Offering them. */
    ASK,

    /** Wanted, but the phone doesn't show the app's notifications: refused just now, or turned off in its settings. */
    NOTIFICATIONS_OFF
}

/**
 * The page that offers the reading reminders (backlog 77): a new install's, after its sign-in page. They're turned on
 * once the phone shows them, so "Not now" after refusing its notifications leaves them off.
 */
class RemindersFlow(private val app: App) {

    /** What it needs from the rest of the app. */
    interface App {
        /** Whether the phone shows the app's notifications. */
        fun notificationsOn(): Boolean
        fun turnOnReminders()

        /** They've answered, one way or the other: the page isn't shown again. */
        fun answered()
    }

    private val _step = MutableStateFlow<RemindersStep?>(null)

    /** Null when the page isn't up. */
    val step: StateFlow<RemindersStep?> = _step.asStateFlow()

    fun open() {
        _step.value = RemindersStep.ASK
    }

    /** "Remind me", once the phone has asked about notifications if it had to; and allowed in its settings since. */
    fun remind() {
        if (_step.value == null) return
        if (!app.notificationsOn()) {
            _step.value = RemindersStep.NOTIFICATIONS_OFF
            return
        }
        app.turnOnReminders()
        close()
    }

    /** "Not now", and the phone's Back. */
    fun notNow() {
        if (_step.value != null) close()
    }

    private fun close() {
        app.answered()
        _step.value = null
    }
}
