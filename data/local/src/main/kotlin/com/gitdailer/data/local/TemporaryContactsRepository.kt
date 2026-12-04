package com.gitdailer.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Contacts the user saved "for a while" (delivery, plumber…): deleted automatically after the date. */
@Singleton
class TemporaryContactsRepository @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("temporary_contacts", Context.MODE_PRIVATE)
    private val _expiry = MutableStateFlow(load())
    /** lookupKey → epoch millis when it will be deleted. */
    val expiry: StateFlow<Map<String, Long>> = _expiry.asStateFlow()

    fun set(lookupKey: String, expiresAt: Long?) {
        if (expiresAt == null) prefs.edit().remove(lookupKey).apply() else prefs.edit().putLong(lookupKey, expiresAt).apply()
        _expiry.value = load()
    }

    fun expired(now: Long): List<String> = _expiry.value.filterValues { it <= now }.keys.toList()

    private fun load(): Map<String, Long> = prefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()
}
