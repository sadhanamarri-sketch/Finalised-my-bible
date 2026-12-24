package com.example.mybible.data

import com.example.mybible.data.DriveBackupManager.BackupResult
import com.example.mybible.data.DriveBackupManager.RestoreResult
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException

/** The backup in a reader's own Google Drive (see [DriveBackupManager.backupOf]). */
interface DriveBackup {
    suspend fun download(): RestoreResult

    suspend fun upload(json: String): BackupResult

    /** Gives the backup there another name, so the next one goes up beside it and not over it. False if it couldn't. */
    suspend fun setAside(): Boolean
}

/**
 * Brings the backup in Drive up to date: what's in it is brought in first, so notes only another phone has aren't
 * dropped, then everything goes up together.
 *
 * Nothing goes up over a backup that wasn't looked at. If it can't be fetched, or brought in, this stops there; if it
 * can't be read at all, it's kept under another name.
 */
suspend fun DriveBackup.update(bringIn: suspend (String) -> Unit, export: suspend () -> String): BackupResult {
    when (val there = download()) {
        is RestoreResult.Success -> try {
            bringIn(there.json)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SerializationException) {
            if (!setAside()) return BackupResult.Failure("Couldn't read the backup already there")
        } catch (e: Exception) {
            return BackupResult.Failure(e.message ?: "Couldn't bring in the backup already there")
        }
        is RestoreResult.NotFound -> Unit
        is RestoreResult.NeedsConsent -> return BackupResult.NeedsConsent(there.intent)
        is RestoreResult.Failure -> return BackupResult.Failure(there.message)
    }
    return upload(export())
}
