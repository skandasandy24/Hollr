package com.callreminder.app

/** Turns what the user typed into text a TTS voice reads clearly, in phrase-sized pieces. */
object SpeechText {

    private val abbreviations = listOf(
        // Only short forms that are never ordinary words, so names and real words are left alone.
        "dr" to "doctor", "mr" to "mister", "mrs" to "missus",
        "pls" to "please", "plz" to "please", "thx" to "thanks",
        "min" to "minutes", "mins" to "minutes", "secs" to "seconds",
        "hr" to "hour", "hrs" to "hours", "approx" to "approximately",
        "tmrw" to "tomorrow", "tmr" to "tomorrow", "tdy" to "today",
        "asap" to "as soon as possible", "e.g" to "for example", "i.e" to "that is",
        "etc" to "etcetera", "govt" to "government", "appt" to "appointment", "bday" to "birthday",
        "msg" to "message", "mtg" to "meeting", "pkg" to "package",
        "w/" to "with", "w/o" to "without", "b4" to "before", "ur" to "your",
        "amt" to "amount", "acct" to "account", "dept" to "department",
        "kg" to "kilograms", "km" to "kilometres", "ml" to "millilitres", "mg" to "milligrams",
        "rs" to "rupees", "rs." to "rupees", "inr" to "rupees",
        "vs" to "versus", "wk" to "week", "yrs" to "years",
        "tue" to "Tuesday", "thu" to "Thursday", "thurs" to "Thursday",
    ).toMap()

    /** Picks the voice language from the script the text is written in, else the user's choice. */
    fun languageFor(text: String, chosen: String): String = when {
        text.any { it in 'ఀ'..'౿' } -> "te-IN"
        text.any { it in 'ऀ'..'ॿ' } -> "hi-IN"
        else -> chosen
    }

    fun clean(raw: String): String {
        var t = raw
            // drop emoji and other pictographs, which voices read as long names or skip oddly
            .replace(Regex("[\\p{So}\\p{Cn}\\uFE0F\\u200D]"), " ")
            .replace(Regex("[\\uD800-\\uDFFF]"), " ")
            .replace("&", " and ").replace("@", " at ").replace("+", " plus ").replace("%", " percent ")
            .replace("₹", " rupees ").replace("#", " number ")
            .replace(Regex("[_*~^|<>{}\\[\\]]"), " ")
        // Rs.500 / Rs 500 -> 500 rupees
        t = t.replace(Regex("(?i)\\b(?:rs\\.?|inr)\\s*(\\d[\\d,]*(?:\\.\\d+)?)")) { "${it.groupValues[1]} rupees" }
        // 10am / 10:30pm -> 10 AM, so the time is read as a time
        t = t.replace(Regex("(?i)\\b(\\d{1,2})(?::(\\d{2}))?\\s*([ap])\\.?m\\.?\\b")) {
            val (h, m, ap) = it.destructured
            (if (m.isEmpty()) h else "$h:$m") + " " + ap.uppercase() + " M"
        }
        // expand short forms word by word, keeping the punctuation around them
        t = Regex("(?<![\\p{L}\\d])([\\p{L}\\d][\\p{L}\\d./]*)").replace(t) { m ->
            val w = m.value
            val bare = w.trimEnd('.').lowercase()
            // "Dr. Rao" -> "doctor Rao": the abbreviation's dot is dropped so it is not read as a sentence end
            abbreviations[w.lowercase()] ?: abbreviations[bare]
                // SHOUTED words longer than 4 letters would be spelled out letter by letter
                ?: if (w.length > 4 && w.all { !it.isLetter() || it.isUpperCase() } && w.any { it.isLetter() }) w.lowercase() else w
        }
        // repeated punctuation like "!!!" or "..." becomes a single pause
        t = t.replace(Regex("([.!?,;:।])\\1+"), "$1").replace(Regex("\\s+"), " ").trim()
        if (t.isNotEmpty() && t.last() !in ".!?।") t += "."
        return t
    }

    /** Splits into sentences, then long sentences at commas, so each piece is spoken unhurried. */
    fun phrases(text: String): List<String> {
        val sentences = Regex("(?<=[.!?।])\\s+|\\n+").split(text).map { it.trim() }.filter { it.isNotEmpty() }
        return sentences.flatMap { s ->
            if (s.split(' ').size <= 14) listOf(s)
            else Regex("(?<=[,;:])\\s+").split(s).map { it.trim() }.filter { it.isNotEmpty() }
        }
    }
}
