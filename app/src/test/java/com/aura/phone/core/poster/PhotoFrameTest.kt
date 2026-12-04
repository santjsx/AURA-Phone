package com.aura.phone.core.poster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoFrameTest {
    @Test fun rotatedPanUsesImageAxesAndClampsToVisiblePixels() {
        val frame = PhotoFrame.fit(400f, 800f, 1600f, 900f, 2f, 90f)
        val (x, y) = frame.pan(0.5f, 0.5f, 60f, 0f)
        assertEquals(0.5f, x, 0.0001f)
        assertEquals(0.5f + 60f / frame.height, y, 0.0001f)
        val edge = frame.pan(x, y, 100000f, -100000f)
        assertTrue(frame.width * edge.first <= frame.width - frame.halfViewWidth + 0.001f)
        assertTrue(frame.height * edge.second <= frame.height - frame.halfViewHeight + 0.001f)
    }

    @Test fun normalizedFrameMatchesOnDifferentDensities() {
        for (rotation in listOf(0f, 37f, 90f, -126f)) {
            val small = PhotoFrame.fit(320f, 640f, 900f, 1600f, 1.6f, rotation)
            val large = PhotoFrame.fit(640f, 1280f, 900f, 1600f, 1.6f, rotation)
            assertEquals(small.centerX(0.73f) / small.width, large.centerX(0.73f) / large.width, 0.0001f)
            assertEquals(small.centerY(0.16f) / small.height, large.centerY(0.16f) / large.height, 0.0001f)
        }
    }
}
