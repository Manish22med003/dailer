package com.gitdailer.data.sim

import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Where a call came from: a SIM / carrier account, or another calling app such as WhatsApp. */
sealed interface CallSource {
    data object Mobile : CallSource
    data class App(val packageName: String, val label: String) : CallSource
}

/**
 * Names the app behind a phone account component ("com.whatsapp/…"). Telephony and SIM accounts
 * are [CallSource.Mobile]. Package visibility for calling apps comes from the app manifest's
 * `<queries>` on `android.telecom.ConnectionService`.
 */
@Singleton
class CallSourceResolver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sims: SimRepository,
) {
    private val labels = ConcurrentHashMap<String, String>()

    fun sourceOf(phoneAccountComponent: String?, phoneAccountId: String? = null): CallSource {
        val pkg = phoneAccountComponent?.substringBefore('/')?.takeIf { it.isNotBlank() } ?: return CallSource.Mobile
        if (pkg in TELEPHONY_PACKAGES) return CallSource.Mobile
        if (phoneAccountId != null && sims.accountForKey(com.gitdailer.core.model.SimAccount.keyOf(phoneAccountComponent, phoneAccountId)) != null) return CallSource.Mobile
        val label = labelOf(pkg) ?: return CallSource.Mobile
        return CallSource.App(pkg, label)
    }

    fun labelOf(packageName: String): String? = labels[packageName] ?: (runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrNull()
        // 1.4: an app installed only in the work profile (e.g. Teams) is invisible here; find it there ("Work Microsoft Teams").
        ?: com.gitdailer.core.common.ProfileApps.find(context, packageName)?.label)?.also { labels[packageName] = it }

    fun launchIntent(packageName: String): Intent? =
        runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)


    companion object {
        private val TELEPHONY_PACKAGES = setOf("com.android.phone", "com.android.server.telecom", "com.google.android.dialer", "com.samsung.android.incallui")
    }
}
