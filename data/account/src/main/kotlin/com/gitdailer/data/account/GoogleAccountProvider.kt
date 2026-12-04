package com.gitdailer.data.account

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.gitdailer.core.common.AccountProvider
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.SignInResult
import com.gitdailer.core.common.SignedInAccount
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sign in with Google through Credential Manager (the same flow as the other GIANT ROCK apps). Only
 * the email, name and photo link are kept, on the phone, for display; the ID token is not stored.
 * Drive access is a separate, later consent (scope drive.file) asked only when Drive is used.
 * In release builds the Google ID token is also handed to Firebase Auth (shared GIANT ROCK login).
 */
@Singleton
class GoogleAccountProvider @Inject constructor(@ApplicationContext context: Context) : AccountProvider {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val _account = MutableStateFlow(load())
    override val account: StateFlow<SignedInAccount?> = _account.asStateFlow()
    override val signInRequired: Boolean = BuildConfig.SIGN_IN_REQUIRED

    private suspend fun googleCredential(activity: Activity): GoogleIdTokenCredential? {
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.SERVER_CLIENT_ID).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val cred = CredentialManager.create(activity).getCredential(activity, request).credential
        return if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) GoogleIdTokenCredential.createFrom(cred.data) else null
    }

    override suspend fun signIn(activity: Activity): SignInResult = try {
        val g = googleCredential(activity)
        if (g != null) {
            FirebaseLink.signIn(activity, g.idToken)
            val a = SignedInAccount(g.id, g.displayName, g.profilePictureUri?.toString())
            prefs.edit().putString("email", a.email).putString("name", a.name).putString("photo", a.photoUrl).apply()
            _account.value = a
            SignInResult.Success(a)
        } else SignInResult.Failed("unexpected credential")
    } catch (e: GetCredentialCancellationException) {
        SignInResult.Cancelled
    } catch (e: Exception) {
        AppLog.w("google sign-in failed", e)
        SignInResult.Failed(e.message)
    }

    override suspend fun signOut(context: Context) {
        FirebaseLink.signOut(context)
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
        prefs.edit().clear().apply()
        _account.value = null
    }

    override suspend fun deleteAccount(activity: Activity): Result<Unit> = runCatching {
        FirebaseLink.delete(activity) { googleCredential(activity)?.idToken }
        signOut(activity)
    }.onFailure { AppLog.w("delete account failed", it) }

    private fun load(): SignedInAccount? = prefs.getString("email", null)?.let { SignedInAccount(it, prefs.getString("name", null), prefs.getString("photo", null)) }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AccountModule {
    @Binds abstract fun account(impl: GoogleAccountProvider): AccountProvider
}

/**
 * Firebase Auth on top of the Google sign-in. Firebase only exists when the build had
 * google-services.json applied (release); in debug builds there is no FirebaseApp and this is a no-op,
 * so the app still runs. A Firebase failure never blocks the Google sign-in itself.
 */
internal object FirebaseLink {
    private fun available(context: Context) = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    suspend fun signIn(context: Context, idToken: String) {
        if (!available(context)) return
        runCatching { FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await() }
            .onFailure { AppLog.w("firebase sign-in failed", it) }
    }

    fun signOut(context: Context) {
        if (available(context)) runCatching { FirebaseAuth.getInstance().signOut() }
    }

    /** Deletes the Firebase user; re-authenticates with a fresh Google token when Firebase asks for it. */
    suspend fun delete(context: Context, freshIdToken: suspend () -> String?) {
        if (!available(context)) return
        val user = FirebaseAuth.getInstance().currentUser ?: return
        try {
            user.delete().await()
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            val token = freshIdToken() ?: throw e
            user.reauthenticate(GoogleAuthProvider.getCredential(token, null)).await()
            user.delete().await()
        }
    }
}
