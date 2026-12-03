package com.gitdailer.core.model

/** A call-capable account (usually a SIM subscription) as exposed by Telecom. */
data class SimAccount(
    val componentName: String,
    val handleId: String,
    val label: String,
    val number: String?,
    /** ARGB colour supplied by the platform, if any. */
    val color: Int?,
    /** 0-based slot index if known. */
    val slotIndex: Int?,
    val subscriptionId: Int?,
    val countryIso: String?,
    val carrierName: String?,
    val isRoaming: Boolean,
    val supportsVideo: Boolean,
    val isEmbedded: Boolean,
) {
    val key: String get() = keyOf(componentName, handleId)

    /** Short human label: "SIM 1" style fallback when the carrier label is empty. */
    fun shortLabel(): String = slotIndex?.let { "SIM ${it + 1}" } ?: label

    companion object {
        fun keyOf(component: String?, handleId: String): String = "${component.orEmpty()}/$handleId"
    }
}
