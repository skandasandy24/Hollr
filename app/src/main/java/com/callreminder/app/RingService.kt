package com.callreminder.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow

/** Which reminder is ringing right now (null when nothing rings). Same process, so a plain flow works. */
object CallState {
    val ringing = MutableStateFlow<Long?>(null)
    /** Reminder whose call is answered and still on screen (null when no call is up). */
    val inCall = MutableStateFlow<Long?>(null)
}

class RingService : Service() {
    companion object {
        private const val CH_CALL = "reminder_calls"
        private const val CH_MISSED = "missed_reminders"
        private const val NID = 4242
        private const val RING_MS = 45_000L

        fun ring(c: Context, id: Long, attempt: Int) {
            c.startForegroundService(
                Intent(c, RingService::class.java).setAction("ring")
                    .putExtra("id", id).putExtra("attempt", attempt)
            )
        }

        fun send(c: Context, action: String, id: Long = -1) {
            runCatching {
                c.startService(Intent(c, RingService::class.java).setAction(action).putExtra("id", id))
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var currentId = -1L
    private var attempt = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "ring" -> startRinging(intent.getLongExtra("id", -1), intent.getIntExtra("attempt", 0))
            "answered" -> startCall()
            "hangup" -> finishRinging()
            "decline" -> finishRinging()
            "snooze" -> {
                val id = intent.getLongExtra("id", -1).takeIf { it != -1L } ?: currentId
                if (id != -1L) Scheduler.snooze(this, id, 10)
                finishRinging()
            }
            else -> if (currentId == -1L) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startRinging(id: Long, attempt: Int) {
        val r = ReminderStore.get(this, id)
        createChannels()
        if (r == null) {
            // Must still call startForeground after startForegroundService, then stop.
            startForeground(NID, Notification.Builder(this, CH_CALL).setSmallIcon(R.drawable.ic_stat_call).build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
            finishRinging()
            return
        }
        stopSound()
        handler.removeCallbacksAndMessages(null)
        currentId = id
        this.attempt = attempt
        startForeground(NID, callNotification(r), ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        CallState.ringing.value = id
        startSound()
        handler.postDelayed({ missed(r) }, RING_MS)
    }

    private fun missed(r: Reminder) {
        val willRetry = attempt < r.retries
        if (willRetry) {
            Scheduler.retry(this, r.id, attempt + 1, System.currentTimeMillis() + r.retryGapMin * 60_000L)
        }
        postMissed(r, willRetry)
        finishRinging()
    }

    /** Answered: stop ringing but stay in the foreground with an ongoing-call notification, like a real call. */
    private fun startCall() {
        val id = currentId.takeIf { it != -1L } ?: CallState.ringing.value
        val r = id?.let { ReminderStore.get(this, it) }
        handler.removeCallbacksAndMessages(null)
        stopSound()
        CallState.ringing.value = null
        if (r == null) { finishRinging(); return }
        CallState.inCall.value = r.id
        getSystemService(NotificationManager::class.java).notify(NID, ongoingNotification(r))
    }

    private fun finishRinging() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        currentId = -1L
        CallState.ringing.value = null
        CallState.inCall.value = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val call = NotificationChannel(CH_CALL, "Reminder calls", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Incoming reminder calls"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val missed = NotificationChannel(CH_MISSED, "Missed reminders", NotificationManager.IMPORTANCE_DEFAULT)
        nm.createNotificationChannels(listOf(call, missed))
    }

    private fun callNotification(r: Reminder): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val full = PendingIntent.getActivity(this, 1, CallActivity.intent(this, r.id, false), flags)
        val answer = PendingIntent.getActivity(this, 2, CallActivity.intent(this, r.id, true), flags)
        val decline = PendingIntent.getService(
            this, 3, Intent(this, RingService::class.java).setAction("decline"), flags
        )
        val person = Person.Builder().setName(r.callerName.ifBlank { "Reminder" }).setImportant(true)
            .apply { Photos.load(r.photo)?.let { setIcon(android.graphics.drawable.Icon.createWithBitmap(it)) } }
            .build()
        return Notification.Builder(this, CH_CALL)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentText(r.message.take(120).ifBlank { "Reminder call" })
            .setStyle(Notification.CallStyle.forIncomingCall(person, decline, answer))
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setCategory(Notification.CATEGORY_CALL)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .build()
    }

    private fun person(r: Reminder): Person =
        Person.Builder().setName(r.callerName.ifBlank { "Reminder" }).setImportant(true)
            .apply { Photos.load(r.photo)?.let { setIcon(android.graphics.drawable.Icon.createWithBitmap(it)) } }
            .build()

    private fun ongoingNotification(r: Reminder): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(this, 5, CallActivity.intent(this, r.id, false), flags)
        val hangup = PendingIntent.getService(this, 6, Intent(this, RingService::class.java).setAction("hangup"), flags)
        return Notification.Builder(this, CH_CALL)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentText("Reminder call")
            .setStyle(Notification.CallStyle.forOngoingCall(person(r), hangup))
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_CALL)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setUsesChronometer(true)
            .setWhen(System.currentTimeMillis())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun postMissed(r: Reminder, willRetry: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        val open = PendingIntent.getActivity(
            this, 4, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (willRetry) "Calling again in ${r.retryGapMin} min. ${r.message}" else r.message
        val n = Notification.Builder(this, CH_MISSED)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle("Missed reminder call: ${r.callerName}")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify((r.id % 100000).toInt() + 10, n)
    }

    /**
     * Rings like an alarm clock: on the alarm volume, so silent and vibrate mode do not mute it,
     * and it always vibrates. A reminder you can sleep through is no use.
     */
    private fun startSound() {
        // The phone's ringtone; the alarm tone if the ringtone cannot be opened (e.g. right after a restart).
        for (tone in listOf(Settings.System.DEFAULT_RINGTONE_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)) {
            val mp = MediaPlayer()
            val ok = runCatching {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                mp.setDataSource(this@RingService, tone)
                mp.isLooping = true
                mp.prepare()
                mp.start()
            }.isSuccess
            if (ok) { player = mp; break } else mp.release()
        }
        vibrator = getSystemService(VibratorManager::class.java).defaultVibrator
        vibrator?.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 900, 700), 0),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
        )
    }

    private fun stopSound() {
        runCatching { player?.stop() }
        player?.release()
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        CallState.ringing.value = null
        CallState.inCall.value = null
        super.onDestroy()
    }
}
