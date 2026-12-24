package com.example.daijiameter

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.daijiameter.data.OrderRecord
import com.example.daijiameter.data.OrderStore
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import java.text.SimpleDateFormat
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
                setTextColor(getColor(R.color.text_secondary))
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
        AlertDialog.Builder(this)
            .setTitle("清空历史记录")
            .setMessage("确定删除全部本地订单记录吗？")
            .setPositiveButton("清空") { _, _ ->
                OrderStore.clear(this)
                recreate()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showOrderDetail(o: OrderRecord) {
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
            .format(Date(o.createdAt))
        val msg = buildString {
            append("时间：$dateStr\n")
            append("模板：${o.template.name}\n")
            append("GPS里程：${String.format(Locale.US, "%.2f", o.gpsKm)} km\n")
            append("计费里程：${String.format(Locale.US, "%.2f", o.correctedKm)} km\n")
            append("轨迹点数：${o.track.size}\n\n")
            append(o.breakdownText)
        }
        AlertDialog.Builder(this)
            .setTitle(String.format(Locale.US, "订单详情 · ¥%.2f", o.total))
            .setMessage(msg)
            .setPositiveButton("关闭", null)
            .show()
    }

    private fun formatRelativeTime(ts: Long): String {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { timeInMillis = ts }
        val sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
        val dayDiff = now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR)

        val timePart = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(ts))
        return when {
            sameYear && dayDiff == 0 -> "今天 $timePart"
            sameYear && dayDiff == 1 -> "昨天 $timePart"
            else -> SimpleDateFormat("MM/dd HH:mm", Locale.CHINA).format(Date(ts))
        }
    }
}