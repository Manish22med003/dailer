package com.gitdailer.feature.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.common.CrashJournal
import com.gitdailer.core.common.DialerRole
import com.gitdailer.core.model.AppearanceSettings
import com.gitdailer.core.model.BehaviourSettings
import com.gitdailer.core.model.BlockRule
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.core.model.ProtectionSettings
import com.gitdailer.core.model.QuickResponse
import com.gitdailer.core.model.Reminder
import com.gitdailer.core.model.SpamReport
import com.gitdailer.data.blocking.BlockedNumber
import com.gitdailer.data.blocking.BlockedNumbersRepository
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.contacts.DuplicateFinder
import com.gitdailer.data.contacts.DuplicateGroup
import com.gitdailer.data.local.NotesRepository
import com.gitdailer.data.local.QuickResponsesRepository
import com.gitdailer.data.local.RemindersRepository
import com.gitdailer.data.local.RulesRepository
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.feature.settings.backup.BackupManager
import com.gitdailer.feature.settings.backup.RestoreSummary
import com.gitdailer.telecom.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private fun <T> kotlinx.coroutines.flow.Flow<T>.stateIn(vm: ViewModel, initial: T): StateFlow<T> =
    stateIn(vm.viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val role: DialerRole,
    private val quickResponses: QuickResponsesRepository,
    private val notes: NotesRepository,
    private val speedDialRepo: com.gitdailer.data.local.SpeedDialRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
) : ViewModel() {
    val speedDial = speedDialRepo.entries
    /** Settings → Support → Setup guide: the app shows the first-run guided setup again. */
    fun runSetupGuide() = viewModelScope.launch { settings.setOnboardingComplete(false) }
    fun removeSpeedDial(d: Int) = speedDialRepo.remove(d)
    val appearance = settings.appearance.stateIn(this, AppearanceSettings())
    val behaviour = settings.behaviour.stateIn(this, BehaviourSettings())
    val protection = settings.protection.stateIn(this, ProtectionSettings())
    val responses = quickResponses.responses.stateIn(this, emptyList<QuickResponse>())
    /** Ready-made messages for the quick response editor, in the user's reply language, minus the saved ones. */
    val responseSuggestions = kotlinx.coroutines.flow.combine(settings.smart, quickResponses.responses) { s, saved ->
        com.gitdailer.data.local.replies.ReplyBank.load(appContext.assets).editorSuggestions(s.replyLanguage, s.replyGender, saved.map { it.text })
    }.flowOn(kotlinx.coroutines.Dispatchers.IO).stateIn(this, emptyList<String>())
    val noteCount = notes.count.stateIn(this, 0)

    private val _roleHeld = MutableStateFlow(role.isHeld())
    val roleHeld: StateFlow<Boolean> = _roleHeld.asStateFlow()
    fun refreshRole() { _roleHeld.value = role.isHeld() }
    fun roleRequestIntent() = role.requestIntent()

    fun appearance(t: (AppearanceSettings) -> AppearanceSettings) = viewModelScope.launch { settings.updateAppearance(t) }
    fun behaviour(t: (BehaviourSettings) -> BehaviourSettings) = viewModelScope.launch { settings.updateBehaviour(t) }
    fun protection(t: (ProtectionSettings) -> ProtectionSettings) = viewModelScope.launch { settings.updateProtection(t) }

    fun saveResponse(id: Long, text: String) = viewModelScope.launch {
        val trimmed = text.trim().take(MAX_RESPONSE)
        if (trimmed.isEmpty()) return@launch
        val position = responses.value.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: responses.value.size
        quickResponses.save(id, trimmed, position)
    }
    fun deleteResponse(id: Long) = viewModelScope.launch { quickResponses.delete(id) }

    fun diagnostics(): String = CrashJournal.snapshot().joinToString("\n")
    fun clearDiagnostics() = CrashJournal.clear()

    companion object { const val MAX_RESPONSE = 160 }
}

@HiltViewModel
class ProtectionViewModel @Inject constructor(
    private val rules: RulesRepository,
    private val blocked: BlockedNumbersRepository,
) : ViewModel() {
    val ruleList = rules.rules.stateIn(this, emptyList())
    val reports = rules.reports.stateIn(this, emptyList())
    val systemBlocked = blocked.blocked.catch { emit(emptyList()) }.stateIn(this, emptyList())
    val canBlock: Boolean get() = blocked.canBlock()

    fun save(rule: BlockRule) = viewModelScope.launch {
        rules.save(if (rule.createdAt == 0L) rule.copy(createdAt = System.currentTimeMillis()) else rule)
    }
    fun setEnabled(rule: BlockRule, enabled: Boolean) = viewModelScope.launch { rules.save(rule.copy(enabled = enabled)) }

    /** Imports a spam list file as exact-number block rules; returns how many were new. */
    fun importList(text: String, done: (Int) -> Unit) = viewModelScope.launch {
        val numbers = com.gitdailer.domain.protection.BlockListParser.parse(text)
        val existing = rules.rulesNow().filter { it.match == com.gitdailer.core.model.RuleMatch.EXACT }.map { it.pattern.filter(Char::isDigit).takeLast(9) }.toHashSet()
        val now = System.currentTimeMillis()
        var added = 0
        numbers.forEach { n ->
            if (existing.add(n.filter(Char::isDigit).takeLast(9))) {
                rules.save(BlockRule(match = com.gitdailer.core.model.RuleMatch.EXACT, pattern = n, action = com.gitdailer.core.model.RuleAction.BLOCK, label = LABEL_IMPORTED, createdAt = now))
                added++
            }
        }
        done(added)
    }
    fun removeImported() = viewModelScope.launch { rules.rulesNow().filter { it.label == LABEL_IMPORTED }.forEach { rules.delete(it.id) } }
    companion object { const val LABEL_IMPORTED = "Imported list" }
    fun delete(id: Long) = viewModelScope.launch { rules.delete(id) }
    fun unreport(number: String) = viewModelScope.launch { rules.unreport(number) }
    fun unblock(number: String) = viewModelScope.launch { blocked.unblock(number) }
    fun block(number: String, onResult: (Boolean) -> Unit) = viewModelScope.launch { onResult(blocked.block(number)) }
}

data class DuplicatesState(val loading: Boolean = true, val hasPermission: Boolean = true, val groups: List<DuplicateGroup> = emptyList())

@HiltViewModel
class DuplicatesViewModel @Inject constructor(private val contacts: ContactsRepository) : ViewModel() {
    val state: StateFlow<DuplicatesState> = contacts.contacts
        .map { DuplicatesState(false, true, DuplicateFinder.find(it)) }
        .flowOn(kotlinx.coroutines.Dispatchers.Default) // never on the UI thread
        .catch { emit(DuplicatesState(false, contacts.hasReadPermission(), emptyList())) }
        .stateIn(this, DuplicatesState(hasPermission = contacts.hasReadPermission()))

    private val _dismissed = MutableStateFlow<Set<String>>(emptySet())
    val dismissed: StateFlow<Set<String>> = _dismissed.asStateFlow()

    fun keyOf(g: DuplicateGroup) = g.contacts.map { it.id }.sorted().joinToString(",")
    fun dismiss(g: DuplicateGroup) { _dismissed.value = _dismissed.value + keyOf(g) }
    fun dismissAll(groups: List<DuplicateGroup>) { _dismissed.value = _dismissed.value + groups.map(::keyOf) }

    /** Links all raw contacts in the group into one aggregate (the platform's "join"). Reversible via split. */
    fun merge(g: DuplicateGroup, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        val first: ContactSummary = g.contacts.first()
        var ok = true
        g.contacts.drop(1).forEach { ok = contacts.join(first.id, it.id) && ok }
        if (ok) _dismissed.value = _dismissed.value + keyOf(g)
        onResult(ok)
    }

    /** Same number (with or without the same name): safe to link in bulk. Name-only matches need a look. */
    fun isSure(g: DuplicateGroup) = g.reason == DuplicateGroup.Reason.NAME_AND_NUMBER || g.reason == DuplicateGroup.Reason.SAME_NUMBER

    fun mergeAll(groups: List<DuplicateGroup>, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        var ok = true
        groups.forEach { g ->
            val first = g.contacts.first()
            var groupOk = true
            g.contacts.drop(1).forEach { groupOk = contacts.join(first.id, it.id) && groupOk }
            if (groupOk) _dismissed.value = _dismissed.value + keyOf(g)
            ok = ok && groupOk
        }
        onResult(ok)
    }
}

@HiltViewModel
class RemindersViewModel @Inject constructor(
    repo: RemindersRepository,
    private val scheduler: ReminderScheduler,
) : ViewModel() {
    val pending = repo.pending.stateIn(this, emptyList<Reminder>())
    fun cancel(id: Long) = viewModelScope.launch { scheduler.cancel(id) }
}

sealed interface BackupEvent {
    data object Exported : BackupEvent
    data class Restored(val summary: RestoreSummary) : BackupEvent
    data class VCardsExported(val count: Int) : BackupEvent
    data class Failed(val reason: String?) : BackupEvent
}

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backup: BackupManager,
    private val contacts: ContactsRepository,
    private val context: android.app.Application,
    private val settings: SettingsRepository,
    private val googleBackup: com.gitdailer.feature.settings.backup.GoogleAutoBackup,
    cloud: java.util.Optional<com.gitdailer.core.common.CloudBackupProvider>,
) : ViewModel() {
    /** Present only in builds with Drive backup (-Pgitdailer.drive=true). */
    val cloud: com.gitdailer.core.common.CloudBackupProvider? = cloud.orElse(null)
    val googleOn: StateFlow<Boolean> = settings.behaviour.map { it.googleBackup }.stateIn(this, true)
    private val _cloudLast = MutableStateFlow<Long?>(null)
    val cloudLast: StateFlow<Long?> = _cloudLast.asStateFlow()
    private val _cloudConnected = MutableStateFlow(false)
    val cloudConnected: StateFlow<Boolean> = _cloudConnected.asStateFlow()
    private val _consent = MutableStateFlow<android.content.IntentSender?>(null)
    val consent: StateFlow<android.content.IntentSender?> = _consent.asStateFlow()

    fun setGoogle(on: Boolean, version: String) = viewModelScope.launch {
        settings.updateBehaviour { it.copy(googleBackup = on) }
        googleBackup.refresh(version)
    }
    fun googleLastAt(): Long? = googleBackup.lastSnapshotAt()

    fun connectCloud(activity: android.app.Activity) = viewModelScope.launch {
        handleAuth(cloud?.authorize(activity) ?: return@launch)
    }
    fun consentResult(data: android.content.Intent?) = viewModelScope.launch {
        _consent.value = null
        handleAuth(cloud?.completeAuthorization(context, data) ?: return@launch)
    }
    private suspend fun handleAuth(a: com.gitdailer.core.common.CloudAuth) {
        when (a) {
            com.gitdailer.core.common.CloudAuth.Ready -> { _cloudConnected.value = true; _cloudLast.value = cloud?.latest(context)?.getOrNull() }
            is com.gitdailer.core.common.CloudAuth.NeedsConsent -> _consent.value = a.intentSender
            is com.gitdailer.core.common.CloudAuth.Failed -> _event.value = BackupEvent.Failed(a.message)
        }
    }
    fun cloudBackup(version: String) = run {
        val c = cloud ?: return@run BackupEvent.Failed(null)
        c.upload(context, backup.snapshot(includeNotes = true, appVersion = version))
            .fold({ _cloudLast.value = it; BackupEvent.Exported }, { BackupEvent.Failed(it.message) })
    }
    /** Contacts as one .vcf in the "Git Dailer" Drive folder (replaces the previous one). */
    fun cloudVcf() = run {
        val c = cloud ?: return@run BackupEvent.Failed(null)
        runCatching {
            val out = java.io.ByteArrayOutputStream()
            val n = contacts.exportVCards(contacts.contacts.first().map { it.lookupKey }, out)
            c.uploadFile(context, "Git Dailer contacts.vcf", "text/x-vcard", out.toByteArray()).getOrThrow()
            n
        }.fold({ vcfPrefs.edit().putLong("last", System.currentTimeMillis()).apply(); BackupEvent.VCardsExported(it) }, { BackupEvent.Failed(it.message) })
    }
    fun cloudRestore() = run {
        val c = cloud ?: return@run BackupEvent.Failed(null)
        c.download(context).fold({ text ->
            if (text == null) BackupEvent.Failed(null) else runCatching { BackupEvent.Restored(backup.restoreText(text)) }.getOrElse { BackupEvent.Failed(it.message) }
        }, { BackupEvent.Failed(it.message) })
    }

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _event = MutableStateFlow<BackupEvent?>(null)
    val event: StateFlow<BackupEvent?> = _event.asStateFlow()
    fun consumeEvent() { _event.value = null }

    fun export(uri: Uri, includeNotes: Boolean, version: String) = run {
        backup.export(uri, includeNotes, version).fold({ BackupEvent.Exported }, { BackupEvent.Failed(it.message) })
    }
    fun restore(uri: Uri) = run {
        backup.restore(uri).fold({ BackupEvent.Restored(it) }, { BackupEvent.Failed(it.message) })
    }
    fun exportVCards(uri: Uri) = run {
        runCatching {
            val keys = contacts.contacts.first().map { it.lookupKey }
            context.contentResolver.openOutputStream(uri, "wt")?.use { contacts.exportVCards(keys, it) } ?: error("cannot open file")
        }.fold({ vcfPrefs.edit().putLong("last", System.currentTimeMillis()).apply(); BackupEvent.VCardsExported(it) }, { BackupEvent.Failed(it.message) })
    }
    private val vcfPrefs by lazy { context.getSharedPreferences("vcf_export", android.content.Context.MODE_PRIVATE) }
    fun vcfLastAt(): Long? = vcfPrefs.getLong("last", 0L).takeIf { it > 0 }
    fun canReadContacts() = contacts.hasReadPermission()

    private fun run(block: suspend () -> BackupEvent) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            _event.value = try { block() } finally { _busy.value = false }
        }
    }
}

/** "SIM by group": contacts in a group (Work, Family…) call from the chosen SIM. */
@HiltViewModel
class SimGroupsViewModel @Inject constructor(
    private val groups: com.gitdailer.data.contacts.ContactGroups,
    private val simPrefs: com.gitdailer.data.local.SimPreferenceRepository,
    sims: com.gitdailer.data.sim.SimRepository,
) : ViewModel() {
    val accounts = sims.accounts
    private val _groups = MutableStateFlow<List<com.gitdailer.data.contacts.ContactGroup>>(emptyList())
    val groupList: StateFlow<List<com.gitdailer.data.contacts.ContactGroup>> = _groups.asStateFlow()
    val choices: StateFlow<Map<Long, String>> = simPrefs.all
        .map { l -> l.filter { it.scope == com.gitdailer.core.model.SimPreferenceScope.GROUP }.mapNotNull { p -> p.target.toLongOrNull()?.let { it to p.simKey } }.toMap() }
        .stateIn(this, emptyMap())

    init { viewModelScope.launch { _groups.value = groups.groups() } }
    fun set(groupId: Long, simKey: String?) = viewModelScope.launch { simPrefs.setForGroup(groupId, simKey) }
}

/** "Move phone-only contacts to Google": preview, pick the Google account, move (atomic per contact). */
@HiltViewModel
class MoveToGoogleViewModel @Inject constructor(
    private val mover: com.gitdailer.data.contacts.ContactMover,
    private val contacts: com.gitdailer.data.contacts.ContactsRepository,
    private val notes: NotesRepository,
    private val simPrefs: com.gitdailer.data.local.SimPreferenceRepository,
    private val favourites: com.gitdailer.data.local.FavoriteOrderRepository,
    private val media: com.gitdailer.data.local.CallerMediaRepository,
) : ViewModel() {
    data class State(
        val loading: Boolean = true,
        val phoneOnly: List<com.gitdailer.data.contacts.PhoneOnlyContact> = emptyList(),
        val accounts: List<com.gitdailer.core.model.ContactAccount> = emptyList(),
        val chosen: com.gitdailer.core.model.ContactAccount? = null,
        val moving: Boolean = false,
        val result: com.gitdailer.data.contacts.MoveResult? = null,
    )
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun load() = viewModelScope.launch {
        _state.value = State(loading = true)
        val google = contacts.writableAccounts().filter { it.type == com.gitdailer.data.contacts.ContactMover.GOOGLE }
        _state.value = State(loading = false, phoneOnly = mover.phoneOnly(), accounts = google, chosen = google.firstOrNull())
    }
    fun choose(a: com.gitdailer.core.model.ContactAccount) = _state.update { it.copy(chosen = a) }
    fun move() {
        val s = _state.value
        val account = s.chosen ?: return
        if (s.moving || s.phoneOnly.isEmpty()) return
        _state.update { it.copy(moving = true) }
        viewModelScope.launch {
            val r = mover.moveTo(account, s.phoneOnly) { old, new ->
                runCatching { notes.rekey(old, new) }
                runCatching { simPrefs.rekeyContact(old, new) }
                runCatching { favourites.rekey(old, new) }
                runCatching { media.rekey(old, new) }
            }
            contacts.refresh()
            _state.update { it.copy(moving = false, result = r, phoneOnly = mover.phoneOnly()) }
        }
    }
}

/** Settings → Account: "Continue with Google", or the signed-in account with Sign out. */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val accounts: com.gitdailer.core.common.AccountProvider,
    cloud: java.util.Optional<com.gitdailer.core.common.CloudBackupProvider>,
    settings: com.gitdailer.data.preferences.SettingsRepository,
) : ViewModel() {
    /** Date the free Pro year ends (null until the first open has been recorded). */
    val proFreeUntil: StateFlow<Long?> = settings.proFreeYearStartedAt
        .map { it?.let(com.gitdailer.core.common.ProStatus::freeUntil) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val eraser = com.gitdailer.core.common.AccountDataEraser(accounts, cloud.orElse(null))
    val account = accounts.account
    /** Drive is in this build, so deleting data can also remove the "Git Dailer" folder. */
    val hasDrive: Boolean = cloud.isPresent
    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()
    fun consumeMessage() { _message.value = null }
    private val _deleting = MutableStateFlow(false)
    val deleting: StateFlow<Boolean> = _deleting.asStateFlow()

    fun signIn(activity: android.app.Activity) = viewModelScope.launch {
        signInMessageRes(accounts.signIn(activity)).takeIf { it != 0 }?.let { _message.value = it }
    }
    fun signOut(context: android.content.Context) = viewModelScope.launch { accounts.signOut(context) }

    /** "Delete my Git Dailer data": Drive access withdrawn (+ folder if chosen), account forgotten. Phone data stays. */
    fun deleteMyData(context: android.content.Context, deleteDriveFolder: Boolean) = viewModelScope.launch {
        _deleting.value = true
        val r = eraser.erase(context, deleteDriveFolder)
        _deleting.value = false
        _message.value = if (r.isSuccess) R.string.account_deleted else R.string.account_delete_failed
    }
}

/** The message for a failed sign-in, 0 when there is nothing to say (success or cancelled). */
internal fun signInMessageRes(r: com.gitdailer.core.common.SignInResult): Int = when (com.gitdailer.core.common.SignInMessage.of(r)) {
    com.gitdailer.core.common.SignInMessage.UNAVAILABLE -> R.string.account_unavailable
    com.gitdailer.core.common.SignInMessage.RETRY -> R.string.account_failed
    null -> 0
}
