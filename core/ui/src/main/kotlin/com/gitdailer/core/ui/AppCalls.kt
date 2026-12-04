package com.gitdailer.core.ui

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import com.gitdailer.core.model.ThirdPartyAction

/**
 * Calls and chats in other apps (WhatsApp, Signal, Telegram…). Android hands those calls only to the
 * app itself, so Git Dailer starts them through the contact data rows the app published.
 */
object AppCalls {
    private val WHATSAPP = listOf("com.whatsapp", "com.whatsapp.w4b")

    fun label(context: Context, pkg: String?): String? = pkg?.let {
        runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(it, 0)).toString() }.getOrNull()
    }

    /** Voice and video actions first (WhatsApp before others), then chats. */
    fun sorted(actions: List<ThirdPartyAction>): List<ThirdPartyAction> = actions
        .filter { it.kind != ThirdPartyAction.Kind.OTHER }
        .sortedWith(compareBy({ !it.isWhatsApp }, { it.kind.ordinal }))

    fun launch(context: Context, a: ThirdPartyAction): Boolean = runCatching {
        val uri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, a.dataId)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, a.mimeType).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    fun whatsAppInstalled(context: Context): String? = WHATSAPP.firstOrNull { pkg ->
        @Suppress("DEPRECATION") runCatching { context.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)
    }

    /** Opens a WhatsApp chat with any number (no contact needed). [e164] like "+919876543210". */
    fun openWhatsAppChat(context: Context, e164: String): Boolean {
        val pkg = whatsAppInstalled(context) ?: return false
        val digits = e164.filter(Char::isDigit)
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}
