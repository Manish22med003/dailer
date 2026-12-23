package com.gitdailer.data.local

import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads PocketCal's "together" provider ([PocketCalContract]). Null / empty when PocketCal isn't installed, isn't
 * signed with its pinned release key, refuses us, lacks a path, or anything else fails: Git Dailer works fully
 * alone. Never throws. Blocking binder calls: call off the main thread.
 */
@Singleton
class PocketCalReader @Inject constructor(@ApplicationContext private val context: Context) {
    private fun installed(): Boolean =
        runCatching { context.packageManager.getPackageInfo(PocketCalContract.PACKAGE, 0); true }.getOrDefault(false)

    /** Installed and signed with PocketCal's release certificate. */
    fun trusted(): Boolean = PocketCalContract.trusted(installed()) { sha ->
        context.packageManager.hasSigningCertificate(PocketCalContract.PACKAGE, sha, PackageManager.CERT_INPUT_SHA256)
    }

    /** The contract version PocketCal serves, or null. */
    fun version(): Int? = rows(PocketCalContract.PATH_VERSION, limit = 1).firstOrNull()?.let(PocketCalContract::version)

    /** Today's status (working / weekend / holiday / leave / travel and when the user is back), or null. */
    fun status(): PocketCalContract.Status? = rows(PocketCalContract.PATH_STATUS, limit = 1).firstOrNull()?.let(PocketCalContract::status)

    /** Birthdays and anniversaries in the next [days] days (1..31). No UI uses this yet. */
    fun occasions(days: Int = PocketCalContract.DEFAULT_DAYS): List<PocketCalContract.Occasion> =
        rows(PocketCalContract.PATH_OCCASIONS, limit = 500, days = PocketCalContract.days(days)).mapNotNull(PocketCalContract::occasion)

    private fun rows(path: String, limit: Int, days: Int? = null): List<Map<String, Any?>> {
        if (!trusted()) return emptyList()
        val uri = Uri.parse("content://${PocketCalContract.AUTHORITY}/$path").buildUpon()
            .apply { if (days != null) appendQueryParameter(PocketCalContract.PARAM_DAYS, days.toString()) }.build()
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
