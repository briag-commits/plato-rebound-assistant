package com.example.platobound

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF

class FrameAnalyzer {

    fun detectBallPosition(bitmap: Bitmap, fieldRect: RectF): PointF? {
        val left = fieldRect.left.toInt().coerceIn(0, bitmap.width - 1)
        val right = fieldRect.right.toInt().coerceIn(left + 1, bitmap.width)
        val top = fieldRect.top.toInt().coerceIn(0, bitmap.height - 1)
        val bottom = fieldRect.bottom.toInt().coerceIn(top + 1, bitmap.height)

        val cellSize = 14
        var bestScore = 0
        var bestX = -1f
        var bestY = -1f

        var cy = top
        while (cy < bottom) {
            val cellBottom = (cy + cellSize).coerceAtMost(bottom)
            var cx = left
            while (cx < right) {
                val cellRight = (cx + cellSize).coerceAtMost(right)

                var whiteCount = 0
                var darkCount = 0
                var sumX = 0L
                var sumY = 0L

                var y = cy
                while (y < cellBottom) {
                    var x = cx
                    while (x < cellRight) {
                        val pixel = bitmap.getPixel(x, y)
                        val r = Color.red(pixel)
                        val g = Color.green(pixel)
                        val b = Color.blue(pixel)

                        if (r > 195 && g > 195 && b > 195) {
                            whiteCount++
                            sumX += x
                            sumY += y
                        } else if (r < 70 && g < 70 && b < 70) {
                            darkCount++
                        }
                        x += 2
                    }
                    y += 2
                }

                // Ballon = petit disque compact mêlant blanc et noir
                val score = when {
                    whiteCount in 2..40 && darkCount >= 1 -> whiteCount * 3 + darkCount * 4
                    whiteCount in 3..22 -> whiteCount * 2
                    else -> 0
                }

                if (score > bestScore && whiteCount > 0) {
                    bestScore = score
                    bestX = sumX.toFloat() / whiteCount
                    bestY = sumY.toFloat() / whiteCount
                }

                cx += cellSize
            }
            cy += cellSize
        }

        return if (bestScore > 0 && bestX >= 0f && bestY >= 0f) {
            PointF(bestX, bestY)
        } else {
            null
        }
    }
}
