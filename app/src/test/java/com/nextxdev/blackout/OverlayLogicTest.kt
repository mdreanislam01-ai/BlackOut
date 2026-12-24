package com.nextxdev.blackout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayLogicTest {

    @Test
    fun proximityThreshold_handlesBinaryAndContinuousRanges() {
        assertEquals(5f, OverlayLogic.proximityThreshold(5f), 0.001f)
        assertEquals(5f, OverlayLogic.proximityThreshold(8f), 0.001f)
        assertEquals(3f, OverlayLogic.proximityThreshold(3f), 0.001f)
        assertEquals(0f, OverlayLogic.proximityThreshold(0f), 0.001f)
        assertEquals(0f, OverlayLogic.proximityThreshold(Float.NaN), 0.001f)
    }

    @Test
    fun isProximityNear_detectsCoveredSensorSafely() {
        assertTrue(OverlayLogic.isProximityNear(0f, 5f))
        assertTrue(OverlayLogic.isProximityNear(2.5f, 8f))
        assertFalse(OverlayLogic.isProximityNear(5f, 5f))
        assertFalse(OverlayLogic.isProximityNear(8f, 8f))
        assertFalse(OverlayLogic.isProximityNear(-1f, 5f))
        assertFalse(OverlayLogic.isProximityNear(0f, 0f))
    }

    @Test
    fun snapLogic_choosesNearestHorizontalEdgeWithMargin() {
        assertFalse(OverlayLogic.shouldSnapRight(currentX = 100, buttonWidth = 120, minX = 0, maxX = 1080))
        assertTrue(OverlayLogic.shouldSnapRight(currentX = 600, buttonWidth = 120, minX = 0, maxX = 1080))

        assertEquals(20, OverlayLogic.snappedX(anchorRight = false, buttonWidth = 120, minX = 0, maxX = 1080, marginPx = 20))
        assertEquals(940, OverlayLogic.snappedX(anchorRight = true, buttonWidth = 120, minX = 0, maxX = 1080, marginPx = 20))
    }

    @Test
    fun yFraction_roundTripsWithinSafeBounds() {
        val originalY = 820
        val fraction = OverlayLogic.yToFraction(originalY, buttonHeight = 120, minY = 100, maxY = 2200, marginPx = 20)
        val restoredY = OverlayLogic.fractionToY(fraction, buttonHeight = 120, minY = 100, maxY = 2200, marginPx = 20)
        assertTrue(kotlin.math.abs(originalY - restoredY) <= 1)
    }

    @Test
    fun clampY_respectsBoundsAndHandlesSmallViewport() {
        assertEquals(120, OverlayLogic.clampY(y = 0, buttonHeight = 120, minY = 100, maxY = 2000, marginPx = 20))
        assertEquals(1860, OverlayLogic.clampY(y = 5000, buttonHeight = 120, minY = 100, maxY = 2000, marginPx = 20))
        assertEquals(120, OverlayLogic.clampY(y = 50, buttonHeight = 200, minY = 100, maxY = 200, marginPx = 20))
    }

    @Test
    fun burnInOffset_alwaysStaysWithinBoundsAndShiftsAcrossSteps() {
        val maxX = 42
        val maxY = 84
        val seen = mutableSetOf<Pair<Int, Int>>()
        for (step in 0 until 12) {
            val offset = OverlayLogic.burnInOffset(step, maxX, maxY)
            assertTrue(offset.first in -maxX..maxX)
            assertTrue(offset.second in -maxY..maxY)
            seen.add(offset)
        }
        assertEquals(12, seen.size)
        assertEquals(0 to 0, OverlayLogic.burnInOffset(5, 0, 0))
    }

    @Test
    fun formatCountdown_formatsMinutesAndHours() {
        assertEquals("00:00", OverlayLogic.formatCountdown(0))
        assertEquals("00:09", OverlayLogic.formatCountdown(9))
        assertEquals("14:35", OverlayLogic.formatCountdown(14 * 60 + 35))
        assertEquals("1:05:09", OverlayLogic.formatCountdown(3600 + 5 * 60 + 9))
        assertEquals("00:00", OverlayLogic.formatCountdown(-10))
    }

    @Test
    fun slideProgress_clampsToUnitRange() {
        assertEquals(0f, OverlayLogic.slideProgress(-20f, 300f), 0.001f)
        assertEquals(0.5f, OverlayLogic.slideProgress(150f, 300f), 0.001f)
        assertEquals(1f, OverlayLogic.slideProgress(500f, 300f), 0.001f)
        assertEquals(0f, OverlayLogic.slideProgress(50f, 0f), 0.001f)
    }

    @Test
    fun enumParsing_fallsBackSafelyForUnknownKeys() {
        assertEquals(UnlockMethod.DOUBLE_TAP, UnlockMethod.fromKey("unknown"))
        assertEquals(UnlockMethod.SLIDE, UnlockMethod.fromKey("slide"))
        assertEquals(UnlockMethod.LONG_PRESS, UnlockMethod.fromKey("long_press"))
        assertEquals(FloatingButtonSize.MEDIUM, FloatingButtonSize.fromKey(null))
        assertEquals(FloatingButtonSize.LARGE, FloatingButtonSize.fromKey("large"))
    }
}
