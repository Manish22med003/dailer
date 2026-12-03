package com.gitdailer.core.model

/** Placement outcome of an outgoing call request. */
sealed interface PlaceCallResult {
    data object Placed : PlaceCallResult
    data object PermissionRequired : PlaceCallResult
    data object NotDefaultDialer : PlaceCallResult
    data object NoCallCapableAccount : PlaceCallResult
    data class SimSelectionRequired(val accounts: List<SimAccount>, val suggested: SimAccount?) : PlaceCallResult
    data class Failed(val message: String) : PlaceCallResult
}
