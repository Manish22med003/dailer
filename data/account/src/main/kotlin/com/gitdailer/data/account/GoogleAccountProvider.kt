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
import com.gitdailer.core.common.SignInErrors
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
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sign in with Google through Credential Manager (the same flow as the other GIANT ROCK apps). Only
 * the email, name and photo link are kept, on the phone, for display; the ID token is not stored.
 * Drive access is a separate, later consent (scope drive.file) asked only when Drive is used.
 * In release builds the Google ID token is also handed to Firebase Auth (shared GIANT ROCK login).
 * The Firebase user is shared by every GIANT ROCK app, so this app never deletes it.
 */
@Singleton
class GoogleAccountProvider @Inject constructor(@ApplicationContext context: Context) : AccountProvider {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val _account = MutableStateFlow(load())
    override val account: StateFlow<SignedInAccount?> = _account.asStateFlow()
    override val signInRequired: Boolean = BuildConfig.SIGN_IN_REQUIRED
    private val appContext = context.applicationContext

    override suspend fun idToken(): String? = if (_account.value == null) null else FirebaseLink.idToken(appContext)

    private suspend fun googleCredential(activity: Activity): GoogleIdTokenCredential? {
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.SERVER_CLIENT_ID).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val cred = CredentialManager.create(activity).getCredential(activity, request).credential
        return if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) GoogleIdTokenCredential.createFrom(cred.data) else null
    }

    override suspend fun signIn(activity: Activity): SignInResult = try {
        val g = googleCredential(activity)
        if (g != null) {
            // Play builds must finish the Firebase step too; otherwise nothing is saved (no half sign-in).
            FirebaseLink.signIn(activity, g.idToken, required = !BuildConfig.DEBUG)?.let { err ->
                AppLog.w("firebase sign-in failed: ${err.javaClass.simpleName}", err)
                return SignInResult.Failed(err.message, SignInErrors.isConfigError(err.message))
            }
            val a = SignedInAccount(g.id, g.displayName, g.profilePictureUri?.toString())
            prefs.edit().putString("email", a.email).putString("name", a.name).putString("photo", a.photoUrl).apply()
            _account.value = a
            SignInResult.Success(a)
        } else SignInResult.Failed("unexpected credential")
    } catch (e: GetCredentialCancellationException) {
        SignInResult.Cancelled
    } catch (e: Exception) {
        val code = (e as? com.google.android.gms.common.api.ApiException)?.statusCode
        AppLog.w("google sign-in failed: ${e.javaClass.simpleName} code=$code type=${(e as? androidx.credentials.exceptions.GetCredentialException)?.type}", e)
        SignInResult.Failed(e.message, code == 10 || SignInErrors.isConfigError(e.message) || SignInErrors.isConfigError(e.toString()))
    }

    override suspend fun signOut(context: Context) {
        FirebaseLink.signOut(context)
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
        prefs.edit().clear().apply()
        _account.value = null
    }

    /** Forgets the account and signs out. The shared GIANT ROCK Firebase user is never deleted here. */
    override suspend fun forget(context: Context) = signOut(context)

    private fun load(): SignedInAccount? = prefs.getString("email", null)?.let { SignedInAccount(it, prefs.getString("name", null), prefs.getString("photo", null)) }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AccountModule {
    @Binds abstract fun account(impl: GoogleAccountProvider): AccountProvider
}

/**
 * Firebase Auth on top of the Google sign-in. Firebase only exists when the build had
 * google-services.json applied (release); debug builds have no FirebaseApp and sign in Google-only.
 */
internal object FirebaseLink {
    private fun available(context: Context) = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    /** Returns the error, or null on success (or when Firebase is absent and not [required]). */
    suspend fun signIn(context: Context, idToken: String, required: Boolean): Exception? {
        if (!available(context)) return if (required) IllegalStateException("No Firebase app in this build") else null
        return try {
            FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
            null
        } catch (e: Exception) { e }
    }

    fun signOut(context: Context) {
        if (available(context)) runCatching { FirebaseAuth.getInstance().signOut() }
    }

    suspend fun idToken(context: Context): String? {
        if (!available(context)) return null
        return runCatching { FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token }.getOrNull()
    }

}
