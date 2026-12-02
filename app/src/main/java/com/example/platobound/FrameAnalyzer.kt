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

        val cellSize = 16
        var bestCellScore = 0
        var bestCellCenterX = -1f
        var bestCellCenterY = -1f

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
                        } else if (r < 65 && g < 65 && b < 65) {
                            darkCount++
                        }
                        x += 2
                    }
                    y += 2
                }

                // Le ballon combine du blanc et du noir sur une petite surface compacte
                val score = if (whiteCount >= 3 && darkCount >= 1 && whiteCount <= 45) {
                    whiteCount * 2 + darkCount * 3
                } else if (whiteCount in 4..28) {
                    whiteCount
                } else {
                    0
                }

                if (score > bestCellScore && whiteCount > 0) {
                    bestCellScore = score
                    bestCellCenterX = sumX.toFloat() / whiteCount
                    bestCellCenterY = sumY.toFloat() / whiteCount
                }

                cx += cellSize
            }
            cy += cellSize
        }

        return if (bestCellScore > 0 && bestCellCenterX >= 0f && bestCellCenterY >= 0f) {
            PointF(bestCellCenterX, bestCellCenterY)
        } else {
            null
        }
    }
}
