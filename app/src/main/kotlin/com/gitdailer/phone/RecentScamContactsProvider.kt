package com.gitdailer.phone

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Process
import com.gitdailer.data.local.KoveContract
import com.gitdailer.data.local.ScamSignalsRepository
import com.gitdailer.data.local.TrustedSigners
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking

/**
 * Git Dailer ⇄ Kove link (contract v2): `content://com.gitdailer.phone.recent_scam_contacts/recent`, read-only.
 * Exported WITHOUT a manifest permission (`knownSigner` doesn't exist on API 29–30); instead EVERY call checks the
 * caller's signing certificate against [TrustedSigners] and fails closed with a SecurityException.
 * Serves numbers + verdict + reason code + time only: never names, never text. Nothing leaves the phone.
 */
class RecentScamContactsProvider : ContentProvider() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps { fun signals(): ScamSignalsRepository }

    override fun onCreate(): Boolean = true

    private fun enforceCaller() {
        val ctx = context ?: throw SecurityException("not ready")
        val uid = Binder.getCallingUid()
        val pm = ctx.packageManager
        val packages = pm.getPackagesForUid(uid)?.toList().orEmpty()
        val ok = TrustedSigners.allowed(uid, Process.myUid(), packages) { pkg, sha ->
            pm.hasSigningCertificate(pkg, sha, PackageManager.CERT_INPUT_SHA256)
        }
        if (!ok) throw SecurityException("Only Kove may read this")
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        enforceCaller()
        if (uri.pathSegments.firstOrNull() != KoveContract.PATH) throw IllegalArgumentException("Unknown path")
        val ctx = requireNotNull(context)
        val identity = Binder.clearCallingIdentity()
        try {
            val rows = runBlocking { EntryPointAccessors.fromApplication(ctx, Deps::class.java).signals().providerRows() }
            return MatrixCursor(KoveContract.COLUMNS, rows.size).apply {
                rows.forEach { addRow(arrayOf<Any>(it.number, it.verdict, it.reasonCode, it.atMs, it.source)) }
                setNotificationUri(ctx.contentResolver, uri)
            }
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun getType(uri: Uri): String {
        enforceCaller()
        return "vnd.android.cursor.dir/vnd.${KoveContract.OUR_AUTHORITY}.${KoveContract.PATH}"
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw SecurityException("read-only")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw SecurityException("read-only")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw SecurityException("read-only")
}
