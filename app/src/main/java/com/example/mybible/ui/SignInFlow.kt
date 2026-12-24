package com.example.mybible.ui

import android.content.Intent
import com.example.mybible.data.DriveBackupManager.RestoreResult
import com.example.mybible.model.BackupSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException

/** What the sign-in page is showing. */
sealed interface SignInStep {
    /** Asking. [problem]: what went wrong with the last try. */
    data class Ask(val problem: String? = null) : SignInStep

    /** Signed in: seeing whether their Google Drive has a backup. */
    data object Looking : SignInStep

    /** It has one, to bring back or not. */
    data class Found(val backup: BackupSummary, val bringingBack: Boolean = false, val problem: String? = null) : SignInStep

    /** Signed in, but keeping anything in their Google Drive was refused. */
    data object NotAllowed : SignInStep

    /** No answer from Google Drive: no internet, or [problem], which is what it says went wrong. */
    data class NotReached(val problem: String? = null) : SignInStep

    /**
     * Signed in, and backed up daily from now on. [broughtBack]: the backup brought back, if there was one.
     * [unreadable]: there was one, but it can't be read.
     */
    data class Ready(val broughtBack: BackupSummary? = null, val unreadable: Boolean = false) : SignInStep
}

/**
 * Signing in with Google (backlog 75): the page a new install opens with, and that Settings opens. It's only for
 * keeping a copy of the notes, highlights and progress in the reader's own Google Drive, so once signed in it goes
 * straight on to look for one there, offers to bring it back, and turns the daily backup on.
 */
class SignInFlow(private val scope: CoroutineScope, private val app: App) {

    /** What it needs from the rest of the app. */
    interface App {
        suspend fun download(): RestoreResult
        /** Throws a [SerializationException] for a backup that can't be read. */
        suspend fun summaryOf(backup: String): BackupSummary
        suspend fun bringBack(backup: String)
        fun backUpDaily()

        /** They've answered, one way or the other: the page isn't shown by itself again. */
        fun answered(firstOpening: Boolean, broughtBack: Boolean)

        /** The page is going, for what comes after it to take its place. */
        fun closed(firstOpening: Boolean)
    }

    /** One of Google's own pages, for the activity to open. */
    sealed interface Page {
        data object Accounts : Page
        data class AllowDrive(val intent: Intent) : Page
    }

    private val _step = MutableStateFlow<SignInStep?>(null)

    /** Null when the page isn't up. */
    val step: StateFlow<SignInStep?> = _step.asStateFlow()

    private val _pages = Channel<Page>(Channel.CONFLATED)
    val pages: ReceiveChannel<Page> = _pages

    /** The page is a new install's first, rather than opened from Settings. */
    var firstOpening = false
        private set

    private var work: Job? = null
    private var backup = ""

    fun open(firstOpening: Boolean) {
        this.firstOpening = firstOpening
        _step.value = SignInStep.Ask()
    }

    fun signedIn() {
        work?.cancel()
        _step.value = SignInStep.Looking
        work = scope.launch {
            when (val there = app.download()) {
                is RestoreResult.Success -> found(there.json)
                is RestoreResult.NotFound -> ready()
                is RestoreResult.NeedsConsent -> _pages.trySend(Page.AllowDrive(there.intent))
                is RestoreResult.Failure -> _step.value = SignInStep.NotReached(there.message.takeIf { !there.offline })
            }
        }
    }

    private suspend fun found(json: String) {
        val summary = try {
            app.summaryOf(json)
        } catch (e: SerializationException) {
            return ready(SignInStep.Ready(unreadable = true))
        }
        if (summary.isEmpty) return ready()
        backup = json
        _step.value = SignInStep.Found(summary)
    }

    private fun ready(step: SignInStep.Ready = SignInStep.Ready()) {
        app.backUpDaily()
        app.answered(firstOpening, step.broughtBack != null)
        _step.value = step
    }

    /** Went back from Google's accounts, or it failed, which [problem] says. */
    fun notSignedIn(problem: String?) {
        if (_step.value is SignInStep.Ask) _step.value = SignInStep.Ask(problem)
    }

    /** Back from Google's page asking for Google Drive. */
    fun driveAnswered(allowed: Boolean) {
        if (allowed) signedIn() else _step.value = SignInStep.NotAllowed
    }

    /** The page's main button. */
    fun next() {
        when (val now = _step.value) {
            is SignInStep.Ask -> _pages.trySend(Page.Accounts)
            SignInStep.NotAllowed, is SignInStep.NotReached -> signedIn()
            is SignInStep.Found -> if (!now.bringingBack) bringBack(now)
            is SignInStep.Ready -> close()
            SignInStep.Looking, null -> Unit
        }
    }

    private fun bringBack(found: SignInStep.Found) {
        _step.value = found.copy(bringingBack = true, problem = null)
        work = scope.launch {
            try {
                app.bringBack(backup)
                ready(SignInStep.Ready(broughtBack = found.backup))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _step.value = found.copy(bringingBack = false, problem = "That didn\u2019t work. Try again.")
            }
        }
    }

    /** "Not now", "Skip", and the phone's Back. */
    fun skip() {
        when (val now = _step.value) {
            // Signed in, with no backup turned down: the daily backup looks again, and brings in what's there.
            SignInStep.Looking, is SignInStep.NotReached -> app.backUpDaily()
            // Stopped halfway, some of it would be back and some not.
            is SignInStep.Found -> if (now.bringingBack) return
            is SignInStep.Ready -> return close()
            is SignInStep.Ask, SignInStep.NotAllowed -> Unit
            null -> return
        }
        app.answered(firstOpening, broughtBack = false)
        close()
    }

    private fun close() {
        work?.cancel()
        backup = ""
        app.closed(firstOpening)
        _step.value = null
    }
}
