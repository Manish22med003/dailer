package com.gitdailer.feature.contacts.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.common.di.DefaultDispatcher
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.data.contacts.ContactsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.text.Normalizer
import javax.inject.Inject

data class ContactSection(val label: String, val contacts: List<ContactSummary>)

data class ContactsListUiState(
    val loading: Boolean = true,
    val hasPermission: Boolean = true,
    val query: String = "",
    val sections: List<ContactSection> = emptyList(),
    val total: Int = 0,
    /** Matches from the work profile, shown under their own header while searching. */
    val work: List<ContactSummary> = emptyList(),
)

@HiltViewModel
class ContactsListViewModel @Inject constructor(
    private val contacts: ContactsRepository,
    @DefaultDispatcher private val default: CoroutineDispatcher,
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val permission = MutableStateFlow(contacts.hasReadPermission())

    @OptIn(kotlinx.coroutines.FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val work = query.debounce(250).mapLatest { q -> if (q.isBlank()) emptyList() else contacts.searchWork(q) }

    val state: StateFlow<ContactsListUiState> = combine(contacts.contacts, query, permission, work.onStart { emit(emptyList()) }) { list, q, _, w ->
        val filtered = ContactSearch.filter(list, q)
        ContactsListUiState(
            loading = false,
            hasPermission = contacts.hasReadPermission(),
            query = q,
            sections = ContactSearch.sections(filtered),
            total = list.size,
            work = if (q.isBlank()) emptyList() else w,
        )
    }.flowOn(default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContactsListUiState())

    /**
     * What the search box shows. Held as Compose state and updated on the main thread right away: feeding
     * the box from [state] (filtered on a background thread) made keyboards lose typed letters.
     */
    val queryText = androidx.compose.runtime.mutableStateOf("")
    fun setQuery(q: String) { queryText.value = q; query.value = q }
    fun refreshPermission() { permission.value = contacts.hasReadPermission() }
}

/** Pure search and sectioning, accent- and case-insensitive; digits also match numbers. */
object ContactSearch {
    fun normalize(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

    fun filter(list: List<ContactSummary>, q: String): List<ContactSummary> {
        val query = q.trim()
        if (query.isEmpty()) return list
        val n = normalize(query)
        val digits = query.filter { it.isDigit() }
        val digitQuery = digits.length >= 2 && digits.length >= query.count { !it.isWhitespace() } - 1
        return list.filter { c ->
            val name = normalize(c.displayName)
            name.contains(n) || name.split(' ').any { it.startsWith(n) } ||
                com.gitdailer.core.common.NameMatch.matches(c.displayName, query) ||
                (digitQuery && c.phones.any { p -> p.number.filter(Char::isDigit).contains(digits) })
        }.sortedBy { c -> if (normalize(c.displayName).startsWith(n)) 0 else 1 }
    }

    fun sections(list: List<ContactSummary>): List<ContactSection> =
        list.groupBy { it.indexLabel ?: "#" }.map { (k, v) -> ContactSection(k, v) }
            .sortedWith(compareBy<ContactSection> { if (it.label == "#") 1 else 0 }.thenBy { list.indexOf(it.contacts.first()) })
}
