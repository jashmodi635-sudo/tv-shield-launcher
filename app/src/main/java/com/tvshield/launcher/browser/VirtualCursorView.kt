package com.tvshield.launcher.browser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

class VirtualCursorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var cursorX: Float = 0f
        private set
    var cursorY: Float = 0f
        private set
    var cursorVisible: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    private var initialized = false
    private var rippleRadius = 0f
    private var rippleAlpha = 0

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 3f
        strokeJoin = Paint.Join.ROUND
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    private val arrowPath = Path()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!initialized && w > 0 && h > 0) {
            cursorX = w / 2f
            cursorY = h / 2f
            initialized = true
        } else {
            clamp()
        }
    }

    fun moveBy(dx: Float, dy: Float): EdgeScrollZone {
        cursorX += dx
        cursorY += dy
        clamp()
        invalidate()
        return getEdgeScrollZone()
    }

    fun getEdgeScrollZone(): EdgeScrollZone {
        if (height <= 0) return EdgeScrollZone.NONE
        val topThreshold = height * 0.10f
        val bottomThreshold = height * 0.90f
        return when {
            cursorY <= topThreshold -> EdgeScrollZone.TOP
            cursorY >= bottomThreshold -> EdgeScrollZone.BOTTOM
            else -> EdgeScrollZone.NONE
        }
    }

    fun triggerClickRipple() {
        rippleRadius = 6f
        rippleAlpha = 220
        post(rippleStep)
    }

    private val rippleStep = object : Runnable {
        override fun run() {
            if (rippleAlpha <= 0) return
            rippleRadius += 4.5f
            rippleAlpha = (rippleAlpha - 24).coerceAtLeast(0)
            invalidate()
            if (rippleAlpha > 0) {
                postDelayed(this, 16L)
            }
        }
    }

    private fun clamp() {
        val maxX = (width - 8).coerceAtLeast(0).toFloat()
        val maxY = (height - 8).coerceAtLeast(0).toFloat()
        cursorX = cursorX.coerceIn(0f, maxX)
        cursorY = cursorY.coerceIn(0f, maxY)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!cursorVisible) return

        if (rippleAlpha > 0) {
            ripplePaint.alpha = rippleAlpha
            canvas.drawCircle(cursorX, cursorY, rippleRadius, ripplePaint)
        }

        // Shadow offset
        canvas.save()
        canvas.translate(cursorX + 2f, cursorY + 3f)
        buildArrowPath()
        canvas.drawPath(arrowPath, shadowPaint)
        canvas.restore()

        // Main pointer arrow
        canvas.save()
        canvas.translate(cursorX, cursorY)
        buildArrowPath()
        canvas.drawPath(arrowPath, fillPaint)
        canvas.drawPath(arrowPath, strokePaint)
        canvas.restore()
    }

    private fun buildArrowPath() {
        arrowPath.reset()
        arrowPath.moveTo(0f, 0f)
        arrowPath.lineTo(0f, 34f)
        arrowPath.lineTo(9f, 25f)
        arrowPath.lineTo(15f, 37f)
        arrowPath.lineTo(20f, 34f)
        arrowPath.lineTo(14f, 22f)
        arrowPath.lineTo(25f, 22f)
        arrowPath.close()
    }

    enum class EdgeScrollZone { NONE, TOP, BOTTOM }
}
