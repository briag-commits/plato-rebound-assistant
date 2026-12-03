
package com.example.platobound

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Segment visuel pouvant correspondre à une flèche de visée.
 * Les extrémités ne sont pas encore orientées : le service devra
 * déterminer laquelle est la base et laquelle est la pointe.
 */
data class AimCandidate(
    val first: PointF,
    val second: PointF,
    val confidence: Float,
    val length: Float
)

class FrameAnalyzer {

    /**
     * Détection provisoire du ballon.
     * Cette méthode conserve le principe de l'ancienne version,
     * mais privilégie les petits groupes de pixels blancs et noirs.
     */
    fun detectBallPosition(bitmap: Bitmap, fieldRect: RectF): PointF? {
        if (bitmap.width < 2 || bitmap.height < 2) return null

        val left = fieldRect.left.toInt().coerceIn(0, bitmap.width - 1)
        val right = fieldRect.right.toInt().coerceIn(left + 1, bitmap.width)
        val top = fieldRect.top.toInt().coerceIn(0, bitmap.height - 1)
        val bottom = fieldRect.bottom.toInt().coerceIn(top + 1, bitmap.height)

        val cellSize = 12
        var bestScore = 0f
        var bestPoint: PointF? = null

        var cy = top
        while (cy < bottom) {
            var cx = left
            while (cx < right) {
                val endX = min(cx + cellSize, right)
                val endY = min(cy + cellSize, bottom)

                var white = 0
                var dark = 0
                var sumX = 0L
                var sumY = 0L

                var y = cy
                while (y < endY) {
                    var x = cx
                    while (x < endX) {
                        val color = bitmap.getPixel(x, y)
                        val r = Color.red(color)
                        val g = Color.green(color)
                        val b = Color.blue(color)

                        if (r > 205 && g > 205 && b > 205) {
                            white++
                            sumX += x
                            sumY += y
                        } else if (r < 65 && g < 65 && b < 65) {
                            dark++
                        }
                        x += 2
                    }
                    y += 2
                }

                val score = when {
                    white in 2..35 && dark >= 1 ->
                        white * 2.5f + dark * 2f
                    white in 3..18 ->
                        white.toFloat()
                    else -> 0f
                }

                if (score > bestScore && white > 0) {
                    bestScore = score
                    bestPoint = PointF(
                        sumX.toFloat() / white,
                        sumY.toFloat() / white
                    )
                }

                cx += cellSize
            }
            cy += cellSize
        }

        return bestPoint
    }

    /**
     * Recherche des segments lumineux ou colorés pouvant représenter
     * la flèche affichée pendant le glisser-déposer.
     *
     * La détection ne dépend pas d'une couleur unique :
     * - blanc / gris très clair ;
     * - couleurs suffisamment lumineuses et saturées.
     *
     * Les segments trop courts, trop compacts ou trop larges sont rejetés.
     */
    fun detectAimCandidate(
        bitmap: Bitmap,
        fieldRect: RectF
    ): AimCandidate? {
        if (bitmap.width < 2 || bitmap.height < 2) return null

        val left = fieldRect.left.toInt().coerceIn(0, bitmap.width - 1)
        val right = fieldRect.right.toInt().coerceIn(left + 1, bitmap.width)
        val top = fieldRect.top.toInt().coerceIn(0, bitmap.height - 1)
        val bottom = fieldRect.bottom.toInt().coerceIn(top + 1, bitmap.height)

        val width = right - left
        val height = bottom - top
        val step = 2

        val gridWidth = (width + step - 1) / step
        val gridHeight = (height + step - 1) / step
        val visited = BooleanArray(gridWidth * gridHeight)
        val candidates = BooleanArray(gridWidth * gridHeight)

        // Première passe : repérage des pixels susceptibles d'appartenir
        // à une flèche claire ou colorée.
        for (gy in 0 until gridHeight) {
            for (gx in 0 until gridWidth) {
                val x = left + gx * step
                val y = top + gy * step
                val color = bitmap.getPixel(x, y)

                candidates[gy * gridWidth + gx] =
                    isAimPixel(color)
            }
        }

        var best: AimCandidate? = null
        val queue = ArrayDeque<Int>()

        // Deuxième passe : regroupement des pixels voisins.
        for (index in candidates.indices) {
            if (!candidates[index] || visited[index]) continue

            queue.clear()
            queue.add(index)
            visited[index] = true

            val points = ArrayList<PointF>()

            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                val gx = current % gridWidth
                val gy = current / gridWidth

                points.add(
                    PointF(
                        (left + gx * step).toFloat(),
                        (top + gy * step).toFloat()
                    )
                )

                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue

                        val nx = gx + dx
                        val ny = gy + dy

                        if (nx !in 0 until gridWidth ||
                            ny !in 0 until gridHeight
                        ) continue

                        val neighbor = ny * gridWidth + nx

                        if (candidates[neighbor] && !visited[neighbor]) {
                            visited[neighbor] = true
                            queue.add(neighbor)
                        }
                    }
                }
            }

            if (points.size !in 8..900) continue

            val candidate = evaluateComponent(points) ?: continue

            if (best == null || candidate.confidence > best.confidence) {
                best = candidate
            }
        }

        return best
    }

    private fun isAimPixel(color: Int): Boolean {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)

        val maxChannel = max(r, max(g, b))
        val minChannel = min(r, min(g, b))
        val brightness = (r + g + b) / 3f
        val saturation = if (maxChannel == 0) {
            0f
        } else {
            (maxChannel - minChannel).toFloat() / maxChannel
        }

        val nearWhite =
            brightness > 205f &&
            minChannel > 175

        val brightColor =
            brightness > 135f &&
            saturation > 0.35f

        return nearWhite || brightColor
    }

    /**
     * Analyse l'allongement du groupe de pixels avec une analyse
     * géométrique simple (axes principaux).
     */
    private fun evaluateComponent(points: List<PointF>): AimCandidate? {
        if (points.size < 8) return null

        var meanX = 0f
        var meanY = 0f

        for (point in points) {
            meanX += point.x
            meanY += point.y
        }

        meanX /= points.size
        meanY /= points.size

        var xx = 0f
        var yy = 0f
        var xy = 0f

        for (point in points) {
            val dx = point.x - meanX
            val dy = point.y - meanY

            xx += dx * dx
            yy += dy * dy
            xy += dx * dy
        }

        xx /= points.size
        yy /= points.size
        xy /= points.size

        val trace = xx + yy
        val determinant = xx * yy - xy * xy
        val discriminant = max(
            0f,
            trace * trace - 4f * determinant
        )

        val major = (trace + sqrt(discriminant)) / 2f
        val minor = (trace - sqrt(discriminant)) / 2f

        if (major <= 0f) return null

        val elongation = major / max(minor, 0.5f)
        if (elongation < 3.0f) return null

        val angle = 0.5f * kotlin.math.atan2(
            2f * xy,
            xx - yy
        )

        val axisX = kotlin.math.cos(angle)
        val axisY = kotlin.math.sin(angle)

        var minProjection = Float.POSITIVE_INFINITY
        var maxProjection = Float.NEGATIVE_INFINITY

        for (point in points) {
            val projection =
                (point.x - meanX) * axisX +
                (point.y - meanY) * axisY

            minProjection = min(minProjection, projection)
            maxProjection = max(maxProjection, projection)
        }

        val length = maxProjection - minProjection
        if (length < 20f) return null

        val first = PointF(
            meanX + minProjection * axisX,
            meanY + minProjection * axisY
        )

        val second = PointF(
            meanX + maxProjection * axisX,
            meanY + maxProjection * axisY
        )

        val confidence =
            elongation * 0.7f +
            min(length / 40f, 5f) +
            min(points.size / 30f, 3f)

        return AimCandidate(
            first = first,
            second = second,
            confidence = confidence,
            length = length
        )
    }
}
