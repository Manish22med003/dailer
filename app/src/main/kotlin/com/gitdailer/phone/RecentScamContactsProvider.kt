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
import com.gitdailer.data.local.SharedReminders
import com.gitdailer.data.local.TrustedSigners
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking

/**
 * Git Dailer ⇄ Kove link (contract v3): `content://com.gitdailer.phone.recent_scam_contacts/recent` (v2, unchanged)
 * plus `version`, `ask?numbers=&days=` (K2: call counts and times for the asked numbers, worked out on demand) and
 * `family` (K5: our family-mode setup), and `reminders` (the shared reminders list, see [SharedReminders]). Read-only.
 * Exported WITHOUT a manifest permission (`knownSigner` doesn't exist on API 29–30); instead EVERY call checks the
 * caller's signing certificate against [TrustedSigners] and fails closed with a SecurityException.
 * `recent`, `ask` and `family` serve numbers + verdict + reason code + time only: never names, never text.
 * `reminders` carries the reminder's name, number and note, as agreed for the shared list. Nothing leaves the phone.
 */
class RecentScamContactsProvider : ContentProvider() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun signals(): ScamSignalsRepository
        fun settings(): com.gitdailer.data.preferences.SettingsRepository
        fun callLog(): com.gitdailer.data.calllog.CallLogRepository
        fun numbers(): com.gitdailer.core.phonenumber.PhoneNumbers
        fun sims(): com.gitdailer.data.sim.SimRepository
        fun reminders(): com.gitdailer.data.local.RemindersRepository
    }

    override fun onCreate(): Boolean = true

    /** Fail closed ([SharedReminders.caller]): Kove for every path, Daysie for `reminders` only. */
    private fun enforceCaller(path: String?): SharedReminders.Caller {
        val ctx = context ?: throw SecurityException("not ready")
        val uid = Binder.getCallingUid()
        val pm = ctx.packageManager
        val packages = pm.getPackagesForUid(uid)?.toList().orEmpty()
        return SharedReminders.caller(path, uid, Process.myUid(), packages) { pkg, sha ->
            pm.hasSigningCertificate(pkg, sha, PackageManager.CERT_INPUT_SHA256)
        } ?: throw SecurityException("Only Kove (and Daysie, for reminders) may read this")
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val path = uri.pathSegments.firstOrNull()
        val caller = enforceCaller(path)
        if (path != KoveContract.PATH && path != KoveContract.PATH_VERSION && path != KoveContract.PATH_ASK && path != KoveContract.PATH_FAMILY &&
            path != SharedReminders.PATH) {
            throw IllegalArgumentException("Unknown path")
        }
        val ctx = requireNotNull(context)
        val identity = Binder.clearCallingIdentity()
        try {
            if (path == KoveContract.PATH_VERSION) {
                return MatrixCursor(KoveContract.VERSION_COLUMNS, 1).apply { addRow(arrayOf<Any>(KoveContract.VERSION)) }
            }
            if (path == KoveContract.PATH_ASK) return askCursor(ctx, uri)
            if (path == KoveContract.PATH_FAMILY) return familyCursor(ctx, uri)
            if (path == SharedReminders.PATH) return remindersCursor(ctx, uri, caller)
            val rows = runBlocking { EntryPointAccessors.fromApplication(ctx, Deps::class.java).signals().providerRows() }
            return MatrixCursor(KoveContract.COLUMNS, rows.size).apply {
                rows.forEach { addRow(arrayOf<Any>(it.number, it.verdict, it.reasonCode, it.atMs, it.source)) }
                setNotificationUri(ctx.contentResolver, uri)
            }
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    /**
     * K2 "one ask": one row per asked number we have calls or a verdict for; counts and times only. No rows when
     * "Share with Kove" is off.
     */
    private fun askCursor(ctx: android.content.Context, uri: Uri): Cursor {
        val deps = EntryPointAccessors.fromApplication(ctx, Deps::class.java)
        val query = KoveContract.parseAsk(uri.getQueryParameter(KoveContract.PARAM_NUMBERS), uri.getQueryParameter(KoveContract.PARAM_DAYS))
        val rows = runBlocking<List<KoveContract.AskRow>> {
            if (query.numbers.isEmpty() || !deps.settings().smartNow().shareWithKove) return@runBlocking emptyList()
            val now = System.currentTimeMillis()
            val calls = deps.callLog().since(now - query.days * 86_400_000L)
                .filter { !it.isPrivate }
                .map { KoveContract.AskCall(it.number, it.date, it.type, it.durationSeconds) }
            KoveContract.askRows(query, calls, deps.signals().providerRows(now), now)
        }
        return MatrixCursor(KoveContract.ASK_COLUMNS, rows.size).apply {
            rows.forEach {
                addRow(arrayOf<Any?>(it.number, it.lastAtMs, it.lastDirection, it.countIn, it.countOut, it.countMissed, it.talkS, it.verdict, it.reasonCode, it.source))
            }
            setNotificationUri(ctx.contentResolver, uri)
        }
    }

    /** K5: our family-mode setup as one row. No row when "Share with Kove" is off. */
    private fun familyCursor(ctx: android.content.Context, uri: Uri): Cursor {
        val deps = EntryPointAccessors.fromApplication(ctx, Deps::class.java)
        val row = runBlocking<KoveContract.FamilyRow?> {
            val smart = deps.settings().smartNow()
            if (!smart.shareWithKove) return@runBlocking null
            val e164 = smart.familyContactNumber.takeIf { it.isNotBlank() }
                ?.let { n -> runCatching { deps.numbers().toE164(n, deps.sims().regionIso(null)) }.getOrNull() }
            KoveContract.ourFamilyRow(
                enabled = smart.familyMode,
                familyE164 = e164,
                toAssistant = smart.familyUnknown == com.gitdailer.core.model.FamilyUnknown.ASSISTANT,
                scamAlert = smart.familyScamAlert,
                updatedAtMs = deps.settings().familyUpdatedAtNow(),
            )
        }
        return MatrixCursor(KoveContract.FAMILY_COLUMNS, 1).apply {
            if (row != null) {
                addRow(arrayOf<Any?>(if (row.enabled) 1 else 0, row.familyNumber, row.unknownCallers, if (row.scamAlert) 1 else 0, row.updatedAtMs, row.source))
            }
            setNotificationUri(ctx.contentResolver, uri)
        }
    }

    /** Shared reminders: our pending reminders due within 30 days. No rows when the caller's share switch is off. */
    private fun remindersCursor(ctx: android.content.Context, uri: Uri, caller: SharedReminders.Caller): Cursor {
        val deps = EntryPointAccessors.fromApplication(ctx, Deps::class.java)
        val rows = runBlocking<List<SharedReminders.Row>> {
            val smart = deps.settings().smartNow()
            val on = when (caller) {
                SharedReminders.Caller.SELF -> true
                SharedReminders.Caller.KOVE -> smart.shareWithKove
                SharedReminders.Caller.DAYSIE -> smart.shareWithDaysie
            }
            if (!on) return@runBlocking emptyList()
            SharedReminders.rows(deps.reminders().snapshot(), System.currentTimeMillis())
        }
        return MatrixCursor(SharedReminders.COLUMNS, rows.size).apply {
            rows.forEach { addRow(arrayOf<Any?>(it.id, it.kind, it.dueAt, it.name, it.number, it.note, it.updatedAt)) }
            setNotificationUri(ctx.contentResolver, uri)
        }
    }

    companion object {
        /** Shared reminders: tells a reader's ContentObserver that our `reminders` rows changed. */
        fun notifyReminders(context: android.content.Context) {
            runCatching { context.contentResolver.notifyChange(Uri.parse("content://${context.packageName}.recent_scam_contacts/${SharedReminders.PATH}"), null) }
        }

        /** Contract v3 "change notify": tells Kove's ContentObserver that our recent / family / ask data changed. */
        fun notifyChanged(context: android.content.Context) {
            val authority = context.packageName + ".recent_scam_contacts"
            listOf(KoveContract.PATH, KoveContract.PATH_FAMILY, KoveContract.PATH_ASK).forEach { path ->
                runCatching { context.contentResolver.notifyChange(Uri.parse("content://$authority/$path"), null) }
            }
        }
    }

    override fun getType(uri: Uri): String {
        enforceCaller(uri.pathSegments.firstOrNull())
        return "vnd.android.cursor.dir/vnd.${KoveContract.OUR_AUTHORITY}.${KoveContract.PATH}"
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw SecurityException("read-only")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw SecurityException("read-only")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw SecurityException("read-only")
}
