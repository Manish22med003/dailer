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
    MICROPHONE(listOf(Manifest.permission.RECORD_AUDIO));

    fun isGranted(context: Context): Boolean = permissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        /** Permissions requested during onboarding (microphone is only asked on first voice search). */
        val core = listOf(PHONE, CONTACTS, CALL_LOG, NOTIFICATIONS)
    }
}

fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
