package com.gitdailer.data.local

import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads Daysie's "together" provider ([DaysieContract]). Null / empty when Daysie isn't installed, isn't signed
 * with a pinned certificate ([DaysieSigners]), refuses us, lacks a path, or anything else fails: Git Dailer works
 * fully alone. Never throws. Blocking binder calls: call off the main thread.
 *
 * PRIVACY: nothing read here is stored, logged or sent anywhere; this class keeps no copy and writes no log line.
 */
@Singleton
class DaysieReader @Inject constructor(@ApplicationContext private val context: Context) {
    private fun installed(): Boolean =
        runCatching { context.packageManager.getPackageInfo(DaysieContract.PACKAGE, 0); true }.getOrDefault(false)

    /** Installed and signed with one of [DaysieSigners.PINS]. Checked before every read. */
    fun trusted(): Boolean = DaysieContract.trusted(installed()) { sha: ByteArray ->
        context.packageManager.hasSigningCertificate(DaysieContract.PACKAGE, sha, PackageManager.CERT_INPUT_SHA256)
    }

    /** The contract version Daysie serves, or null. */
    fun version(): Int? = rows(DaysieContract.PATH_VERSION, limit = 1).firstOrNull()?.let(DaysieContract::version)

    /** Today's status (working / weekend / holiday / leave / travel and when the user is back), or null. */
    fun status(): DaysieContract.Status? = rows(DaysieContract.PATH_STATUS, limit = 1).firstOrNull()?.let(DaysieContract::status)

    /** Birthdays and anniversaries in the next [days] days (1..31). */
    fun occasions(days: Int = DaysieContract.DEFAULT_DAYS): List<DaysieContract.Occasion> =
        rows(DaysieContract.PATH_OCCASIONS, limit = 500, days = DaysieContract.days(days)).mapNotNull(DaysieContract::occasion)

    /** Daysie's `status` URI, for a ContentObserver (Daysie calls notifyChange on it). */
    val statusUri: Uri get() = Uri.parse("content://${DaysieContract.AUTHORITY}/${DaysieContract.PATH_STATUS}")

    private fun rows(path: String, limit: Int, days: Int? = null): List<Map<String, Any?>> {
        if (!trusted()) return emptyList()
        val uri = Uri.parse("content://${DaysieContract.AUTHORITY}/$path").buildUpon()
            .apply { if (days != null) appendQueryParameter(DaysieContract.PARAM_DAYS, days.toString()) }.build()
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val out = ArrayList<Map<String, Any?>>()
                while (c.moveToNext() && out.size < limit) {
                    val m = HashMap<String, Any?>()
                    for (i in 0 until c.columnCount) m[c.getColumnName(i)] = when (c.getType(i)) {
                        Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                        Cursor.FIELD_TYPE_STRING -> c.getString(i)
                        else -> null
                    }
                    out += m
                }
                out
            }.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        } catch (_: Exception) {
            emptyList() // provider missing or crashed (e.g. IllegalStateException / DeadObjectException)
        }
    }
}
