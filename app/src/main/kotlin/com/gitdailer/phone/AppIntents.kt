package com.gitdailer.phone

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.gitdailer.feature.incall.InCallActivity
import com.gitdailer.telecom.CallUiIntents
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/** Intents the telecom layer uses to open UI (notifications, in-call screen, add call). */
@Singleton
class AppCallUiIntents @Inject constructor() : CallUiIntents {
    override fun inCallScreen(context: Context): Intent =
        Intent(context, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

    override fun recents(context: Context): Intent =
        Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_SHOW_RECENTS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    override fun dial(context: Context, number: String): Intent =
        Intent(Intent.ACTION_DIAL, if (number.isBlank()) null else Uri.fromParts("tel", number, null), context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    @Binds abstract fun callUiIntents(impl: AppCallUiIntents): CallUiIntents
}
