package com.nextxdev.blackout

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.CopyOnWriteArraySet

/**
 * SharedPreferences wrapper with lightweight listener callbacks so UI and OverlayService
 * stay synchronized without adding extra coroutine or DataStore dependencies.
 */
class PrefsManager(context: Context) {

    fun interface Listener {
        fun onSettingsChanged(settings: BlackoutSettings)
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile
    private var cachedSettings: BlackoutSettings = loadFromPrefs()

    val settings: BlackoutSettings
        get() = cachedSettings

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun setFloatingButtonEnabled(enabled: Boolean) {
        edit { putBoolean(KEY_FLOATING_ENABLED, enabled) }
    }

    fun setFloatingButtonOpacity(opacity: Float) {
        val clamped = OverlayLogic.clampButtonOpacity(opacity)
        edit { putFloat(KEY_FLOATING_OPACITY, clamped) }
    }

    fun setFloatingButtonSize(size: FloatingButtonSize) {
        edit { putString(KEY_FLOATING_SIZE, size.key) }
    }

    fun saveFloatingPosition(anchorRight: Boolean, yFraction: Float) {
        val clamped = yFraction.coerceIn(0f, 1f)
        // Update cached snapshot directly without triggering full layout recreation
        prefs.edit()
            .putBoolean(KEY_FLOATING_ANCHOR_RIGHT, anchorRight)
            .putFloat(KEY_FLOATING_Y_FRACTION, clamped)
            .apply()
        cachedSettings = cachedSettings.copy(
            floatingAnchorRight = anchorRight,
            floatingYFraction = clamped
        )
    }

    fun setUnlockMethod(method: UnlockMethod) {
        edit { putString(KEY_UNLOCK_METHOD, method.key) }
    }

    fun setShowUnlockHint(show: Boolean) {
        edit { putBoolean(KEY_SHOW_UNLOCK_HINT, show) }
    }

    fun setMinBrightness(enabled: Boolean) {
        edit { putBoolean(KEY_MIN_BRIGHTNESS, enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        edit { putBoolean(KEY_HAPTICS_ENABLED, enabled) }
    }

    fun setShowDimClock(show: Boolean) {
        edit { putBoolean(KEY_SHOW_DIM_CLOCK, show) }
    }

    fun setClockOpacity(opacity: Float) {
        val clamped = OverlayLogic.clampClockOpacity(opacity)
        edit { putFloat(KEY_CLOCK_OPACITY, clamped) }
    }

    fun setPocketModeEnabled(enabled: Boolean) {
        edit { putBoolean(KEY_POCKET_MODE, enabled) }
    }

    fun setAutoStartOnBoot(enabled: Boolean) {
        edit { putBoolean(KEY_AUTO_START_BOOT, enabled) }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        val safe = minutes.coerceIn(0, 240)
        edit { putInt(KEY_SLEEP_TIMER_MINUTES, safe) }
    }

    private inline fun edit(block: SharedPreferences.Editor.() -> Unit) {
        val editor = prefs.edit()
        editor.block()
        editor.apply()
        val updated = loadFromPrefs()
        cachedSettings = updated
        listeners.forEach { it.onSettingsChanged(updated) }
    }

    private fun loadFromPrefs(): BlackoutSettings = BlackoutSettings(
        floatingButtonEnabled = prefs.getBoolean(KEY_FLOATING_ENABLED, false),
        floatingButtonOpacity = OverlayLogic.clampButtonOpacity(
            prefs.getFloat(KEY_FLOATING_OPACITY, 0.72f)
        ),
        floatingButtonSize = FloatingButtonSize.fromKey(
            prefs.getString(KEY_FLOATING_SIZE, FloatingButtonSize.MEDIUM.key)
        ),
        floatingAnchorRight = prefs.getBoolean(KEY_FLOATING_ANCHOR_RIGHT, true),
        floatingYFraction = prefs.getFloat(KEY_FLOATING_Y_FRACTION, 0.42f).coerceIn(0f, 1f),
        unlockMethod = UnlockMethod.fromKey(
            prefs.getString(KEY_UNLOCK_METHOD, UnlockMethod.DOUBLE_TAP.key)
        ),
        showUnlockHint = prefs.getBoolean(KEY_SHOW_UNLOCK_HINT, true),
        minBrightness = prefs.getBoolean(KEY_MIN_BRIGHTNESS, true),
        hapticsEnabled = prefs.getBoolean(KEY_HAPTICS_ENABLED, true),
        showDimClock = prefs.getBoolean(KEY_SHOW_DIM_CLOCK, false),
        clockOpacity = OverlayLogic.clampClockOpacity(
            prefs.getFloat(KEY_CLOCK_OPACITY, 0.15f)
        ),
        pocketModeEnabled = prefs.getBoolean(KEY_POCKET_MODE, false),
        autoStartOnBoot = prefs.getBoolean(KEY_AUTO_START_BOOT, false),
        sleepTimerMinutes = prefs.getInt(KEY_SLEEP_TIMER_MINUTES, 0).coerceIn(0, 240)
    )

    companion object {
        private const val PREFS_NAME = "blackout_prefs"
        private const val KEY_FLOATING_ENABLED = "floating_enabled"
        private const val KEY_FLOATING_OPACITY = "floating_opacity"
        private const val KEY_FLOATING_SIZE = "floating_size"
        private const val KEY_FLOATING_ANCHOR_RIGHT = "floating_anchor_right"
        private const val KEY_FLOATING_Y_FRACTION = "floating_y_fraction"
        private const val KEY_UNLOCK_METHOD = "unlock_method"
        private const val KEY_SHOW_UNLOCK_HINT = "show_unlock_hint"
        private const val KEY_MIN_BRIGHTNESS = "min_brightness"
        private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
        private const val KEY_SHOW_DIM_CLOCK = "show_dim_clock"
        private const val KEY_CLOCK_OPACITY = "clock_opacity"
        private const val KEY_POCKET_MODE = "pocket_mode"
        private const val KEY_AUTO_START_BOOT = "auto_start_boot"
        private const val KEY_SLEEP_TIMER_MINUTES = "sleep_timer_minutes"
    }
}
