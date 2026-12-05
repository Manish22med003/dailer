package com.gitdailer.core.recording

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Personal call recording. On Android 10+ an app can only hear a call while one of its Accessibility services
 * is switched on by the user, so this service exists for that alone: it reads no screen content and performs
 * no actions (see res/xml/call_recording_accessibility.xml). It is declared only in builds made with
 * -Pgitdailer.callrec=true (never the Play build, whose policy forbids it). Recording always shows a
 * notification, and the user is reminded to tell the other person.
 */
class CallRecordingAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}

object CallRecordingAccess {
    private fun component(context: Context) = ComponentName(context, CallRecordingAccessibilityService::class.java)

    /** True when this build includes the recording service at all. */
    fun isAvailable(context: Context): Boolean = runCatching {
        context.packageManager.getServiceInfo(component(context), 0); true
    }.getOrDefault(false)

    /** True when the user has switched the service on in Android's Accessibility settings. */
    fun isEnabled(context: Context): Boolean {
        if (!isAvailable(context)) return false
        val on = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = component(context)
        return on.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun settingsIntent(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
