package com.callreminder.app

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechTextTest {
    private fun show(s: String) = SpeechText.clean(s).also { println("[$s] -> [$it]") }

    @Test fun expandsShortForms() {
        assertEquals("Call Dr. Rao tmrw".let { show(it) }, "Call doctor Rao tomorrow.")
    }
    @Test fun samples() {
        show("Take BP tablet after lunch pls!!! 💊")
        show("Pay Rs.500 to milkman by 10am")
        show("IMPORTANT: meeting w/ Tom at 3:30pm, bring the ATM card & passport")
        show("Gym 45 mins, then call Mom asap")
        show("మందులు వేసుకో")
        assertEquals("te-IN", SpeechText.languageFor("మందులు వేసుకో", "en-IN"))
        assertEquals("hi-IN", SpeechText.languageFor("दवाई लो", "en-IN"))
        assertEquals("en-IN", SpeechText.languageFor("take medicine", "en-IN"))
        println(SpeechText.phrases(SpeechText.clean("Wake up. You have the dentist at 9:30am, carry the reports, the insurance card, and the old x-ray, and leave by 8:45am so you are not late for it.")))
    }
}
