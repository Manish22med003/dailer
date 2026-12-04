package com.gitdailer.telecom

import android.content.Context
import android.content.Intent

/** Implemented by the app module so the telecom layer can open screens without depending on UI modules. */
interface CallUiIntents {
    fun inCallScreen(context: Context): Intent
    fun recents(context: Context): Intent
    fun dial(context: Context, number: String): Intent
    /** Opens a contact's page in Git Dailer (birthday notifications). */
    fun contact(context: Context, lookupKey: String): Intent = recents(context)
    /** Opens the after-call note screen; [voice] starts dictation straight away. */
    fun postCallNote(context: Context, number: String, name: String?, lookupKey: String, endedAt: Long, voice: Boolean): Intent? = null
}
