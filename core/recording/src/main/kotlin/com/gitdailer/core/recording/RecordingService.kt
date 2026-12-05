package com.gitdailer.core.recording

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.gitdailer.data.memory.Source
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Microphone foreground service: keeps a user-started recording alive with a visible notification
 * (Pause / Resume / Stop) and the system microphone indicator. It is only ever started from a visible
 * screen after the user tapped Record, as Android requires for microphone access.
 */
@AndroidEntryPoint
class RecordingService : Service() {
    @Inject lateinit var manager: RecordingManager
    @Inject lateinit var processing: ProcessingScheduler
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                ensureChannel()
                val source = runCatching { Source.valueOf(intent.getStringExtra(EXTRA_SOURCE) ?: "") }.getOrDefault(Source.VOICE_NOTE)
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(source, paused = false),
                    if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
                if (!manager.start(source, intent.getStringExtra(EXTRA_KEY), intent.getStringExtra(EXTRA_NAME), intent.getStringExtra(EXTRA_NUMBER)) && !manager.isActive) {
                    stopSelf(); return START_NOT_STICKY
                }
                if (!started) { started = true; observe() }
            }
            ACTION_PAUSE -> manager.pause()
            ACTION_RESUME -> manager.resume()
            ACTION_STOP -> manager.stop()
        }
        return START_NOT_STICKY
    }

    private fun observe() = scope.launch {
        // Only re-post the notification when what it shows changes (not on every level update).
        manager.state.distinctUntilChanged { a, b -> a is RecState.Recording && b is RecState.Recording && a.source == b.source && a.paused == b.paused }
            .collectLatest { s ->
            when (s) {
                is RecState.Recording -> getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID,
                    notification(s.source, s.paused, System.currentTimeMillis() - s.elapsedMs))
                is RecState.Finished -> { processing.enqueue(s.conversationId); finish() }
                RecState.Silenced, is RecState.Failed -> finish()
                RecState.Idle -> Unit
            }
        }
    }

    private fun finish() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        // If Android ends the service, finish the file properly instead of leaving it open.
        if (manager.isActive) manager.stop()
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.rec_channel), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false); lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            })
        }
    }

    private fun action(a: String, req: Int) = PendingIntent.getService(this, req, Intent(this, RecordingService::class.java).setAction(a),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun notification(source: Source, paused: Boolean, since: Long = System.currentTimeMillis()): Notification {
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it.putExtra(EXTRA_OPEN_RECORDER, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(getString(when {
                paused -> R.string.rec_notif_paused
                source == Source.CALL_MIC -> R.string.rec_notif_call
                else -> R.string.rec_notif_voice
            }))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setUsesChronometer(!paused)
            .setWhen(since)
            .setShowWhen(!paused)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .addAction(0, getString(if (paused) R.string.rec_resume else R.string.rec_pause), action(if (paused) ACTION_RESUME else ACTION_PAUSE, 1))
            .addAction(0, getString(R.string.rec_stop), action(ACTION_STOP, 2))
            .build()
    }

    companion object {
        const val CHANNEL = "memory_recording"
        const val NOTIFICATION_ID = 7301
        const val ACTION_START = "com.gitdailer.memory.START"
        const val ACTION_PAUSE = "com.gitdailer.memory.PAUSE"
        const val ACTION_RESUME = "com.gitdailer.memory.RESUME"
        const val ACTION_STOP = "com.gitdailer.memory.STOP"
        const val EXTRA_SOURCE = "source"; const val EXTRA_KEY = "key"; const val EXTRA_NAME = "name"; const val EXTRA_NUMBER = "number"
        const val EXTRA_OPEN_RECORDER = "open_memory_recorder"

        /** Starts a recording. Call from a visible activity after permission and consent. */
        fun start(context: Context, source: Source, contactKey: String? = null, name: String? = null, number: String? = null) {
            ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java).setAction(ACTION_START)
                .putExtra(EXTRA_SOURCE, source.name).putExtra(EXTRA_KEY, contactKey).putExtra(EXTRA_NAME, name).putExtra(EXTRA_NUMBER, number))
        }

        fun send(context: Context, action: String) {
            context.startService(Intent(context, RecordingService::class.java).setAction(action))
        }
    }
}

/** Implemented by the processing pipeline (feature/memory) so recording can hand finished audio over. */
interface ProcessingScheduler {
    fun enqueue(conversationId: Long)
}
