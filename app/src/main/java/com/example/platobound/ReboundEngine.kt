package com.example.platobound

import android.graphics.PointF
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class BounceSegment(
    val start: PointF,
    val end: PointF,
    val isGoalHit: Boolean = false
)

class ReboundEngine(
    private val fieldRect: RectF,
    private val ballRadius: Float = 14f,
    private val goalHalfHeight: Float = 55f
) {
    /**
     * Calcule la trajectoire multi-rebonds à partir de `origin` selon `angleDeg`.
     */
    fun computeTrajectories(
        origin: PointF,
        angleDeg: Float,
        maxBounces: Int = 3
    ): List<BounceSegment> {
        val segments = mutableListOf<BounceSegment>()

        val minX = fieldRect.left + ballRadius
        val maxX = fieldRect.right - ballRadius
        val minY = fieldRect.top + ballRadius
        val maxY = fieldRect.bottom - ballRadius
        if (minX >= maxX || minY >= maxY) return segments

        var current = PointF(
            origin.x.coerceIn(minX, maxX),
            origin.y.coerceIn(minY, maxY)
        )

        val rad = Math.toRadians(angleDeg.toDouble())
        var dx = cos(rad).toFloat()
        var dy = sin(rad).toFloat()

        var bounces = 0
        val centerY = fieldRect.centerY()

        while (bounces <= maxBounces) {
            var bestT = Float.POSITIVE_INFINITY
            var hitNormalX = 0f
            var hitNormalY = 0f
            var hitGoal = false

            // Paroi gauche
            if (dx < -1e-5f) {
                val t = (minX - current.x) / dx
                if (t > 1e-3f && t < bestT) {
                    val hitY = current.y + t * dy
                    bestT = t
                    hitNormalX = 1f
                    hitNormalY = 0f
                    hitGoal = abs(hitY - centerY) <= goalHalfHeight
                }
            }

            // Paroi droite
            if (dx > 1e-5f) {
                val t = (maxX - current.x) / dx
                if (t > 1e-3f && t < bestT) {
                    val hitY = current.y + t * dy
                    bestT = t
                    hitNormalX = -1f
                    hitNormalY = 0f
                    hitGoal = abs(hitY - centerY) <= goalHalfHeight
                }
            }

            // Paroi haute
            if (dy < -1e-5f) {
                val t = (minY - current.y) / dy
                if (t > 1e-3f && t < bestT) {
                    bestT = t
                    hitNormalX = 0f
                    hitNormalY = 1f
                    hitGoal = false
                }
            }

            // Paroi basse
            if (dy > 1e-5f) {
                val t = (maxY - current.y) / dy
                if (t > 1e-3f && t < bestT) {
                    bestT = t
                    hitNormalX = 0f
                    hitNormalY = -1f
                    hitGoal = false
                }
            }

            if (!bestT.isFinite()) break

            val nextPoint = PointF(
                current.x + bestT * dx,
                current.y + bestT * dy
            )

            segments.add(BounceSegment(current, nextPoint, hitGoal))

            if (hitGoal || bounces == maxBounces) break

            // Réflexion spéculaire : r = d - 2 * (d . n) * n
            val dot = dx * hitNormalX + dy * hitNormalY
            dx -= 2f * dot * hitNormalX
            dy -= 2f * dot * hitNormalY

            // Léger décalage pour éviter une double détection immédiate sur la même paroi
            current = PointF(
                (nextPoint.x + hitNormalX * 0.5f).coerceIn(minX, maxX),
                (nextPoint.y + hitNormalY * 0.5f).coerceIn(minY, maxY)
            )
            bounces++
        }

        return segments
    }
}
