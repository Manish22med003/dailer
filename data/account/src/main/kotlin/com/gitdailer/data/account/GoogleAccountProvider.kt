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
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sign in with Google through Credential Manager (the same flow as the other GIANT ROCK apps). Only
 * the email, name and photo link are kept, on the phone, for display; the ID token is not stored.
 * Drive access is a separate, later consent (scope drive.file) asked only when Drive is used.
 */
@Singleton
class GoogleAccountProvider @Inject constructor(@ApplicationContext context: Context) : AccountProvider {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val _account = MutableStateFlow(load())
    override val account: StateFlow<SignedInAccount?> = _account.asStateFlow()
    override val signInRequired: Boolean = BuildConfig.SIGN_IN_REQUIRED

    override suspend fun signIn(activity: Activity): SignInResult = try {
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.SERVER_CLIENT_ID).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val cred = CredentialManager.create(activity).getCredential(activity, request).credential
        if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            val g = GoogleIdTokenCredential.createFrom(cred.data)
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
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
        prefs.edit().clear().apply()
        _account.value = null
    }

    private fun load(): SignedInAccount? = prefs.getString("email", null)?.let { SignedInAccount(it, prefs.getString("name", null), prefs.getString("photo", null)) }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AccountModule {
    @Binds abstract fun account(impl: GoogleAccountProvider): AccountProvider
}
