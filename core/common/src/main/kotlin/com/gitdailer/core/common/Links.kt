package com.gitdailer.core.common

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Public web pages the app links to. One place, so Play's required links can't drift. */
object Links {
    const val PRIVACY = "https://dailer.giantrock.org/privacy"
    const val DELETE_ACCOUNT = "https://dailer.giantrock.org/delete-account"

    /** Opens [url] in the browser; does nothing if the phone has none. */
    fun open(context: Context, url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { AppLog.w("no browser for link", it) }
    }
}
