package com.hollr.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class Repeat(val label: String) {
    NONE("Once"), DAILY("Every day"), WEEKDAYS("Mon to Fri"), WEEKLY("Every week")
}

enum class VoiceMode(val label: String) {
    TTS("Read my text"), RECORDING("My recording"), BOTH("Recording, then text")
}

val LANGUAGES = listOf("en-IN" to "English", "hi-IN" to "Hindi", "te-IN" to "Telugu")

/** Speaking speeds offered in the editor. 1.0 is the engine's normal pace. */
val SPEEDS = listOf(0.7f to "Slow", 0.85f to "Clear", 1.0f to "Normal")

data class Reminder(
    val id: Long,
    val callerName: String = "Reminder",
    val message: String = "",
    val hour: Int = 9,
    val minute: Int = 0,
    val date: LocalDate = LocalDate.now(),
    val repeat: Repeat = Repeat.NONE,
    val mode: VoiceMode = VoiceMode.TTS,
    val recording: String? = null,
    val language: String = "en-IN",
    val retries: Int = 2,
    val retryGapMin: Int = 5,
    val enabled: Boolean = true,
    val speechRate: Float = 0.85f,
    val sayTwice: Boolean = true,
    val photo: String? = null,
    /** Natural voice speaker id (see NeuralVoice.VOICES), or NeuralVoice.PHONE for Android's own TTS. */
    val voice: Int = NeuralVoice.DEFAULT,
) {
    /** Epoch millis of the next time this reminder should ring after [from], or null if never again. */
    fun nextAt(from: ZonedDateTime = ZonedDateTime.now()): Long? {
        val t = LocalTime.of(hour, minute)
        if (repeat == Repeat.NONE) {
            val at = ZonedDateTime.of(date, t, from.zone)
            return if (at.isAfter(from)) at.toInstant().toEpochMilli() else null
        }
        val start = from.toLocalDate()
        for (i in 0..7) {
            val day = start.plusDays(i.toLong())
            val at = ZonedDateTime.of(day, t, from.zone)
            if (!at.isAfter(from)) continue
            val ok = when (repeat) {
                Repeat.DAILY -> true
                Repeat.WEEKDAYS -> day.dayOfWeek != DayOfWeek.SATURDAY && day.dayOfWeek != DayOfWeek.SUNDAY
                Repeat.WEEKLY -> day.dayOfWeek == date.dayOfWeek
                Repeat.NONE -> false
            }
            if (ok) return at.toInstant().toEpochMilli()
        }
        return null
    }

    /** Does this reminder belong on [day] in the calendar? Repeating ones start on the day they were created (the id is that time). */
    fun ringsOn(day: LocalDate): Boolean {
        if (repeat == Repeat.NONE) return date == day
        if (day.isBefore(Instant.ofEpochMilli(id).atZone(ZoneId.systemDefault()).toLocalDate())) return false
        return when (repeat) {
            Repeat.WEEKDAYS -> day.dayOfWeek != DayOfWeek.SATURDAY && day.dayOfWeek != DayOfWeek.SUNDAY
            Repeat.WEEKLY -> day.dayOfWeek == date.dayOfWeek
            else -> true
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("callerName", callerName).put("message", message)
        .put("hour", hour).put("minute", minute).put("date", date.toString())
        .put("repeat", repeat.name).put("mode", mode.name)
        .put("recording", recording ?: "").put("language", language)
        .put("retries", retries).put("retryGapMin", retryGapMin).put("enabled", enabled)
        .put("speechRate", speechRate.toDouble()).put("sayTwice", sayTwice)
        .put("photo", photo ?: "").put("voice", voice)

    companion object {
        fun fromJson(o: JSONObject) = Reminder(
            id = o.getLong("id"),
            callerName = o.optString("callerName", "Reminder"),
            message = o.optString("message", ""),
            hour = o.optInt("hour", 9),
            minute = o.optInt("minute", 0),
            date = runCatching { LocalDate.parse(o.optString("date")) }.getOrDefault(LocalDate.now()),
            repeat = runCatching { Repeat.valueOf(o.optString("repeat")) }.getOrDefault(Repeat.NONE),
            mode = runCatching { VoiceMode.valueOf(o.optString("mode")) }.getOrDefault(VoiceMode.TTS),
            recording = o.optString("recording").ifBlank { null },
            language = o.optString("language", "en-IN"),
            retries = o.optInt("retries", 2),
            retryGapMin = o.optInt("retryGapMin", 5),
            enabled = o.optBoolean("enabled", true),
            speechRate = o.optDouble("speechRate", 0.85).toFloat(),
            sayTwice = o.optBoolean("sayTwice", true),
            photo = o.optString("photo").ifBlank { null },
            voice = o.optInt("voice", NeuralVoice.DEFAULT),
        )
    }
}

object ReminderStore {
    const val TEST_ID = 1L

    private val state = MutableStateFlow<List<Reminder>>(emptyList())
    private var loaded = false

    private fun file(c: Context) = File(Storage.dir(c), "reminders.json")
    private fun testFile(c: Context) = File(Storage.dir(c), "test_reminder.json")

    private fun read(c: Context): List<Reminder> = try {
        val a = JSONArray(file(c).readText())
        (0 until a.length()).map { Reminder.fromJson(a.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    @Synchronized
    fun flow(c: Context): StateFlow<List<Reminder>> {
        if (!loaded) { state.value = read(c.applicationContext); loaded = true }
        return state
    }

    @Synchronized
    fun all(c: Context): List<Reminder> = flow(c).value

    @Synchronized
    fun get(c: Context, id: Long): Reminder? =
        if (id == TEST_ID) runCatching { Reminder.fromJson(JSONObject(testFile(c).readText())) }.getOrNull()
        else all(c).find { it.id == id }

    @Synchronized
    fun save(c: Context, r: Reminder) {
        val list = all(c).filter { it.id != r.id } + r
        write(c, list)
    }

    @Synchronized
    fun delete(c: Context, id: Long) {
        all(c).find { it.id == id }?.let { r ->
            r.recording?.let { File(it).delete() }
            Photos.delete(r.photo)
            runCatching { NeuralVoice.clip(c, r).delete() }
        }
        write(c, all(c).filter { it.id != id })
    }

    @Synchronized
    fun setTest(c: Context, r: Reminder) {
        testFile(c).writeText(r.copy(id = TEST_ID).toJson().toString())
    }

    private fun write(c: Context, list: List<Reminder>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        val f = file(c)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(f)
        state.value = list
    }
}
