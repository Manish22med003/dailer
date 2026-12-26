package com.gitdailer.core.ai

/**
 * Owner, 26 Dec 2026: AI is on by default and its model downloads by itself, with no question, as soon as the
 * user is signed in (or at once in builds without sign-in). Only switching AI off stops that.
 */
object AiAuto {
    /** [choice] is the AI switch as the user left it; null when they never touched it. */
    fun shouldStart(signedIn: Boolean, signInRequired: Boolean, pro: Boolean, choice: Boolean?): Boolean =
        pro && (signedIn || !signInRequired) && choice != false
}
