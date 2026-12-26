package com.example.daijiameter

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.example.daijiameter.data.OrderRecord
import com.example.daijiameter.data.OrderStore
import com.example.daijiameter.data.Template
import com.example.daijiameter.data.TemplateStore
import com.example.daijiameter.fare.FareBreakdown
import com.example.daijiameter.fare.FareEngine
import com.example.daijiameter.tracking.TrackingManager
import com.example.daijiameter.tracking.TrackingManager.TrackPoint
import com.example.daijiameter.util.BillRenderer
import com.example.daijiameter.util.DebugLog
import com.example.daijiameter.util.GeoUtils
import com.example.daijiameter.util.ReverseGeocoder
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.Calendar
import java.util.Locale
import java.util.UUID

class BillActivity : AppCompatActivity() {

    private lateinit var template: Template
    private lateinit var toolbar: MaterialToolbar
    private var gpsKm: Double = 0.0
    private var durationMs: Long = 0L
    private var saved = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bill)

        toolbar = findViewById(R.id.toolbar)
        toolbar.setNavigationOnClickListener { handleBack() }
        toolbar.setOnMenuItemClickListener { item: MenuItem ->
            if (item.itemId == R.id.action_share) {
                shareBill()
                true
            } else {
                false
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack()
            }
        })

        template = TrackingManager.templateSnapshot ?: TemplateStore.load(this)
        DebugLog.i(
            this,
            "Bill",
            "onCreate template=${template.name}, nightEnabled=${template.nightEnabled}, nightRange=${template.nightRangeText()}"
        )

        gpsKm = TrackingManager.gpsKm
        durationMs = TrackingManager.elapsedMs()
        val waitMinInit = TrackingManager.waitMillis / 60000.0

        findViewById<TextView>(R.id.tvBillKmSummary).text =
            String.format(Locale.US, "%.2f 公里", gpsKm)
        findViewById<TextView>(R.id.tvBillDuration).text =
            formatDuration(durationMs)
        findViewById<TextView>(R.id.tvBillWait).text =
            formatDuration(TrackingManager.waitMillis)

        findViewById<EditText>(R.id.etCorrectedKm).setText(
            String.format(Locale.US, "%.2f", gpsKm)
        )
        findViewById<EditText>(R.id.etWaitMin).setText(
            String.format(Locale.US, "%.1f", waitMinInit)
        )
        findViewById<EditText>(R.id.etExtraFee).setText("0")
        findViewById<EditText>(R.id.etDiscount).setText("0")

        val nightSwitch = findViewById<MaterialSwitch>(R.id.cbNight)
        val autoNight = isNightNow()
        nightSwitch.isEnabled = template.nightEnabled
        nightSwitch.isChecked = autoNight && template.nightEnabled
        DebugLog.i(
            this,
            "Bill",
            "autoNight=$autoNight, nightEnabled=${template.nightEnabled}, initialChecked=${nightSwitch.isChecked}"
        )

        findViewById<MaterialButton>(R.id.btnCompute).setOnClickListener {
            DebugLog.i(this, "Bill", "recompute clicked")
            computeAndShow()
        }
        findViewById<MaterialButton>(R.id.btnShare).setOnClickListener {
            DebugLog.i(this, "Bill", "share clicked")
            shareBill()
        }
        findViewById<MaterialButton>(R.id.btnSave).setOnClickListener {
            DebugLog.i(this, "Bill", "save clicked")
            saveOrder()
        }
        findViewById<MaterialButton>(R.id.btnReset).setOnClickListener {
            DebugLog.i(this, "Bill", "reset clicked")
            confirmReset()
        }

        computeAndShow()
    }

    private fun handleBack() {
        DebugLog.i(this, "Bill", "handleBack saved=$saved")
        if (saved) {
            finish()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("账单尚未保存")
            .setMessage("离开后当前账单不会写入历史记录，确定离开吗？")
            .setNegativeButton("继续编辑", null)
            .setPositiveButton("离开") { _, _ -> finish() }
            .show()
    }

    private fun confirmReset() {
        MaterialAlertDialogBuilder(this)
            .setTitle("重新计费")
            .setMessage("当前账单不会被保存，确定重新开始计费吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("重新开始") { _, _ ->
                DebugLog.i(this, "Bill", "reset and start new trip")
                TrackingManager.reset()
                startActivity(Intent(this, TripActivity::class.java))
                finish()
            }
            .show()
    }

    private fun isNightNow(): Boolean {
        val cal = Calendar.getInstance()
        return FareEngine.isNight(
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            template
        )
    }

    private data class BillInput(
        val correctedKm: Double,
        val waitMin: Double,
        val night: Boolean,
        val extraFee: Double,
        val discount: Double,
        val breakdown: FareBreakdown
    )

    private fun computeAll(): BillInput {
        val corrected = findViewById<EditText>(R.id.etCorrectedKm)
            .text.toString().toDoubleOrNull() ?: gpsKm
        val wait = findViewById<EditText>(R.id.etWaitMin)
            .text.toString().toDoubleOrNull() ?: (TrackingManager.waitMillis / 60000.0)
        val extra = findViewById<EditText>(R.id.etExtraFee)
            .text.toString().toDoubleOrNull() ?: 0.0
        val discount = findViewById<EditText>(R.id.etDiscount)
            .text.toString().toDoubleOrNull() ?: 0.0
        val night = findViewById<CompoundButton>(R.id.cbNight).isChecked && template.nightEnabled

        val bd = FareEngine.calculate(
            template = template,
            km = corrected.coerceAtLeast(0.0),
            waitMin = wait.coerceAtLeast(0.0),
            night = night,
            extraFee = extra.coerceAtLeast(0.0),
            discount = discount.coerceAtLeast(0.0)
        )
        return BillInput(
            correctedKm = corrected.coerceAtLeast(0.0),
            waitMin = wait.coerceAtLeast(0.0),
            night = night,
            extraFee = extra.coerceAtLeast(0.0),
            discount = discount.coerceAtLeast(0.0),
            breakdown = bd
        )
    }

    private fun computeAndShow(): BillInput {
        val input = computeAll()
        DebugLog.i(
            this,
            "Bill",
            "compute total=${input.breakdown.total}, km=${input.correctedKm}, night=${input.night}, template=${template.name}"
        )
        findViewById<TextView>(R.id.tvTotalBig).text =
            String.format(Locale.US, "¥ %.2f", input.breakdown.total)
        findViewById<TextView>(R.id.tvBillKmSummary).text =
            String.format(Locale.US, "%.2f 公里", input.correctedKm)
        findViewById<TextView>(R.id.tvBillWait).text =
            formatDuration((input.waitMin * 60000.0).toLong())
        findViewById<TextView>(R.id.tvBreakdownRaw).text = formatBreakdown(input)
        renderBreakdownRows(input)
        return input
    }

    private fun renderBreakdownRows(input: BillInput) {
        val container = findViewById<LinearLayout>(R.id.breakdownContainer)
        container.removeAllViews()

        val b = input.breakdown
        val useNight = input.night && template.nightEnabled
        val effectiveKmPrice = if (useNight) template.nightKmPrice else template.dayKmPrice
        val overKm = (input.correctedKm - template.startKm).coerceAtLeast(0.0)
        val extraWaitMin = (input.waitMin - template.freeWaitMin).coerceAtLeast(0.0)

        addBreakdownRow(
            container,
            if (useNight) "起步价（夜间）" else "起步价（白天）",
            "含 ${formatNum(template.startKm)} 公里",
            String.format(Locale.US, "¥ %.2f", b.start)
        )
        addBreakdownRow(
            container,
            "超出里程费",
            String.format(Locale.US, "%.2f 公里 × ¥%.2f", overKm, effectiveKmPrice),
            String.format(Locale.US, "¥ %.2f", b.kmFee)
        )
        addBreakdownRow(
            container,
            "等候费",
            String.format(Locale.US, "超出 %.1f 分钟 × ¥%.2f", extraWaitMin, template.waitPricePerMin),
            String.format(Locale.US, "¥ %.2f", b.waitFee)
        )

        if (b.nightFee > 0.0) {
            addBreakdownRow(
                container,
                "夜间加价",
                null,
                String.format(Locale.US, "¥ %.2f", b.nightFee)
            )
        }
        if (b.longTripFee > 0.0) {
            addBreakdownRow(
                container,
                "远途返程费",
                "超 ${formatNum(template.longTripThresholdKm)} 公里部分",
                String.format(Locale.US, "¥ %.2f", b.longTripFee)
            )
        }
        if (b.extraFee > 0.0) {
            addBreakdownRow(
                container,
                "路桥/停车等额外费",
                null,
                String.format(Locale.US, "¥ %.2f", b.extraFee)
            )
        }
        if (b.discount > 0.0) {
            addBreakdownRow(
                container,
                "优惠/抹零",
                null,
                String.format(Locale.US, "-¥ %.2f", b.discount)
            )
        }
    }

    private fun addBreakdownRow(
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
            setTypeface(typeface, android.graphics.Typeface.BOLD)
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

    private fun formatBreakdown(input: BillInput): String {
        val b = input.breakdown
        return String.format(
            Locale.US,
            "起步价：%.2f 元\n里程费：%.2f 元\n等候费：%.2f 元\n夜间加价：%.2f 元\n" +
                "远途费：%.2f 元\n路桥/其他：%.2f 元\n优惠：-%.2f 元\n\n计费里程：%.2f km（GPS %.2f km）",
            b.start,
            b.kmFee,
            b.waitFee,
            b.nightFee,
            b.longTripFee,
            b.extraFee,
            b.discount,
            input.correctedKm,
            gpsKm
        )
    }

    private fun shareBill() {
        val input = computeAndShow()
        val rawTrack = TrackingManager.trackSnapshot()
        val lastKnown = TrackingManager.lastPosition
        val startPoint = rawTrack.firstOrNull() ?: lastKnown
        val endPoint = rawTrack.lastOrNull() ?: lastKnown

        var startName = if (startPoint != null) {
            ReverseGeocoder.getCachedName(this, startPoint.lat, startPoint.lng)
        } else ""
        var endName = if (endPoint != null) {
            ReverseGeocoder.getCachedName(this, endPoint.lat, endPoint.lng)
        } else ""

        val needStart = startPoint != null && startName.isBlank()
        val needEnd = endPoint != null && endName.isBlank()

        DebugLog.i(
            this,
            "Bill",
            "share bill needStart=$needStart, needEnd=$needEnd"
        )

        if (!needStart && !needEnd) {
            performShare(input, startPoint, endPoint, startName, endName)
            return
        }

        var remaining = (if (needStart) 1 else 0) + (if (needEnd) 1 else 0)

        fun completeOne() {
            remaining -= 1
            if (remaining == 0 && !isFinishing && !isDestroyed) {
                performShare(input, startPoint, endPoint, startName, endName)
            }
        }

        if (needStart && startPoint != null) {
            ReverseGeocoder.resolve(this, startPoint.lat, startPoint.lng) { name ->
                if (name.isNotBlank()) startName = name
                completeOne()
            }
        }
        if (needEnd && endPoint != null) {
            ReverseGeocoder.resolve(this, endPoint.lat, endPoint.lng) { name ->
                if (name.isNotBlank()) endName = name
                completeOne()
            }
        }
    }

    private fun performShare(
        input: BillInput,
        startPoint: TrackPoint?,
        endPoint: TrackPoint?,
        startName: String,
        endName: String
    ) {
        if (isFinishing || isDestroyed) return

        val lines = mutableListOf<String>()
        if (startPoint != null) {
            if (startName.isNotBlank()) {
                lines.add("起点：$startName")
                lines.add("起点坐标：${ReverseGeocoder.formatCoord(startPoint.lat, startPoint.lng)}")
            } else {
                lines.add("起点：${ReverseGeocoder.formatCoord(startPoint.lat, startPoint.lng)}")
            }
        }
        if (endPoint != null) {
            if (endName.isNotBlank()) {
                lines.add("终点：$endName")
                lines.add("终点坐标：${ReverseGeocoder.formatCoord(endPoint.lat, endPoint.lng)}")
            } else {
                lines.add("终点：${ReverseGeocoder.formatCoord(endPoint.lat, endPoint.lng)}")
            }
        }
        lines.add(String.format(Locale.US, "GPS里程：%.2f km", gpsKm))
        lines.add(String.format(Locale.US, "计费里程：%.2f km", input.correctedKm))
        lines.add("时长：${formatDuration(durationMs)}")
        lines.add(String.format(Locale.US, "等候：%.1f 分钟", input.waitMin))
        lines.add(String.format(Locale.US, "起步价：%.2f", input.breakdown.start))
        lines.add(String.format(Locale.US, "里程费：%.2f", input.breakdown.kmFee))
        lines.add(String.format(Locale.US, "等候费：%.2f", input.breakdown.waitFee))
        lines.add(String.format(Locale.US, "远途费：%.2f", input.breakdown.longTripFee))
        lines.add(String.format(Locale.US, "路桥/其他：%.2f", input.breakdown.extraFee))
        lines.add(String.format(Locale.US, "优惠：-%.2f", input.breakdown.discount))

        val rawTrack = TrackingManager.trackSnapshot()
        val lastKnown = TrackingManager.lastPosition
        var track = GeoUtils.simplify(rawTrack, 0.005)
        if (track.isEmpty() && lastKnown != null) {
            track = listOf(lastKnown)
        }

        val file = BillRenderer.render(
            context = this,
            title = "代驾行程账单",
            lines = lines,
            total = input.breakdown.total,
            track = track
        )

        val uri = Uri.parse("content://${packageName}.fileprovider/${file.name}")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "分享账单"))
    }

    private fun saveOrder() {
        val input = computeAll()
        val now = System.currentTimeMillis()
        val endTime = TrackingManager.endTime.takeIf { it > 0 } ?: now
        val startTime = TrackingManager.startTime.takeIf { it > 0 } ?: (endTime - durationMs)

        val rawTrack = TrackingManager.trackSnapshot()
        val lastKnown = TrackingManager.lastPosition
        val startPoint = rawTrack.firstOrNull() ?: lastKnown
        val endPoint = rawTrack.lastOrNull() ?: lastKnown

        var simplifiedTrack = GeoUtils.simplify(rawTrack, 0.005)
        if (simplifiedTrack.isEmpty() && lastKnown != null) {
            simplifiedTrack = listOf(lastKnown)
        }

        val sLat = startPoint?.lat ?: 0.0
        val sLng = startPoint?.lng ?: 0.0
        val eLat = endPoint?.lat ?: 0.0
        val eLng = endPoint?.lng ?: 0.0

        val cachedStartName = if (startPoint != null) {
            ReverseGeocoder.getCachedName(this, sLat, sLng)
        } else ""
        val cachedEndName = if (endPoint != null) {
            ReverseGeocoder.getCachedName(this, eLat, eLng)
        } else ""

        val record = OrderRecord(
            id = UUID.randomUUID().toString(),
            createdAt = now,
            startTime = startTime,
            endTime = endTime,
            gpsKm = gpsKm,
            correctedKm = input.correctedKm,
            waitMin = input.waitMin,
            night = input.night,
            extraFee = input.extraFee,
            discount = input.discount,
            total = input.breakdown.total,
            breakdownText = formatBreakdown(input),
            template = template,
            track = simplifiedTrack,
            startLat = sLat,
            startLng = sLng,
            endLat = eLat,
            endLng = eLng,
            rawTrackCount = rawTrack.size.coerceAtLeast(simplifiedTrack.size),
            startName = cachedStartName,
            endName = cachedEndName
        )
        OrderStore.append(this, record)

        DebugLog.i(
            this,
            "Bill",
            "save order id=${record.id}, template=${record.template.name}, night=${record.night}, " +
                "templateNightEnabled=${record.template.nightEnabled}, total=${record.total}"
        )

        val appCtx = applicationContext
        if (startPoint != null && cachedStartName.isBlank()) {
            ReverseGeocoder.resolve(appCtx, sLat, sLng) { resolved ->
                if (resolved.isNotBlank()) {
                    OrderStore.updateLocationNames(
                        appCtx,
                        record.id,
                        startName = resolved,
                        endName = null
                    )
                    DebugLog.i(appCtx, "Bill", "start name resolved=$resolved")
                }
            }
        }
        if (endPoint != null && cachedEndName.isBlank()) {
            ReverseGeocoder.resolve(appCtx, eLat, eLng) { resolved ->
                if (resolved.isNotBlank()) {
                    OrderStore.updateLocationNames(
                        appCtx,
                        record.id,
                        startName = null,
                        endName = resolved
                    )
                    DebugLog.i(appCtx, "Bill", "end name resolved=$resolved")
                }
            }
        }

        saved = true
        Toast.makeText(this, "已保存到历史记录", Toast.LENGTH_SHORT).show()
        TrackingManager.reset()
        startActivity(Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        })
        finish()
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
}