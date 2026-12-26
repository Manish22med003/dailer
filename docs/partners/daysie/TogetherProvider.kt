package com.pocketcal.app.together

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Process
import com.pocketcal.app.appContainer
import com.pocketcal.app.domain.CalendarItems
import com.pocketcal.app.domain.TogetherContract
import com.pocketcal.app.domain.TogetherSigners
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

/**
 * Read-only window into Daysie for Git Dailer and Kove (see [TogetherContract]).
 * Every query checks the caller's signing certificate; anyone else gets a SecurityException.
 */
class TogetherProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sortOrder: String?): Cursor {
        checkCaller()
        val context = requireNotNull(context)
        return when (uri.lastPathSegment) {
            TogetherContract.PATH_VERSION -> MatrixCursor(arrayOf(TogetherContract.COL_VERSION)).apply { addRow(arrayOf(TogetherContract.VERSION)) }
            TogetherContract.PATH_STATUS -> runBlocking {
                val (items, settings) = load()
                val s = TogetherContract.status(items, LocalDate.now(), settings.weekend.days)
                MatrixCursor(TogetherContract.STATUS_COLUMNS).apply {
                    addRow(arrayOf(s.state, s.label, s.until?.toString(), s.backOn?.toString(), "pocketcal"))
                }
            }
            TogetherContract.PATH_OCCASIONS -> runBlocking {
                val (items, _) = load()
                val days = TogetherContract.daysParam(uri.getQueryParameter("days"))
                MatrixCursor(TogetherContract.OCCASION_COLUMNS).apply {
                    TogetherContract.occasions(items, LocalDate.now(), days).forEach {
                        addRow(arrayOf(it.name, it.date.toString(), it.kind, it.years, "pocketcal"))
                    }
                }
            }
            else -> throw IllegalArgumentException("Unknown path: ${uri.path}")
        }.also { it.setNotificationUri(context.contentResolver, uri) }
    }

    private suspend fun load() = requireNotNull(context).appContainer.let { c ->
        val settings = c.settings.current()
        CalendarItems.build(
            c.repository.allEvents(),
            c.repository.allCategories(),
            settings.indianHolidays,
            family = c.family.currentCalendarEvents(),
        ) to settings
    }

    private fun checkCaller() {
        val context = requireNotNull(context)
        val uid = Binder.getCallingUid()
        val pm = context.packageManager
        val packages = pm.getPackagesForUid(uid)?.toList().orEmpty()
        val ok = TogetherSigners.allowed(uid, Process.myUid(), packages) { pkg, sha ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pm.hasSigningCertificate(pkg, sha, PackageManager.CERT_INPUT_SHA256) else false
        }
        if (!ok) throw SecurityException("Not a trusted Daysie partner")
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException("read-only")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException("read-only")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("read-only")

    companion object {
        /** Tells partner apps' ContentObservers that today's status or occasions changed. */
        fun notifyChanged(context: android.content.Context) {
            val base = Uri.parse("content://${TogetherContract.AUTHORITY}")
            listOf(TogetherContract.PATH_STATUS, TogetherContract.PATH_OCCASIONS).forEach {
                context.contentResolver.notifyChange(base.buildUpon().appendPath(it).build(), null)
            }
        }
    }
}
