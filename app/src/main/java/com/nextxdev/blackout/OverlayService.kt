package com.nextxdev.blackout

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nextxdev.blackout.overlay.BlackoutOverlayView
import com.nextxdev.blackout.overlay.FloatingButtonView
import java.util.concurrent.CopyOnWriteArraySet

/**
 * ForegroundService (type: specialUse) coordinating:
 * 1. Pure black WindowManager fullscreen overlay (FLAG_KEEP_SCREEN_ON, blocks touches).
 * 2. Optional draggable, edge-snapping floating trigger button.
 * 3. Optional proximity-sensor pocket mode with debounce & screen-off power saving.
 * 4. Optional sleep timer that releases FLAG_KEEP_SCREEN_ON when expired so the screen can sleep.
 * 5. Persistent notification with dynamic Turn On / Unlock and Stop Service actions.
 */
class OverlayService : Service(), SensorEventListener {

    data class ServiceState(
        val isServiceRunning: Boolean = false,
        val isBlackoutActive: Boolean = false,
        val isTriggeredByProximity: Boolean = false,
        val sleepRemainingSeconds: Int = 0
    )

    fun interface StateListener {
        fun onStateChanged(state: ServiceState)
    }

    private lateinit var prefs: PrefsManager
    private lateinit var windowManager: WindowManager
    private lateinit var sensorManager: SensorManager
    private var proximitySensor: Sensor? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    private var blackoutView: BlackoutOverlayView? = null
    private var blackoutParams: WindowManager.LayoutParams? = null
    private var floatingView: FloatingButtonView? = null
    private var floatingParams: WindowManager.LayoutParams? = null

    private var isBlackoutActive = false
    private var isTriggeredByProximity = false
    private var isScreenInteractive = true
    private var isProximityListening = false
    private var screenReceiverRegistered = false
    private var lastAppliedButtonSize: FloatingButtonSize? = null
    private var sleepRemainingSeconds = 0

    private var pendingProximityNear: Boolean? = null

    private val proximityDebounceRunnable = Runnable {
        val near = pendingProximityNear ?: return@Runnable
        pendingProximityNear = null
        if (near) {
            if (!isBlackoutActive && isScreenInteractive) {
                showBlackoutOverlay(fromProximity = true)
            }
        } else {
            if (isBlackoutActive && isTriggeredByProximity) {
                hideBlackoutOverlay()
            }
        }
    }

    private val sleepTickRunnable = object : Runnable {
        override fun run() {
            if (!isBlackoutActive || sleepRemainingSeconds <= 0) return
            sleepRemainingSeconds--
            blackoutView?.updateSleepCountdown(sleepRemainingSeconds)
            publishState()

            if (sleepRemainingSeconds <= 0) {
                onSleepTimerExpired()
                return
            }

            if (sleepRemainingSeconds % 15 == 0 || sleepRemainingSeconds <= 10) {
                updateNotification()
            }
            mainHandler.postDelayed(this, 1000L)
        }
    }

    private val prefsListener = PrefsManager.Listener { settings ->
        mainHandler.post { applySettings(settings) }
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    updateProximityRegistration()
                }

                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    updateProximityRegistration()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = (applicationContext as BlackoutApp).prefsManager
        windowManager = getSystemService(WindowManager::class.java)
        sensorManager = getSystemService(SensorManager::class.java)
        proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

        startForegroundCompat(buildNotification())
        registerScreenStateReceiver()
        prefs.addListener(prefsListener)
        publishState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Ensure foreground state is always asserted quickly after startForegroundService()
        startForegroundCompat(buildNotification())

        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopAllAndSelf()
                return START_NOT_STICKY
            }

            ACTION_ACTIVATE_BLACKOUT -> {
                if (Settings.canDrawOverlays(this)) {
                    showBlackoutOverlay(fromProximity = false)
                } else {
                    Toast.makeText(this, R.string.toast_need_overlay, Toast.LENGTH_SHORT).show()
                }
            }

            ACTION_DEACTIVATE_BLACKOUT -> {
                hideBlackoutOverlay()
            }

            ACTION_TOGGLE_BLACKOUT -> {
                if (isBlackoutActive) {
                    hideBlackoutOverlay()
                } else if (Settings.canDrawOverlays(this)) {
                    showBlackoutOverlay(fromProximity = false)
                }
            }

            ACTION_REFRESH_SETTINGS, null -> {
                applySettings(prefs.settings)
            }
        }

        val settings = prefs.settings
        val shouldKeepAlive =
            isBlackoutActive || settings.floatingButtonEnabled || settings.pocketModeEnabled
        if (!shouldKeepAlive && intent?.action == ACTION_REFRESH_SETTINGS) {
            stopAllAndSelf()
            return START_NOT_STICKY
        }

        applySettings(settings)
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        repositionFloatingButtonForBounds()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        prefs.removeListener(prefsListener)
        mainHandler.removeCallbacks(proximityDebounceRunnable)
        mainHandler.removeCallbacks(sleepTickRunnable)
        unregisterProximitySensor()
        unregisterScreenStateReceiver()
        removeBlackoutViewOnly()
        removeFloatingButton()
        isBlackoutActive = false
        isTriggeredByProximity = false
        sleepRemainingSeconds = 0
        updateGlobalState(ServiceState(isServiceRunning = false))
        BlackoutTileService.requestUpdate(this)
        super.onDestroy()
    }

    private fun applySettings(settings: BlackoutSettings) {
        if (settings.floatingButtonEnabled && Settings.canDrawOverlays(this)) {
            if (floatingView == null || lastAppliedButtonSize != settings.floatingButtonSize) {
                removeFloatingButton()
                showFloatingButton(settings)
            } else {
                floatingView?.updateOpacity(settings.floatingButtonOpacity)
            }
            floatingView?.visibility =
                if (isBlackoutActive) android.view.View.GONE else android.view.View.VISIBLE
        } else {
            removeFloatingButton()
        }

        blackoutView?.applySettings(settings)
        blackoutParams?.let { params ->
            if (blackoutView != null) {
                params.screenBrightness = desiredBrightness(settings)
                try {
                    windowManager.updateViewLayout(blackoutView, params)
                } catch (_: IllegalArgumentException) {
                    // View already detached
                }
            }
        }

        // Update sleep timer live if user changes preset while blackout is active
        if (isBlackoutActive) {
            val targetSeconds = settings.sleepTimerMinutes * 60
            if (targetSeconds == 0) {
                stopSleepTimer()
            } else if (sleepRemainingSeconds == 0) {
                startSleepTimer(targetSeconds)
            }
        }

        updateProximityRegistration()
        updateNotification()
    }

    private fun showBlackoutOverlay(fromProximity: Boolean) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, R.string.toast_need_overlay, Toast.LENGTH_SHORT).show()
            return
        }
        if (isBlackoutActive && blackoutView != null) {
            return
        }

        val settings = prefs.settings
        val params = createBlackoutLayoutParams(settings)
        val view = BlackoutOverlayView(
            context = this,
            initialSettings = settings,
            onRequestUnlock = {
                performHaptic(strong = false)
                hideBlackoutOverlay()
            }
        )

        try {
            windowManager.addView(view, params)
            blackoutView = view
            blackoutParams = params
            isBlackoutActive = true
            isTriggeredByProximity = fromProximity
            floatingView?.visibility = android.view.View.GONE

            if (!fromProximity) {
                performHaptic(strong = true)
            }

            if (settings.sleepTimerMinutes > 0) {
                startSleepTimer(settings.sleepTimerMinutes * 60)
            } else {
                stopSleepTimer()
            }

            updateNotification()
            publishState()
            BlackoutTileService.requestUpdate(this)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_overlay_error, Toast.LENGTH_SHORT).show()
            removeBlackoutViewOnly()
            isBlackoutActive = false
            isTriggeredByProximity = false
            publishState()
        }
    }

    private fun hideBlackoutOverlay() {
        stopSleepTimer()
        removeBlackoutViewOnly()
        isBlackoutActive = false
        isTriggeredByProximity = false

        val settings = prefs.settings
        if (settings.floatingButtonEnabled && Settings.canDrawOverlays(this)) {
            if (floatingView == null) {
                showFloatingButton(settings)
            }
            floatingView?.visibility = android.view.View.VISIBLE
        }

        publishState()
        BlackoutTileService.requestUpdate(this)

        if (!settings.floatingButtonEnabled && !settings.pocketModeEnabled) {
            stopAllAndSelf()
        } else {
            updateNotification()
        }
    }

    private fun onSleepTimerExpired() {
        // Keep the pure black overlay up so the screen doesn't flash bright at bedtime,
        // while releasing FLAG_KEEP_SCREEN_ON so Android naturally sleeps the display.
        mainHandler.removeCallbacks(sleepTickRunnable)
        sleepRemainingSeconds = 0
        blackoutView?.let { view ->
            view.keepScreenOn = false
            view.updateSleepCountdown(0)
        }
        blackoutParams?.let { params ->
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
            try {
                windowManager.updateViewLayout(blackoutView, params)
            } catch (_: IllegalArgumentException) {
                // View detached
            }
        }
        updateNotification()
        publishState()
    }

    private fun removeBlackoutViewOnly() {
        blackoutView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: IllegalArgumentException) {
                // Already removed
            }
        }
        blackoutView = null
        blackoutParams = null
    }

    private fun createBlackoutLayoutParams(settings: BlackoutSettings): WindowManager.LayoutParams {
        val flags = (
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            )

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.OPAQUE
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = 1.0f
            screenBrightness = desiredBrightness(settings)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun desiredBrightness(settings: BlackoutSettings): Float =
        if (settings.minBrightness) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE

    private fun showFloatingButton(settings: BlackoutSettings) {
        val density = resources.displayMetrics.density
        val sizePx = (settings.floatingButtonSize.sizeDp * density).toInt()
        val marginPx = (8f * density).toInt()
        val bounds = safeOverlayBounds()

        val initialX = OverlayLogic.snappedX(
            anchorRight = settings.floatingAnchorRight,
            buttonWidth = sizePx,
            minX = bounds.left,
            maxX = bounds.right,
            marginPx = marginPx
        )
        val initialY = OverlayLogic.fractionToY(
            fraction = settings.floatingYFraction,
            buttonHeight = sizePx,
            minY = bounds.top,
            maxY = bounds.bottom,
            marginPx = marginPx
        )

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }

        val view = FloatingButtonView(
            context = this,
            buttonSizePx = sizePx,
            opacity = settings.floatingButtonOpacity,
            onTap = { showBlackoutOverlay(fromProximity = false) },
            onLongPress = {
                performHaptic(strong = false)
                openMainActivity()
            },
            onDragMove = { rawX, rawY ->
                val activeBounds = safeOverlayBounds()
                params.x = rawX.coerceIn(
                    activeBounds.left,
                    (activeBounds.right - sizePx).coerceAtLeast(activeBounds.left)
                )
                params.y = OverlayLogic.clampY(
                    y = rawY,
                    buttonHeight = sizePx,
                    minY = activeBounds.top,
                    maxY = activeBounds.bottom,
                    marginPx = marginPx
                )
                floatingView?.let { safeUpdateLayout(it, params) }
            },
            onDragRelease = { finalX, finalY ->
                snapFloatingButton(finalX, finalY, sizePx, marginPx, params)
            }
        )
        view.bindPositionProvider { params.x to params.y }

        try {
            windowManager.addView(view, params)
            floatingView = view
            floatingParams = params
            lastAppliedButtonSize = settings.floatingButtonSize
        } catch (_: Exception) {
            floatingView = null
            floatingParams = null
            lastAppliedButtonSize = null
        }
    }

    private fun snapFloatingButton(
        currentX: Int,
        currentY: Int,
        sizePx: Int,
        marginPx: Int,
        params: WindowManager.LayoutParams
    ) {
        val bounds = safeOverlayBounds()
        val anchorRight = OverlayLogic.shouldSnapRight(currentX, sizePx, bounds.left, bounds.right)
        val targetX = OverlayLogic.snappedX(anchorRight, sizePx, bounds.left, bounds.right, marginPx)
        val clampedY = OverlayLogic.clampY(currentY, sizePx, bounds.top, bounds.bottom, marginPx)
        params.y = clampedY

        val yFraction = OverlayLogic.yToFraction(clampedY, sizePx, bounds.top, bounds.bottom, marginPx)
        prefs.saveFloatingPosition(anchorRight, yFraction)

        floatingView?.animateSnapX(currentX, targetX) { animatedX ->
            params.x = animatedX
            floatingView?.let { safeUpdateLayout(it, params) }
        }
    }

    private fun repositionFloatingButtonForBounds() {
        val view = floatingView ?: return
        val params = floatingParams ?: return
        val settings = prefs.settings
        val density = resources.displayMetrics.density
        val sizePx = params.width
        val marginPx = (8f * density).toInt()
        val bounds = safeOverlayBounds()

        params.x = OverlayLogic.snappedX(
            settings.floatingAnchorRight,
            sizePx,
            bounds.left,
            bounds.right,
            marginPx
        )
        params.y = OverlayLogic.fractionToY(
            settings.floatingYFraction,
            sizePx,
            bounds.top,
            bounds.bottom,
            marginPx
        )
        safeUpdateLayout(view, params)
    }

    private fun safeUpdateLayout(view: android.view.View, params: WindowManager.LayoutParams) {
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            // Detached concurrently
        }
    }

    private fun removeFloatingButton() {
        floatingView?.let { view ->
            view.cancelSnapAnimation()
            try {
                windowManager.removeView(view)
            } catch (_: IllegalArgumentException) {
                // Already removed
            }
        }
        floatingView = null
        floatingParams = null
        lastAppliedButtonSize = null
    }

    private fun safeOverlayBounds(): Rect {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            val raw = metrics.bounds
            Rect(
                raw.left + insets.left,
                raw.top + insets.top,
                raw.right - insets.right,
                raw.bottom - insets.bottom
            )
        } else {
            legacyOverlayBounds()
        }
    }

    @android.annotation.SuppressLint("DiscouragedApi", "InternalInsetResource")
    @Suppress("DEPRECATION")
    private fun legacyOverlayBounds(): Rect {
        val dm = resources.displayMetrics
        val statusResId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBarPx = if (statusResId > 0) resources.getDimensionPixelSize(statusResId) else 0
        val navResId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val navBarPx = if (navResId > 0) resources.getDimensionPixelSize(navResId) else 0
        return Rect(0, statusBarPx, dm.widthPixels, (dm.heightPixels - navBarPx).coerceAtLeast(statusBarPx))
    }

    private fun updateProximityRegistration() {
        val shouldListen =
            prefs.settings.pocketModeEnabled && proximitySensor != null && isScreenInteractive
        if (shouldListen && !isProximityListening) {
            sensorManager.registerListener(this, proximitySensor, SensorManager.SENSOR_DELAY_NORMAL)
            isProximityListening = true
        } else if (!shouldListen && isProximityListening) {
            unregisterProximitySensor()
        }
    }

    private fun unregisterProximitySensor() {
        if (isProximityListening) {
            sensorManager.unregisterListener(this)
            isProximityListening = false
        }
        mainHandler.removeCallbacks(proximityDebounceRunnable)
        pendingProximityNear = null
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_PROXIMITY) return
        val maxRange = proximitySensor?.maximumRange ?: 0f
        val distance = event.values.firstOrNull() ?: return
        val isNear = OverlayLogic.isProximityNear(distance, maxRange)

        if (pendingProximityNear == isNear) return
        pendingProximityNear = isNear
        mainHandler.removeCallbacks(proximityDebounceRunnable)
        val delay = if (isNear) {
            OverlayLogic.PROXIMITY_NEAR_DEBOUNCE_MS
        } else {
            OverlayLogic.PROXIMITY_FAR_DEBOUNCE_MS
        }
        mainHandler.postDelayed(proximityDebounceRunnable, delay)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No action required for proximity sensor accuracy updates.
    }

    private fun startSleepTimer(totalSeconds: Int) {
        mainHandler.removeCallbacks(sleepTickRunnable)
        sleepRemainingSeconds = totalSeconds
        blackoutView?.updateSleepCountdown(sleepRemainingSeconds)
        mainHandler.postDelayed(sleepTickRunnable, 1000L)
        publishState()
    }

    private fun stopSleepTimer() {
        mainHandler.removeCallbacks(sleepTickRunnable)
        sleepRemainingSeconds = 0
        blackoutView?.updateSleepCountdown(0)
        publishState()
    }

    private fun registerScreenStateReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            this,
            screenStateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        screenReceiverRegistered = true
    }

    private fun unregisterScreenStateReceiver() {
        if (!screenReceiverRegistered) return
        try {
            unregisterReceiver(screenStateReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered
        }
        screenReceiverRegistered = false
    }

    private fun performHaptic(strong: Boolean) {
        if (!prefs.settings.hapticsEnabled) return
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Vibrator::class.java)
            } ?: return
            if (!vibrator.hasVibrator()) return
            val durationMs = if (strong) 26L else 16L
            vibrator.vibrate(
                VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } catch (_: Exception) {
            // Haptics are optional; ignore vendor errors.
        }
    }

    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = getSystemService(android.app.NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            REQUEST_OPEN_APP,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = PendingIntent.getService(
            this,
            REQUEST_TOGGLE,
            Intent(this, OverlayService::class.java).apply {
                action = if (isBlackoutActive) ACTION_DEACTIVATE_BLACKOUT else ACTION_ACTIVATE_BLACKOUT
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            REQUEST_STOP,
            Intent(this, OverlayService::class.java).apply {
                action = ACTION_STOP_SERVICE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = getString(
            if (isBlackoutActive) R.string.notification_title_active else R.string.notification_title_ready
        )
        val baseText = getString(
            if (isBlackoutActive) R.string.notification_text_active else R.string.notification_text_ready
        )
        val contentText = if (isBlackoutActive && sleepRemainingSeconds > 0) {
            val timerText = getString(
                R.string.notification_sleep_suffix,
                OverlayLogic.formatCountdown(sleepRemainingSeconds)
            )
            "$baseText ($timerText)"
        } else {
            baseText
        }

        val toggleLabel = getString(
            if (isBlackoutActive) R.string.notification_action_unlock else R.string.notification_action_turn_on
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_blackout)
            .setContentTitle(title)
            .setContentText(contentText)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, toggleLabel, toggleActionIntent)
            .addAction(0, getString(R.string.notification_action_stop), stopIntent)
            .build()
    }

    private fun stopAllAndSelf() {
        stopSleepTimer()
        removeBlackoutViewOnly()
        removeFloatingButton()
        unregisterProximitySensor()
        isBlackoutActive = false
        isTriggeredByProximity = false
        updateGlobalState(ServiceState(isServiceRunning = false))
        BlackoutTileService.requestUpdate(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun publishState() {
        updateGlobalState(
            ServiceState(
                isServiceRunning = true,
                isBlackoutActive = isBlackoutActive,
                isTriggeredByProximity = isTriggeredByProximity,
                sleepRemainingSeconds = sleepRemainingSeconds
            )
        )
    }

    companion object {
        const val CHANNEL_ID = "blackout_service_channel"
        private const val NOTIFICATION_ID = 1001

        private const val REQUEST_OPEN_APP = 101
        private const val REQUEST_TOGGLE = 102
        private const val REQUEST_STOP = 103

        const val ACTION_START = "com.nextxdev.blackout.action.START"
        const val ACTION_REFRESH_SETTINGS = "com.nextxdev.blackout.action.REFRESH_SETTINGS"
        const val ACTION_ACTIVATE_BLACKOUT = "com.nextxdev.blackout.action.ACTIVATE"
        const val ACTION_DEACTIVATE_BLACKOUT = "com.nextxdev.blackout.action.DEACTIVATE"
        const val ACTION_TOGGLE_BLACKOUT = "com.nextxdev.blackout.action.TOGGLE"
        const val ACTION_STOP_SERVICE = "com.nextxdev.blackout.action.STOP"

        private val stateListeners = CopyOnWriteArraySet<StateListener>()

        @Volatile
        var state: ServiceState = ServiceState()
            private set

        fun addStateListener(listener: StateListener) {
            stateListeners.add(listener)
        }

        fun removeStateListener(listener: StateListener) {
            stateListeners.remove(listener)
        }

        private fun updateGlobalState(newState: ServiceState) {
            state = newState
            stateListeners.forEach { it.onStateChanged(newState) }
        }

        fun startService(context: Context, action: String = ACTION_START): Boolean {
            val intent = Intent(context.applicationContext, OverlayService::class.java).apply {
                this.action = action
            }
            return try {
                ContextCompat.startForegroundService(context.applicationContext, intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun activateBlackout(context: Context) {
            if (!startService(context, ACTION_ACTIVATE_BLACKOUT)) {
                Toast.makeText(context, R.string.toast_service_blocked, Toast.LENGTH_SHORT).show()
            }
        }

        fun deactivateBlackout(context: Context) {
            if (state.isServiceRunning) {
                val intent = Intent(context.applicationContext, OverlayService::class.java).apply {
                    action = ACTION_DEACTIVATE_BLACKOUT
                }
                context.applicationContext.startService(intent)
            }
        }

        fun refreshSettings(context: Context) {
            val prefs = (context.applicationContext as? BlackoutApp)?.prefsManager
                ?: PrefsManager(context)
            val s = prefs.settings
            if (state.isServiceRunning) {
                startService(context, ACTION_REFRESH_SETTINGS)
            } else if ((s.floatingButtonEnabled || s.pocketModeEnabled) &&
                Settings.canDrawOverlays(context)
            ) {
                startService(context, ACTION_START)
            }
        }

        fun stopService(context: Context) {
            if (!state.isServiceRunning) return
            val intent = Intent(context.applicationContext, OverlayService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            context.applicationContext.startService(intent)
        }
    }
}
