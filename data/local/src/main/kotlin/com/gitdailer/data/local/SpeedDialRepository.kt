package com.gitdailer.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class SpeedDial(val digit: Int, val number: String, val name: String?)

/** Keypad speed dial: long-press 2–9 to call. Small, so kept in SharedPreferences. */
@Singleton
class SpeedDialRepository @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("speed_dial", Context.MODE_PRIVATE)
    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<Map<Int, SpeedDial>> = _entries.asStateFlow()

    fun get(digit: Int): SpeedDial? = _entries.value[digit]

    fun set(digit: Int, number: String, name: String?) {
        require(digit in DIGITS)
        prefs.edit().putString("n$digit", number).putString("name$digit", name).apply()
        _entries.value = load()
    }

    fun remove(digit: Int) { prefs.edit().remove("n$digit").remove("name$digit").apply(); _entries.value = load() }

    private fun load(): Map<Int, SpeedDial> = DIGITS.mapNotNull { d ->
        prefs.getString("n$d", null)?.takeIf { it.isNotBlank() }?.let { d to SpeedDial(d, it, prefs.getString("name$d", null)) }
    }.toMap()

    companion object { val DIGITS = 2..9 }
}
