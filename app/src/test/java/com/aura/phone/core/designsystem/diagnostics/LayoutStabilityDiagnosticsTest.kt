package com.aura.phone.core.designsystem.diagnostics

import androidx.compose.ui.geometry.Rect
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LayoutStabilityDiagnosticsTest {

    @Before
    fun setUp() {
        LayoutStabilityDiagnostics.reset()
        LayoutStabilityDiagnostics.isEnabled = true
    }

    @After
    fun tearDown() {
        LayoutStabilityDiagnostics.isEnabled = false
        LayoutStabilityDiagnostics.reset()
    }

    @Test
    fun `identical bounds across state transitions record zero displacement violations`() {
        val keyBounds = Rect(left = 24f, top = 480f, right = 184f, bottom = 590f)
        LayoutStabilityDiagnostics.captureBaseline("dialpad_key_1", keyBounds, "empty")

        LayoutStabilityDiagnostics.recordAndVerify("dialpad_key_1", keyBounds, "1-digit", "tap")
        LayoutStabilityDiagnostics.recordAndVerify("dialpad_key_1", keyBounds, "20-digits", "tap")
        LayoutStabilityDiagnostics.recordAndVerify("dialpad_key_1", keyBounds, "t9-matches", "search")

        assertTrue(LayoutStabilityDiagnostics.getViolations().isEmpty())
    }

    @Test
    fun `unintended displacement exceeding tolerance is captured with delta magnitudes`() {
        val baseline = Rect(left = 24f, top = 480f, right = 184f, bottom = 590f)
        val shifted = Rect(left = 24f, top = 512f, right = 184f, bottom = 622f)

        LayoutStabilityDiagnostics.captureBaseline("dialpad_key_1", baseline, "empty")
        LayoutStabilityDiagnostics.recordAndVerify("dialpad_key_1", shifted, "1-digit", "tap")

        val violations = LayoutStabilityDiagnostics.getViolations()
        assertEquals(1, violations.size)
        assertEquals("dialpad_key_1", violations.first().componentId)
        assertEquals(32f, violations.first().deltaY, 0.01f)
    }
}
