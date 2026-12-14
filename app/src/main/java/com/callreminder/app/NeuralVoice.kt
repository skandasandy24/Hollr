package com.callreminder.app

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Natural, human-sounding English voice made on the phone with the Kokoro model (sherpa-onnx, offline).
 * Each reminder's message is turned into a WAV clip once, in the background, when it is saved;
 * the call then just plays that clip. Hindi, Telugu and "Phone voice" keep using Android's TTS.
 */
object NeuralVoice {
    private const val TAG = "NeuralVoice"
    private const val ASSET_DIR = "kokoro"
    private const val DATA_VERSION = "1"

    /** Kokoro v1.0 speaker ids. PHONE means: use Android's own text-to-speech instead. */
    const val PHONE = -1
    const val DEFAULT = 3
    val VOICES = listOf(
        3 to "Heart", 2 to "Bella", 21 to "Emma (UK)", 16 to "Michael", 26 to "George (UK)", PHONE to "Phone voice",
    )

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "neural-voice").apply { priority = Thread.NORM_PRIORITY - 1 } }
    private val scope = CoroutineScope(SupervisorJob() + worker.asCoroutineDispatcher())
    private var engine: OfflineTts? = null
    private var lastUse = 0L

    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    /** Clip keys being generated right now (the editor shows "Preparing voice"). */
    val busy: StateFlow<Set<String>> = _busy

    /** True when this reminder should be spoken by the natural voice. */
    fun usable(r: Reminder): Boolean =
        r.voice != PHONE && r.mode != VoiceMode.RECORDING &&
            SpeechText.languageFor(text(r), r.language).startsWith("en")

    private fun text(r: Reminder) = r.message.ifBlank { "Hi, this is your reminder call." }

    /** Kokoro sounds slow sooner than Android TTS, so the speed setting is softened. */
    private fun speed(rate: Float) = (0.4f + 0.6f * rate).coerceIn(0.7f, 1.1f)

    private fun key(spoken: String, voice: Int, rate: Float): String {
        val d = MessageDigest.getInstance("SHA-1").digest("$spoken|$voice|$rate|v$DATA_VERSION".toByteArray())
        return d.take(10).joinToString("") { "%02x".format(it) }
    }

    private fun dir(c: Context) = File(Storage.dir(c), "voice_clips").apply { mkdirs() }

    private fun spokenText(r: Reminder) = SpeechText.clean(text(r))
    private const val AGAIN = "Once again."

    fun clipKey(r: Reminder) = key(spokenText(r), r.voice, r.speechRate)
    fun clip(c: Context, r: Reminder) = File(dir(c), clipKey(r) + ".wav")
    fun againClip(c: Context, r: Reminder) = File(dir(c), key(AGAIN, r.voice, r.speechRate) + ".wav")

    fun ready(c: Context, r: Reminder): Boolean =
        usable(r) && clip(c, r).exists() && (!r.sayTwice || againClip(c, r).exists())

    /** Makes the clips for [r] in the background (no-op if they exist). [onReady] runs on the worker thread. */
    fun prepare(c: Context, r: Reminder, onReady: ((Boolean) -> Unit)? = null) {
        val app = c.applicationContext
        if (!usable(r)) { onReady?.invoke(false); return }
        val k = clipKey(r)
        _busy.value = _busy.value + k
        scope.launch {
            val ok = runCatching {
                make(app, spokenText(r), r.voice, r.speechRate, clip(app, r))
                if (r.sayTwice) make(app, AGAIN, r.voice, r.speechRate, againClip(app, r))
                true
            }.onFailure { Log.e(TAG, "voice generation failed", it) }.getOrDefault(false)
            _busy.value = _busy.value - k
            onReady?.invoke(ok)
            scheduleRelease()
        }
    }

    /** Prepares every saved reminder and deletes clips nobody uses any more. */
    fun prepareAll(c: Context) {
        val app = c.applicationContext
        val list = ReminderStore.all(app) + listOfNotNull(ReminderStore.get(app, ReminderStore.TEST_ID))
        val keep = list.filter { usable(it) }.flatMap { listOf(clip(app, it).name, againClip(app, it).name) }.toSet()
        dir(app).listFiles()?.forEach { if (it.name !in keep && !it.name.endsWith(".tmp")) it.delete() }
        list.filter { usable(it) && !ready(app, it) }.forEach { prepare(app, it) }
    }

    private fun make(c: Context, spoken: String, voice: Int, rate: Float, out: File) {
        if (out.exists()) return
        val tts = engine(c)
        val t0 = System.currentTimeMillis()
        val audio = tts.generate(spoken, voice, speed(rate))
        if (audio.samples.isEmpty()) error("empty audio")
        val tmp = File(out.parentFile, out.name + ".tmp")
        if (!audio.save(tmp.absolutePath)) error("could not save clip")
        tmp.renameTo(out)
        Log.i(TAG, "made ${out.name}: ${audio.samples.size / audio.sampleRate.toFloat()} s audio in ${System.currentTimeMillis() - t0} ms")
    }

    private fun engine(c: Context): OfflineTts {
        lastUse = System.currentTimeMillis()
        engine?.let { return it }
        val data = copyEspeakData(c)
        val cfg = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = "$ASSET_DIR/model.int8.onnx",
                    voices = "$ASSET_DIR/voices.bin",
                    tokens = "$ASSET_DIR/tokens.txt",
                    lexicon = "$ASSET_DIR/lexicon-us-en.txt",
                    dataDir = data.absolutePath,
                    lang = "en-us",
                ),
                numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
                debug = false,
                provider = "cpu",
            ),
        )
        return OfflineTts(assetManager = c.assets, config = cfg).also { engine = it }
    }

    /** espeak-ng (used for names the word list does not know) needs its data as real files. */
    private fun copyEspeakData(c: Context): File {
        val root = File(Storage.dir(c), "kokoro")
        val data = File(root, "espeak-ng-data")
        val marker = File(root, "ready_$DATA_VERSION")
        if (marker.exists()) return data
        root.deleteRecursively()
        copyAssetDir(c, "$ASSET_DIR/espeak-ng-data", data)
        marker.createNewFile()
        return data
    }

    private fun copyAssetDir(c: Context, path: String, to: File) {
        val children = c.assets.list(path).orEmpty()
        if (children.isEmpty()) {
            to.parentFile?.mkdirs()
            c.assets.open(path).use { input -> to.outputStream().use { input.copyTo(it) } }
        } else {
            to.mkdirs()
            children.forEach { copyAssetDir(c, "$path/$it", File(to, it)) }
        }
    }

    /** Frees the model's memory once it has been idle for a minute. */
    private fun scheduleRelease() {
        scope.launch {
            kotlinx.coroutines.delay(60_000)
            if (System.currentTimeMillis() - lastUse >= 59_000 && _busy.value.isEmpty()) {
                engine?.release(); engine = null
            }
        }
    }
}
