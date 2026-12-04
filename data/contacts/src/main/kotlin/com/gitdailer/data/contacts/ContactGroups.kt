package com.gitdailer.data.contacts

import android.Manifest
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.Groups
import com.gitdailer.core.common.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** A contacts group/label ("Family", "Work"…) from any account on the phone. */
data class ContactGroup(val id: Long, val title: String, val account: String?, val members: Int)

/** Reads contact groups (labels) and which groups a contact belongs to, for "SIM by group" rules. */
@Singleton
class ContactGroups @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private fun allowed() = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Visible, user-made groups with at least one member, A–Z. System groups ("My Contacts") are skipped. */
    suspend fun groups(): List<ContactGroup> = withContext(io) {
        if (!allowed()) return@withContext emptyList()
        runCatching {
            context.contentResolver.query(
                Groups.CONTENT_SUMMARY_URI,
                arrayOf(Groups._ID, Groups.TITLE, Groups.ACCOUNT_NAME, Groups.SUMMARY_COUNT, Groups.AUTO_ADD, Groups.SYSTEM_ID),
                "${Groups.DELETED}=0 AND ${Groups.GROUP_VISIBLE}=1", null, null,
            )?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val title = c.getString(1)?.trim().orEmpty()
                        val count = c.getInt(3)
                        val auto = c.getInt(4) == 1
                        if (title.isEmpty() || count == 0 || auto || !c.isNull(5)) continue
                        add(ContactGroup(c.getLong(0), title, c.getString(2), count))
                    }
                }
            }.orEmpty().sortedBy { it.title.lowercase() }
        }.getOrDefault(emptyList())
    }

    /** Group ids of the contact with [lookupKey]. */
    suspend fun groupIdsOf(lookupKey: String): List<Long> = withContext(io) {
        if (!allowed()) return@withContext emptyList()
        runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI, arrayOf(GroupMembership.GROUP_ROW_ID),
                "${ContactsContract.Data.LOOKUP_KEY}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                arrayOf(lookupKey, GroupMembership.CONTENT_ITEM_TYPE), null,
            )?.use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }.orEmpty().distinct()
        }.getOrDefault(emptyList())
    }
}
