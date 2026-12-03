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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FavouritesUiState(
    val loading: Boolean = true,
    val hasPermission: Boolean = true,
    val favourites: List<ContactSummary> = emptyList(),
    /** Non-favourite contacts with numbers, for the "Add favourite" picker. */
    val candidates: List<ContactSummary> = emptyList(),
)

@HiltViewModel
class FavouritesViewModel @Inject constructor(
    private val contacts: ContactsRepository,
    private val order: FavoriteOrderRepository,
    private val sims: SimRepository,
    private val numbers: PhoneNumbers,
) : ViewModel() {
    private val permission = MutableStateFlow(contacts.hasReadPermission())

    val state: StateFlow<FavouritesUiState> = combine(contacts.contacts, order.order, permission) { list, saved, _ ->
        FavouritesUiState(
            loading = false,
            hasPermission = contacts.hasReadPermission(),
            favourites = FavouriteOrdering.apply(list.filter { it.starred }, saved),
            candidates = list.filter { !it.starred && it.phones.isNotEmpty() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FavouritesUiState())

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
