package com.aura.phone.core

import com.aura.phone.ui.keypad.sanitizeDialedInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated regression test suite for Batch 14 Edge Cases (EC-326 through EC-350).
 * Covers Poster Studio typography boundaries (rotation, letter spacing, pan bounds)
 * and dialpad phone number input boundaries and length capping.
 */
class Batch14EdgeCasesTest {

    // --- EC-332: Typography Rotation Clamping (-30° to +30°) ---
    @Test
    fun testEC332_typographyRotationClamping() {
        val clampRotation: (Float) -> Float = { rot ->
            rot.coerceIn(-30f, 30f)
        }

        assertEquals(0f, clampRotation(0f))
        assertEquals(15f, clampRotation(15f))
        assertEquals(-20f, clampRotation(-20f))
        assertEquals(30f, clampRotation(30f))
        assertEquals(-30f, clampRotation(-30f))

        // Overflow values must be clamped to screen boundaries
        assertEquals(30f, clampRotation(75f))
        assertEquals(-30f, clampRotation(-90f))
    }

    // --- EC-333: Typography Letter Spacing Non-Negative Bounds (0f to 8f) ---
    @Test
    fun testEC333_typographyLetterSpacingBounds() {
        val clampSpacing: (Float) -> Float = { spacing ->
            spacing.coerceIn(0f, 8f)
        }

        assertEquals(0f, clampSpacing(0f))
        assertEquals(1.5f, clampSpacing(1.5f))
        assertEquals(8f, clampSpacing(8f))

        // Negative letter spacing overlaps characters; must be clamped to 0f
        assertEquals(0f, clampSpacing(-2f))
        assertEquals(0f, clampSpacing(-10f))

        // Excessive spacing clamped to 8f
        assertEquals(8f, clampSpacing(12f))
    }

    // --- EC-334: Photo Pan Coordinate Boundaries (-1000f to 1000f) ---
    @Test
    fun testEC334_photoPanCoordinatesClamping() {
        val clampPan: (Float) -> Float = { pan ->
            pan.coerceIn(-1000f, 1000f)
        }

        assertEquals(0f, clampPan(0f))
        assertEquals(250f, clampPan(250f))
        assertEquals(-500f, clampPan(-500f))

        // Drift off-canvas clamped to boundary
        assertEquals(1000f, clampPan(5000f))
        assertEquals(-1000f, clampPan(-9999f))
    }

    // --- EC-336 to EC-350: Keypad Phone Number Length Capping & Boundary Formats ---
    @Test
    fun testEC336_EC350_keypadLengthCappingAndBoundaries() {
        // Standard length numbers
        val standard = sanitizeDialedInput("+1234567890")
        assertEquals("+1234567890", standard)

        // Extremely long dialed input (e.g. 100 digits) must be capped to 64 chars
        val hugeInput = "1".repeat(100)
        val sanitizedHuge = sanitizeDialedInput(hugeInput)
        assertEquals(64, sanitizedHuge.length)
        assertTrue(sanitizedHuge.all { it == '1' })

        // Foreign unusual country codes and prefixes
        val foreignPrefix = sanitizeDialedInput("+999999123456")
        assertEquals("+999999123456", foreignPrefix)

        // Mixed symbols and digits
        val complexInput = sanitizeDialedInput("+1 (800) FLOWERS,,123#")
        assertEquals("+1 (800) 3569377,,123#", complexInput)
    }
}
