package com.gitdailer.data.local

import com.gitdailer.core.model.BlockRule
import com.gitdailer.core.model.ContactNote
import com.gitdailer.core.model.QuickResponse
import com.gitdailer.core.model.Reminder
import com.gitdailer.core.model.ReminderKind
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.model.RuleMatch
import com.gitdailer.core.model.SimPreference
import com.gitdailer.core.model.SimPreferenceScope
import com.gitdailer.core.model.SpamReport
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SimPreferenceRepository @Inject constructor(private val dao: SimPreferenceDao) {
    val all: Flow<List<SimPreference>> = dao.observeAll().map { list -> list.mapNotNull { it.toModel() } }

    suspend fun forContact(lookupKey: String): String? = dao.get(contactKey(lookupKey))?.simKey
    suspend fun forNumber(normalized: String): String? = dao.get(numberKey(normalized))?.simKey
    suspend fun setForContact(lookupKey: String, simKey: String?) = set(contactKey(lookupKey), simKey)
    suspend fun setForNumber(normalized: String, simKey: String?) = set(numberKey(normalized), simKey)
    suspend fun setForGroup(groupId: Long, simKey: String?) = set(GROUP + groupId, simKey)
    /** The SIM set for the first of [groupIds] that has one (contacts in "Work" use SIM 2…). */
    suspend fun forGroups(groupIds: List<Long>): String? = groupIds.firstNotNullOfOrNull { dao.get(GROUP + it)?.simKey }
    suspend fun removeForSim(simKey: String) = dao.deleteForSim(simKey)
    /** A contact's lookup key changed (e.g. moved to another account): keep its SIM choice. */
    suspend fun rekeyContact(old: String, new: String) {
        val e = dao.get(contactKey(old)) ?: return
        dao.upsert(e.copy(key = contactKey(new))); dao.delete(contactKey(old))
    }
    suspend fun snapshot(): List<SimPreference> = dao.all().mapNotNull { it.toModel() }
    suspend fun restore(prefs: List<SimPreference>) = prefs.forEach {
        set(when (it.scope) {
            SimPreferenceScope.CONTACT -> contactKey(it.target)
            SimPreferenceScope.NUMBER -> numberKey(it.target)
            SimPreferenceScope.GROUP -> GROUP + it.target
        }, it.simKey)
    }

    private suspend fun set(key: String, simKey: String?) {
        if (simKey == null) dao.delete(key) else dao.upsert(SimPreferenceEntity(key, simKey, System.currentTimeMillis()))
    }

    private fun SimPreferenceEntity.toModel(): SimPreference? = when {
        key.startsWith(CONTACT) -> SimPreference(SimPreferenceScope.CONTACT, key.removePrefix(CONTACT), simKey)
        key.startsWith(NUMBER) -> SimPreference(SimPreferenceScope.NUMBER, key.removePrefix(NUMBER), simKey)
        key.startsWith(GROUP) -> SimPreference(SimPreferenceScope.GROUP, key.removePrefix(GROUP), simKey)
        else -> null
    }

    private companion object {
        const val CONTACT = "contact:"
        const val NUMBER = "number:"
        const val GROUP = "group:"
        fun contactKey(k: String) = CONTACT + k
        fun numberKey(n: String) = NUMBER + n
    }
}

@Singleton
class FavoriteOrderRepository @Inject constructor(private val dao: FavoriteOrderDao) {
    val order: Flow<List<String>> = dao.observe().map { l -> l.map { it.lookupKey } }
    suspend fun setOrder(lookupKeys: List<String>) = dao.replace(lookupKeys)
    suspend fun rekey(old: String, new: String) {
        val cur = snapshot()
        if (old in cur) dao.replace(cur.map { if (it == old) new else it })
    }
    suspend fun snapshot(): List<String> = dao.all().map { it.lookupKey }
}

@Singleton
class NotesRepository @Inject constructor(
    private val dao: ContactNoteDao,
    private val cipher: FieldCipher,
) {
    fun notesFor(lookupKey: String): Flow<List<ContactNote>> = dao.observeFor(lookupKey).map { it.mapNotNull(::decrypt) }
    val allNotes: Flow<List<ContactNote>> = dao.observeAll().map { it.mapNotNull(::decrypt) }
    val count: Flow<Int> = dao.count()

    suspend fun save(lookupKey: String, text: String, id: Long = 0): Long {
        val now = System.currentTimeMillis()
        val existing = if (id != 0L) dao.all().firstOrNull { it.id == id } else null
        return dao.upsert(
            ContactNoteEntity(
                id = id,
                lookupKey = lookupKey,
                cipherText = cipher.encrypt(text),
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
        )
    }

    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun rekey(old: String, new: String) = dao.rekey(old, new)
    suspend fun snapshot(): List<ContactNote> = dao.all().mapNotNull(::decrypt)
    suspend fun clear() = dao.clear()
    suspend fun restore(notes: List<ContactNote>) = notes.forEach {
        dao.upsert(ContactNoteEntity(0, it.lookupKey, cipher.encrypt(it.text), it.createdAt, it.updatedAt))
    }

    private fun decrypt(e: ContactNoteEntity): ContactNote? =
        cipher.decrypt(e.cipherText)?.let { ContactNote(e.id, e.lookupKey, it, e.createdAt, e.updatedAt) }
}

@Singleton
class RulesRepository @Inject constructor(private val dao: BlockRuleDao, private val spam: SpamReportDao) {
    val rules: Flow<List<BlockRule>> = dao.observe().map { l -> l.mapNotNull { it.toModel() } }
    val reports: Flow<List<SpamReport>> = spam.observe().map { l -> l.map { SpamReport(it.number, it.reportedAt) } }

    suspend fun rulesNow(): List<BlockRule> = dao.all().mapNotNull { it.toModel() }
    suspend fun reportsNow(): List<SpamReport> = spam.all().map { SpamReport(it.number, it.reportedAt) }

    suspend fun save(rule: BlockRule): Long = dao.upsert(
        BlockRuleEntity(
            id = rule.id,
            match = rule.match.name,
            pattern = rule.pattern,
            action = rule.action.name,
            enabled = rule.enabled,
            startMinute = rule.startMinute,
            endMinute = rule.endMinute,
            label = rule.label,
            createdAt = if (rule.createdAt == 0L) System.currentTimeMillis() else rule.createdAt,
        )
    )

    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun report(number: String) = spam.upsert(SpamReportEntity(number, System.currentTimeMillis()))
    suspend fun unreport(number: String) = spam.delete(number)
    suspend fun clear() { dao.clear(); spam.clear() }

    private fun BlockRuleEntity.toModel(): BlockRule? {
        val m = RuleMatch.entries.firstOrNull { it.name == match } ?: return null
        val a = RuleAction.entries.firstOrNull { it.name == action } ?: return null
        return BlockRule(id, m, pattern, a, enabled, startMinute, endMinute, label, createdAt)
    }
}

@Singleton
class RemindersRepository @Inject constructor(private val dao: ReminderDao) {
    val pending: Flow<List<Reminder>> = dao.observePending().map { l -> l.map { it.toModel() } }

    suspend fun add(r: Reminder): Long = dao.upsert(
        ReminderEntity(r.id, r.kind.name, r.number, r.lookupKey, r.displayName, r.note, r.dueAt, r.done,
            if (r.createdAt == 0L) System.currentTimeMillis() else r.createdAt)
    )
    suspend fun get(id: Long): Reminder? = dao.get(id)?.toModel()
    suspend fun markDone(id: Long) = dao.markDone(id)
    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun snapshot(): List<Reminder> = dao.all().map { it.toModel() }
    suspend fun clear() = dao.clear()

    private fun ReminderEntity.toModel() = Reminder(
        id, ReminderKind.entries.firstOrNull { it.name == kind } ?: ReminderKind.CALLBACK,
        number, lookupKey, displayName, note, dueAt, done, createdAt,
    )
}

@Singleton
class QuickResponsesRepository @Inject constructor(private val dao: QuickResponseDao) {
    val responses: Flow<List<QuickResponse>> = dao.observe().map { l -> l.map { QuickResponse(it.id, it.text) } }

    suspend fun ensureDefaults(defaults: List<String>, previousDefaults: List<String> = emptyList()) {
        val current = dao.all().sortedBy { it.position }.map { it.text }
        // Seed an empty list, or upgrade a list nobody has edited (still exactly the old defaults).
        if (current.isEmpty() || (previousDefaults.isNotEmpty() && current == previousDefaults)) replaceAll(defaults)
    }
    suspend fun save(id: Long, text: String, position: Int) = dao.upsert(QuickResponseEntity(id, text, position))
    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun snapshot(): List<String> = dao.all().map { it.text }
    companion object { const val MAX = 6 }
    suspend fun replaceAll(texts: List<String>) { dao.clear(); texts.forEachIndexed { i, t -> dao.upsert(QuickResponseEntity(0, t, i)) } }
}

@Singleton
class WarningsRepository @Inject constructor(private val dao: DismissedWarningDao) {
    suspend fun isDismissed(number: String, kind: String) = dao.isDismissed(number, kind)
    suspend fun dismiss(number: String, kind: String) = dao.upsert(DismissedWarningEntity(number, kind, System.currentTimeMillis()))
    suspend fun clear() = dao.clear()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class LocalBindings {
    @Binds abstract fun cipher(impl: KeystoreFieldCipher): FieldCipher
}
