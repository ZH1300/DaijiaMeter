package com.example.daijiameter.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.example.daijiameter.tracking.TrackingManager.TrackPoint
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

object BillRenderer {

    fun render(
        context: Context,
        title: String,
        lines: List<String>,
        total: Double,
        track: List<TrackPoint>
    ): File {
        val width = 1080

        val marginOuter = 48f
        val marginInner = 88f
        val maxTextWidth = width - marginInner * 2f

        val lineHeight = 46f
        val headerTop = 48f
        val headerBottom = 240f
        val detailTop = 276f
        val detailHeaderHeight = 96f
        val detailHeight = detailHeaderHeight + lines.size * lineHeight + 40f
        val detailBottom = detailTop + detailHeight
        val totalTop = detailBottom + 36f
        val totalHeight = 176f
        val trackTop = totalTop + totalHeight + 36f
        val minTrackHeight = 380f
        val neededHeight = trackTop + minTrackHeight + 48f
        val height = max(1680f, neededHeight).toInt()
        val trackBottom = height - 48f

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgColor = Color.parseColor("#FFF9F5")
        val cardBgColor = Color.WHITE
        val strokeColor = Color.parseColor("#E2D3C9")
        val primaryText = Color.parseColor("#221A15")
        val secondaryText = Color.parseColor("#5E534C")
        val primary = Color.parseColor("#C25100")
        val primaryContainer = Color.parseColor("#FFDCC4")
        val onPrimaryContainer = Color.parseColor("#301400")
        val startGreen = Color.parseColor("#1E8E3E")

        canvas.drawColor(bgColor)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBgColor
            style = Paint.Style.FILL
        }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokeColor
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }

        // 顶部卡片
        val headerRect = RectF(marginOuter, headerTop, width - marginOuter, headerBottom)
        canvas.drawRoundRect(headerRect, 36f, 36f, cardBg)
        canvas.drawRoundRect(headerRect, 36f, 36f, cardStroke)

        paint.color = primary
        paint.textSize = 52f
        paint.isFakeBoldText = true
        canvas.drawText(title, marginInner, 128f, paint)

        paint.color = secondaryText
        paint.textSize = 28f
        paint.isFakeBoldText = false
        canvas.drawText("代驾私单计价凭证 · 本地离线生成", marginInner, 186f, paint)

        // 明细卡片
        val detailRect = RectF(marginOuter, detailTop, width - marginOuter, detailBottom)
        canvas.drawRoundRect(detailRect, 36f, 36f, cardBg)
        canvas.drawRoundRect(detailRect, 36f, 36f, cardStroke)

        paint.color = primaryText
        paint.textSize = 32f
        paint.isFakeBoldText = true
        canvas.drawText("费用明细", marginInner, detailTop + 62f, paint)

        paint.isFakeBoldText = false
        paint.textSize = 29f
        paint.color = secondaryText
        var y = detailTop + 124f
        for (line in lines) {
            val fitted = fitLine(line, paint, maxTextWidth)
            canvas.drawText(fitted, marginInner, y, paint)
            y += lineHeight
        }

        // 合计卡片
        val totalRect = RectF(marginOuter, totalTop, width - marginOuter, totalTop + totalHeight)
        val totalBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryContainer
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(totalRect, 36f, 36f, totalBg)

        paint.color = onPrimaryContainer
        paint.textSize = 28f
        paint.isFakeBoldText = false
        canvas.drawText("应收合计", marginInner, totalTop + 62f, paint)

        paint.textSize = 72f
        paint.isFakeBoldText = true
        canvas.drawText(
            String.format(Locale.US, "¥ %.2f", total),
            marginInner,
            totalTop + 146f,
            paint
        )

        // 轨迹卡片
        val trackRect = RectF(marginOuter, trackTop, width - marginOuter, trackBottom)
        canvas.drawRoundRect(trackRect, 36f, 36f, cardBg)
        canvas.drawRoundRect(trackRect, 36f, 36f, cardStroke)

        paint.color = primaryText
        paint.textSize = 32f
        paint.isFakeBoldText = true
        canvas.drawText("GPS 行驶轨迹", marginInner, trackTop + 62f, paint)

        val mapLeft = marginInner
        val mapRight = width - marginInner
        val mapTop = trackTop + 104f
        val mapBottom = trackBottom - 64f

        if (track.isNotEmpty() && mapBottom > mapTop + 40f) {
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

            if (track.size >= 2) {
                val path = Path()
                val first = track.first()
                path.moveTo(px(first.lng), py(first.lat))
                for (i in 1 until track.size) {
                    val p = track[i]
                    if (p.segmentStart) {
                        path.moveTo(px(p.lng), py(p.lat))
                    } else {
                        path.lineTo(px(p.lng), py(p.lat))
                    }
                }

                val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = primary
                    strokeWidth = 10f
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                canvas.drawPath(path, linePaint)
            }

            val sp = track.first()
            val ep = track.last()
            val sx = px(sp.lng)
            val sy = py(sp.lat)
            val ex = px(ep.lng)
            val ey = py(ep.lat)
            val same = abs(sx - ex) < 1f && abs(sy - ey) < 1f

            val startPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = startGreen
                style = Paint.Style.FILL
            }
            val endPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = primary
                style = Paint.Style.FILL
            }
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = cardBgColor
                style = Paint.Style.FILL
            }

            canvas.drawCircle(sx, sy, 16f, ringPaint)
            canvas.drawCircle(sx, sy, 11f, startPaint)

            canvas.drawCircle(ex, ey, if (same) 9f else 16f, ringPaint)
            canvas.drawCircle(ex, ey, if (same) 5f else 11f, endPaint)
        } else {
            paint.color = secondaryText
            paint.textSize = 28f
            paint.isFakeBoldText = false
            canvas.drawText("无有效轨迹", marginInner, mapTop + 60f, paint)
        }

        val file = File(context.cacheDir, "bill_${System.currentTimeMillis()}.png")
        try {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            bitmap.recycle()
        }
        return file
    }

    private fun fitLine(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }
}