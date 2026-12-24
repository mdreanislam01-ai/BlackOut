package com.nextxdev.blackout.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import com.nextxdev.blackout.R
import kotlin.math.hypot

/**
 * Draggable, semi-transparent circular trigger button that snaps smoothly to the
 * nearest horizontal screen edge. Tap to blackout; long-press to open settings.
 */
@SuppressLint("ViewConstructor")
class FloatingButtonView(
    context: Context,
    private val buttonSizePx: Int,
    opacity: Float,
    private val onTap: () -> Unit,
    private val onLongPress: () -> Unit,
    private val onDragMove: (newRawX: Int, newRawY: Int) -> Unit,
    private val onDragRelease: (finalX: Int, finalY: Int) -> Unit
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
    private val handler = Handler(Looper.getMainLooper())

    private var downRawX = 0f
    private var downRawY = 0f
    private var initialWindowX = 0
    private var initialWindowY = 0
    private var isDragging = false
    private var longPressTriggered = false
    private var snapAnimator: ValueAnimator? = null

    private var windowPositionProvider: () -> Pair<Int, Int> = { 0 to 0 }

    private val longPressRunnable = Runnable {
        if (!isDragging) {
            longPressTriggered = true
            onLongPress()
        }
    }

    init {
        val backgroundDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(222, 14, 19, 27))
            setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.argb(145, 108, 229, 255))
        }
        background = backgroundDrawable
        elevation = 8f * density
        alpha = opacity
        contentDescription = context.getString(R.string.accessibility_floating_button)

        val iconSize = (buttonSizePx * 0.48f).toInt()
        val iconView = ImageView(context).apply {
            setImageResource(R.drawable.ic_floating_lock)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        addView(iconView, LayoutParams(iconSize, iconSize, Gravity.CENTER))
    }

    fun bindPositionProvider(provider: () -> Pair<Int, Int>) {
        windowPositionProvider = provider
    }

    fun updateOpacity(opacity: Float) {
        alpha = opacity
    }

    fun cancelSnapAnimation() {
        snapAnimator?.cancel()
        snapAnimator = null
    }

    fun animateSnapX(fromX: Int, toX: Int, onUpdate: (x: Int) -> Unit) {
        cancelSnapAnimation()
        if (fromX == toX) {
            onUpdate(toX)
            return
        }
        snapAnimator = ValueAnimator.ofInt(fromX, toX).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { onUpdate(it.animatedValue as Int) }
            start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelSnapAnimation()
                val (winX, winY) = windowPositionProvider()
                initialWindowX = winX
                initialWindowY = winY
                downRawX = event.rawX
                downRawY = event.rawY
                isDragging = false
                longPressTriggered = false
                animate().scaleX(0.92f).scaleY(0.92f).setDuration(90L).start()
                handler.postDelayed(longPressRunnable, longPressTimeout)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!isDragging && hypot(dx, dy) > touchSlop) {
                    isDragging = true
                    handler.removeCallbacks(longPressRunnable)
                    animate().scaleX(1.06f).scaleY(1.06f).setDuration(100L).start()
                }
                if (isDragging) {
                    val targetX = initialWindowX + dx.toInt()
                    val targetY = initialWindowY + dy.toInt()
                    onDragMove(targetX, targetY)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
                when {
                    isDragging -> {
                        val (curX, curY) = windowPositionProvider()
                        onDragRelease(curX, curY)
                    }

                    !longPressTriggered -> {
                        onTap()
                    }
                }
                isDragging = false
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
                if (isDragging) {
                    val (curX, curY) = windowPositionProvider()
                    onDragRelease(curX, curY)
                }
                isDragging = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(longPressRunnable)
        cancelSnapAnimation()
        super.onDetachedFromWindow()
    }
}
