package com.gitdailer.core.common

import kotlinx.coroutines.flow.Flow

/** 1.4: "Wish automatically every year": the assistant calls this contact on their birthday / anniversary. */
data class AutoWish(val birthday: Boolean, val anniversary: Boolean)

/** Read and set from a contact's page; bound by the call assistant feature. */
interface AutoWishSource {
    /** Null when the contact isn't marked. */
    fun observe(lookupKey: String): Flow<AutoWish?>
    /** Both false removes the mark. [number] is the number the assistant calls. */
    suspend fun set(lookupKey: String, name: String, number: String, wish: AutoWish)
    /** True while the call assistant is switched on (the mark does nothing without it). */
    fun assistantOn(): Flow<Boolean>
}
