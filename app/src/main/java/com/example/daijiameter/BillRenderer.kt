package com.example.daijiameter.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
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
        val width = 1080
        val height = 1680
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#FFF8F5"))

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D8C8BE")
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }

        // 顶部卡片
        val headerRect = RectF(48f, 48f, width - 48f, 240f)
        canvas.drawRoundRect(headerRect, 36f, 36f, cardBg)
        canvas.drawRoundRect(headerRect, 36f, 36f, cardStroke)

        paint.color = Color.parseColor("#FF6D00")
        paint.textSize = 54f
        paint.isFakeBoldText = true
        canvas.drawText(title, 88f, 128f, paint)

        paint.color = Color.parseColor("#574F49")
        paint.textSize = 30f
        paint.isFakeBoldText = false
        canvas.drawText("代驾私单计价凭证 · 本地离线生成", 88f, 186f, paint)

        // 明细卡片
        val detailTop = 276f
        val lineHeight = 50f
        val detailBottom = detailTop + 96f + lines.size * lineHeight + 40f
        val detailRect = RectF(48f, detailTop, width - 48f, detailBottom)
        canvas.drawRoundRect(detailRect, 36f, 36f, cardBg)
        canvas.drawRoundRect(detailRect, 36f, 36f, cardStroke)

        paint.color = Color.parseColor("#1F1B18")
        paint.textSize = 34f
        paint.isFakeBoldText = true
        canvas.drawText("费用明细", 88f, detailTop + 64f, paint)

        paint.isFakeBoldText = false
        paint.textSize = 32f
        paint.color = Color.parseColor("#574F49")
        var y = detailTop + 124f
        for (line in lines) {
            canvas.drawText(line, 88f, y, paint)
            y += lineHeight
        }

        // 合计胶囊卡片
        val totalTop = detailBottom + 36f
        val totalRect = RectF(48f, totalTop, width - 48f, totalTop + 180f)
        val totalBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFDCC2")
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(totalRect, 36f, 36f, totalBg)

        paint.color = Color.parseColor("#2D1600")
        paint.textSize = 30f
        paint.isFakeBoldText = false
        canvas.drawText("应收合计", 88f, totalTop + 62f, paint)

        paint.textSize = 76f
        paint.isFakeBoldText = true
        canvas.drawText(
            String.format(Locale.US, "¥ %.2f", total),
            88f,
            totalTop + 146f,
            paint
        )

        // 轨迹卡片
        val trackTop = totalTop + 216f
        val trackBottom = height - 48f
        val trackRect = RectF(48f, trackTop, width - 48f, trackBottom)
        canvas.drawRoundRect(trackRect, 36f, 36f, cardBg)
        canvas.drawRoundRect(trackRect, 36f, 36f, cardStroke)

        paint.color = Color.parseColor("#1F1B18")
        paint.textSize = 34f
        paint.isFakeBoldText = true
        canvas.drawText("GPS 行驶轨迹", 88f, trackTop + 64f, paint)

        val mapLeft = 88f
        val mapRight = width - 88f
        val mapTop = trackTop + 104f
        val mapBottom = trackBottom - 64f

        if (track.size >= 2 && mapBottom > mapTop + 40f) {
            val minLat = track.minOf { it.lat }
            val maxLat = track.maxOf { it.lat }
            val minLng = track.minOf { it.lng }
            val maxLng = track.maxOf { it.lng }
            val spanLat = (maxLat - minLat).coerceAtLeast(1e-6)
            val spanLng = (maxLng - minLng).coerceAtLeast(1e-6)

            fun px(lng: Double): Float =
                mapLeft + ((lng - minLng) / spanLng * (mapRight - mapLeft)).toFloat()

            fun py(lat: Double): Float =
                mapBottom - ((lat - minLat) / spanLat * (mapBottom - mapTop)).toFloat()

            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FF6D00")
                strokeWidth = 10f
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            var prev = track[0]
            for (i in 1 until track.size) {
                val p = track[i]
                canvas.drawLine(px(prev.lng), py(prev.lat), px(p.lng), py(p.lat), linePaint)
                prev = p
            }

            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FF6D00")
                style = Paint.Style.FILL
            }
            canvas.drawCircle(px(track.first().lng), py(track.first().lat), 14f, dotPaint)
            canvas.drawCircle(px(track.last().lng), py(track.last().lat), 14f, dotPaint)
        } else {
            paint.color = Color.parseColor("#8A7F78")
            paint.textSize = 30f
            paint.isFakeBoldText = false
            canvas.drawText("无有效轨迹", 88f, mapTop + 60f, paint)
        }

        val file = File(context.cacheDir, "bill_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file
    }
}