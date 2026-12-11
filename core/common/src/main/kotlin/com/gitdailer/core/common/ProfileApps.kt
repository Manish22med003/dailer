package com.gitdailer.core.common

import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserHandle

/**
 * Apps installed only in the work profile (Teams on a work phone, for example) are invisible to
 * PackageManager in the personal profile. LauncherApps can see the user's own profiles without any
 * permission, so this finds the app there: its label (badged "Work …" by the system), icon and how to open it.
 */
object ProfileApps {
    data class Found(val label: String, val otherProfile: Boolean, val user: UserHandle, val component: android.content.ComponentName)

    /** [pkg] in this profile first, then in the user's other profiles. Null when it isn't installed anywhere we can see. */
    fun find(context: Context, pkg: String): Found? = runCatching {
        val la = context.getSystemService(LauncherApps::class.java) ?: return null
        val me = Process.myUserHandle()
        val profiles = la.profiles.sortedBy { if (it == me) 0 else 1 }
        for (user in profiles) {
            val info = runCatching { la.getActivityList(pkg, user) }.getOrNull()?.firstOrNull() ?: continue
            val other = user != me
            val raw = info.label?.toString()?.takeIf { it.isNotBlank() } ?: continue
            val label = if (other) context.packageManager.getUserBadgedLabel(raw, user).toString() else raw
            return Found(label, other, user, info.componentName)
        }
        null
    }.getOrNull()

    /** The app's icon from whichever profile has it (with the work badge for the work profile). */
    fun icon(context: Context, pkg: String): Drawable? = runCatching {
        val la = context.getSystemService(LauncherApps::class.java) ?: return null
        val f = find(context, pkg) ?: return null
        la.getActivityList(pkg, f.user).firstOrNull()?.getBadgedIcon(0)
    }.getOrNull()

    /** Opens the app in the profile it lives in. False when it can't be found or opened. */
    fun open(context: Context, pkg: String): Boolean = runCatching {
        val f = find(context, pkg) ?: return false
        context.getSystemService(LauncherApps::class.java)?.startMainActivity(f.component, f.user, null, null) ?: return false
        true
    }.getOrDefault(false)
}
