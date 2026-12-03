
package com.example.platobound

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class OverlayRendererView(context: Context) : View(context) {

    var fieldRect: RectF = RectF(100f, 300f, 980f, 1800f)
    var ballPosition: PointF? = null
    var aimCandidate: AimCandidate? = null

    var aimAngleDeg: Float = -90f
    var maxBounces: Int = 3
    var showTrajectories: Boolean = true

    private val fieldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(180, 0, 229, 255)
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    private val ballRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val segmentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(240, 0, 255, 163)
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    private val goalSegmentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }

    private val impactPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.RED
        style = Paint.Style.FILL
    }

    private val aimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.MAGENTA
        style = Paint.Style.STROKE
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
    }

    private val aimPointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.MAGENTA
        style = Paint.Style.FILL
    }

    private val aimTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 30f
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

        // Affichage de la flèche candidate détectée dans la capture.
        aimCandidate?.let { candidate ->
            canvas.drawLine(
                candidate.first.x,
                candidate.first.y,
                candidate.second.x,
                candidate.second.y,
                aimPaint
            )

            canvas.drawCircle(
                candidate.first.x,
                candidate.first.y,
                11f,
                aimPointPaint
            )

            canvas.drawCircle(
                candidate.second.x,
                candidate.second.y,
                11f,
                aimPointPaint
            )

            val middleX = (candidate.first.x + candidate.second.x) / 2f
            val middleY = (candidate.first.y + candidate.second.y) / 2f

            canvas.drawText(
                "VISÉE ?",
                middleX + 12f,
                middleY - 12f,
                aimTextPaint
            )
        }

        val origin = ballPosition ?: return

        canvas.drawCircle(
            origin.x,
            origin.y,
            26f,
            ballRingPaint
        )

        val engine = ReboundEngine(fieldRect)
        val segments = engine.computeTrajectories(
            origin,
            aimAngleDeg,
            maxBounces
        )

        for (segment in segments) {
            val paint =
                if (segment.isGoalHit) goalSegmentPaint else segmentPaint

            canvas.drawLine(
                segment.start.x,
                segment.start.y,
                segment.end.x,
                segment.end.y,
                paint
            )

            canvas.drawCircle(
                segment.end.x,
                segment.end.y,
                10f,
                impactPaint
            )
        }
    }
}
