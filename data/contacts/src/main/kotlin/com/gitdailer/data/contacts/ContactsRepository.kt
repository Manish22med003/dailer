package com.gitdailer.data.contacts

import android.Manifest
import android.accounts.AccountManager
import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.PhoneLookup
import android.provider.ContactsContract.RawContacts
import android.util.LruCache
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.IoDispatcher
import com.gitdailer.core.common.hasPermission
import com.gitdailer.core.common.observe
import com.gitdailer.core.model.ContactAccount
import com.gitdailer.core.model.ContactDetail
import com.gitdailer.core.model.ContactEvent
import com.gitdailer.core.model.ContactOrganization
import com.gitdailer.core.model.ContactPhone
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.core.model.LabeledValue
import com.gitdailer.core.model.ThirdPartyAction
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class BirthdayContact(val contactId: Long, val lookupKey: String, val name: String)

interface ContactsRepository {
    /** All contacts with phone numbers or names, sorted; empty when permission is missing. */
    val contacts: Flow<List<ContactSummary>>
    fun contact(lookupKey: String): Flow<ContactDetail?>
    suspend fun contactById(id: Long): ContactDetail?
    /** Caller identification: region-aware PhoneLookup (pitfall #6), cached until contacts change. */
    suspend fun lookupNumber(number: String): ContactSummary?
    fun lookupNumberBlocking(number: String): ContactSummary?
    /** Work-profile contacts matching [query], when the admin allows cross-profile search. */
    suspend fun searchWork(query: String): List<ContactSummary> = emptyList()
    suspend fun setStarred(contactId: Long, starred: Boolean)
    suspend fun delete(lookupKey: String): Boolean
    suspend fun save(draft: ContactDraft): Long?
    suspend fun draftFor(lookupKey: String): ContactDraft?
    suspend fun writableAccounts(): List<ContactAccount>
    suspend fun exportVCards(lookupKeys: List<String>, out: OutputStream): Int
    /** Keep two aggregates together (merge) — reversible via [split]. */
    suspend fun join(contactIdA: Long, contactIdB: Long): Boolean
    suspend fun split(contactId: Long): Boolean
    suspend fun setSendToVoicemail(contactId: Long, value: Boolean)
    suspend fun setRingtone(contactId: Long, uri: String?)
    fun hasReadPermission(): Boolean
    /** Contacts whose birthday is on [month]/[day] (any year, or year-less "--MM-DD"). */
    suspend fun birthdaysOn(month: Int, day: Int): List<BirthdayContact> = emptyList()
    /** Re-reads contacts now (e.g. right after the permission was granted). */
    fun refresh() {}
}

@Singleton
class ProviderContactsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
    @com.gitdailer.core.common.di.ApplicationScope private val appScope: kotlinx.coroutines.CoroutineScope,
) : ContactsRepository {

    private val resolver: ContentResolver get() = context.contentResolver
    private val lookupCache = LruCache<String, LookupResult>(256)
    private data class LookupResult(val contact: ContactSummary?)

    override fun hasReadPermission(): Boolean = context.hasPermission(Manifest.permission.READ_CONTACTS).also { now ->
        if (now != lastPermission) { lastPermission = now; refreshTick.value++ }
    }

    private val refreshTick = kotlinx.coroutines.flow.MutableStateFlow(0)
    private var lastPermission = context.hasPermission(Manifest.permission.READ_CONTACTS)
    override fun refresh() { refreshTick.value++ }

    override val contacts: Flow<List<ContactSummary>> =
        kotlinx.coroutines.flow.combine(resolver.observe(Contacts.CONTENT_URI), refreshTick) { _, _ -> }.map {
            lookupCache.evictAll()
            if (!hasReadPermission()) emptyList() else safeQuery { queryAllContacts() } ?: emptyList()
        }.flowOn(io)
            // One shared query for every screen (keypad, recents, favourites, contacts, duplicates)
            // instead of each tab re-reading the whole address book.
            .shareIn(appScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(10_000), replay = 1)

    override fun contact(lookupKey: String): Flow<ContactDetail?> =
        resolver.observe(Contacts.CONTENT_URI).map {
            if (!hasReadPermission()) null else safeQuery { loadDetail(lookupKey = lookupKey, id = null) }
        }.flowOn(io)

    override suspend fun contactById(id: Long): ContactDetail? = withContext(io) {
        if (!hasReadPermission()) null else safeQuery { loadDetail(null, id) }
    }

    private fun queryAllContacts(): List<ContactSummary> {
        val phonesByContact = HashMap<Long, MutableList<ContactPhone>>()
        resolver.query(
            CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                CommonDataKinds.Phone.CONTACT_ID, CommonDataKinds.Phone._ID, CommonDataKinds.Phone.NUMBER,
                CommonDataKinds.Phone.NORMALIZED_NUMBER, CommonDataKinds.Phone.TYPE, CommonDataKinds.Phone.LABEL,
                CommonDataKinds.Phone.IS_SUPER_PRIMARY,
            ),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val number = c.getString(2) ?: continue
                val list = phonesByContact.getOrPut(c.getLong(0)) { ArrayList(2) }
                val phone = ContactPhone(c.getLong(1), number, c.getString(3), c.getInt(4), c.getString(5), c.getInt(6) != 0)
                // Same number synced from several accounts: keep one row.
                if (list.none { samePhone(it, phone) }) list += phone
            }
        }
        val result = ArrayList<ContactSummary>()
        resolver.query(
            Contacts.CONTENT_URI,
            arrayOf(
                Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY, Contacts.PHOTO_URI,
                Contacts.PHOTO_THUMBNAIL_URI, Contacts.STARRED, Contacts.SORT_KEY_PRIMARY,
            ),
            null, null, Contacts.SORT_KEY_PRIMARY + " COLLATE LOCALIZED ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val name = c.getString(2)?.takeIf { it.isNotBlank() } ?: continue
                result += ContactSummary(
                    id = id,
                    lookupKey = c.getString(1) ?: continue,
                    displayName = name,
                    photoUri = c.getString(3),
                    thumbnailUri = c.getString(4),
                    starred = c.getInt(5) != 0,
                    phones = phonesByContact[id].orEmpty(),
                    sortKey = c.getString(6) ?: name,
                    indexLabel = indexLabelFor(c.getString(6) ?: name),
                )
            }
        }
        return result
    }

    private fun samePhone(a: ContactPhone, b: ContactPhone): Boolean =
        (a.normalizedNumber != null && a.normalizedNumber == b.normalizedNumber) ||
            a.number.filter { it.isDigit() || it == '+' } == b.number.filter { it.isDigit() || it == '+' }

    private fun loadDetail(lookupKey: String?, id: Long?): ContactDetail? {
        val contactUri: Uri = when {
            lookupKey != null -> Contacts.lookupContact(resolver, Contacts.getLookupUri(0, lookupKey)) ?: return null
            id != null -> ContentUris.withAppendedId(Contacts.CONTENT_URI, id)
            else -> return null
        }
        var contactId = 0L
        var lk = ""
        var displayName = ""
        var photo: String? = null
        var thumb: String? = null
        var starred = false
        var ringtone: String? = null
        var sendToVm = false
        resolver.query(
            contactUri,
            arrayOf(Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY, Contacts.PHOTO_URI, Contacts.PHOTO_THUMBNAIL_URI,
                Contacts.STARRED, Contacts.CUSTOM_RINGTONE, Contacts.SEND_TO_VOICEMAIL),
            null, null, null,
        )?.use { c ->
            if (!c.moveToFirst()) return null
            contactId = c.getLong(0); lk = c.getString(1).orEmpty(); displayName = c.getString(2).orEmpty()
            photo = c.getString(3); thumb = c.getString(4); starred = c.getInt(5) != 0
            ringtone = c.getString(6); sendToVm = c.getInt(7) != 0
        } ?: return null

        val phones = ArrayList<ContactPhone>()
        val emails = ArrayList<LabeledValue>()
        val addresses = ArrayList<LabeledValue>()
        val websites = ArrayList<String>()
        val events = ArrayList<ContactEvent>()
        val relations = ArrayList<LabeledValue>()
        val thirdParty = ArrayList<ThirdPartyAction>()
        val rawIds = LinkedHashSet<Long>()
        var given: String? = null; var middle: String? = null; var family: String? = null
        var prefix: String? = null; var suffix: String? = null; var nickname: String? = null
        var org: ContactOrganization? = null
        var note: String? = null

        resolver.query(
            Data.CONTENT_URI,
            arrayOf(Data._ID, Data.MIMETYPE, Data.RAW_CONTACT_ID, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4,
                Data.DATA5, Data.DATA6, Data.IS_SUPER_PRIMARY, Data.RES_PACKAGE, Data.DATA1),
            Data.CONTACT_ID + "=?", arrayOf(contactId.toString()), null,
        )?.use { c ->
            while (c.moveToNext()) {
                val dataId = c.getLong(0)
                rawIds += c.getLong(2)
                val d1 = c.getString(3)
                when (val mime = c.getString(1)) {
                    CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> if (!d1.isNullOrBlank()) {
                        val p = ContactPhone(dataId, d1, c.getString(6), c.getInt(4), c.getString(5), c.getInt(9) != 0)
                        if (phones.none { samePhone(it, p) }) phones += p
                    }
                    CommonDataKinds.Email.CONTENT_ITEM_TYPE -> if (!d1.isNullOrBlank() && emails.none { it.value.equals(d1, true) }) emails += LabeledValue(d1, c.getInt(4), c.getString(5))
                    CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> if (!d1.isNullOrBlank()) addresses += LabeledValue(d1, c.getInt(4), c.getString(5))
                    CommonDataKinds.Website.CONTENT_ITEM_TYPE -> if (!d1.isNullOrBlank() && d1 !in websites) websites += d1
                    CommonDataKinds.Event.CONTENT_ITEM_TYPE -> if (!d1.isNullOrBlank()) events += ContactEvent(c.getInt(4), c.getString(5), d1)
                    CommonDataKinds.Relation.CONTENT_ITEM_TYPE -> if (!d1.isNullOrBlank()) relations += LabeledValue(d1, c.getInt(4), c.getString(5))
                    CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE -> {
                        given = given ?: c.getString(4); family = family ?: c.getString(5)
                        prefix = prefix ?: c.getString(6); middle = middle ?: c.getString(7); suffix = suffix ?: c.getString(8)
                    }
                    CommonDataKinds.Nickname.CONTENT_ITEM_TYPE -> nickname = nickname ?: d1
                    CommonDataKinds.Organization.CONTENT_ITEM_TYPE -> if (org == null || org!!.isEmpty) {
                        org = ContactOrganization(company = d1, title = c.getString(6), department = c.getString(7))
                    }
                    CommonDataKinds.Note.CONTENT_ITEM_TYPE -> if (!d1.isNullOrBlank()) note = d1
                    CommonDataKinds.Photo.CONTENT_ITEM_TYPE, CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE,
                    CommonDataKinds.Identity.CONTENT_ITEM_TYPE, CommonDataKinds.Im.CONTENT_ITEM_TYPE,
                    CommonDataKinds.SipAddress.CONTENT_ITEM_TYPE -> Unit
                    else -> if (mime != null && !d1.isNullOrBlank()) {
                        // Data rows contributed by other apps (e.g. messengers) expose launchable actions.
                        thirdParty += ThirdPartyAction(dataId, mime, c.getString(5) ?: d1, c.getString(6), c.getString(10))
                    }
                }
            }
        }

        val accounts = ArrayList<ContactAccount>()
        var readOnly = true
        if (rawIds.isNotEmpty()) {
            resolver.query(
                RawContacts.CONTENT_URI,
                arrayOf(RawContacts._ID, RawContacts.ACCOUNT_NAME, RawContacts.ACCOUNT_TYPE),
                RawContacts._ID + " IN (" + rawIds.joinToString(",") + ")", null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val acc = ContactAccount(c.getString(1), c.getString(2))
                    if (acc !in accounts) accounts += acc
                }
            }
            val writable = writableAccountTypes()
            readOnly = accounts.none { it.isDeviceLocal || it.type in writable }
        }

        return ContactDetail(
            id = contactId, lookupKey = lk, displayName = displayName,
            givenName = given, middleName = middle, familyName = family, namePrefix = prefix, nameSuffix = suffix,
            nickname = nickname, photoUri = photo, thumbnailUri = thumb, starred = starred,
            phones = phones.sortedByDescending { it.isPrimary }, emails = emails, addresses = addresses, websites = websites,
            events = events, relations = relations, organization = org?.takeUnless { it.isEmpty }, note = note,
            accounts = accounts, rawContactIds = rawIds.toList(), customRingtone = ringtone, sendToVoicemail = sendToVm,
            thirdPartyActions = thirdParty.filter { it.packageName != context.packageName }, isReadOnly = readOnly,
        )
    }

    override suspend fun lookupNumber(number: String): ContactSummary? = withContext(io) { lookupNumberBlocking(number) }

    override fun lookupNumberBlocking(number: String): ContactSummary? {
        if (number.isBlank() || !hasReadPermission()) return null
        lookupCache.get(number)?.let { return it.contact }
        // Personal contacts first; then the work profile (names only show if the admin allows caller ID).
        val result = phoneLookup(PhoneLookup.CONTENT_FILTER_URI, number)
            ?: phoneLookup(PhoneLookup.ENTERPRISE_CONTENT_FILTER_URI, number)?.takeIf { it.isWork }
        lookupCache.put(number, LookupResult(result))
        return result
    }

    private fun phoneLookup(base: Uri, number: String): ContactSummary? {
        val uri = Uri.withAppendedPath(base, Uri.encode(number))
        return safeQuery {
            resolver.query(
                uri,
                arrayOf(PhoneLookup._ID, PhoneLookup.LOOKUP_KEY, PhoneLookup.DISPLAY_NAME, PhoneLookup.PHOTO_URI,
                    PhoneLookup.PHOTO_THUMBNAIL_URI, PhoneLookup.STARRED, PhoneLookup.NUMBER, PhoneLookup.TYPE, PhoneLookup.LABEL,
                    PhoneLookup.NORMALIZED_NUMBER),
                null, null, null,
            )?.use { c ->
                if (!c.moveToFirst()) null else {
                    val id = c.getLong(0)
                    val work = Contacts.isEnterpriseContactId(id)
                    ContactSummary(
                        id = id, lookupKey = c.getString(1).orEmpty(), displayName = c.getString(2).orEmpty(),
                        photoUri = c.getString(3), thumbnailUri = c.getString(4), starred = !work && c.getInt(5) != 0,
                        phones = listOf(ContactPhone(0, c.getString(6) ?: number, c.getString(9), c.getInt(7), c.getString(8), true)),
                        isWork = work,
                    )
                }
            }
        }
    }

    override suspend fun searchWork(query: String): List<ContactSummary> = withContext(io) {
        val q = query.trim()
        if (q.length < 2 || !hasReadPermission()) return@withContext emptyList()
        val uri = Phone.ENTERPRISE_CONTENT_FILTER_URI.buildUpon().appendPath(q)
            .appendQueryParameter(ContactsContract.DIRECTORY_PARAM_KEY, ContactsContract.Directory.ENTERPRISE_DEFAULT.toString())
            .build()
        safeQuery {
            resolver.query(
                uri,
                arrayOf(Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME_PRIMARY, Phone.PHOTO_URI, Phone.PHOTO_THUMBNAIL_URI,
                    Phone.NUMBER, Phone.NORMALIZED_NUMBER, Phone.TYPE, Phone.LABEL),
                null, null, null,
            )?.use { c ->
                val byId = LinkedHashMap<Long, ContactSummary>()
                while (c.moveToNext() && byId.size < 50) {
                    val id = c.getLong(0)
                    if (!Contacts.isEnterpriseContactId(id)) continue
                    val phone = ContactPhone(c.position.toLong(), c.getString(5).orEmpty(), c.getString(6), c.getInt(7), c.getString(8), false)
                    val prev = byId[id]
                    byId[id] = prev?.copy(phones = prev.phones + phone) ?: ContactSummary(
                        id = id, lookupKey = c.getString(1).orEmpty(), displayName = c.getString(2).orEmpty(),
                        photoUri = c.getString(3), thumbnailUri = c.getString(4), starred = false,
                        phones = listOf(phone.copy(isPrimary = true)), indexLabel = null, isWork = true,
                    )
                }
                byId.values.toList()
            }
        }.orEmpty()
    }

    override suspend fun birthdaysOn(month: Int, day: Int): List<BirthdayContact> = withContext(io) {
        if (!hasReadPermission()) return@withContext emptyList()
        val md = "%02d-%02d".format(month, day)
        safeQuery {
            resolver.query(
                Data.CONTENT_URI,
                arrayOf(Data.CONTACT_ID, Data.LOOKUP_KEY, Data.DISPLAY_NAME_PRIMARY, CommonDataKinds.Event.START_DATE),
                "${Data.MIMETYPE} = ? AND ${CommonDataKinds.Event.TYPE} = ? AND ${CommonDataKinds.Event.START_DATE} LIKE ?",
                arrayOf(CommonDataKinds.Event.CONTENT_ITEM_TYPE, CommonDataKinds.Event.TYPE_BIRTHDAY.toString(), "%$md"),
                null,
            )?.use { c ->
                buildList { while (c.moveToNext()) add(BirthdayContact(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty())) }
            }
        }.orEmpty().distinctBy { it.contactId }
    }

    override suspend fun setStarred(contactId: Long, starred: Boolean) = withContext(io) {
        val values = ContentValues().apply { put(Contacts.STARRED, if (starred) 1 else 0) }
        safeWrite { resolver.update(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId), values, null, null) }
        Unit
    }

    override suspend fun setSendToVoicemail(contactId: Long, value: Boolean) = withContext(io) {
        val values = ContentValues().apply { put(Contacts.SEND_TO_VOICEMAIL, if (value) 1 else 0) }
        safeWrite { resolver.update(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId), values, null, null) }
        Unit
    }

    override suspend fun setRingtone(contactId: Long, uri: String?) = withContext(io) {
        val values = ContentValues().apply { put(Contacts.CUSTOM_RINGTONE, uri) }
        safeWrite { resolver.update(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId), values, null, null) }
        Unit
    }

    override suspend fun delete(lookupKey: String): Boolean = withContext(io) {
        val uri = Uri.withAppendedPath(Contacts.CONTENT_LOOKUP_URI, lookupKey)
        (safeWrite { resolver.delete(uri, null, null) } ?: 0) > 0
    }

    override suspend fun writableAccounts(): List<ContactAccount> = withContext(io) {
        val types = writableAccountTypes()
        val accounts = runCatching { AccountManager.get(context).accounts.toList() }.getOrDefault(emptyList())
            .filter { it.type in types }
            .map { ContactAccount(it.name, it.type) }
        listOf(ContactAccount(null, null)) + accounts.distinct()
    }

    private fun writableAccountTypes(): Set<String> = runCatching {
        android.content.ContentResolver.getSyncAdapterTypes()
            .filter { it.authority == ContactsContract.AUTHORITY && it.supportsUploading() }
            .map { it.accountType }.toSet()
    }.getOrDefault(emptySet())

    override suspend fun draftFor(lookupKey: String): ContactDraft? = withContext(io) {
        val d = safeQuery { loadDetail(lookupKey, null) } ?: return@withContext null
        val rawId = d.rawContactIds.firstOrNull()
        ContactDraft(
            contactId = d.id, rawContactId = rawId, account = d.accounts.firstOrNull(),
            givenName = d.givenName.orEmpty(), middleName = d.middleName.orEmpty(), familyName = d.familyName.orEmpty(),
            prefix = d.namePrefix.orEmpty(), suffix = d.nameSuffix.orEmpty(), nickname = d.nickname.orEmpty(),
            company = d.organization?.company.orEmpty(), jobTitle = d.organization?.title.orEmpty(),
            phones = d.phones.map { DraftField(it.number, it.type, it.label) }.ifEmpty { listOf(DraftField(type = CommonDataKinds.Phone.TYPE_MOBILE)) },
            emails = d.emails.map { DraftField(it.value, it.type, it.label) },
            addresses = d.addresses.map { DraftField(it.value, it.type, it.label) },
            websites = d.websites,
            birthday = d.events.firstOrNull { it.type == CommonDataKinds.Event.TYPE_BIRTHDAY }?.startDate.orEmpty(),
            anniversary = d.events.firstOrNull { it.type == CommonDataKinds.Event.TYPE_ANNIVERSARY }?.startDate.orEmpty(),
            note = d.note.orEmpty(),
            starred = d.starred, ringtone = d.customRingtone, sendToVoicemail = d.sendToVoicemail,
        )
    }

    /**
     * Inserts a new raw contact, or for an existing one replaces the data kinds this editor
     * manages on its first raw contact, leaving every other data row untouched.
     */
    override suspend fun save(draft: ContactDraft): Long? = withContext(io) {
        val ops = ArrayList<ContentProviderOperation>()
        val rawId = draft.rawContactId
        val insert = rawId == null
        if (insert) {
            ops += ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_NAME, draft.account?.name)
                .withValue(RawContacts.ACCOUNT_TYPE, draft.account?.type)
                .build()
        } else {
            val managed = listOf(
                CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE, CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                CommonDataKinds.Email.CONTENT_ITEM_TYPE, CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE,
                CommonDataKinds.Organization.CONTENT_ITEM_TYPE, CommonDataKinds.Website.CONTENT_ITEM_TYPE,
                CommonDataKinds.Note.CONTENT_ITEM_TYPE, CommonDataKinds.Nickname.CONTENT_ITEM_TYPE,
            ).toMutableList()
            ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                .withSelection(
                    Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + " IN (" + managed.joinToString(",") { "?" } + ")",
                    arrayOf(rawId.toString()) + managed,
                ).build()
            ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                .withSelection(
                    Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=? AND " + CommonDataKinds.Event.TYPE + " IN (?,?)",
                    arrayOf(rawId.toString(), CommonDataKinds.Event.CONTENT_ITEM_TYPE, CommonDataKinds.Event.TYPE_BIRTHDAY.toString(), CommonDataKinds.Event.TYPE_ANNIVERSARY.toString()),
                ).build()
            if (draft.photo != null || draft.removePhoto) {
                ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                    .withSelection(Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?", arrayOf(rawId.toString(), CommonDataKinds.Photo.CONTENT_ITEM_TYPE))
                    .build()
            }
        }
        fun data(mime: String): ContentProviderOperation.Builder {
            val b = ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.MIMETYPE, mime)
            return if (insert) b.withValueBackReference(Data.RAW_CONTACT_ID, 0) else b.withValue(Data.RAW_CONTACT_ID, rawId)
        }
        ops += data(CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
            .withValue(CommonDataKinds.StructuredName.GIVEN_NAME, draft.givenName.trim().ifEmpty { null })
            .withValue(CommonDataKinds.StructuredName.MIDDLE_NAME, draft.middleName.trim().ifEmpty { null })
            .withValue(CommonDataKinds.StructuredName.FAMILY_NAME, draft.familyName.trim().ifEmpty { null })
            .withValue(CommonDataKinds.StructuredName.PREFIX, draft.prefix.trim().ifEmpty { null })
            .withValue(CommonDataKinds.StructuredName.SUFFIX, draft.suffix.trim().ifEmpty { null })
            .build()
        if (draft.nickname.isNotBlank()) ops += data(CommonDataKinds.Nickname.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Nickname.NAME, draft.nickname.trim()).build()
        draft.phones.filter { it.value.isNotBlank() }.forEach {
            ops += data(CommonDataKinds.Phone.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Phone.NUMBER, it.value.trim())
                .withValue(CommonDataKinds.Phone.TYPE, it.type).withValue(CommonDataKinds.Phone.LABEL, it.label).build()
        }
        draft.emails.filter { it.value.isNotBlank() }.forEach {
            ops += data(CommonDataKinds.Email.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Email.ADDRESS, it.value.trim())
                .withValue(CommonDataKinds.Email.TYPE, it.type).withValue(CommonDataKinds.Email.LABEL, it.label).build()
        }
        draft.addresses.filter { it.value.isNotBlank() }.forEach {
            ops += data(CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS, it.value.trim())
                .withValue(CommonDataKinds.StructuredPostal.TYPE, it.type).withValue(CommonDataKinds.StructuredPostal.LABEL, it.label).build()
        }
        if (draft.company.isNotBlank() || draft.jobTitle.isNotBlank()) {
            ops += data(CommonDataKinds.Organization.CONTENT_ITEM_TYPE)
                .withValue(CommonDataKinds.Organization.COMPANY, draft.company.trim().ifEmpty { null })
                .withValue(CommonDataKinds.Organization.TITLE, draft.jobTitle.trim().ifEmpty { null }).build()
        }
        draft.websites.filter { it.isNotBlank() }.forEach {
            ops += data(CommonDataKinds.Website.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Website.URL, it.trim()).build()
        }
        if (draft.birthday.isNotBlank()) {
            ops += data(CommonDataKinds.Event.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Event.START_DATE, draft.birthday.trim())
                .withValue(CommonDataKinds.Event.TYPE, CommonDataKinds.Event.TYPE_BIRTHDAY).build()
        }
        if (draft.anniversary.isNotBlank()) {
            ops += data(CommonDataKinds.Event.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Event.START_DATE, draft.anniversary.trim())
                .withValue(CommonDataKinds.Event.TYPE, CommonDataKinds.Event.TYPE_ANNIVERSARY).build()
        }
        if (draft.note.isNotBlank()) ops += data(CommonDataKinds.Note.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Note.NOTE, draft.note.trim()).build()
        draft.photo?.let { ops += data(CommonDataKinds.Photo.CONTENT_ITEM_TYPE).withValue(CommonDataKinds.Photo.PHOTO, it).build() }

        val results = safeWrite { resolver.applyBatch(ContactsContract.AUTHORITY, ops) } ?: return@withContext null
        val newRawId = if (insert) results.firstOrNull()?.uri?.let { ContentUris.parseId(it) } else rawId
        val contactId = newRawId?.let { rid ->
            resolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID), RawContacts._ID + "=?", arrayOf(rid.toString()), null)
                ?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        }
        // Contact-level options live on the aggregate, not in data rows.
        contactId?.let { id ->
            val values = ContentValues().apply {
                put(Contacts.STARRED, if (draft.starred) 1 else 0)
                put(Contacts.CUSTOM_RINGTONE, draft.ringtone)
                put(Contacts.SEND_TO_VOICEMAIL, if (draft.sendToVoicemail) 1 else 0)
            }
            safeWrite { resolver.update(ContentUris.withAppendedId(Contacts.CONTENT_URI, id), values, null, null) }
        }
        contactId
    }

    override suspend fun exportVCards(lookupKeys: List<String>, out: OutputStream): Int = withContext(io) {
        if (lookupKeys.isEmpty()) return@withContext 0
        val uri = if (lookupKeys.size == 1) {
            Uri.withAppendedPath(Contacts.CONTENT_VCARD_URI, lookupKeys.first())
        } else {
            Uri.withAppendedPath(Contacts.CONTENT_MULTI_VCARD_URI, Uri.encode(lookupKeys.joinToString(":")))
        }
        safeQuery {
            resolver.openAssetFileDescriptor(uri, "r")?.use { afd -> afd.createInputStream().use { it.copyTo(out) } }
            lookupKeys.size
        } ?: 0
    }

    override suspend fun join(contactIdA: Long, contactIdB: Long): Boolean = withContext(io) {
        val a = rawIdsOf(contactIdA)
        val b = rawIdsOf(contactIdB)
        if (a.isEmpty() || b.isEmpty()) return@withContext false
        val ops = ArrayList<ContentProviderOperation>()
        for (x in a) for (y in b) {
            ops += ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
                .withValue(ContactsContract.AggregationExceptions.TYPE, ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER)
                .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, x)
                .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, y).build()
        }
        safeWrite { resolver.applyBatch(ContactsContract.AUTHORITY, ops) } != null
    }

    override suspend fun split(contactId: Long): Boolean = withContext(io) {
        val ids = rawIdsOf(contactId)
        if (ids.size < 2) return@withContext false
        val ops = ArrayList<ContentProviderOperation>()
        for (i in ids.indices) for (j in i + 1 until ids.size) {
            ops += ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
                .withValue(ContactsContract.AggregationExceptions.TYPE, ContactsContract.AggregationExceptions.TYPE_KEEP_SEPARATE)
                .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, ids[i])
                .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, ids[j]).build()
        }
        safeWrite { resolver.applyBatch(ContactsContract.AUTHORITY, ops) } != null
    }

    private fun rawIdsOf(contactId: Long): List<Long> =
        resolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID), RawContacts.CONTACT_ID + "=?", arrayOf(contactId.toString()), null)
            ?.use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }.orEmpty()

    private inline fun <T> safeQuery(block: () -> T): T? = try {
        block()
    } catch (e: SecurityException) {
        AppLog.w("contacts permission missing", e); null
    } catch (e: Exception) {
        AppLog.e("contacts query failed", e); null
    }

    private inline fun <T> safeWrite(block: () -> T): T? = try {
        block()
    } catch (e: Exception) {
        AppLog.e("contacts write failed", e); null
    }

    companion object {
        /** Index letter for the A–Z scroller: first letter of the sort key, else '#'. */
        fun indexLabelFor(sortKey: String): String {
            val ch = sortKey.trim().firstOrNull() ?: return "#"
            if (!ch.isLetter()) return "#"
            val base = java.text.Normalizer.normalize(ch.toString(), java.text.Normalizer.Form.NFD).first()
            return base.uppercaseChar().toString()
        }
    }
}

internal fun Cursor.stringOrNull(i: Int): String? = if (isNull(i)) null else getString(i)

@Module
@InstallIn(SingletonComponent::class)
abstract class ContactsModule {
    @Binds abstract fun contacts(impl: ProviderContactsRepository): ContactsRepository
}
