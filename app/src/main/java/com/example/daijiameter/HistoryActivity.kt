package com.example.daijiameter

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.daijiameter.data.OrderRecord
import com.example.daijiameter.data.OrderStore
import com.example.daijiameter.fare.FareEngine
import com.example.daijiameter.tracking.TrackingManager.TrackPoint
import com.example.daijiameter.util.TrackPreviewView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Calendar
import java.util.Locale

class HistoryActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationOnClickListener { finish() }
        toolbar.setOnMenuItemClickListener { item: MenuItem ->
            if (item.itemId == R.id.action_clear) {
                confirmClear()
                true
            } else {
                false
            }
        }

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNav)
        bottomNav.selectedItemId = R.id.nav_history
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    openTab(MainActivity::class.java)
                    true
                }
                R.id.nav_history -> true
                R.id.nav_settings -> {
                    openTab(SettingsActivity::class.java)
                    true
                }
                else -> false
            }
        }

        val container = findViewById<LinearLayout>(R.id.listContainer)
        val orders = OrderStore.load(this).sortedByDescending { it.createdAt }

        findViewById<TextView>(R.id.tvSummaryCount).text = "${orders.size} 单"
        findViewById<TextView>(R.id.tvSummaryTotal).text =
            String.format(Locale.US, "¥ %.2f", orders.sumOf { it.total })

        if (orders.isEmpty()) {
            val tv = TextView(this).apply {
                text = "暂无历史记录"
                textSize = 15f
                setPadding(0, 32, 0, 32)
                setTextColor(
                    MaterialColors.getColor(
                        this@HistoryActivity,
                        com.google.android.material.R.attr.colorOnSurfaceVariant,
                        0xFF5E534C.toInt()
                    )
                )
            }
            container.addView(tv)
        } else {
            val inflater = LayoutInflater.from(this)
            for (o in orders) {
                val itemView = inflater.inflate(R.layout.item_order, container, false)
                itemView.findViewById<TextView>(R.id.tvOrderTotal).text =
                    String.format(Locale.US, "¥%.2f", o.total)
                itemView.findViewById<TextView>(R.id.tvOrderTime).text =
                    formatRelativeTime(o.createdAt)

                val durationMin = ((o.endTime - o.startTime).coerceAtLeast(0L) / 60000L).toInt()
                itemView.findViewById<TextView>(R.id.tvOrderSub).text =
                    String.format(
                        Locale.US,
                        "计费 %.1f 公里 · 行程 %d 分钟",
                        o.correctedKm,
                        durationMin
                    )

                val startText = if (o.hasStart()) {
                    String.format(
                        Locale.US,
                        "起：%.5f, %.5f",
                        o.effectiveStartLat(),
                        o.effectiveStartLng()
                    )
                } else {
                    "起点：未记录"
                }

                val endText = if (o.hasEnd()) {
                    String.format(
                        Locale.US,
                        "终：%.5f, %.5f",
                        o.effectiveEndLat(),
                        o.effectiveEndLng()
                    )
                } else {
                    "终点：未记录"
                }

                itemView.findViewById<TextView>(R.id.tvOrderRouteStart).text = startText
                itemView.findViewById<TextView>(R.id.tvOrderRouteEnd).text = endText
                itemView.findViewById<TextView>(R.id.tvOrderTrackTag).text =
                    if (o.track.isNotEmpty()) {
                        "轨迹 ${o.effectiveRawTrackCount()} 点"
                    } else {
                        "无轨迹"
                    }

                itemView.setOnClickListener { showOrderDetail(o) }
                container.addView(itemView)
            }
        }
    }

    private fun openTab(target: Class<*>) {
        val intent = Intent(this, target)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(intent)
        overridePendingTransition(0, 0)
        finish()
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(this)
            .setTitle("清空历史记录")
            .setMessage("确定删除全部本地订单记录吗？此操作不可恢复。")
            .setNegativeButton("取消", null)
            .setPositiveButton("清空") { _, _ ->
                OrderStore.clear(this)
                recreate()
            }
            .show()
    }

    private fun showOrderDetail(o: OrderRecord) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_order_detail, null)

        val tvTotal = dialogView.findViewById<TextView>(R.id.tvDetailTotal)
        val tvSubtitle = dialogView.findViewById<TextView>(R.id.tvDetailSubtitle)
        val tvGpsKm = dialogView.findViewById<TextView>(R.id.tvDetailGpsKm)
        val tvBillKm = dialogView.findViewById<TextView>(R.id.tvDetailBillKm)
        val tvDuration = dialogView.findViewById<TextView>(R.id.tvDetailDuration)
        val tvWait = dialogView.findViewById<TextView>(R.id.tvDetailWait)
        val tvTrackCount = dialogView.findViewById<TextView>(R.id.tvDetailTrackCount)
        val tvMode = dialogView.findViewById<TextView>(R.id.tvDetailMode)
        val tvStart = dialogView.findViewById<TextView>(R.id.tvDetailStart)
        val tvEnd = dialogView.findViewById<TextView>(R.id.tvDetailEnd)
        val trackPreview = dialogView.findViewById<TrackPreviewView>(R.id.trackPreviewView)
        val tvTrackSummary = dialogView.findViewById<TextView>(R.id.tvDetailTrackSummary)
        val breakdownContainer = dialogView.findViewById<LinearLayout>(R.id.detailBreakdownContainer)

        val dateStr = DateFormat.format("yyyy-MM-dd HH:mm", o.createdAt).toString()
        tvTotal.text = String.format(Locale.US, "¥ %.2f", o.total)
        tvSubtitle.text = "$dateStr · 计价模板：${o.template.name}"

        tvGpsKm.text = String.format(Locale.US, "%.2f 公里", o.gpsKm)
        tvBillKm.text = String.format(Locale.US, "%.2f 公里", o.correctedKm)

        val durationMs = (o.endTime - o.startTime).coerceAtLeast(0L)
        tvDuration.text = formatDuration(durationMs)
        tvWait.text = String.format(Locale.US, "%.1f 分钟", o.waitMin)
        tvTrackCount.text = "${o.effectiveRawTrackCount()} 点"
        tvMode.text = if (o.night) "夜间时段" else "白天时段"

        tvStart.text = if (o.hasStart()) {
            String.format(
                Locale.US,
                "起点坐标：%.5f, %.5f",
                o.effectiveStartLat(),
                o.effectiveStartLng()
            )
        } else {
            "起点：未记录有效坐标"
        }

        tvEnd.text = if (o.hasEnd()) {
            String.format(
                Locale.US,
                "终点坐标：%.5f, %.5f",
                o.effectiveEndLat(),
                o.effectiveEndLng()
            )
        } else {
            "终点：未记录有效坐标"
        }

        val previewPoints = buildPreviewPoints(o)
        trackPreview.setTrack(previewPoints)

        tvTrackSummary.text = when {
            o.track.isNotEmpty() -> String.format(
                Locale.US,
                "已保留完整轨迹：原始采样 %d 个点，简化展示 %d 个点",
                o.effectiveRawTrackCount(),
                o.track.size
            )
            previewPoints.isNotEmpty() -> "仅保留起点与终点坐标，未保留中间轨迹点"
            else -> "本单未记录到有效 GPS 轨迹"
        }

        val b = FareEngine.calculate(
            template = o.template,
            km = o.correctedKm,
            waitMin = o.waitMin,
            night = o.night,
            extraFee = o.extraFee,
            discount = o.discount
        )

        breakdownContainer.removeAllViews()
        val overKm = (o.correctedKm - o.template.startKm).coerceAtLeast(0.0)
        val extraWaitMin = (o.waitMin - o.template.freeWaitMin).coerceAtLeast(0.0)

        addRow(
            breakdownContainer,
            "起步价（含 ${formatNum(o.template.startKm)} 公里）",
            String.format(Locale.US, "¥ %.2f", b.start)
        )
        addRow(
            breakdownContainer,
            String.format(
                Locale.US,
                "超出里程费（%.2f 公里 × ¥%.2f）",
                overKm,
                o.template.kmPrice
            ),
            String.format(Locale.US, "¥ %.2f", b.kmFee)
        )
        addRow(
            breakdownContainer,
            String.format(
                Locale.US,
                "等候费（超出 %.1f 分钟 × ¥%.2f）",
                extraWaitMin,
                o.template.waitPricePerMin
            ),
            String.format(Locale.US, "¥ %.2f", b.waitFee)
        )
        if (b.nightFee > 0.0) {
            addRow(
                breakdownContainer,
                "夜间加价",
                String.format(Locale.US, "¥ %.2f", b.nightFee)
            )
        }
        if (b.longTripFee > 0.0) {
            addRow(
                breakdownContainer,
                "远途返程费",
                String.format(Locale.US, "¥ %.2f", b.longTripFee)
            )
        }
        if (b.extraFee > 0.0) {
            addRow(
                breakdownContainer,
                "路桥/停车等额外费",
                String.format(Locale.US, "¥ %.2f", b.extraFee)
            )
        }
        if (b.discount > 0.0) {
            addRow(
                breakdownContainer,
                "优惠/抹零",
                String.format(Locale.US, "-¥ %.2f", b.discount)
            )
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .setPositiveButton("关闭", null)
            .create()

        dialog.setOnShowListener {
            val width = (resources.displayMetrics.widthPixels * 0.92f).toInt()
            dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    private fun buildPreviewPoints(o: OrderRecord): List<TrackPoint> {
        if (o.track.isNotEmpty()) return o.track

        val list = mutableListOf<TrackPoint>()
        if (o.hasStart()) {
            list.add(
                TrackPoint(
                    lat = o.effectiveStartLat(),
                    lng = o.effectiveStartLng(),
                    ts = o.startTime
                )
            )
        }
        if (o.hasEnd()) {
            val endPoint = TrackPoint(
                lat = o.effectiveEndLat(),
                lng = o.effectiveEndLng(),
                ts = o.endTime
            )
            val last = list.lastOrNull()
            if (last == null || last.lat != endPoint.lat || last.lng != endPoint.lng) {
                list.add(endPoint)
            }
        }
        return list
    }

    private fun addRow(container: LinearLayout, left: String, right: String) {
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

        val tvLeft = TextView(this).apply {
            text = left
            textSize = 14f
            maxLines = 2
            setTextColor(colorSecondaryText)
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        val tvRight = TextView(this).apply {
            text = right
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(colorPrimaryText)
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(10)
            }
        }

        row.addView(tvLeft)
        row.addView(tvRight)
        container.addView(row)
    }

    private fun formatRelativeTime(ts: Long): String {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { timeInMillis = ts }
        val sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
        val dayDiff = now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR)

        val timePart = DateFormat.format("HH:mm", ts).toString()
        return when {
            sameYear && dayDiff == 0 -> "今天 $timePart"
            sameYear && dayDiff == 1 -> "昨天 $timePart"
            else -> DateFormat.format("MM/dd HH:mm", ts).toString()
        }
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