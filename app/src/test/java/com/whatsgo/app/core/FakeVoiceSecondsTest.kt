package com.whatsgo.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FakeVoiceSecondsTest {
    @Test fun `parses a whole number in range`() {
        assertEquals(90, parseFakeVoiceSeconds("90"))
        assertEquals(1, parseFakeVoiceSeconds(" 1 "))
        // no upper limit short of what a whole number can hold
        assertEquals(86_400, parseFakeVoiceSeconds("86400"))
        assertEquals(Int.MAX_VALUE, parseFakeVoiceSeconds(Int.MAX_VALUE.toString()))
    }

    @Test fun `rejects empty, zero, negative, too large for a number and non numbers`() {
        listOf("", " ", "0", "-5", "12.5", "abc", "99999999999").forEach { assertNull(it, parseFakeVoiceSeconds(it)) }
    }

    @Test fun `uses the real length unless the setting is on with a value`() {
        assertEquals(7, voiceSecondsToSend(7, enabled = false, custom = 90))
        assertEquals(7, voiceSecondsToSend(7, enabled = true, custom = null))
        assertEquals(90, voiceSecondsToSend(7, enabled = true, custom = 90))
    }
}
