package com.gitdailer.data.contacts

import android.Manifest
import android.content.ContentProviderOperation
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.IoDispatcher
import com.gitdailer.core.model.ContactAccount
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** A contact saved only on this phone (not synced anywhere), for the "Move to Google" preview. */
data class PhoneOnlyContact(val rawId: Long, val lookupKey: String?, val name: String, val phones: Int)

data class MoveResult(val moved: Int, val failed: Int)

/**
 * Copies phone-only contacts into a sync account (Google), so Android's own contact sync backs them
 * up, then removes the phone-only copy. Each contact moves in one atomic batch: the copy is created
 * and the original deleted together, or nothing changes. Group labels are not copied (they belong
 * to the old account).
 */
@Singleton
class ContactMover @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private fun allowed(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    /** Raw contacts with no account, or in a known on-device-only account (Samsung, some others). */
    suspend fun phoneOnly(): List<PhoneOnlyContact> = withContext(io) {
        if (!allowed(Manifest.permission.READ_CONTACTS)) return@withContext emptyList()
        val types = LOCAL_TYPES.joinToString(",") { "'$it'" }
        runCatching {
            context.contentResolver.query(
                RawContacts.CONTENT_URI,
                arrayOf(RawContacts._ID, RawContacts.CONTACT_ID, RawContacts.DISPLAY_NAME_PRIMARY),
                "${RawContacts.DELETED}=0 AND (${RawContacts.ACCOUNT_TYPE} IS NULL OR ${RawContacts.ACCOUNT_TYPE} IN ($types))",
                null, "${RawContacts.DISPLAY_NAME_PRIMARY} COLLATE NOCASE",
            )?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val raw = c.getLong(0)
                        add(PhoneOnlyContact(raw, lookupKeyOfContact(c.getLong(1)), c.getString(2)?.takeIf { it.isNotBlank() } ?: "—", phoneCount(raw)))
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    /**
     * Moves [contacts] into [account]. [onRekey] is called with (old lookup key, new lookup key) for
     * each moved contact so notes, SIM choices and caller media can follow it.
     */
    suspend fun moveTo(account: ContactAccount, contacts: List<PhoneOnlyContact>, onRekey: suspend (String, String) -> Unit): MoveResult = withContext(io) {
        require(!account.isDeviceLocal)
        if (!allowed(Manifest.permission.WRITE_CONTACTS)) return@withContext MoveResult(0, contacts.size)
        var moved = 0
        var failed = 0
        contacts.forEach { pc ->
            val ok = runCatching { moveOne(account, pc, onRekey) }.onFailure { AppLog.w("move contact failed", it) }.getOrDefault(false)
            if (ok) moved++ else failed++
        }
        MoveResult(moved, failed)
    }

    private suspend fun moveOne(account: ContactAccount, pc: PhoneOnlyContact, onRekey: suspend (String, String) -> Unit): Boolean {
        val r = context.contentResolver
        val rawFlags = r.query(
            RawContacts.CONTENT_URI, arrayOf(RawContacts.STARRED, RawContacts.CUSTOM_RINGTONE, RawContacts.SEND_TO_VOICEMAIL),
            "${RawContacts._ID}=?", arrayOf(pc.rawId.toString()), null,
        )?.use { c -> if (c.moveToFirst()) Triple(c.getInt(0), c.getString(1), c.getInt(2)) else null } ?: return false

        val ops = ArrayList<ContentProviderOperation>()
        ops += ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
            .withValue(RawContacts.ACCOUNT_NAME, account.name).withValue(RawContacts.ACCOUNT_TYPE, account.type)
            .withValue(RawContacts.STARRED, rawFlags.first).withValue(RawContacts.CUSTOM_RINGTONE, rawFlags.second)
            .withValue(RawContacts.SEND_TO_VOICEMAIL, rawFlags.third)
            .build()
        val cols = arrayOf(Data.MIMETYPE, Data.IS_PRIMARY, Data.IS_SUPER_PRIMARY) + (1..15).map { "data$it" }
        var rows = 0
        r.query(Data.CONTENT_URI, cols, "${Data.RAW_CONTACT_ID}=?", arrayOf(pc.rawId.toString()), null)?.use { c ->
            while (c.moveToNext()) {
                val mime = c.getString(0) ?: continue
                if (mime == GroupMembership.CONTENT_ITEM_TYPE) continue
                val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, mime)
                    .withValue(Data.IS_PRIMARY, c.getInt(1)).withValue(Data.IS_SUPER_PRIMARY, c.getInt(2))
                val photo = mime == ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE
                for (i in 1..15) {
                    val idx = 2 + i
                    if (c.isNull(idx)) continue
                    if (photo && i == 14) continue // PHOTO_FILE_ID belongs to the old raw contact; the thumbnail (data15) is copied
                    if (photo && i == 15) b.withValue("data15", c.getBlob(idx)) else b.withValue("data$i", c.getString(idx))
                }
                ops += b.build(); rows++
            }
        }
        if (rows == 0) return false
        ops += ContentProviderOperation.newDelete(RawContacts.CONTENT_URI.buildUpon().build())
            .withSelection("${RawContacts._ID}=?", arrayOf(pc.rawId.toString())).build()
        val results = r.applyBatch(ContactsContract.AUTHORITY, ops)
        val newRaw = results.firstOrNull()?.uri?.lastPathSegment?.toLongOrNull() ?: return true
        val newKey = r.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID), "${RawContacts._ID}=?", arrayOf(newRaw.toString()), null)
            ?.use { c -> if (c.moveToFirst()) lookupKeyOfContact(c.getLong(0)) else null }
        if (pc.lookupKey != null && newKey != null && newKey != pc.lookupKey) onRekey(pc.lookupKey, newKey)
        return true
    }

    private fun lookupKeyOfContact(contactId: Long): String? = runCatching {
        context.contentResolver.query(ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts.LOOKUP_KEY),
            "${ContactsContract.Contacts._ID}=?", arrayOf(contactId.toString()), null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    private fun phoneCount(rawId: Long): Int = runCatching {
        context.contentResolver.query(Data.CONTENT_URI, arrayOf(Data._ID), "${Data.RAW_CONTACT_ID}=? AND ${Data.MIMETYPE}=?",
            arrayOf(rawId.toString(), ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE), null)?.use { it.count } ?: 0
    }.getOrDefault(0)

    companion object {
        const val GOOGLE = "com.google"
        /** Account types that keep contacts on the phone only (never synced). */
        val LOCAL_TYPES = listOf("com.android.localphone", "vnd.sec.contact.phone", "com.oplus.contacts.device", "com.oneplus.contacts.device")
    }
}
