package com.example.daijiameter.util

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.example.daijiameter.tracking.TrackingManager.TrackPoint
import com.google.android.material.color.MaterialColors
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.min

class TrackMapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class GeoPoint(
        val lat: Double,
        val lng: Double,
        val segmentStart: Boolean
    )

    private var attached = false
    private var points: List<GeoPoint> = emptyList()
    private var zoomLevel: Float = 16f
    private var centerLat: Double = 0.0
    private var centerLng: Double = 0.0
    private var hasFit = false

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
    private val markerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        isAntiAlias = true
    }
    private val tileOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val legendBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(13f)
    }

    private val path = Path()
    private val bgRect = RectF()
    private val clipPath = Path()
    private val tileRect = RectF()
    private val legendRect = RectF()

    private val scaleListener = object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            zoomBy(detector.scaleFactor, detector.focusX, detector.focusY)
            return true
        }
    }

    private val scaleDetector = ScaleGestureDetector(context, scaleListener)

    private val gestureListener = object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onScroll(
            e1: MotionEvent?,
            e2: MotionEvent,
            distanceX: Float,
            distanceY: Float
        ): Boolean {
            if (scaleDetector.isInProgress) return false
            panBy(distanceX.toDouble(), distanceY.toDouble())
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            zoomBy(2f, e.x, e.y)
            return true
        }
    }

    private val gestureDetector = GestureDetector(context, gestureListener)

    fun setTrack(track: List<TrackPoint>) {
        points = track.map { p ->
            val gcj = wgs84ToGcj02(p.lat, p.lng)
            GeoPoint(gcj[0], gcj[1], p.segmentStart)
        }
        hasFit = false
        contentDescription = "行程轨迹地图，共 ${track.size} 个点，支持双指缩放和拖动"
        invalidate()
    }

    fun zoomIn() {
        if (width <= 0 || height <= 0) return
        zoomBy(1.5f, width / 2f, height / 2f)
    }

    fun zoomOut() {
        if (width <= 0 || height <= 0) return
        zoomBy(1f / 1.5f, width / 2f, height / 2f)
    }

    fun fitToTrack() {
        hasFit = false
        invalidate()
    }

    private fun zoomBy(factor: Float, focusX: Float, focusY: Float) {
        if (width <= 0 || height <= 0) return
        if (factor <= 0f) return

        val oldZoom = zoomLevel
        val delta = (Math.log(factor.toDouble()) / Math.log(2.0)).toFloat()
        val newZoom = (oldZoom + delta).coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (Math.abs(newZoom - oldZoom) < 0.0001f) return

        val oldWorld = worldSize(oldZoom)
        val focusWorldX = lngToWorldX(centerLng, oldWorld) + (focusX - width / 2f)
        val focusWorldY = latToWorldY(centerLat, oldWorld) + (focusY - height / 2f)

        val focusLng = worldXToLng(focusWorldX, oldWorld)
        val focusLat = worldYToLat(focusWorldY, oldWorld)

        val newWorld = worldSize(newZoom)
        val newFocusWorldX = lngToWorldX(focusLng, newWorld)
        val newFocusWorldY = latToWorldY(focusLat, newWorld)

        val newCenterWorldX = newFocusWorldX - (focusX - width / 2f)
        val newCenterWorldY = newFocusWorldY - (focusY - height / 2f)

        centerLng = worldXToLng(newCenterWorldX, newWorld)
        centerLat = worldYToLat(newCenterWorldY, newWorld).coerceIn(-85.0, 85.0)
        zoomLevel = newZoom
        invalidate()
    }

    private fun panBy(deltaCenterX: Double, deltaCenterY: Double) {
        if (width <= 0 || height <= 0) return
        val world = worldSize(zoomLevel)
        val cx = lngToWorldX(centerLng, world) + deltaCenterX
        val cy = latToWorldY(centerLat, world) + deltaCenterY
        centerLng = worldXToLng(cx, world)
        centerLat = worldYToLat(cy, world).coerceIn(-85.0, 85.0)
        invalidate()
    }

    private fun fitBounds(w: Float, h: Float) {
        if (points.isEmpty()) return

        val minLat = points.minOf { it.lat }
        val maxLat = points.maxOf { it.lat }
        val minLng = points.minOf { it.lng }
        val maxLng = points.maxOf { it.lng }

        val midLat = (minLat + maxLat) / 2.0
        val midLng = (minLng + maxLng) / 2.0

        val pad = dp(18f)
        val availW = (w - pad * 2f).coerceAtLeast(1f).toDouble()
        val availH = (h - pad * 2f).coerceAtLeast(1f).toDouble()

        val z: Float = if (minLat == maxLat && minLng == maxLng) {
            17f
        } else {
            var candidate = MAX_ZOOM
            while (candidate > MIN_ZOOM) {
                val world = worldSize(candidate)
                val x1 = lngToWorldX(minLng, world)
                val x2 = lngToWorldX(maxLng, world)
                val y1 = latToWorldY(maxLat, world)
                val y2 = latToWorldY(minLat, world)
                if (abs(x2 - x1) <= availW && abs(y2 - y1) <= availH) break
                candidate -= 0.25f
            }
            candidate.coerceIn(MIN_ZOOM, MAX_ZOOM)
        }

        zoomLevel = z
        centerLat = midLat
        centerLng = midLng
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        invalidate()
    }

    override fun onDetachedFromWindow() {
        attached = false
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        hasFit = false
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            parent?.requestDisallowInterceptTouchEvent(false)
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    private fun resolveColors() {
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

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
        borderPaint.color = MaterialColors.getColor(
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
        startFillPaint.color = Color.parseColor(if (dark) "#6DD58C" else "#1E8E3E")
        markerRingPaint.color = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorSurface,
            0xFFFFF9F5.toInt()
        )
        textPaint.color = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOnSurfaceVariant,
            0xFF5E534C.toInt()
        )
        tileOverlayPaint.color = if (dark) Color.argb(122, 18, 14, 11) else Color.TRANSPARENT
        legendBgPaint.color = withAlpha(markerRingPaint.color, if (dark) 0.82f else 0.88f)
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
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

        drawGridBackground(canvas, w, h)

        if (points.isEmpty()) {
            textPaint.textSize = dp(13f)
            textPaint.textAlign = Paint.Align.CENTER
            val baseline = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText("暂无轨迹数据", w / 2f, baseline, textPaint)
            canvas.restore()
            canvas.drawRoundRect(bgRect, radius, radius, borderPaint)
            return
        }

        if (!hasFit) {
            fitBounds(w, h)
            hasFit = true
        }

        val world = worldSize(zoomLevel)
        val centerWorldX = lngToWorldX(centerLng, world)
        val centerWorldY = latToWorldY(centerLat, world)
        val halfW = w.toDouble() / 2.0
        val halfH = h.toDouble() / 2.0

        // 瓦片绘制
        val z = Math.floor((zoomLevel + 0.5).toDouble()).toInt().coerceIn(3, 19)
        val tileScale = Math.pow(2.0, (zoomLevel - z).toDouble()).toFloat()
        val tileSize = 256f * tileScale

        val worldZ = 256.0 * Math.pow(2.0, z.toDouble())
        val centerWorldXz = lngToWorldX(centerLng, worldZ)
        val centerWorldYz = latToWorldY(centerLat, worldZ)

        val leftWorld = centerWorldXz + (0.0 - halfW) / tileScale
        val rightWorld = centerWorldXz + (w - halfW) / tileScale
        val topWorld = centerWorldYz + (0.0 - halfH) / tileScale
        val bottomWorld = centerWorldYz + (h - halfH) / tileScale

        val startTx = Math.floor(leftWorld / 256.0).toInt() - 1
        val endTx = Math.floor(rightWorld / 256.0).toInt() + 1
        val startTy = Math.floor(topWorld / 256.0).toInt() - 1
        val endTy = Math.floor(bottomWorld / 256.0).toInt() + 1

        val maxTile = (1 shl z) - 1
        for (tx in startTx..endTx) {
            for (ty in startTy..endTy) {
                if (ty < 0 || ty > maxTile) continue
                val wrappedTx = ((tx % (maxTile + 1)) + (maxTile + 1)) % (maxTile + 1)
                val dx = ((tx * 256.0 - centerWorldXz) * tileScale + halfW).toFloat()
                val dy = ((ty * 256.0 - centerWorldYz) * tileScale + halfH).toFloat()
                drawTileIfNeeded(canvas, z, wrappedTx, ty, dx, dy, tileSize)
            }
        }

        fun sx(lng: Double): Float =
            (lngToWorldX(lng, world) - centerWorldX + halfW).toFloat()

        fun sy(lat: Double): Float =
            (latToWorldY(lat, world) - centerWorldY + halfH).toFloat()

        // 轨迹
        if (points.size >= 2) {
            path.reset()
            val first = points.first()
            path.moveTo(sx(first.lng), sy(first.lat))
            for (i in 1 until points.size) {
                val p = points[i]
                if (p.segmentStart) {
                    path.moveTo(sx(p.lng), sy(p.lat))
                } else {
                    path.lineTo(sx(p.lng), sy(p.lat))
                }
            }
            canvas.drawPath(path, linePaint)
        }

        // 起终点
        val sp = points.first()
        val sxStart = sx(sp.lng)
        val syStart = sy(sp.lat)
        val ep = points.last()
        val sxEnd = sx(ep.lng)
        val syEnd = sy(ep.lat)
        val same = abs(sxStart - sxEnd) < 1f && abs(syStart - syEnd) < 1f

        canvas.drawCircle(sxStart, syStart, dp(8f), markerRingPaint)
        canvas.drawCircle(sxStart, syStart, dp(5f), startFillPaint)

        canvas.drawCircle(sxEnd, syEnd, if (same) dp(4.5f) else dp(8f), markerRingPaint)
        canvas.drawCircle(sxEnd, syEnd, if (same) dp(2.5f) else dp(5f), endFillPaint)

        if (points.size == 1) {
            canvas.drawCircle(sxStart, syStart, dp(11f), linePaint)
        }

        // 图例
        drawLegend(canvas)

        // 版权说明
        textPaint.textSize = dp(9f)
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("© 高德地图", dp(8f), h - dp(8f), textPaint)

        canvas.restore()
        canvas.drawRoundRect(bgRect, radius, radius, borderPaint)
    }

    private fun drawGridBackground(canvas: Canvas, w: Float, h: Float) {
        val step = dp(28f)
        var gx = step
        while (gx < w) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint)
            gx += step
        }
        var gy = step
        while (gy < h) {
            canvas.drawLine(0f, gy, w, gy, gridPaint)
            gy += step
        }
    }

    private fun drawLegend(canvas: Canvas) {
        val paddingH = dp(8f)
        val paddingV = dp(4f)
        val dotR = dp(3.5f)
        val gapDotText = dp(5f)
        val gapItems = dp(12f)

        textPaint.textSize = dp(10.5f)
        textPaint.textAlign = Paint.Align.LEFT
        val textH = textPaint.descent() - textPaint.ascent()
        val startTextW = textPaint.measureText("起点")
        val endTextW = textPaint.measureText("终点")

        val widthLegend = paddingH * 2 +
            (dotR * 2 + gapDotText + startTextW) +
            gapItems +
            (dotR * 2 + gapDotText + endTextW)
        val heightLegend = paddingV * 2 + Math.max(dotR * 2, textH)

        val left = dp(8f)
        val top = dp(8f)
        legendRect.set(left, top, left + widthLegend, top + heightLegend)
        canvas.drawRoundRect(legendRect, heightLegend / 2f, heightLegend / 2f, legendBgPaint)

        val centerY = top + heightLegend / 2f
        var cursorX = left + paddingH

        canvas.drawCircle(cursorX + dotR, centerY, dotR, startFillPaint)
        cursorX += dotR * 2 + gapDotText
        val baseline = centerY - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText("起点", cursorX, baseline, textPaint)
        cursorX += startTextW + gapItems

        canvas.drawCircle(cursorX + dotR, centerY, dotR, endFillPaint)
        cursorX += dotR * 2 + gapDotText
        canvas.drawText("终点", cursorX, baseline, textPaint)

        textPaint.textAlign = Paint.Align.CENTER
    }

    private fun drawTileIfNeeded(
        canvas: Canvas,
        z: Int,
        x: Int,
        y: Int,
        dx: Float,
        dy: Float,
        tileSize: Float
    ) {
        val bmp = MapTileLoader.get(z, x, y)
        if (bmp != null && !bmp.isRecycled) {
            tileRect.set(dx, dy, dx + tileSize, dy + tileSize)
            canvas.drawBitmap(bmp, null, tileRect, tilePaint)
            if (tileOverlayPaint.color != Color.TRANSPARENT) {
                canvas.drawRect(tileRect, tileOverlayPaint)
            }
            return
        }

        if (attached) {
            val ref = WeakReference(this)
            MapTileLoader.request(z, x, y) {
                val v = ref.get()
                if (v != null && v.attached) {
                    v.invalidate()
                }
            }
        }
    }

    companion object {
        private const val MIN_ZOOM = 10f
        private const val MAX_ZOOM = 18f

        private const val A = 6378245.0
        private const val EE = 0.00669342162296594323

        private fun outOfChina(lat: Double, lng: Double): Boolean {
            return lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271
        }

        private fun transformLat(x: Double, y: Double): Double {
            var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y +
                0.2 * Math.sqrt(Math.abs(x))
            ret += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0
            ret += (20.0 * Math.sin(y * Math.PI) + 40.0 * Math.sin(y / 3.0 * Math.PI)) * 2.0 / 3.0
            ret += (160.0 * Math.sin(y / 12.0 * Math.PI) + 320.0 * Math.sin(y * Math.PI / 30.0)) * 2.0 / 3.0
            return ret
        }

        private fun transformLng(x: Double, y: Double): Double {
            var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y +
                0.1 * Math.sqrt(Math.abs(x))
            ret += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0
            ret += (20.0 * Math.sin(x * Math.PI) + 40.0 * Math.sin(x / 3.0 * Math.PI)) * 2.0 / 3.0
            ret += (150.0 * Math.sin(x / 12.0 * Math.PI) + 300.0 * Math.sin(x / 30.0 * Math.PI)) * 2.0 / 3.0
            return ret
        }

        private fun wgs84ToGcj02(lat: Double, lng: Double): DoubleArray {
            if (outOfChina(lat, lng)) return doubleArrayOf(lat, lng)
            val dLat0 = transformLat(lng - 105.0, lat - 35.0)
            val dLng0 = transformLng(lng - 105.0, lat - 35.0)
            val radLat = lat / 180.0 * Math.PI
            var magic = Math.sin(radLat)
            magic = 1 - EE * magic * magic
            val sqrtMagic = Math.sqrt(magic)
            val dLat = (dLat0 * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * Math.PI)
            val dLng = (dLng0 * 180.0) / (A / sqrtMagic * Math.cos(radLat) * Math.PI)
            return doubleArrayOf(lat + dLat, lng + dLng)
        }

        private fun worldSize(zoom: Float): Double =
            256.0 * Math.pow(2.0, zoom.toDouble())

        private fun lngToWorldX(lng: Double, world: Double): Double =
            (lng + 180.0) / 360.0 * world

        private fun latToWorldY(lat: Double, world: Double): Double {
            val safeLat = lat.coerceIn(-85.0, 85.0)
            val rad = Math.toRadians(safeLat)
            val yNorm = (1.0 - Math.log(Math.tan(rad) + 1.0 / Math.cos(rad)) / Math.PI) / 2.0
            return yNorm * world
        }

        private fun worldXToLng(x: Double, world: Double): Double =
            x / world * 360.0 - 180.0

        private fun worldYToLat(y: Double, world: Double): Double {
            val n = Math.PI - 2.0 * Math.PI * y / world
            return Math.toDegrees(Math.atan(Math.sinh(n)))
        }
    }
}