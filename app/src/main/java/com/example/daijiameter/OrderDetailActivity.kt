package com.example.daijiameter

import android.graphics.Typeface
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.daijiameter.data.OrderRecord
import com.example.daijiameter.data.OrderStore
import com.example.daijiameter.fare.FareEngine
import com.example.daijiameter.tracking.TrackingManager.TrackPoint
import com.example.daijiameter.util.DebugLog
import com.example.daijiameter.util.ReverseGeocoder
import com.example.daijiameter.util.TrackMapView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import java.util.Calendar
import java.util.Locale

class OrderDetailActivity : AppCompatActivity() {

    private lateinit var order: OrderRecord

    private lateinit var tvStartName: TextView
    private lateinit var tvStartSub: TextView
    private lateinit var tvStartCoord: TextView
    private lateinit var tvEndName: TextView
    private lateinit var tvEndSub: TextView
    private lateinit var tvEndCoord: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_order_detail)

        val orderId = intent.getStringExtra(EXTRA_ORDER_ID).orEmpty()
        DebugLog.i(this, "OrderDetail", "open orderId=$orderId")

        val found = OrderStore.load(this).firstOrNull { it.id == orderId }
        if (found == null) {
            DebugLog.e(this, "OrderDetail", "order not found: $orderId")
            Toast.makeText(this, "订单不存在", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        order = found

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationOnClickListener { finish() }

        val mapView = findViewById<TrackMapView>(R.id.mapView)
        findViewById<MaterialButton>(R.id.btnZoomIn).setOnClickListener { mapView.zoomIn() }
        findViewById<MaterialButton>(R.id.btnZoomOut).setOnClickListener { mapView.zoomOut() }
        findViewById<MaterialButton>(R.id.btnFit).setOnClickListener { mapView.fitToTrack() }

        tvStartName = findViewById(R.id.tvStartName)
        tvStartSub = findViewById(R.id.tvStartSub)
        tvStartCoord = findViewById(R.id.tvStartCoord)
        tvEndName = findViewById(R.id.tvEndName)
        tvEndSub = findViewById(R.id.tvEndSub)
        tvEndCoord = findViewById(R.id.tvEndCoord)

        populate()
    }

    private fun populate() {
        val dateStr = DateFormat.format("yyyy-MM-dd HH:mm", order.createdAt).toString()
        val useNight = order.night && order.template.nightEnabled
        val modeText = if (useNight) "夜间时段" else "白天时段"

        val cal = Calendar.getInstance().apply { timeInMillis = order.startTime }
        val autoNight = FareEngine.isNight(
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            order.template
        )

        DebugLog.i(
            this,
            "OrderDetail",
            "order template=${order.template.name}, templateId=${order.template.id}, " +
                "orderNight=${order.night}, templateNightEnabled=${order.template.nightEnabled}, " +
                "useNight=$useNight, autoNight=$autoNight, nightRange=${order.template.nightRangeText()}"
        )

        findViewById<TextView>(R.id.tvTotal).text =
            String.format(Locale.US, "¥ %.2f", order.total)
        findViewById<TextView>(R.id.tvSubtitle).text =
            "$dateStr · 计价模板：${order.template.name}"
        findViewById<TextView>(R.id.tvModeBadge).text = modeText

        findViewById<TextView>(R.id.tvGpsKm).text =
            String.format(Locale.US, "%.2f 公里", order.gpsKm)
        findViewById<TextView>(R.id.tvBillKm).text =
            String.format(Locale.US, "%.2f 公里", order.correctedKm)

        val durationMs = (order.endTime - order.startTime).coerceAtLeast(0L)
        findViewById<TextView>(R.id.tvDuration).text = formatDuration(durationMs)
        findViewById<TextView>(R.id.tvWait).text =
            String.format(Locale.US, "%.1f 分钟", order.waitMin)
        findViewById<TextView>(R.id.tvTrackCount).text =
            "${order.effectiveRawTrackCount()} 个点"
        findViewById<TextView>(R.id.tvMode).text = modeText

        val sLat = order.effectiveStartLat()
        val sLng = order.effectiveStartLng()
        val eLat = order.effectiveEndLat()
        val eLng = order.effectiveEndLng()

        val cachedStartName = if (order.hasStart()) {
            ReverseGeocoder.getCachedName(this, sLat, sLng)
        } else ""
        var startName = order.startName.ifBlank { cachedStartName }

        val cachedEndName = if (order.hasEnd()) {
            ReverseGeocoder.getCachedName(this, eLat, eLng)
        } else ""
        var endName = order.endName.ifBlank { cachedEndName }

        if (order.hasStart()) {
            tvStartCoord.text = ReverseGeocoder.formatCoord(sLat, sLng)
            if (startName.isNotBlank()) {
                showStartName(startName)
                if (!ReverseGeocoder.isDetailedName(startName)) {
                    resolveStartName(sLat, sLng, hadName = true)
                }
            } else {
                tvStartName.text = "正在解析起点地点..."
                tvStartSub.visibility = View.GONE
                resolveStartName(sLat, sLng, hadName = false)
            }
        } else {
            tvStartName.text = "未记录起点"
            tvStartSub.visibility = View.GONE
            tvStartCoord.text = "无坐标数据"
        }

        if (order.hasEnd()) {
            tvEndCoord.text = ReverseGeocoder.formatCoord(eLat, eLng)
            if (endName.isNotBlank()) {
                showEndName(endName)
                if (!ReverseGeocoder.isDetailedName(endName)) {
                    resolveEndName(eLat, eLng, hadName = true)
                }
            } else {
                tvEndName.text = "正在解析终点地点..."
                tvEndSub.visibility = View.GONE
                resolveEndName(eLat, eLng, hadName = false)
            }
        } else {
            tvEndName.text = "未记录终点"
            tvEndSub.visibility = View.GONE
            tvEndCoord.text = "无坐标数据"
        }

        val previewPoints = buildMapPoints(order)
        findViewById<TrackMapView>(R.id.mapView).setTrack(previewPoints)

        findViewById<TextView>(R.id.tvTrackSummary).text = when {
            order.track.isNotEmpty() -> String.format(
                Locale.US,
                "已保留轨迹：原始采样 %d 个点，展示 %d 个点",
                order.effectiveRawTrackCount(),
                order.track.size
            )
            previewPoints.isNotEmpty() -> "仅保留起终点坐标，无中间轨迹点"
            else -> "本单未记录有效 GPS 轨迹"
        }

        val b = FareEngine.calculate(
            template = order.template,
            km = order.correctedKm,
            waitMin = order.waitMin,
            night = order.night,
            extraFee = order.extraFee,
            discount = order.discount
        )

        val container = findViewById<LinearLayout>(R.id.detailBreakdownContainer)
        container.removeAllViews()

        val effectiveKmPrice = if (useNight) order.template.nightKmPrice else order.template.dayKmPrice
        val overKm = (order.correctedKm - order.template.startKm).coerceAtLeast(0.0)
        val extraWaitMin = (order.waitMin - order.template.freeWaitMin).coerceAtLeast(0.0)

        addRow(
            container,
            if (useNight) "起步价（夜间）" else "起步价（白天）",
            "含 ${formatNum(order.template.startKm)} 公里",
            String.format(Locale.US, "¥ %.2f", b.start)
        )
        addRow(
            container,
            "超出里程费",
            String.format(Locale.US, "%.2f 公里 × ¥%.2f", overKm, effectiveKmPrice),
            String.format(Locale.US, "¥ %.2f", b.kmFee)
        )
        addRow(
            container,
            "等候费",
            String.format(
                Locale.US,
                "超出 %.1f 分钟 × ¥%.2f",
                extraWaitMin,
                order.template.waitPricePerMin
            ),
            String.format(Locale.US, "¥ %.2f", b.waitFee)
        )
        if (b.nightFee > 0.0) {
            addRow(
                container,
                "夜间加价",
                null,
                String.format(Locale.US, "¥ %.2f", b.nightFee)
            )
        }
        if (b.longTripFee > 0.0) {
            addRow(
                container,
                "远途返程费",
                "超 ${formatNum(order.template.longTripThresholdKm)} 公里部分",
                String.format(Locale.US, "¥ %.2f", b.longTripFee)
            )
        }
        if (b.extraFee > 0.0) {
            addRow(
                container,
                "路桥/停车等额外费",
                null,
                String.format(Locale.US, "¥ %.2f", b.extraFee)
            )
        }
        if (b.discount > 0.0) {
            addRow(
                container,
                "优惠/抹零",
                null,
                String.format(Locale.US, "-¥ %.2f", b.discount)
            )
        }
    }

    private fun showStartName(name: String) {
        val (primary, secondary) = ReverseGeocoder.splitDisplayName(name)
        tvStartName.text = primary.ifBlank { name }
        if (secondary.isNotBlank()) {
            tvStartSub.text = secondary
            tvStartSub.visibility = View.VISIBLE
        } else {
            tvStartSub.visibility = View.GONE
        }
        DebugLog.i(this, "OrderDetail", "showStartName raw=$name, primary=$primary, secondary=$secondary")
    }

    private fun showEndName(name: String) {
        val (primary, secondary) = ReverseGeocoder.splitDisplayName(name)
        tvEndName.text = primary.ifBlank { name }
        if (secondary.isNotBlank()) {
            tvEndSub.text = secondary
            tvEndSub.visibility = View.VISIBLE
        } else {
            tvEndSub.visibility = View.GONE
        }
        DebugLog.i(this, "OrderDetail", "showEndName raw=$name, primary=$primary, secondary=$secondary")
    }

    private fun resolveStartName(lat: Double, lng: Double, hadName: Boolean) {
        val appCtx = applicationContext
        DebugLog.i(this, "OrderDetail", "resolveStartName lat=$lat, lng=$lng, hadName=$hadName")
        ReverseGeocoder.resolve(appCtx, lat, lng) { resolved ->
            if (isFinishing || isDestroyed) return@resolve
            if (resolved.isNotBlank()) {
                showStartName(resolved)
                OrderStore.updateLocationNames(
                    appCtx,
                    order.id,
                    startName = resolved,
                    endName = null
                )
            } else if (!hadName) {
                showStartName("未知地点")
            }
        }
    }

    private fun resolveEndName(lat: Double, lng: Double, hadName: Boolean) {
        val appCtx = applicationContext
        DebugLog.i(this, "OrderDetail", "resolveEndName lat=$lat, lng=$lng, hadName=$hadName")
        ReverseGeocoder.resolve(appCtx, lat, lng) { resolved ->
            if (isFinishing || isDestroyed) return@resolve
            if (resolved.isNotBlank()) {
                showEndName(resolved)
                OrderStore.updateLocationNames(
                    appCtx,
                    order.id,
                    startName = null,
                    endName = resolved
                )
            } else if (!hadName) {
                showEndName("未知地点")
            }
        }
    }

    private fun buildMapPoints(o: OrderRecord): List<TrackPoint> {
        if (o.track.isNotEmpty()) return o.track

        val list = mutableListOf<TrackPoint>()
        if (o.hasStart()) {
            list.add(
                TrackPoint(
                    lat = o.effectiveStartLat(),
                    lng = o.effectiveStartLng(),
                    ts = o.startTime,
                    segmentStart = true
                )
            )
        }
        if (o.hasEnd()) {
            val endPoint = TrackPoint(
                lat = o.effectiveEndLat(),
                lng = o.effectiveEndLng(),
                ts = o.endTime,
                segmentStart = list.isEmpty()
            )
            val last = list.lastOrNull()
            if (last == null || last.lat != endPoint.lat || last.lng != endPoint.lng) {
                list.add(endPoint)
            }
        }
        return list
    }

    private fun addRow(
        container: LinearLayout,
        title: String,
        formula: String?,
        right: String
    ) {
        val colorPrimaryText = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOnSurface,
            0xFF221A15.toInt()
        )
        val colorSecondaryText = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOnSurfaceVariant,
            0xFF5E534C.toInt()
        )

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }

        val leftBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                marginEnd = dp(12)
            }
        }

        leftBox.addView(TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(colorPrimaryText)
        })

        if (!formula.isNullOrBlank()) {
            leftBox.addView(TextView(this).apply {
                text = formula
                textSize = 12f
                setTextColor(colorSecondaryText)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(2)
                }
            })
        }

        val tvRight = TextView(this).apply {
            text = right
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(colorPrimaryText)
            gravity = Gravity.END
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                minWidth = dp(76)
            }
        }

        row.addView(leftBox)
        row.addView(tvRight)
        container.addView(row)
    }

    private fun formatDuration(ms: Long): String {
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    private fun formatNum(v: Double): String {
        return if (v % 1.0 == 0.0) {
            v.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", v)
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    companion object {
        const val EXTRA_ORDER_ID = "extra_order_id"
    }
}