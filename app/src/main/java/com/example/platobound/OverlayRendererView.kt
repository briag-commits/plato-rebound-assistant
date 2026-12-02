package com.example.platobound

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.view.View

class OverlayRendererView(context: Context) : View(context) {

    var fieldRect: RectF = RectF(100f, 300f, 980f, 1800f)
    var ballPosition: PointF? = null
    var aimAngleDeg: Float = -90f
    var maxBounces: Int = 3
    var showTrajectories: Boolean = true

    private val fieldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(140, 0, 229, 255)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    private val ballRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(240, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val segmentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 0, 255, 163)
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    private val goalSegmentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(250, 255, 214, 0)
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }

    private val impactPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(245, 255, 82, 82)
        style = Paint.Style.FILL
    }

    fun updateField(rect: RectF) {
        fieldRect = rect
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!showTrajectories) return

        canvas.drawRect(fieldRect, fieldPaint)

        val origin = ballPosition ?: return
        canvas.drawCircle(origin.x, origin.y, 24f, ballRingPaint)

        val localEngine = ReboundEngine(fieldRect)
        val segments = localEngine.computeTrajectories(origin, aimAngleDeg, maxBounces)

        for (seg in segments) {
            val paint = if (seg.isGoalHit) goalSegmentPaint else segmentPaint
            canvas.drawLine(seg.start.x, seg.start.y, seg.end.x, seg.end.y, paint)
            canvas.drawCircle(seg.end.x, seg.end.y, 10f, impactPaint)
        }
    }
}
