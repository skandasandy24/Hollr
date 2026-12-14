package com.callreminder.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.Locale

/**
 * Plays a reminder like the other side of a phone call. It uses the loudspeaker unless the phone is
 * held to your ear (proximity sensor), then the earpiece, like a real call. A headset always wins,
 * and tapping Speaker takes over by hand.
 * With [preview] = true it plays through the loudspeaker as normal media (used by the editor's "Hear it").
 */
class CallAudio(context: Context, private val preview: Boolean = false) {
    private val ctx = context.applicationContext
    private val am = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var mp: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pending: (() -> Unit)? = null
    private var session = 0

    var speakerOn by mutableStateOf(true)
        private set

    /** True once the user tapped Speaker: stop switching by the proximity sensor. */
    private var manual = false
    private var listening = false
    private val sensors = ctx.getSystemService(SensorManager::class.java)
    private val proximity: Sensor? = sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private var earLock: PowerManager.WakeLock? = null
    private val earListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val near = e.values[0] < minOf(e.sensor.maximumRange, 5f)
            if (!manual && speakerOn == near) {
                speakerOn = !near
                route()
            }
        }
        override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
    }

    /** Watches for the phone at your ear, and turns the screen off there like a real call. */
    private fun startEarDetection() {
        if (listening || preview) return
        listening = true
        proximity?.let { sensors?.registerListener(earListener, it, SensorManager.SENSOR_DELAY_NORMAL, main) }
        earLock = runCatching {
            ctx.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "hollr:ear")
                .apply { setReferenceCounted(false); acquire(15 * 60_000L) }
        }.getOrNull()
    }

    private fun stopEarDetection() {
        if (!listening) return
        listening = false
        runCatching { sensors?.unregisterListener(earListener) }
        runCatching { earLock?.release() }
        earLock = null
    }

    private val attrs = if (preview) {
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    } else {
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    }

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            main.post {
                if (status == TextToSpeech.SUCCESS) tts?.setAudioAttributes(attrs)
                ttsReady = true
                pending?.invoke()
                pending = null
            }
        }
    }

    /** Plays the reminder; [onDone] runs once everything has been heard. */
    fun play(r: Reminder, onDone: () -> Unit) {
        stop()
        val my = ++session
        if (!preview) {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            startEarDetection()
            route()
        }
        val file = r.recording?.let { File(it) }?.takeIf { it.exists() }
        val steps = mutableListOf<(() -> Unit) -> Unit>()
        if (r.mode != VoiceMode.TTS && file != null) steps += { next -> playFile(file, next) }
        if (r.mode != VoiceMode.RECORDING || file == null) {
            val text = r.message.ifBlank { "Hi, this is your reminder call." }
            if (NeuralVoice.ready(ctx, r)) {
                // natural voice clip made when the reminder was saved
                val clip = NeuralVoice.clip(ctx, r)
                steps += { next -> playFile(clip, next, 0) }
                if (r.sayTwice) {
                    steps += { next -> main.postDelayed(next, 900) }
                    steps += { next -> playFile(NeuralVoice.againClip(ctx, r), next, 250) }
                    steps += { next -> playFile(clip, next, 0) }
                }
            } else {
                if (NeuralVoice.usable(r)) NeuralVoice.prepare(ctx, r) // ready for next time
                steps += { next -> speak(r, text, next) }
            }
        }
        // Give the audio route a moment to settle so the first word is not clipped.
        main.postDelayed({ if (my == session) run(steps, my, onDone) }, if (preview) 150 else 900)
    }

    private fun run(steps: List<(() -> Unit) -> Unit>, my: Int, done: () -> Unit) {
        if (my != session) return
        if (steps.isEmpty()) done() else steps.first().invoke { run(steps.drop(1), my, done) }
    }

    private fun playFile(f: File, next: () -> Unit, gapMs: Long = 500) {
        var called = false
        val once = { if (!called) { called = true; main.postDelayed(next, gapMs) } }
        try {
            mp?.release()
            mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(f.path)
                setOnCompletionListener { once() }
                setOnErrorListener { _, _, _ -> once(); true }
                prepare()
                start()
            }
        } catch (e: Exception) {
            once()
        }
    }

    /** Chooses the clearest installed voice for the language, preferring ones that work offline. */
    private fun chooseVoice(t: TextToSpeech, tag: String) {
        val want = Locale.forLanguageTag(tag)
        val voices: Set<Voice> = runCatching { t.voices }.getOrNull().orEmpty()
        val usable = voices.filter {
            it.locale.language == want.language &&
                !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }
        val best = usable.sortedWith(
            compareBy<Voice> { it.isNetworkConnectionRequired }           // offline first
                .thenByDescending { it.locale.country == want.country }  // en-IN before en-US
                .thenByDescending { it.quality }
                .thenBy { it.latency }
        ).firstOrNull()
        if (best != null) {
            t.voice = best
        } else {
            val res = t.setLanguage(want)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                t.setLanguage(Locale.forLanguageTag("en-IN"))
            }
        }
    }

    private fun speak(r: Reminder, raw: String, next: () -> Unit) {
        fun go() {
            val t = tts
            if (t == null) { next(); return }
            val lang = SpeechText.languageFor(raw, r.language)
            chooseVoice(t, lang)
            t.setSpeechRate(r.speechRate.coerceIn(0.5f, 1.2f))
            t.setPitch(1.0f)

            val phrases = SpeechText.phrases(SpeechText.clean(raw))
            val again = when (lang) {
                "hi-IN" -> "फिर से सुनिए."
                "te-IN" -> "మళ్ళీ వినండి."
                else -> "Once again."
            }
            val all = if (r.sayTwice) phrases + listOf("\u0000") + listOf(again) + phrases else phrases
            if (all.isEmpty()) { next(); return }

            val lastId = "end" + System.nanoTime()
            var called = false
            val once = { if (!called) { called = true; main.post(next) } }
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { if (utteranceId == lastId) once() }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { once() }
                override fun onError(utteranceId: String?, errorCode: Int) { once() }
            })

            t.playSilentUtterance(350, TextToSpeech.QUEUE_FLUSH, "lead")
            all.forEachIndexed { i, p ->
                if (p == "\u0000") {
                    t.playSilentUtterance(1100, TextToSpeech.QUEUE_ADD, "gap$i")
                    return@forEachIndexed
                }
                val id = if (i == all.lastIndex) lastId else "p$i"
                val res = t.speak(p, TextToSpeech.QUEUE_ADD, Bundle(), id)
                if (res != TextToSpeech.SUCCESS && i == all.lastIndex) once()
                if (i != all.lastIndex) {
                    // a short breath between phrases; a longer one after a full sentence
                    val pause = if (p.last() in ".!?।") 450L else 250L
                    t.playSilentUtterance(pause, TextToSpeech.QUEUE_ADD, "s$i")
                }
            }
        }
        if (ttsReady) go() else pending = { go() }
    }

    fun toggleSpeaker() {
        manual = true
        speakerOn = !speakerOn
        route()
    }

    private fun route() {
        if (preview) return
        val devices = am.availableCommunicationDevices
        val headset = listOf(
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET
        )
        val worn = devices.firstOrNull { it.type in headset }
        val target = when {
            worn != null && !manual -> worn
            speakerOn -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            else -> worn ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
        }
        target?.let { runCatching { am.setCommunicationDevice(it) } }
    }

    fun stop() {
        session++
        pending = null
        runCatching { mp?.stop() }
        tts?.stop()
    }

    fun release() {
        stop()
        stopEarDetection()
        mp?.release()
        mp = null
        tts?.shutdown()
        tts = null
        if (!preview) {
            runCatching { am.clearCommunicationDevice() }
            am.mode = AudioManager.MODE_NORMAL
        }
    }
}
