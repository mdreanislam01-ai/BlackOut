package com.nextxdev.blackout

import kotlin.math.abs
import kotlin.math.min

/**
 * Pure Kotlin unlock modes supported by the blackout overlay.
 */
enum class UnlockMethod(val key: String) {
    DOUBLE_TAP("double_tap"),
    SLIDE("slide"),
    LONG_PRESS("long_press");

    companion object {
        fun fromKey(key: String?): UnlockMethod =
            entries.firstOrNull { it.key == key } ?: DOUBLE_TAP
    }
}

/**
 * Size presets for the draggable floating trigger button.
 */
enum class FloatingButtonSize(val key: String, val sizeDp: Int) {
    SMALL("small", 42),
    MEDIUM("medium", 50),
    LARGE("large", 60);

    companion object {
        fun fromKey(key: String?): FloatingButtonSize =
            entries.firstOrNull { it.key == key } ?: MEDIUM
    }
}

/**
 * Immutable snapshot of user preferences.
 */
data class BlackoutSettings(
    val floatingButtonEnabled: Boolean = false,
    val floatingButtonOpacity: Float = 0.72f,
    val floatingButtonSize: FloatingButtonSize = FloatingButtonSize.MEDIUM,
    val floatingAnchorRight: Boolean = true,
    val floatingYFraction: Float = 0.42f,
    val unlockMethod: UnlockMethod = UnlockMethod.DOUBLE_TAP,
    val showUnlockHint: Boolean = true,
    val minBrightness: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val showDimClock: Boolean = false,
    val clockOpacity: Float = 0.15f,
    val pocketModeEnabled: Boolean = false,
    val autoStartOnBoot: Boolean = false,
    val sleepTimerMinutes: Int = 0
)

/**
 * Pure Kotlin geometry, sensor threshold, burn-in drift, and formatting utilities.
 * Kept free of Android framework dependencies so unit tests run directly on the JVM.
 */
object OverlayLogic {

    const val MIN_BUTTON_OPACITY = 0.25f
    const val MAX_BUTTON_OPACITY = 1.0f
    const val MIN_CLOCK_OPACITY = 0.05f
    const val MAX_CLOCK_OPACITY = 0.40f
    const val LONG_PRESS_UNLOCK_MS = 1000L
    const val UNLOCK_HINT_DURATION_MS = 2000L
    const val BURN_IN_SHIFT_INTERVAL_MS = 60_000L
    const val PROXIMITY_NEAR_DEBOUNCE_MS = 350L
    const val PROXIMITY_FAR_DEBOUNCE_MS = 200L
    const val SLIDE_UNLOCK_THRESHOLD = 0.82f

    /**
     * Computes a safe near/far threshold across devices whose proximity sensors report
     * binary values (0f / 5f or 0f / 8f) or continuous distances in centimeters.
     */
    fun proximityThreshold(maximumRange: Float): Float {
        if (maximumRange <= 0f || maximumRange.isNaN()) return 0f
        return min(maximumRange, 5f)
    }

    /**
     * Returns true when a proximity sensor reading indicates the sensor is covered.
     */
    fun isProximityNear(distance: Float, maximumRange: Float): Boolean {
        val threshold = proximityThreshold(maximumRange)
        if (threshold <= 0f) return false
        return distance >= 0f && distance < threshold
    }

    /**
     * Determines whether the floating button should snap to the right edge or left edge.
     */
    fun shouldSnapRight(currentX: Int, buttonWidth: Int, minX: Int, maxX: Int): Boolean {
        val centerX = currentX + buttonWidth / 2f
        val areaMidX = (minX + maxX) / 2f
        return centerX >= areaMidX
    }

    /**
     * Computes the snapped X coordinate inside [minX, maxX - buttonWidth] with edge margin.
     */
    fun snappedX(anchorRight: Boolean, buttonWidth: Int, minX: Int, maxX: Int, marginPx: Int): Int {
        val usableMin = minX + marginPx
        val usableMax = (maxX - buttonWidth - marginPx).coerceAtLeast(usableMin)
        return if (anchorRight) usableMax else usableMin
    }

    /**
     * Clamps a Y coordinate into the safe vertical bounds for the floating button.
     */
    fun clampY(y: Int, buttonHeight: Int, minY: Int, maxY: Int, marginPx: Int): Int {
        val usableMin = minY + marginPx
        val usableMax = (maxY - buttonHeight - marginPx).coerceAtLeast(usableMin)
        return y.coerceIn(usableMin, usableMax)
    }

    /**
     * Converts a clamped Y coordinate to a normalized [0f, 1f] fraction so portrait/landscape
     * orientation changes keep the floating button at a proportional height.
     */
    fun yToFraction(y: Int, buttonHeight: Int, minY: Int, maxY: Int, marginPx: Int): Float {
        val usableMin = minY + marginPx
        val usableMax = (maxY - buttonHeight - marginPx).coerceAtLeast(usableMin)
        val span = usableMax - usableMin
        if (span <= 0) return 0.5f
        return ((y - usableMin).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Converts a stored [0f, 1f] fraction back into a safe pixel Y coordinate.
     */
    fun fractionToY(fraction: Float, buttonHeight: Int, minY: Int, maxY: Int, marginPx: Int): Int {
        val usableMin = minY + marginPx
        val usableMax = (maxY - buttonHeight - marginPx).coerceAtLeast(usableMin)
        val clampedFraction = fraction.coerceIn(0f, 1f)
        return usableMin + ((usableMax - usableMin) * clampedFraction).toInt()
    }

    /**
     * Produces a deterministic, smooth step-based (dx, dy) pixel drift pattern so the dim
     * Always-On Clock continuously moves across distinct pixels every 60 seconds without
     * overlapping the same OLED subpixels repeatedly.
     */
    fun burnInOffset(step: Int, maxOffsetX: Int, maxOffsetY: Int): Pair<Int, Int> {
        val safeX = maxOffsetX.coerceAtLeast(0)
        val safeY = maxOffsetY.coerceAtLeast(0)
        if (safeX == 0 && safeY == 0) return 0 to 0

        // 12-position Lissajous-like cycle covering center, corners, and edges safely
        val pattern = arrayOf(
            0.0f to -0.5f,
            0.7f to -0.8f,
            -0.8f to -0.3f,
            0.9f to 0.2f,
            -0.5f to 0.7f,
            0.3f to 0.9f,
            -0.9f to -0.7f,
            0.8f to -0.4f,
            -0.2f to 0.4f,
            0.6f to 0.7f,
            -0.7f to 0.2f,
            0.1f to -0.9f
        )
        val idx = abs(step) % pattern.size
        val (nx, ny) = pattern[idx]
        val dx = (nx * safeX).toInt().coerceIn(-safeX, safeX)
        val dy = (ny * safeY).toInt().coerceIn(-safeY, safeY)
        return dx to dy
    }

    /**
     * Formats remaining sleep timer seconds into compact mm:ss or h:mm:ss text.
     */
    fun formatCountdown(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return if (hours > 0) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    /**
     * Computes slide-to-unlock progress in [0f, 1f].
     */
    fun slideProgress(dragDeltaX: Float, maxTravelPx: Float): Float {
        if (maxTravelPx <= 0f) return 0f
        return (dragDeltaX / maxTravelPx).coerceIn(0f, 1f)
    }

    /**
     * Clamps button and clock opacity sliders cleanly.
     */
    fun clampButtonOpacity(value: Float): Float =
        value.coerceIn(MIN_BUTTON_OPACITY, MAX_BUTTON_OPACITY)

    fun clampClockOpacity(value: Float): Float =
        value.coerceIn(MIN_CLOCK_OPACITY, MAX_CLOCK_OPACITY)
}
