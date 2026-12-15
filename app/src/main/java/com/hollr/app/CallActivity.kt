package com.hollr.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class CallActivity : ComponentActivity() {
    companion object {
        fun intent(c: Context, id: Long, answer: Boolean): Intent =
            Intent(c, CallActivity::class.java)
                .putExtra("id", id).putExtra("answer", answer)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }

    private enum class Phase { RINGING, IN_CALL, ENDED }

    private var phase by mutableStateOf(Phase.RINGING)
    private var status by mutableStateOf("Connecting")
    private var seconds by mutableIntStateOf(0)
    private var timer: Job? = null
    private lateinit var audio: CallAudio
    private lateinit var reminder: Reminder

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        val id = intent.getLongExtra("id", -1)
        reminder = ReminderStore.get(this, id) ?: run { finish(); return }
        audio = CallAudio(this)
        val skin = Skins.resolve(this)
        val look = CallLooks.flow(this).value

        // If the ring times out (missed) while this screen is up, close it.
        lifecycleScope.launch {
            var seen = false
            CallState.ringing.collect { ringing ->
                if (ringing != null) seen = true
                else if (seen && phase == Phase.RINGING) finish()
            }
        }

        // Hung up from the ongoing-call notification: end the call here too.
        lifecycleScope.launch {
            var mine = false
            CallState.inCall.collect { id ->
                if (id == reminder.id) mine = true
                else if (mine && phase == Phase.IN_CALL) endCall()
            }
        }

        if (intent.getBooleanExtra("answer", false)) answer()

        setContent {
            MaterialTheme(colorScheme = dynamicDarkColorScheme(this)) { WithCallLook(look, reminder) {
                when (phase) {
                    Phase.RINGING -> RingScreen(skin, reminder, ::answer, ::decline, ::snooze)
                    Phase.IN_CALL -> InCallScreen(
                        skin, reminder, seconds, status, audio.speakerOn,
                        onSpeaker = { audio.toggleSpeaker() },
                        onReplay = { playReminder() },
                        onSnooze = ::snooze,
                        onEnd = ::endCall,
                    )
                    Phase.ENDED -> EndedScreen(skin, reminder)
                }
            } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("answer", false)) answer()
    }

    private fun answer() {
        if (phase != Phase.RINGING) return
        phase = Phase.IN_CALL
        RingService.send(this, "answered")
        timer = lifecycleScope.launch { while (true) { delay(1000); seconds++ } }
        playReminder()
    }

    private fun playReminder() {
        status = "Playing your reminder"
        audio.stop()
        audio.play(reminder) {
            status = "Reminder played"
            lifecycleScope.launch {
                delay(2500)
                if (phase == Phase.IN_CALL && status == "Reminder played") endCall()
            }
        }
    }

    private fun decline() {
        RingService.send(this, "decline")
        finish()
    }

    private fun snooze() {
        if (phase == Phase.RINGING) RingService.send(this, "snooze", reminder.id)
        else Scheduler.snooze(this, reminder.id, 10)
        Toast.makeText(this, "I'll call again in 10 minutes", Toast.LENGTH_SHORT).show()
        audio.stop()
        finish()
    }

    private fun endCall() {
        if (phase == Phase.ENDED) return
        audio.stop()
        timer?.cancel()
        RingService.send(this, "hangup")
        phase = Phase.ENDED
        lifecycleScope.launch { delay(1300); finish() }
    }

    override fun onDestroy() {
        if (phase == Phase.IN_CALL && isFinishing) RingService.send(this, "hangup")
        if (::audio.isInitialized) audio.release()
        super.onDestroy()
    }
}
