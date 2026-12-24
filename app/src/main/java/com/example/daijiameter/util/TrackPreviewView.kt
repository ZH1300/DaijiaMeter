package com.example.daijiameter.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.example.daijiameter.tracking.TrackingManager.TrackPoint
import com.google.android.material.color.MaterialColors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min

class TrackPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var points: List<TrackPoint> = emptyList()
    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(3.5f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val startFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val endFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val markerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(13f)
    }

    private val path = Path()
    private val bgRect = RectF()
    private val clipPath = Path()

    fun setTrack(track: List<TrackPoint>) {
        points = track
        contentDescription = "行程轨迹预览，共 ${track.size} 个点"
        invalidate()
    }

    private fun resolveColors() {
        bgPaint.color = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorSurfaceVariant,
            0xFFF4E8E0.toInt()
        )
        gridPaint.color = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOutlineVariant,
            0xFFE2D3C9.toInt()
        )
        val primary = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorPrimary,
            0xFFC25100.toInt()
        )
        linePaint.color = primary
        endFillPaint.color = primary
        startFillPaint.color = Color.parseColor("#1E8E3E")
        textPaint.color = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOnSurfaceVariant,
            0xFF5E534C.toInt()
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        resolveColors()

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val radius = dp(16f)
        bgRect.set(0f, 0f, w, h)
        canvas.drawRoundRect(bgRect, radius, radius, bgPaint)

        clipPath.reset()
        clipPath.addRoundRect(bgRect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        val gridStep = dp(28f)
        var gx = gridStep
        while (gx < w) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint)
            gx += gridStep
        }
        var gy = gridStep
        while (gy < h) {
            canvas.drawLine(0f, gy, w, gy, gridPaint)
            gy += gridStep
        }

        if (points.isEmpty()) {
            textPaint.textSize = dp(13f)
            val baseline = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText("暂无轨迹数据", w / 2f, baseline, textPaint)
            canvas.restore()
            return
        }

        val pad = dp(18f)
        val availW = (w - pad * 2f).coerceAtLeast(1f)
        val availH = (h - pad * 2f).coerceAtLeast(1f)

        val minLat = points.minOf { it.lat }
        val maxLat = points.maxOf { it.lat }
        val minLng = points.minOf { it.lng }
        val maxLng = points.maxOf { it.lng }

        val midLat = (minLat + maxLat) / 2.0
        val midLng = (minLng + maxLng) / 2.0

        val latScale = 111_320.0
        val lngScale = 111_320.0 * cos(Math.toRadians(midLat)).coerceAtLeast(0.1)

        val spanX = ((maxLng - minLng) * lngScale).coerceAtLeast(1.0)
        val spanY = ((maxLat - minLat) * latScale).coerceAtLeast(1.0)

        val scale = min(availW / spanX, availH / spanY)
        val cx = w / 2f
        val cy = h / 2f

        fun px(p: TrackPoint): Float =
            cx + ((p.lng - midLng) * lngScale * scale).toFloat()

        fun py(p: TrackPoint): Float =
            cy - ((p.lat - midLat) * latScale * scale).toFloat()

        if (points.size >= 2) {
            path.reset()
            val first = points.first()
            path.moveTo(px(first), py(first))
            for (i in 1 until points.size) {
                val p = points[i]
                if (p.segmentStart) {
                    path.moveTo(px(p), py(p))
                } else {
                    path.lineTo(px(p), py(p))
                }
            }
            canvas.drawPath(path, linePaint)
        }

        val sp = points.first()
        val sx = px(sp)
        val sy = py(sp)
        val ep = points.last()
        val ex = px(ep)
        val ey = py(ep)
        val same = abs(sx - ex) < 1f && abs(sy - ey) < 1f

        canvas.drawCircle(sx, sy, dp(8f), markerRingPaint)
        canvas.drawCircle(sx, sy, dp(5f), startFillPaint)

        canvas.drawCircle(ex, ey, if (same) dp(4.5f) else dp(8f), markerRingPaint)
        canvas.drawCircle(ex, ey, if (same) dp(2.5f) else dp(5f), endFillPaint)

        if (points.size == 1) {
            canvas.drawCircle(sx, sy, dp(11f), linePaint)
        }

        textPaint.textSize = dp(10.5f)
        textPaint.textAlign = Paint.Align.LEFT
        val legendY = dp(16f)
        canvas.drawCircle(dp(16f), legendY - dp(3f), dp(3.5f), startFillPaint)
        canvas.drawText("起点", dp(24f), legendY, textPaint)
        canvas.drawCircle(dp(64f), legendY - dp(3f), dp(3.5f), endFillPaint)
        canvas.drawText("终点", dp(72f), legendY, textPaint)
        textPaint.textAlign = Paint.Align.CENTER

        canvas.restore()
    }
}