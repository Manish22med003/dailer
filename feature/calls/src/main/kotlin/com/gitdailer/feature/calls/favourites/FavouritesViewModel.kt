package com.gitdailer.feature.calls.favourites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.FavoriteOrderRepository
import com.gitdailer.data.sim.SimRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.calllog.stats.CallArchiveRepository
import com.gitdailer.data.calllog.stats.KeepInTouch
import com.gitdailer.data.calllog.stats.Relationships
import com.gitdailer.data.local.WarningsRepository
import javax.inject.Inject

data class FavouritesUiState(
    val loading: Boolean = true,
    val hasPermission: Boolean = true,
    val favourites: List<ContactSummary> = emptyList(),
    /** Non-favourite contacts with numbers, for the "Add favourite" picker. */
    val candidates: List<ContactSummary> = emptyList(),
    /** People you usually talk to but haven't lately (contacts only, max 3). */
    val nudges: List<Nudge> = emptyList(),
)

data class Nudge(val contact: ContactSummary, val number: String, val info: KeepInTouch)

@HiltViewModel
class FavouritesViewModel @Inject constructor(
    private val contacts: ContactsRepository,
    private val order: FavoriteOrderRepository,
    private val sims: SimRepository,
    private val numbers: PhoneNumbers,
    private val archive: CallArchiveRepository,
    private val callLog: CallLogRepository,
    private val warnings: WarningsRepository,
) : ViewModel() {
    private val permission = MutableStateFlow(contacts.hasReadPermission())
    private val nudgeCandidates = MutableStateFlow<List<KeepInTouch>>(emptyList())

    init { refreshNudges() }

    /** Recomputed when the screen opens; cheap (one archive read, pure grouping). */
    fun refreshNudges() = viewModelScope.launch {
        if (!callLog.hasReadPermission()) return@launch
        runCatching {
            archive.sync()
            val now = System.currentTimeMillis()
            val found = Relationships.keepInTouch(archive.since(now - 366 * 86_400_000L), now, limit = 6)
            nudgeCandidates.value = found.filterNot { warnings.isDismissed(it.key, kindOf(it)) }
        }
    }

    fun dismissNudge(n: Nudge) = viewModelScope.launch {
        warnings.dismiss(n.info.key, kindOf(n.info))
        nudgeCandidates.value = nudgeCandidates.value.filterNot { it.key == n.info.key }
    }

    // A new conversation changes lastTalkedAt, so a later silence can nudge again.
    private fun kindOf(k: KeepInTouch) = "KEEP_IN_TOUCH:${k.lastTalkedAt}"

    val state: StateFlow<FavouritesUiState> = combine(contacts.contacts, order.order, permission, nudgeCandidates) { list, saved, _, found ->
        val byKey = HashMap<String, ContactSummary>()
        list.forEach { c -> c.phones.forEach { p -> p.number.filter(Char::isDigit).takeLast(9).takeIf { it.length >= 7 }?.let { byKey.putIfAbsent(it, c) } } }
        FavouritesUiState(
            nudges = found.mapNotNull { k -> byKey[k.key]?.let { Nudge(it, k.number, k) } }.take(3),
            loading = false,
            hasPermission = contacts.hasReadPermission(),
            favourites = FavouriteOrdering.apply(list.filter { it.starred }, saved),
            candidates = list.filter { !it.starred && it.phones.isNotEmpty() },
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FavouritesUiState())

    fun refreshPermission() { permission.value = contacts.hasReadPermission() }
    fun add(c: ContactSummary) = viewModelScope.launch { contacts.setStarred(c.id, true) }
    fun remove(c: ContactSummary) = viewModelScope.launch { contacts.setStarred(c.id, false) }
    fun move(c: ContactSummary, delta: Int) = viewModelScope.launch {
        order.setOrder(FavouriteOrdering.move(state.value.favourites.map { it.lookupKey }, c.lookupKey, delta))
    }
    fun format(n: String) = numbers.format(n, sims.regionIso(null))
}

/** Pure ordering logic: saved order first, new favourites appended alphabetically. */
object FavouriteOrdering {
    fun apply(favs: List<ContactSummary>, saved: List<String>): List<ContactSummary> {
        val pos = saved.withIndex().associate { it.value to it.index }
        return favs.sortedWith(compareBy<ContactSummary> { pos[it.lookupKey] ?: Int.MAX_VALUE }.thenBy { it.sortKey.lowercase() })
    }

    fun move(keys: List<String>, key: String, delta: Int): List<String> {
        val list = keys.toMutableList()
        val i = list.indexOf(key)
        if (i < 0) return keys
        val j = (i + delta).coerceIn(0, list.lastIndex)
        list.removeAt(i)
        list.add(j, key)
        return list
    }
}
