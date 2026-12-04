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

    override fun contact(context: Context, lookupKey: String): Intent =
        Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_CONTACT)
            .setData(Uri.parse("gitdailer://contact/" + Uri.encode(lookupKey)))
            .putExtra(MainActivity.EXTRA_LOOKUP_KEY, lookupKey)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    override fun postCallNote(context: Context, number: String, name: String?, lookupKey: String, endedAt: Long, voice: Boolean): Intent =
        Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_AFTER_CALL_NOTE)
            // Distinct data per variant so the two notification PendingIntents don't collapse into one.
            .setData(Uri.parse("gitdailer://note/" + (if (voice) "voice" else "text") + "/" + endedAt))
            .putExtra(MainActivity.EXTRA_NUMBER, number).putExtra(MainActivity.EXTRA_NAME, name)
            .putExtra(MainActivity.EXTRA_LOOKUP_KEY, lookupKey).putExtra(MainActivity.EXTRA_ENDED_AT, endedAt)
            .putExtra(MainActivity.EXTRA_VOICE, voice)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    @Binds abstract fun callUiIntents(impl: AppCallUiIntents): CallUiIntents
}
