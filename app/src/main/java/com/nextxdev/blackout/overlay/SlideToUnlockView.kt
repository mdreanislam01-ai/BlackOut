package com.nextxdev.blackout.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.nextxdev.blackout.OverlayLogic
import com.nextxdev.blackout.R

/**
 * Minimal AMOLED-friendly slide-to-unlock bar drawn purely with Canvas
 * for low memory overhead and smooth 60–120Hz dragging.
 */
class SlideToUnlockView(
    context: Context,
    private val onUnlocked: () -> Unit
) : View(context) {

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity

    private val trackRect = RectF()
    private val fillRect = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(24, 255, 255, 255)
        style = Paint.Style.FILL
    }

    private val trackStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(46, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(40, 108, 229, 255)
        style = Paint.Style.FILL
    }

    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 20, 28, 38)
        style = Paint.Style.FILL
    }

    private val thumbStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 108, 229, 255)
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
    }

    private val chevronPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 227, 250, 255)
        style = Paint.Style.STROKE
        strokeWidth = 2.0f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(115, 255, 255, 255)
        textSize = 13.5f * scaledDensity
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.04f
    }

    private val labelText = context.getString(R.string.hint_slide_to_unlock)

    private var thumbOffsetPx = 0f
    private var dragStartX = 0f
    private var isDragging = false
    private var unlocked = false
    private var resetAnimator: ValueAnimator? = null

    private val thumbPaddingPx = 5f * density

    private fun thumbRadius(): Float = (height / 2f) - thumbPaddingPx

    private fun maxTravel(): Float = (width - height).coerceAtLeast(0).toFloat()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = (264f * density).toInt()
        val desiredHeight = (56f * density).toInt()
        val w = resolveSize(desiredWidth, widthMeasureSpec)
        val h = resolveSize(desiredHeight, heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val corner = h / 2f
        val inset = 1f * density

        trackRect.set(inset, inset, w - inset, h - inset)
        canvas.drawRoundRect(trackRect, corner, corner, trackPaint)
        canvas.drawRoundRect(trackRect, corner, corner, trackStrokePaint)

        val progress = OverlayLogic.slideProgress(thumbOffsetPx, maxTravel())
        val radius = thumbRadius()
        val thumbCenterX = thumbPaddingPx + radius + thumbOffsetPx
        val thumbCenterY = h / 2f

        if (progress > 0.01f) {
            fillRect.set(inset, inset, (thumbCenterX + radius + thumbPaddingPx).coerceAtMost(w - inset), h - inset)
            canvas.drawRoundRect(fillRect, corner, corner, progressPaint)
        }

        val labelAlpha = ((1f - progress * 1.6f).coerceIn(0f, 1f) * 115).toInt()
        if (labelAlpha > 0) {
            labelPaint.alpha = labelAlpha
            val baseline = thumbCenterY - (labelPaint.descent() + labelPaint.ascent()) / 2f
            canvas.drawText(labelText, w / 2f + 12f * density, baseline, labelPaint)
        }

        canvas.drawCircle(thumbCenterX, thumbCenterY, radius, thumbPaint)
        canvas.drawCircle(thumbCenterX, thumbCenterY, radius, thumbStrokePaint)

        val chevronHalf = 5.5f * density
        val offset = 3.2f * density
        drawChevron(canvas, thumbCenterX - offset, thumbCenterY, chevronHalf)
        drawChevron(canvas, thumbCenterX + offset, thumbCenterY, chevronHalf)
    }

    private fun drawChevron(canvas: Canvas, cx: Float, cy: Float, half: Float) {
        canvas.drawLine(cx - half * 0.55f, cy - half, cx + half * 0.45f, cy, chevronPaint)
        canvas.drawLine(cx + half * 0.45f, cy, cx - half * 0.55f, cy + half, chevronPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (unlocked) return true
        val travel = maxTravel()
        if (travel <= 0f) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetAnimator?.cancel()
                val touchInsideThumb = event.x <= height + 24f * density
                if (!touchInsideThumb) {
                    return false
                }
                isDragging = true
                dragStartX = event.x - thumbOffsetPx
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isDragging) return false
                thumbOffsetPx = (event.x - dragStartX).coerceIn(0f, travel)
                invalidate()
                if (OverlayLogic.slideProgress(thumbOffsetPx, travel) >= OverlayLogic.SLIDE_UNLOCK_THRESHOLD) {
                    unlocked = true
                    isDragging = false
                    thumbOffsetPx = travel
                    invalidate()
                    onUnlocked()
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!isDragging) return false
                isDragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                if (!unlocked) {
                    animateBackToStart()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun animateBackToStart() {
        resetAnimator?.cancel()
        val start = thumbOffsetPx
        if (start <= 0f) return
        resetAnimator = ValueAnimator.ofFloat(start, 0f).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                thumbOffsetPx = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun reset() {
        resetAnimator?.cancel()
        unlocked = false
        isDragging = false
        thumbOffsetPx = 0f
        invalidate()
    }

    override fun onDetachedFromWindow() {
        resetAnimator?.cancel()
        super.onDetachedFromWindow()
    }
}
