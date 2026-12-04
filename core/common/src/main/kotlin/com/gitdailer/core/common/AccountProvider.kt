package com.gitdailer.core.common

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.flow.StateFlow

/** The Google account the user signed in with (name and photo only for display). */
data class SignedInAccount(val email: String, val name: String?, val photoUrl: String?)

sealed interface SignInResult {
    data class Success(val account: SignedInAccount) : SignInResult
    data object Cancelled : SignInResult
    data class Failed(val message: String?) : SignInResult
}

/**
 * "Continue with Google". Never asked at first launch: calling, contacts and recents work without an
 * account. Features that want one (AI, Drive) ask only when the user turns them on.
 */
interface AccountProvider {
    val account: StateFlow<SignedInAccount?>
    /** True when features must ask for sign-in first (owner's choice; build flag `gitdailer.signin`). */
    val signInRequired: Boolean
    suspend fun signIn(activity: Activity): SignInResult
    suspend fun signOut(context: Context)
    /**
     * Deletes the Git Dailer account (the Firebase user of the shared login), then signs out. May ask
     * the user to pick their Google account again when Firebase wants a recent sign-in.
     */
    suspend fun deleteAccount(activity: Activity): Result<Unit>
}
