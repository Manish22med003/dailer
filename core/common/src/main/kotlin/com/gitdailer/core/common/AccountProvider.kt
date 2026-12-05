package com.gitdailer.core.common

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.flow.StateFlow

/** The Google account the user signed in with (name and photo only for display). */
data class SignedInAccount(val email: String, val name: String?, val photoUrl: String?)

sealed interface SignInResult {
    data class Success(val account: SignedInAccount) : SignInResult
    data object Cancelled : SignInResult
    /** [unavailable]: Google sign-in can't work in this build (app not registered / DEVELOPER_ERROR). */
    data class Failed(val message: String?, val unavailable: Boolean = false) : SignInResult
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
     * Forgets the signed-in account on this phone and signs out of the shared login. Never deletes the
     * GIANT ROCK (Firebase) user: other GIANT ROCK apps use the same login.
     */
    suspend fun forget(context: Context)
    /** A fresh GIANT ROCK (Firebase) ID token for our own server, or null when not signed in. */
    suspend fun idToken(): String? = null
}

/** Recognises Google's "this app isn't registered" sign-in failures (DEVELOPER_ERROR, status 10, 28433). */
object SignInErrors {
    private val CONFIG = Regex("""DEVELOPER_ERROR|\[28433]|(^|\D)10:|not set up correctly|no firebase app""", RegexOption.IGNORE_CASE)
    fun isConfigError(message: String?): Boolean = message != null && CONFIG.containsMatchIn(message)
}

/**
 * "Delete my Git Dailer data" (Settings → Account): withdraws Drive access, optionally deletes the
 * "Git Dailer" Drive folder, forgets the account and signs out. Data on the phone stays, and the
 * shared GIANT ROCK login is left alone (it is deleted at giantrock.org/delete-account).
 */
class AccountDataEraser(private val accounts: AccountProvider, private val cloud: CloudBackupProvider?) {
    suspend fun erase(context: Context, deleteDriveFolder: Boolean): Result<Unit> {
        val email = accounts.account.value?.email
        val drive = cloud?.disconnect(context, email, deleteDriveFolder) ?: Result.success(Unit)
        accounts.forget(context)
        return drive
    }
}

/** Which message to show for a sign-in result; null when nothing needs saying (success or cancelled). */
enum class SignInMessage { UNAVAILABLE, RETRY;
    companion object {
        fun of(r: SignInResult): SignInMessage? = when (r) {
            is SignInResult.Failed -> if (r.unavailable) UNAVAILABLE else RETRY
            else -> null
        }
    }
}
