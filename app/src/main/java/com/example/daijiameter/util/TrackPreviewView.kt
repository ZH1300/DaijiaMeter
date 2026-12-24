package com.example.daijiameter.util

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.LruCache
import android.view.View
import com.example.daijiameter.tracking.TrackingManager.TrackPoint
import com.google.android.material.color.MaterialColors
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class TrackPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class PreviewPoint(
        val lat: Double,
        val lng: Double,
        val segmentStart: Boolean
    )

    private var points: List<PreviewPoint> = emptyList()
    private var attached: Boolean = false
    private val viewRef = WeakReference(this)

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

    fun setTrack(track: List<TrackPoint>) {
        points = track.map { p ->
            val gcj = wgs84ToGcj02(p.lat, p.lng)
            PreviewPoint(gcj[0], gcj[1], p.segmentStart)
        }
        contentDescription = "行程轨迹预览，共 ${track.size} 个点"
        invalidate()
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
        invalidate()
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

        val tileSize = 256f * density
        val padLeft = dp(14f)
        val padRight = dp(14f)
        val padTop = dp(28f)
        val padBottom = dp(14f)
        val availW = (w - padLeft - padRight).coerceAtLeast(1f)
        val availH = (h - padTop - padBottom).coerceAtLeast(1f)

        val minLat = points.minOf { it.lat }
        val maxLat = points.maxOf { it.lat }
        val minLng = points.minOf { it.lng }
        val maxLng = points.maxOf { it.lng }

        val z = chooseZoom(minLat, maxLat, minLng, maxLng, availW, availH, tileSize)

        val midLat = (minLat + maxLat) / 2.0
        val midLng = (minLng + maxLng) / 2.0
        val centerX = lngToWorldX(midLng, z, tileSize)
        val centerY = latToWorldY(midLat, z, tileSize)
        val originX = centerX - w / 2f
        val originY = centerY - h / 2f

        val startTx = Math.floor((originX / tileSize).toDouble()).toInt()
        val endTx = Math.floor(((originX + w) / tileSize).toDouble()).toInt()
        val startTy = Math.floor((originY / tileSize).toDouble()).toInt()
        val endTy = Math.floor(((originY + h) / tileSize).toDouble()).toInt()
        val maxTile = (1 shl z) - 1

        for (tx in startTx..endTx) {
            for (ty in startTy..endTy) {
                if (ty < 0 || ty > maxTile) continue
                val wrappedTx = ((tx % (maxTile + 1)) + (maxTile + 1)) % (maxTile + 1)
                val dx = tx * tileSize - originX
                val dy = ty * tileSize - originY
                drawTileIfNeeded(canvas, z, wrappedTx, ty, dx, dy, tileSize)
            }
        }

        fun screenX(lng: Double): Float = lngToWorldX(lng, z, tileSize) - originX
        fun screenY(lat: Double): Float = latToWorldY(lat, z, tileSize) - originY

        if (points.size >= 2) {
            path.reset()
            val first = points.first()
            path.moveTo(screenX(first.lng), screenY(first.lat))
            for (i in 1 until points.size) {
                val p = points[i]
                if (p.segmentStart) {
                    path.moveTo(screenX(p.lng), screenY(p.lat))
                } else {
                    path.lineTo(screenX(p.lng), screenY(p.lat))
                }
            }
            canvas.drawPath(path, linePaint)
        }

        val sp = points.first()
        val sx = screenX(sp.lng)
        val sy = screenY(sp.lat)
        val ep = points.last()
        val ex = screenX(ep.lng)
        val ey = screenY(ep.lat)
        val same = Math.abs(sx - ex) < 1f && Math.abs(sy - ey) < 1f

        canvas.drawCircle(sx, sy, dp(8f), markerRingPaint)
        canvas.drawCircle(sx, sy, dp(5f), startFillPaint)

        canvas.drawCircle(ex, ey, if (same) dp(4.5f) else dp(8f), markerRingPaint)
        canvas.drawCircle(ex, ey, if (same) dp(2.5f) else dp(5f), endFillPaint)

        if (points.size == 1) {
            canvas.drawCircle(sx, sy, dp(11f), linePaint)
        }

        drawLegend(canvas)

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
        val key = "$z/$x/$y"
        val cached = tileCache.get(key)
        if (cached != null && !cached.isRecycled) {
            tileRect.set(dx, dy, dx + tileSize, dy + tileSize)
            canvas.drawBitmap(cached, null, tileRect, tilePaint)
            if (tileOverlayPaint.color != Color.TRANSPARENT) {
                canvas.drawRect(tileRect, tileOverlayPaint)
            }
            return
        }

        if (attached) {
            requestTile(key, z, x, y)
        }
    }

    private fun requestTile(key: String, z: Int, x: Int, y: Int) {
        val now = System.currentTimeMillis()
        val failed = failedAt[key]
        if (failed != null && now - failed < FAIL_BACKOFF_MS) return
        if (!inFlight.add(key)) return

        val ref = viewRef
        tileExecutor.execute {
            val bmp = downloadTile(z, x, y)
            mainHandler.post {
                inFlight.remove(key)
                if (bmp != null) {
                    tileCache.put(key, bmp)
                    val v = ref.get()
                    if (v != null && v.attached) {
                        v.invalidate()
                    }
                } else {
                    if (failedAt.size > 200) failedAt.clear()
                    failedAt[key] = System.currentTimeMillis()
                }
            }
        }
    }

    private fun chooseZoom(
        minLat: Double,
        maxLat: Double,
        minLng: Double,
        maxLng: Double,
        availW: Float,
        availH: Float,
        tileSize: Float
    ): Int {
        if (minLat == maxLat && minLng == maxLng) return 16
        for (z in 17 downTo 11) {
            val x1 = lngToWorldX(minLng, z, tileSize)
            val x2 = lngToWorldX(maxLng, z, tileSize)
            val y1 = latToWorldY(maxLat, z, tileSize)
            val y2 = latToWorldY(minLat, z, tileSize)
            val spanX = Math.abs(x2 - x1)
            val spanY = Math.abs(y2 - y1)
            if (spanX <= availW * 0.82f && spanY <= availH * 0.82f) {
                return z
            }
        }
        return 11
    }

    companion object {
        private const val FAIL_BACKOFF_MS = 30_000L

        private val mainHandler = Handler(Looper.getMainLooper())
        private val tileExecutor = Executors.newFixedThreadPool(2) { r ->
            Thread(r, "MapTileLoader").apply { isDaemon = true }
        }
        private val inFlight = ConcurrentHashMap.newKeySet<String>()
        private val failedAt = ConcurrentHashMap<String, Long>()

        private val tileCache: LruCache<String, Bitmap> =
            object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
                override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
            }

        private fun downloadTile(z: Int, x: Int, y: Int): Bitmap? {
            val server = 1 + ((x + y) % 4)
            val urlString =
                "https://webrd0$server.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=$x&y=$y&z=$z"
            var conn: HttpURLConnection? = null
            return try {
                conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 2500
                    readTimeout = 2500
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "DaijiaMeter/1.5")
                    setRequestProperty("Accept", "image/*")
                }
                if (conn.responseCode !in 200..299) {
                    null
                } else {
                    conn.inputStream.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }
            } catch (e: Exception) {
                null
            } finally {
                try {
                    conn?.disconnect()
                } catch (e: Exception) {
                    // ignore
                }
            }
        }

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

        private fun lngToWorldX(lng: Double, z: Int, tileSize: Float): Float {
            val world = tileSize * Math.pow(2.0, z.toDouble())
            return (((lng + 180.0) / 360.0) * world).toFloat()
        }

        private fun latToWorldY(lat: Double, z: Int, tileSize: Float): Float {
            val rad = lat * Math.PI / 180.0
            val yNorm = (1.0 - Math.log(Math.tan(rad) + 1.0 / Math.cos(rad)) / Math.PI) / 2.0
            val world = tileSize * Math.pow(2.0, z.toDouble())
            return (yNorm * world).toFloat()
        }
    }
}