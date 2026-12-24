package com.example.mybible.ui

import android.content.Intent
import com.example.mybible.data.DriveBackupManager.RestoreResult
import com.example.mybible.model.BackupSummary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SignInFlowTest {

    private val summary = BackupSummary(Instant.EPOCH, notes = 14, highlights = 126, studied = 312, words = 0)

    /** The rest of the app: what Drive answers, and what it was asked to do. */
    private inner class FakeApp : SignInFlow.App {
        val downloads = ArrayDeque<RestoreResult>()
        var held: CompletableDeferred<RestoreResult>? = null
        var summaries: (String) -> BackupSummary = { summary }
        var bringing: CompletableDeferred<Unit>? = null
        var bringBackFails = false

        val broughtBack = mutableListOf<String>()
        var daily = false
        val answers = mutableListOf<Pair<Boolean, Boolean>>()
        val closings = mutableListOf<Boolean>()

        override suspend fun download() = held?.await() ?: downloads.removeFirst()
        override suspend fun summaryOf(backup: String) = summaries(backup)
        override suspend fun bringBack(backup: String) {
            bringing?.await()
            if (bringBackFails) throw IllegalStateException("disk full")
            broughtBack += backup
        }
        override fun backUpDaily() { daily = true }
        override fun answered(firstOpening: Boolean, broughtBack: Boolean) { answers += firstOpening to broughtBack }
        override fun closed(firstOpening: Boolean) { closings += firstOpening }
    }

    private val app = FakeApp()
    private val flow = SignInFlow(CoroutineScope(Dispatchers.Unconfined), app)
    private val step get() = flow.step.value

    /** Google's page the activity would open now, if any. */
    private fun page() = flow.pages.tryReceive().getOrNull()

    /** Android's own classes are only stand-ins here, whose constructors throw. */
    private fun intent(): Intent {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        return unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Intent::class.java) as Intent
    }

    private fun signIn(vararg answers: RestoreResult, firstOpening: Boolean = true) {
        app.downloads += answers
        flow.open(firstOpening)
        flow.next()
        assertEquals(SignInFlow.Page.Accounts, page())
        flow.signedIn()
    }

    @Test
    fun someoneNewIsReadyAtOnceAndBackedUpDaily() {
        signIn(RestoreResult.NotFound)
        assertEquals(SignInStep.Ready(), step)
        assertTrue(app.daily)
        assertTrue("its last step is still up", app.closings.isEmpty())
        flow.next()
        assertNull(step)
        assertEquals(listOf(true to false), app.answers)
        assertEquals("what comes next is told once", listOf(true), app.closings)
    }

    @Test
    fun notSigningInLeavesEverythingOff() {
        flow.open(firstOpening = true)
        assertEquals(SignInStep.Ask(), step)
        flow.skip()
        assertNull(step)
        assertFalse(app.daily)
        assertEquals(listOf(true to false), app.answers)
        assertEquals(listOf(true), app.closings)
    }

    @Test
    fun aBackupIsOfferedAndBroughtBack() {
        signIn(RestoreResult.Success("backup"))
        assertEquals(SignInStep.Found(summary), step)
        assertFalse("not before they say", app.daily)
        flow.next()
        assertEquals(listOf("backup"), app.broughtBack)
        assertEquals(SignInStep.Ready(broughtBack = summary), step)
        assertTrue(app.daily)
        flow.next()
        assertNull(step)
        assertEquals(listOf(true to true), app.answers)
    }

    @Test
    fun aBackupTurnedDownIsLeftAlone() {
        signIn(RestoreResult.Success("backup"))
        flow.skip()
        assertNull(step)
        assertTrue(app.broughtBack.isEmpty())
        // On, the daily backup would bring it back all the same.
        assertFalse(app.daily)
        assertEquals(listOf(true to false), app.answers)
    }

    @Test
    fun bringingBackIsntStoppedHalfway() {
        app.bringing = CompletableDeferred()
        signIn(RestoreResult.Success("backup"))
        flow.next()
        assertEquals(SignInStep.Found(summary, bringingBack = true), step)
        flow.skip()
        flow.next()
        assertEquals(SignInStep.Found(summary, bringingBack = true), step)
        app.bringing!!.complete(Unit)
        assertEquals(SignInStep.Ready(broughtBack = summary), step)
        assertEquals(listOf("backup"), app.broughtBack)
    }

    @Test
    fun bringingBackThatFailsCanBeTriedAgain() {
        app.bringBackFails = true
        signIn(RestoreResult.Success("backup"))
        flow.next()
        assertEquals("That didn\u2019t work. Try again.", (step as SignInStep.Found).problem)
        assertFalse(app.daily)
        app.bringBackFails = false
        flow.next()
        assertEquals(SignInStep.Ready(broughtBack = summary), step)
    }

    @Test
    fun anEmptyBackupIsntWorthAskingAbout() {
        app.summaries = { BackupSummary(null, 0, 0, 0, 0) }
        signIn(RestoreResult.Success("backup"))
        assertEquals(SignInStep.Ready(), step)
        assertTrue(app.daily)
    }

    @Test
    fun aBackupThatCantBeReadIsSaidToBeThere() {
        app.summaries = { throw SerializationException("not a backup") }
        signIn(RestoreResult.Success("backup"))
        assertEquals(SignInStep.Ready(unreadable = true), step)
        assertTrue(app.daily)
        assertTrue(app.broughtBack.isEmpty())
    }

    @Test
    fun skippingWhileItLooksLeavesTheLookingToTheDailyBackup() {
        app.held = CompletableDeferred()
        signIn()
        assertEquals(SignInStep.Looking, step)
        flow.skip()
        assertNull(step)
        assertTrue(app.daily)
        app.held!!.complete(RestoreResult.Success("backup"))
        assertNull("the page doesn't come back", step)
    }

    @Test
    fun noInternetIsTriedAgainOrSkipped() {
        signIn(RestoreResult.Failure("No internet", offline = true), RestoreResult.Failure("No internet", offline = true))
        assertEquals(SignInStep.NotReached(problem = null), step)
        assertFalse(app.daily)
        flow.next()
        assertEquals(SignInStep.NotReached(problem = null), step)
        flow.skip()
        assertNull(step)
        assertTrue(app.daily)
    }

    @Test
    fun whatGoogleDriveSaysWentWrongIsShown() {
        signIn(RestoreResult.Failure("Not enabled (code 403)"))
        assertEquals(SignInStep.NotReached("Not enabled (code 403)"), step)
    }

    @Test
    fun googleDriveIsAskedForAndAskedForAgainOnlyWhenTheySay() {
        val ask = intent()
        signIn(RestoreResult.NeedsConsent(ask), RestoreResult.NeedsConsent(ask), RestoreResult.NotFound)
        assertEquals(SignInFlow.Page.AllowDrive(ask), page())
        flow.driveAnswered(allowed = false)
        assertEquals(SignInStep.NotAllowed, step)
        assertNull(page())
        flow.next()
        assertEquals(SignInFlow.Page.AllowDrive(ask), page())
        flow.driveAnswered(allowed = true)
        assertEquals(SignInStep.Ready(), step)
    }

    @Test
    fun refusingGoogleDriveLeavesTheDailyBackupOff() {
        signIn(RestoreResult.NeedsConsent(intent()))
        flow.driveAnswered(allowed = false)
        flow.skip()
        assertNull(step)
        assertFalse(app.daily)
    }

    @Test
    fun goingBackFromGooglesAccountsSaysNothingAndFailingSaysWhy() {
        flow.open(firstOpening = true)
        flow.notSignedIn(null)
        assertEquals(SignInStep.Ask(), step)
        flow.notSignedIn("No internet")
        assertEquals(SignInStep.Ask("No internet"), step)
        flow.notSignedIn(null)
        assertEquals(SignInStep.Ask(), step)
    }

    @Test
    fun aLateAnswerDoesntAskAgain() {
        signIn(RestoreResult.Success("backup"))
        flow.notSignedIn("Late")
        assertEquals(SignInStep.Found(summary), step)
    }

    @Test
    fun itsBeenAnsweredByTheLastStepEvenIfTheAppsClosedThere() {
        signIn(RestoreResult.Success("backup"))
        assertTrue(app.answers.isEmpty())
        flow.next()
        assertEquals(listOf(true to true), app.answers)
    }

    @Test
    fun fromSettingsItsNotTheFirstOpening() {
        signIn(RestoreResult.NotFound, firstOpening = false)
        flow.skip()
        assertNull(step)
        assertEquals(listOf(false to false), app.answers)
        assertEquals("nothing comes after it there", listOf(false), app.closings)
    }

    @Test
    fun googlesAnswerStillCountsWhenAndroidClosedTheAppMeanwhile() {
        // A fresh start: no page up.
        flow.notSignedIn(null)
        assertNull(step)
        app.downloads += RestoreResult.NotFound
        flow.signedIn()
        assertEquals(SignInStep.Ready(), step)
        assertFalse(flow.firstOpening)
    }
}
