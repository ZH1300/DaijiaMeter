package com.example.daijiameter

import android.app.AlertDialog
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
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Calendar
import java.util.Date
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
                        "%.1f 公里 · %d 分钟",
                        o.correctedKm,
                        durationMin
                    )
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
        val tvWaitPoints = dialogView.findViewById<TextView>(R.id.tvDetailWaitPoints)
        val breakdownContainer = dialogView.findViewById<LinearLayout>(R.id.detailBreakdownContainer)

        val dateStr = DateFormat.format("yyyy-MM-dd HH:mm", o.createdAt).toString()
        tvTotal.text = String.format(Locale.US, "¥ %.2f", o.total)
        tvSubtitle.text = "$dateStr · 模板：${o.template.name}"

        tvGpsKm.text = String.format(Locale.US, "%.2f km", o.gpsKm)
        tvBillKm.text = String.format(Locale.US, "%.2f km", o.correctedKm)
        val durationMs = (o.endTime - o.startTime).coerceAtLeast(0L)
        tvDuration.text = formatDuration(durationMs)
        tvWaitPoints.text = String.format(
            Locale.US,
            "%.1f 分钟 / %d 点",
            o.waitMin,
            o.track.size
        )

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
        addRow(
            breakdownContainer,
            "起步价（含 ${formatNum(o.template.startKm)} km）",
            String.format(Locale.US, "¥ %.2f", b.start)
        )
        addRow(
            breakdownContainer,
            String.format(Locale.US, "超出里程费（%.2f km × ¥%.2f）", overKm, o.template.kmPrice),
            String.format(Locale.US, "¥ %.2f", b.kmFee)
        )
        addRow(
            breakdownContainer,
            "等候费（${formatNum(o.waitMin)} 分钟）",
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

        MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .setPositiveButton("关闭", null)
            .show()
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