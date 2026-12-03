package com.gitdailer.telecom

import android.content.Context
import android.content.Intent

/** Implemented by the app module so the telecom layer can open screens without depending on UI modules. */
interface CallUiIntents {
    fun inCallScreen(context: Context): Intent
    fun recents(context: Context): Intent
    fun dial(context: Context, number: String): Intent
}
