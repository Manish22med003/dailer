package com.gitdailer.core.common

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender

/**
 * Optional online backup (a "Git Dailer" folder in Google Drive, scope drive.file). The default build has no
 * implementation and no INTERNET permission; the `data:drive` module provides one when the app is
 * built with `-Pgitdailer.drive=true`. Screens inject `Optional<CloudBackupProvider>` and hide the
 * feature when it's absent.
 */
interface CloudBackupProvider {
    /** Shown in the UI, e.g. "Google Drive". */
    val displayName: String

    /** Asks for access; may need a one-time consent screen the caller launches. */
    suspend fun authorize(activity: Activity): CloudAuth

    /** Finishes [CloudAuth.NeedsConsent] with the result Intent of the consent screen. */
    suspend fun completeAuthorization(context: Context, data: Intent?): CloudAuth

    /** Uploads (replaces) the backup; returns its server time in millis. */
    suspend fun upload(context: Context, json: String): Result<Long>

    /** The most recent backup's time, or null when there is none. */
    suspend fun latest(context: Context): Result<Long?>

    /** Downloads the backup JSON, or null when there is none. */
    suspend fun download(context: Context): Result<String?>

    /** Saves another file (e.g. contacts as .vcf) next to the backup, replacing one with the same name. */
    suspend fun uploadFile(context: Context, name: String, mimeType: String, bytes: ByteArray): Result<Long> =
        Result.failure(UnsupportedOperationException())

    /**
     * Withdraws the app's access to the cloud account (used by Delete account), optionally deleting
     * everything the app stored there first.
     */
    suspend fun disconnect(context: Context, accountEmail: String?, deleteFiles: Boolean): Result<Unit> = Result.success(Unit)

    /** Removes the backup from the account. */
    suspend fun delete(context: Context): Result<Unit>
}

sealed interface CloudAuth {
    data object Ready : CloudAuth
    data class NeedsConsent(val intentSender: IntentSender) : CloudAuth
    data class Failed(val message: String?) : CloudAuth
}
