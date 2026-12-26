package com.example.daijiameter

import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.example.daijiameter.data.OrderRecord
import com.example.daijiameter.data.OrderStore
import com.example.daijiameter.util.DebugLog
import com.example.daijiameter.util.ReverseGeocoder
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Calendar
import java.util.Locale

class HistoryFragment : Fragment() {

    private var toolbar: MaterialToolbar? = null
    private var tvSummaryCount: TextView? = null
    private var tvSummaryTotal: TextView? = null
    private var listContainer: LinearLayout? = null
    private var activeDialog: AlertDialog? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_history, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        toolbar = view.findViewById(R.id.toolbar)
        tvSummaryCount = view.findViewById(R.id.tvSummaryCount)
        tvSummaryTotal = view.findViewById(R.id.tvSummaryTotal)
        listContainer = view.findViewById(R.id.listContainer)

        toolbar?.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_clear) {
                confirmClear()
                true
            } else {
                false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshList()
    }

    override fun onDestroyView() {
        activeDialog?.dismiss()
        activeDialog = null
        toolbar = null
        tvSummaryCount = null
        tvSummaryTotal = null
        listContainer = null
        super.onDestroyView()
    }

    private fun refreshList() {
        val ctx = context ?: return
        val container = listContainer ?: return
        val countView = tvSummaryCount ?: return
        val totalView = tvSummaryTotal ?: return

        val orders = OrderStore.load(ctx).sortedByDescending { it.createdAt }

        countView.text = "${orders.size} 单"
        totalView.text = String.format(Locale.US, "¥ %.2f", orders.sumOf { it.total })

        container.removeAllViews()

        if (orders.isEmpty()) {
            val tv = TextView(ctx).apply {
                text = "暂无历史记录"
                textSize = 15f
                setPadding(0, dp(32), 0, dp(32))
                setTextColor(
                    MaterialColors.getColor(
                        ctx,
                        com.google.android.material.R.attr.colorOnSurfaceVariant,
                        0xFF5E534C.toInt()
                    )
                )
            }
            container.addView(tv)
            return
        }

        val inflater = LayoutInflater.from(ctx)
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

            val sLat = o.effectiveStartLat()
            val sLng = o.effectiveStartLng()
            val eLat = o.effectiveEndLat()
            val eLng = o.effectiveEndLng()

            val sName = o.startName.ifBlank {
                if (o.hasStart()) ReverseGeocoder.getCachedName(ctx, sLat, sLng) else ""
            }
            val eName = o.endName.ifBlank {
                if (o.hasEnd()) ReverseGeocoder.getCachedName(ctx, eLat, eLng) else ""
            }

            val tvStartName = itemView.findViewById<TextView>(R.id.tvOrderRouteStart)
            val tvStartCoord = itemView.findViewById<TextView>(R.id.tvOrderStartCoord)
            val tvEndName = itemView.findViewById<TextView>(R.id.tvOrderRouteEnd)
            val tvEndCoord = itemView.findViewById<TextView>(R.id.tvOrderEndCoord)

            if (o.hasStart()) {
                tvStartName.text = if (sName.isNotBlank()) "起：${sName}" else "起点：待解析地点"
                tvStartCoord.text = ReverseGeocoder.formatCoord(sLat, sLng)
                tvStartCoord.visibility = View.VISIBLE
            } else {
                tvStartName.text = "起点：未记录"
                tvStartCoord.visibility = View.GONE
            }

            if (o.hasEnd()) {
                tvEndName.text = if (eName.isNotBlank()) "终：$eName" else "终点：待解析地点"
                tvEndCoord.text = ReverseGeocoder.formatCoord(eLat, eLng)
                tvEndCoord.visibility = View.VISIBLE
            } else {
                tvEndName.text = "终点：未记录"
                tvEndCoord.visibility = View.GONE
            }

            itemView.findViewById<TextView>(R.id.tvOrderTrackTag).text =
                if (o.track.isNotEmpty()) {
                    "轨迹 ${o.effectiveRawTrackCount()} 点"
                } else {
                    "无轨迹"
                }

            itemView.setOnClickListener { showOrderDetail(o) }
            itemView.setOnLongClickListener {
                confirmDeleteOrder(o)
                true
            }
            container.addView(itemView)
        }
    }

    private fun showOrderDetail(o: OrderRecord) {
        val ctx = context ?: return
        DebugLog.i(ctx, "History", "open order detail id=${o.id}, total=${o.total}")
        try {
            val intent = Intent(ctx, OrderDetailActivity::class.java).apply {
                putExtra(OrderDetailActivity.EXTRA_ORDER_ID, o.id)
            }
            startActivity(intent)
        } catch (e: Exception) {
            DebugLog.e(ctx, "History", "open order detail failed", e)
            Toast.makeText(ctx, "无法打开订单详情", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmDeleteOrder(o: OrderRecord) {
        val ctx = context ?: return
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle("删除订单")
            .setMessage(
                String.format(
                    Locale.US,
                    "确定删除这笔 ¥%.2f 的订单记录吗？此操作不可恢复。",
                    o.total
                )
            )
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                OrderStore.deleteById(ctx, o.id)
                refreshList()
                Toast.makeText(ctx, "已删除订单", Toast.LENGTH_SHORT).show()
            }
            .create()
        dialog.setOnDismissListener {
            if (activeDialog === dialog) activeDialog = null
        }
        activeDialog = dialog
        dialog.show()
    }

    private fun confirmClear() {
        val ctx = context ?: return
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle("清空历史记录")
            .setMessage("确定删除全部本地订单记录吗？此操作不可恢复。")
            .setNegativeButton("取消", null)
            .setPositiveButton("清空") { _, _ ->
                OrderStore.clear(ctx)
                refreshList()
            }
            .create()
        dialog.setOnDismissListener {
            if (activeDialog === dialog) activeDialog = null
        }
        activeDialog = dialog
        dialog.show()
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

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}