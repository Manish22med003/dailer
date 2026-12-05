package com.gitdailer.feature.assistant

import android.content.Context
import android.provider.ContactsContract
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gitdailer.core.common.AccountProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.assistantStore by preferencesDataStore("call_assistant")

data class AssistantSettings(
    val enabled: Boolean = false,
    val number: String = "",
    /** "<simKey>|<type>" for each forwarding the operator confirmed. */
    val confirmed: Set<String> = emptySet(),
) {
    fun isOn(simKey: String, type: ForwardType) = "$simKey|${type.name}" in confirmed
}

/** What the messages screen shows. */
sealed interface MessagesState {
    data object Loading : MessagesState
    data class Shown(val messages: List<AssistantMessage>) : MessagesState
    data object NotSetUp : MessagesState
    data object SignInNeeded : MessagesState
}

/**
 * Call assistant state: settings and confirmed forwarding (DataStore), and the messages fetched from
 * GIANT ROCK's server. Nothing here touches calling; it only places operator codes when the user asks.
 */
@Singleton
class AssistantRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accounts: AccountProvider,
) {
    private object K {
        val enabled = booleanPreferencesKey("enabled")
        val number = stringPreferencesKey("number")
        val confirmed = stringSetPreferencesKey("confirmed")
        val lastSeenId = stringPreferencesKey("last_seen_id")
        val hidden = stringSetPreferencesKey("hidden")
        val unread = stringSetPreferencesKey("unread")
    }

    private val store get() = context.assistantStore

    val settings: Flow<AssistantSettings> = store.data.map { p ->
        AssistantSettings(p[K.enabled] ?: false, p[K.number].orEmpty(), p[K.confirmed].orEmpty())
    }

    /** Messages not opened yet (drives the Recents chip). */
    val unreadCount: Flow<Int> = store.data.map { p -> (p[K.unread].orEmpty() - p[K.hidden].orEmpty()).size }

    private val _messages = MutableStateFlow<MessagesState>(MessagesState.Loading)
    val messages: StateFlow<MessagesState> = _messages.asStateFlow()

    suspend fun setEnabled(on: Boolean) = store.edit { it[K.enabled] = on; if (!on) it[K.confirmed] = emptySet() }
    suspend fun setNumber(n: String) = store.edit { it[K.number] = n }
    suspend fun setConfirmed(simKey: String, type: ForwardType, on: Boolean) = store.edit { p ->
        val key = "$simKey|${type.name}"
        p[K.confirmed] = if (on) p[K.confirmed].orEmpty() + key else p[K.confirmed].orEmpty() - key
    }

    suspend fun hide(id: String) = store.edit { it[K.hidden] = it[K.hidden].orEmpty() + id }
    suspend fun markAllRead() = store.edit { it[K.unread] = emptySet() }

    /**
     * Fetches from the server. Returns the messages that are new since the last fetch (for notifications)
     * and updates [messages] for the screen. Never throws.
     */
    suspend fun refresh(): List<AssistantMessage> = withContext(Dispatchers.IO) {
        val result = AssistantClient.fetch(runCatching { accounts.idToken() }.getOrNull(), since = null)
        val prefs: Preferences = store.data.first()
        when (result) {
            FetchResult.NotSetUp -> { _messages.value = MessagesState.NotSetUp; emptyList() }
            FetchResult.SignInNeeded -> { _messages.value = MessagesState.SignInNeeded; emptyList() }
            is FetchResult.Ok -> {
                val hidden = prefs[K.hidden].orEmpty()
                val list = result.messages.filter { it.id !in hidden }.map { m -> m.copy(callerName = m.callerName ?: contactName(m.caller)) }
                _messages.value = MessagesState.Shown(list)
                val lastSeen = prefs[K.lastSeenId]
                // The server lists newest first; everything before the last one we saw is new.
                val fresh = if (lastSeen == null) list else list.takeWhile { it.id != lastSeen }
                store.edit { p ->
                    list.firstOrNull()?.let { p[K.lastSeenId] = it.id }
                    p[K.unread] = (p[K.unread].orEmpty() + fresh.map { it.id }) - hidden
                }
                fresh
            }
        }
    }

    /** The phone's own contact name for [number], if it has one. */
    fun contactName(number: String): String? = runCatching {
        val uri = android.net.Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, android.net.Uri.encode(number))
        context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    fun dropFromScreen(id: String) {
        val s = _messages.value
        if (s is MessagesState.Shown) _messages.value = MessagesState.Shown(s.messages.filter { it.id != id })
    }
}
