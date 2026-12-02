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

        var sumX = 0L
        var sumY = 0L
        var count = 0

        val step = 2
        for (y in top until bottom step step) {
            for (x in left until right step step) {
                val pixel = bitmap.getPixel(x, y)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)

                if (r > 200 && g > 200 && b > 200) {
                    sumX += x
                    sumY += y
                    count++
                }
            }
        }

        if (count in 2..1500) {
            return PointF(sumX.toFloat() / count, sumY.toFloat() / count)
        }
        return null
    }
}
