package com.example.mybible.data

import com.example.mybible.data.DriveBackupManager.BackupResult
import com.example.mybible.data.DriveBackupManager.RestoreResult
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Test

class DriveBackupTest {

    /** A Google Drive, and everything done with it, in order. */
    private class FakeDrive(val there: RestoreResult, val movable: Boolean = true) : DriveBackup {
        val done = mutableListOf<String>()
        override suspend fun download() = there
        override suspend fun upload(json: String): BackupResult {
            done += "up: $json"
            return BackupResult.Success
        }
        override suspend fun setAside(): Boolean {
            done += "aside"
            return movable
        }
    }

    private fun update(drive: FakeDrive, bringIn: (String) -> Unit = { drive.done += "in: $it" }) = runBlocking {
        drive.update(bringIn = { bringIn(it) }, export = { "everything" })
    }

    @Test
    fun whatsThereIsBroughtInBeforeEverythingGoesUp() {
        val drive = FakeDrive(RestoreResult.Success("theirs"))
        assertEquals(BackupResult.Success, update(drive))
        assertEquals(listOf("in: theirs", "up: everything"), drive.done)
    }

    @Test
    fun theFirstBackupJustGoesUp() {
        val drive = FakeDrive(RestoreResult.NotFound)
        assertEquals(BackupResult.Success, update(drive))
        assertEquals(listOf("up: everything"), drive.done)
    }

    @Test
    fun nothingGoesUpOverOneThatCouldntBeFetched() {
        val drive = FakeDrive(RestoreResult.Failure("No internet", offline = true))
        assertEquals(BackupResult.Failure("No internet"), update(drive))
        assertEquals(emptyList<String>(), drive.done)
    }

    @Test
    fun oneThatCantBeReadIsKeptUnderAnotherName() {
        val drive = FakeDrive(RestoreResult.Success("half a file"))
        assertEquals(BackupResult.Success, update(drive) { throw SerializationException("unexpected end") })
        assertEquals(listOf("aside", "up: everything"), drive.done)
    }

    @Test
    fun nothingGoesUpOverOneThatCantBeReadOrRenamed() {
        val drive = FakeDrive(RestoreResult.Success("half a file"), movable = false)
        assertEquals(
            BackupResult.Failure("Couldn't read the backup already there"),
            update(drive) { throw SerializationException("unexpected end") }
        )
        assertEquals(listOf("aside"), drive.done)
    }

    @Test
    fun nothingGoesUpOverOneThatCouldntBeBroughtIn() {
        val drive = FakeDrive(RestoreResult.Success("theirs"))
        assertEquals(BackupResult.Failure("disk full"), update(drive) { throw IllegalStateException("disk full") })
        assertEquals(emptyList<String>(), drive.done)
    }
}
