package com.gitdailer.core.common

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Runtime permission groups the app asks for, each with a single user-facing purpose. */
enum class AppPermission(val permissions: List<String>) {
    CONTACTS(listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)),
    PHONE(listOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)),
    CALL_LOG(listOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG)),
    NOTIFICATIONS(
        if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
    ),
    BLUETOOTH(if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_CONNECT) else emptyList()),
    MICROPHONE(listOf(Manifest.permission.RECORD_AUDIO)),
    CALENDAR(listOf(Manifest.permission.READ_CALENDAR));

    fun isGranted(context: Context): Boolean = permissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        /** Permissions requested during onboarding. */
        val core = listOf(PHONE, CONTACTS, CALL_LOG, NOTIFICATIONS)
        /** Everything, for the one-tap setup: core plus headset names, voice notes and calendar-aware replies. */
        val all = core + listOf(BLUETOOTH, MICROPHONE, CALENDAR)

        /**
         * The permissions to actually request. Google Play allows the call log only to the default
         * phone app, so CALL_LOG is left out until the user has made Git Dailer their phone app.
         */
        fun requestable(groups: List<AppPermission>, roleHeld: Boolean): List<String> =
            groups.filter { roleHeld || it != CALL_LOG }.flatMap { it.permissions }
    }
}

fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
