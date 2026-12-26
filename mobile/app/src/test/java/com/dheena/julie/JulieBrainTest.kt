package com.dheena.julie

import com.dheena.julie.brain.ArithmeticEvaluator
import com.dheena.julie.brain.JulieBrain
import com.dheena.julie.care.HydrationScheduler
import com.dheena.julie.tools.PhoneTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class JulieBrainTest {

    @Test
    fun arithmeticEvaluatesSafely() {
        val v = ArithmeticEvaluator.tryEvaluate("what is (25 * 4) + 18?")
        assertNotNull(v)
        assertEquals("118", ArithmeticEvaluator.formatResult(v!!))
        assertNull(ArithmeticEvaluator.tryEvaluate("open gmail"))
    }

    @Test
    fun cleanAppHintAndSafeUrlValidation() {
        assertEquals("gmail", PhoneTools.cleanAppHint("Hey Julie open gmail on phone"))
        assertEquals("youtube", PhoneTools.cleanAppHint("youtube open pannu"))
        assertEquals("https://mail.google.com", PhoneTools.normalizeSafeUrl("mail.google.com"))
        assertNull(PhoneTools.normalizeSafeUrl("javascript:alert(1)"))
        assertNull(PhoneTools.normalizeSafeUrl("file:///etc/passwd"))
    }

    @Test
    fun alarmAndDurationParsers() {
        val am = JulieBrain.parseHourMinute24("set alarm 6:30 am")
        assertEquals(6 to 30, am)
        val pm = JulieBrain.parseHourMinute24("alarm 9 pm")
        assertEquals(21 to 0, pm)
        assertEquals(300, JulieBrain.parseDurationSeconds("set timer for 5 minutes"))
        assertEquals(45, JulieBrain.parseDurationSeconds("timer 45 seconds"))
    }

    @Test
    fun hydrationAlignsToExactTopOfHour() {
        val base = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 26, 14, 27, 42)
            set(Calendar.MILLISECOND, 123)
        }
        val next = HydrationScheduler.computeNextTopOfHourMillis(base.timeInMillis)
        val check = Calendar.getInstance().apply { timeInMillis = next }
        assertEquals(15, check.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, check.get(Calendar.MINUTE))
        assertEquals(0, check.get(Calendar.SECOND))
        assertEquals(0, check.get(Calendar.MILLISECOND))
        assertTrue(next > base.timeInMillis)
    }
}
