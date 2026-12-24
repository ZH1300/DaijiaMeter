package com.example.daijiameter.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.daijiameter.tracking.TrackingManager.TrackPoint
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object BillRenderer {

    fun render(
        context: Context,
        title: String,
        lines: List<String>,
        total: Double,
        track: List<TrackPoint>
    ): File {
        val bitmap = Bitmap.createBitmap(1080, 1600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.BLACK

        paint.textSize = 56f
        paint.isFakeBoldText = true
        canvas.drawText(title, 60f, 90f, paint)

        paint.textSize = 34f
        paint.isFakeBoldText = false
        var y = 160f
        for (line in lines) {
            canvas.drawText(line, 60f, y, paint)
            y += 46f
        }

        paint.textSize = 48f
        paint.isFakeBoldText = true
        canvas.drawText(
            String.format(Locale.US, "合计：%.2f 元", total),
            60f,
            y + 40f,
            paint
        )

        val top = (y + 120f).coerceAtMost(1100f)
        val bottom = 1540f
        val left = 60f
        val right = 1020f

        if (track.size >= 2) {
            val minLat = track.minOf { it.lat }
            val maxLat = track.maxOf { it.lat }
            val minLng = track.minOf { it.lng }
            val maxLng = track.maxOf { it.lng }
            val spanLat = (maxLat - minLat).coerceAtLeast(1e-6)
            val spanLng = (maxLng - minLng).coerceAtLeast(1e-6)

            fun px(lng: Double): Float =
                left + ((lng - minLng) / spanLng * (right - left)).toFloat()

            fun py(lat: Double): Float =
                bottom - ((lat - minLat) / spanLat * (bottom - top)).toFloat()

            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(255, 87, 34)
                strokeWidth = 6f
                style = Paint.Style.STROKE
            }

            var prev = track[0]
            for (i in 1 until track.size) {
                val p = track[i]
                canvas.drawLine(px(prev.lng), py(prev.lat), px(p.lng), py(p.lat), linePaint)
                prev = p
            }
        } else {
            paint.textSize = 30f
            paint.isFakeBoldText = false
            canvas.drawText("无有效轨迹", 60f, top + 60f, paint)
        }

        val file = File(context.cacheDir, "bill_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file
    }
}