package com.gitdailer.core.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AccountTest {
    private class FakeAccounts : AccountProvider {
        override val account = MutableStateFlow<SignedInAccount?>(SignedInAccount("asha@example.com", "Asha", null))
        override val signInRequired = true
        var forgot = 0
        override suspend fun signIn(activity: Activity): SignInResult = SignInResult.Cancelled
        override suspend fun signOut(context: Context) { account.value = null }
        override suspend fun forget(context: Context) { forgot++; account.value = null }
    }

    private class FakeCloud(private val result: Result<Unit> = Result.success(Unit)) : CloudBackupProvider {
        var disconnected: Pair<String?, Boolean>? = null
        override val displayName = "Drive"
        override suspend fun authorize(activity: Activity) = CloudAuth.Ready
        override suspend fun completeAuthorization(context: Context, data: Intent?) = CloudAuth.Ready
        override suspend fun upload(context: Context, json: String) = Result.success(0L)
        override suspend fun latest(context: Context) = Result.success<Long?>(null)
        override suspend fun download(context: Context) = Result.success<String?>(null)
        override suspend fun delete(context: Context) = Result.success(Unit)
        override suspend fun disconnect(context: Context, accountEmail: String?, deleteFiles: Boolean): Result<Unit> {
            disconnected = accountEmail to deleteFiles; return result
        }
    }

    private val ctx: Context = ContextWrapper(null)

    @Test fun eraseRevokesDriveThenForgetsWithoutDeletingTheSharedLogin() = runTest {
        val accounts = FakeAccounts(); val cloud = FakeCloud()
        val r = AccountDataEraser(accounts, cloud).erase(ctx, deleteDriveFolder = true)
        assertThat(r.isSuccess).isTrue()
        assertThat(cloud.disconnected).isEqualTo("asha@example.com" to true)
        assertThat(accounts.forgot).isEqualTo(1)
        assertThat(accounts.account.value).isNull()
    }

    @Test fun eraseStillSignsOutWhenDriveFails() = runTest {
        val accounts = FakeAccounts()
        val r = AccountDataEraser(accounts, FakeCloud(Result.failure(RuntimeException("offline")))).erase(ctx, false)
        assertThat(r.isFailure).isTrue()
        assertThat(accounts.account.value).isNull()
    }

    @Test fun eraseWithoutDrive() = runTest {
        val accounts = FakeAccounts()
        assertThat(AccountDataEraser(accounts, null).erase(ctx, true).isSuccess).isTrue()
        assertThat(accounts.forgot).isEqualTo(1)
    }

    @Test fun configErrorsAreRecognised() {
        assertThat(SignInErrors.isConfigError("[28433] Developer console is not set up correctly.")).isTrue()
        assertThat(SignInErrors.isConfigError("10: DEVELOPER_ERROR")).isTrue()
        assertThat(SignInErrors.isConfigError("No Firebase app in this build")).isTrue()
        assertThat(SignInErrors.isConfigError("Network error")).isFalse()
        assertThat(SignInErrors.isConfigError("timeout after 110: retry")).isFalse()
        assertThat(SignInErrors.isConfigError(null)).isFalse()
    }

    @Test fun messages() {
        assertThat(SignInMessage.of(SignInResult.Failed("x", unavailable = true))).isEqualTo(SignInMessage.UNAVAILABLE)
        assertThat(SignInMessage.of(SignInResult.Failed("x"))).isEqualTo(SignInMessage.RETRY)
        assertThat(SignInMessage.of(SignInResult.Cancelled)).isNull()
        assertThat(SignInMessage.of(SignInResult.Success(SignedInAccount("a@b.c", null, null)))).isNull()
    }
}
