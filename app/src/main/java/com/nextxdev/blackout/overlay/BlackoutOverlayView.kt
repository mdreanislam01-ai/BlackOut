package com.nextxdev.blackout.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.nextxdev.blackout.BlackoutSettings
import com.nextxdev.blackout.OverlayLogic
import com.nextxdev.blackout.R
import com.nextxdev.blackout.UnlockMethod
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure #000000 fullscreen WindowManager overlay view.
 *
 * Features:
 * - Blocks all touch events from reaching underlying apps.
 * - Immersive sticky system bar hiding (WindowInsetsController on API 30+, isolated legacy compat on API 26–29).
 * - Configurable unlock: Double-Tap, Slide-to-Unlock, or Long-Press (1s) with radial progress ring.
 * - Optional faint unlock hint fading out after 2 seconds (re-appears on single tap or Back key).
 * - Optional Always-On dim clock + date + battery percentage with 60s burn-in pixel shift.
 * - Optional dim sleep timer countdown pill.
 */
@SuppressLint("ViewConstructor")
class BlackoutOverlayView(
    context: Context,
    initialSettings: BlackoutSettings,
    private val onRequestUnlock: () -> Unit
) : FrameLayout(context) {

    private var settings: BlackoutSettings = initialSettings
    private val density = resources.displayMetrics.density
    private val mainHandler = Handler(Looper.getMainLooper())

    private var burnInStep = 0
    private var batteryPercent = -1
    private var isCharging = false
    private var sleepRemainingSeconds = 0
    private var receiversRegistered = false

    private val clockContainer: LinearLayout
    private val timeView: TextView
    private val metaView: TextView
    private val hintView: TextView
    private val sleepView: TextView
    private val slideView: SlideToUnlockView
    private val longPressRing: HoldProgressView

    private val hideHintRunnable = Runnable {
        hintView.animate().alpha(0f).setDuration(350L).start()
    }

    private val burnInRunnable = object : Runnable {
        override fun run() {
            if (settings.showDimClock) {
                burnInStep++
                applyBurnInOffset(animate = true)
            }
            mainHandler.postDelayed(this, OverlayLogic.BURN_IN_SHIFT_INTERVAL_MS)
        }
    }

    private val clockAndBatteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> readBatteryIntent(intent)
                Intent.ACTION_TIME_TICK,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED -> updateClockText()
            }
        }
    }

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (settings.unlockMethod == UnlockMethod.DOUBLE_TAP) {
                    onRequestUnlock()
                    return true
                }
                return false
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                pulseHint()
                return true
            }
        }
    )

    private var longPressAnimator: ValueAnimator? = null
    private var isHoldingForUnlock = false
    private var holdDownX = 0f
    private var holdDownY = 0f
    private val holdMoveCancelThresholdPx = 28f * density

    init {
        setBackgroundColor(Color.BLACK)
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = true
        keepScreenOn = true
        contentDescription = context.getString(R.string.accessibility_overlay)

        // Dim Always-On Clock container (center)
        clockContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        timeView = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 52f)
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            includeFontPadding = false
            gravity = Gravity.CENTER
        }

        metaView = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            letterSpacing = 0.06f
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
            setPadding(0, (6f * density).toInt(), 0, 0)
        }

        clockContainer.addView(timeView)
        clockContainer.addView(metaView)
        addView(
            clockContainer,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )

        // Faint sleep timer indicator (top center, ultra dim)
        sleepView = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            alpha = 0f
            letterSpacing = 0.05f
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
        }
        val sleepParams = LayoutParams(
            LayoutParams.WRAP_CONTENT,
            LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply {
            topMargin = (52f * density).toInt()
        }
        addView(sleepView, sleepParams)

        // Faint unlock hint label (bottom center)
        hintView = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            alpha = 0f
            letterSpacing = 0.03f
            gravity = Gravity.CENTER
            setPadding((24f * density).toInt(), 0, (24f * density).toInt(), 0)
        }
        val hintParams = LayoutParams(
            LayoutParams.WRAP_CONTENT,
            LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            bottomMargin = (68f * density).toInt()
        }
        addView(hintView, hintParams)

        // Slide-to-Unlock control (only visible in SLIDE mode)
        slideView = SlideToUnlockView(context) { onRequestUnlock() }
        val slideParams = LayoutParams(
            (264f * density).toInt(),
            (56f * density).toInt(),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            bottomMargin = (64f * density).toInt()
        }
        addView(slideView, slideParams)

        // Long-press circular radial progress view
        longPressRing = HoldProgressView(context)
        addView(
            longPressRing,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )

        applySettings(initialSettings)
    }

    fun applySettings(newSettings: BlackoutSettings) {
        val methodChanged = settings.unlockMethod != newSettings.unlockMethod
        settings = newSettings

        if (methodChanged) {
            cancelHoldUnlock()
            slideView.reset()
        }

        // Clock visibility & opacity
        clockContainer.visibility = if (settings.showDimClock) View.VISIBLE else View.GONE
        clockContainer.alpha = settings.clockOpacity
        if (settings.showDimClock) {
            updateClockText()
            applyBurnInOffset(animate = false)
        }

        // Unlock control visibility & hint copy
        val isSlide = settings.unlockMethod == UnlockMethod.SLIDE
        slideView.visibility = if (isSlide) View.VISIBLE else View.GONE
        hintView.text = when (settings.unlockMethod) {
            UnlockMethod.DOUBLE_TAP -> context.getString(R.string.hint_double_tap)
            UnlockMethod.SLIDE -> context.getString(R.string.hint_slide_to_unlock)
            UnlockMethod.LONG_PRESS -> context.getString(R.string.hint_long_press)
        }
        hintView.visibility = if (isSlide) View.GONE else View.VISIBLE

        updateSleepCountdown(sleepRemainingSeconds)
    }

    fun updateSleepCountdown(remainingSeconds: Int) {
        sleepRemainingSeconds = remainingSeconds
        if (remainingSeconds > 0) {
            sleepView.text = context.getString(
                R.string.notification_sleep_suffix,
                OverlayLogic.formatCountdown(remainingSeconds)
            )
            sleepView.alpha = (settings.clockOpacity.coerceAtLeast(0.12f)) * 0.85f
            sleepView.visibility = View.VISIBLE
        } else {
            sleepView.visibility = View.GONE
        }
    }

    fun pulseHint() {
        if (settings.unlockMethod == UnlockMethod.SLIDE) {
            // Briefly brighten slider for visibility if dimmed
            slideView.animate().alpha(1f).setDuration(180L).start()
            return
        }
        mainHandler.removeCallbacks(hideHintRunnable)
        hintView.animate().cancel()
        hintView.animate().alpha(0.32f).setDuration(180L).start()
        mainHandler.postDelayed(hideHintRunnable, OverlayLogic.UNLOCK_HINT_DURATION_MS)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestFocus()
        applyImmersiveMode()
        post { applyImmersiveMode() }
        registerReceivers()
        updateClockText()

        mainHandler.removeCallbacks(burnInRunnable)
        mainHandler.postDelayed(burnInRunnable, OverlayLogic.BURN_IN_SHIFT_INTERVAL_MS)

        if (settings.showUnlockHint) {
            if (settings.unlockMethod == UnlockMethod.SLIDE) {
                slideView.alpha = 0.85f
            } else {
                pulseHint()
            }
        } else if (settings.unlockMethod == UnlockMethod.SLIDE) {
            slideView.alpha = 0.60f
        }
    }

    override fun onDetachedFromWindow() {
        cancelHoldUnlock()
        mainHandler.removeCallbacks(hideHintRunnable)
        mainHandler.removeCallbacks(burnInRunnable)
        unregisterReceivers()
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) {
            applyImmersiveMode()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (settings.showDimClock) {
            applyBurnInOffset(animate = false)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            // Never accidentally unlock on a stray Back gesture/key; surface subtle hint instead.
            pulseHint()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (settings.unlockMethod) {
            UnlockMethod.DOUBLE_TAP -> {
                gestureDetector.onTouchEvent(event)
                return true
            }

            UnlockMethod.SLIDE -> {
                // Consume all touches outside the slider so nothing reaches underlying apps.
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    pulseHint()
                }
                return true
            }

            UnlockMethod.LONG_PRESS -> {
                handleLongPressTouch(event)
                return true
            }
        }
    }

    private fun handleLongPressTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                holdDownX = event.x
                holdDownY = event.y
                startHoldUnlock(event.x, event.y)
            }

            MotionEvent.ACTION_MOVE -> {
                if (isHoldingForUnlock) {
                    val dx = event.x - holdDownX
                    val dy = event.y - holdDownY
                    if (dx * dx + dy * dy > holdMoveCancelThresholdPx * holdMoveCancelThresholdPx) {
                        cancelHoldUnlock()
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isHoldingForUnlock) {
                    cancelHoldUnlock()
                    pulseHint()
                }
            }
        }
    }

    private fun startHoldUnlock(x: Float, y: Float) {
        cancelHoldUnlock()
        isHoldingForUnlock = true
        longPressRing.setPosition(x, y, 0f)
        hintView.text = context.getString(R.string.hint_hold_progress)
        mainHandler.removeCallbacks(hideHintRunnable)
        hintView.animate().alpha(0.35f).setDuration(150L).start()

        longPressAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = OverlayLogic.LONG_PRESS_UNLOCK_MS
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val p = anim.animatedValue as Float
                longPressRing.setPosition(x, y, p)
                if (p >= 1f && isHoldingForUnlock) {
                    isHoldingForUnlock = false
                    onRequestUnlock()
                }
            }
            start()
        }
    }

    private fun cancelHoldUnlock() {
        isHoldingForUnlock = false
        longPressAnimator?.cancel()
        longPressAnimator = null
        longPressRing.clear()
        if (settings.unlockMethod == UnlockMethod.LONG_PRESS) {
            hintView.text = context.getString(R.string.hint_long_press)
        }
    }

    private fun applyImmersiveMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowInsetsController?.let { controller ->
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            }
        } else {
            applyLegacyImmersiveMode()
        }
    }

    @Suppress("DEPRECATION")
    private fun applyLegacyImmersiveMode() {
        systemUiVisibility = (
            SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or SYSTEM_UI_FLAG_LAYOUT_STABLE
                or SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or SYSTEM_UI_FLAG_FULLSCREEN
            )
    }

    private fun registerReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val stickyBattery = ContextCompat.registerReceiver(
            context,
            clockAndBatteryReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        if (stickyBattery != null) {
            readBatteryIntent(stickyBattery)
        }
        receiversRegistered = true
    }

    private fun unregisterReceivers() {
        if (!receiversRegistered) return
        try {
            context.unregisterReceiver(clockAndBatteryReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered
        }
        receiversRegistered = false
    }

    private fun readBatteryIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        if (level >= 0 && scale > 0) {
            batteryPercent = (level * 100) / scale
        }
        isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        updateMetaText()
    }

    private fun updateClockText() {
        val now = Date()
        val timeText = DateFormat.getTimeFormat(context).format(now)
        timeView.text = timeText
        updateMetaText(now)
    }

    private fun updateMetaText(now: Date = Date()) {
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd")
        val dateText = SimpleDateFormat(pattern, Locale.getDefault()).format(now)
        metaView.text = if (batteryPercent >= 0) {
            val bolt = if (isCharging) "⚡ " else ""
            "$dateText  •  $bolt$batteryPercent%"
        } else {
            dateText
        }
    }

    private fun applyBurnInOffset(animate: Boolean) {
        // Bound shift safely inside the view so the clock never clips into cutouts or edges
        val safeMarginPx = (36f * density).toInt()
        val halfW = (width / 2 - clockContainer.width / 2 - safeMarginPx).coerceAtLeast(0)
        val halfH = (height / 2 - clockContainer.height / 2 - (120f * density).toInt()).coerceAtLeast(0)
        val maxShiftX = halfW.coerceAtMost((42f * density).toInt())
        val maxShiftY = halfH.coerceAtMost((84f * density).toInt())

        val (dx, dy) = OverlayLogic.burnInOffset(burnInStep, maxShiftX, maxShiftY)
        if (animate) {
            clockContainer.animate()
                .translationX(dx.toFloat())
                .translationY(dy.toFloat())
                .setDuration(900L)
                .start()
        } else {
            clockContainer.translationX = dx.toFloat()
            clockContainer.translationY = dy.toFloat()
        }
    }

    /**
     * Minimal radial arc painted under the user's finger during Long-Press unlock.
     */
    private class HoldProgressView(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        private val radiusPx = 38f * density
        private val arcBounds = RectF()
        private var cx = 0f
        private var cy = 0f
        private var progress = 0f

        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 3f * density
        }

        private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(180, 108, 229, 255)
            style = Paint.Style.STROKE
            strokeWidth = 3.2f * density
            strokeCap = Paint.Cap.ROUND
        }

        fun setPosition(x: Float, y: Float, value: Float) {
            cx = x
            cy = y
            progress = value.coerceIn(0f, 1f)
            invalidate()
        }

        fun clear() {
            progress = 0f
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            if (progress <= 0f) return
            arcBounds.set(cx - radiusPx, cy - radiusPx, cx + radiusPx, cy + radiusPx)
            canvas.drawCircle(cx, cy, radiusPx, trackPaint)
            canvas.drawArc(arcBounds, -90f, 360f * progress, false, progressPaint)
        }
    }
}
