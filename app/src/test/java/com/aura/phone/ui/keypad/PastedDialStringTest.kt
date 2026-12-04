package com.aura.phone.ui.keypad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PastedDialStringTest {
    @Test fun preservesOneExactDialTarget() {
        mapOf(
            "(202) 555-0142" to "2025550142",
            "+44 20 7946 0123" to "+442079460123",
            "００١٢३৪" to "001234",
            "*#06#" to "*#06#",
            "*#*#123#*#*" to "*#*#123#*#*",
            "00123,,45;6" to "00123,,45;6",
            "911" to "911",
            " \n+1 (202) 555-0142\r\n" to "+12025550142",
            "1".repeat(32) to "1".repeat(32)
        ).forEach { (clip, expected) -> assertEquals(expected, parsePastedDialString(clip)) }
    }

    @Test fun rejectsUnsafeOrAmbiguousClipsWithoutReturningPartialDigits() {
        listOf(null, "", "   ", "Call 202-555-0158", "tel:911", "2025550101 ext 2",
            "2025550101\n2025550102", "2025550101,2025550102", "555-0101 555-0102",
            "2025550101-2025550102", "911, 112", "*123# *456#",
            "1 / 2", "12+345", "+", "(123", "12\u202E34", "1".repeat(33),
            "1".repeat(129)).forEach { assertNull(it, parsePastedDialString(it)) }
    }
}
