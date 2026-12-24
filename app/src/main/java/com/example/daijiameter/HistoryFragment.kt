package com.example.daijiameter

import android.graphics.Typeface
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.example.daijiameter.data.OrderRecord
import com.example.daijiameter.data.OrderStore
import com.example.daijiameter.fare.FareEngine
import com.example.daijiameter.tracking.TrackingManager.TrackPoint
import com.example.daijiameter.util.ReverseGeocoder
import com.example.daijiameter.util.TrackPreviewView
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
                tvStartName.text = if (sName.isNotBlank()) "起：$sName" else "起点：待解析地点"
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
            container.addView(itemView)
        }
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

    private fun showOrderDetail(o: OrderRecord) {
        val ctx = context ?: return
        val inflater = LayoutInflater.from(ctx)
        val dialogView = inflater.inflate(R.layout.dialog_order_detail, null)

        val tvTotal = dialogView.findViewById<TextView>(R.id.tvDetailTotal)
        val tvModeBadge = dialogView.findViewById<TextView>(R.id.tvDetailModeBadge)
        val tvSubtitle = dialogView.findViewById<TextView>(R.id.tvDetailSubtitle)
        val tvGpsKm = dialogView.findViewById<TextView>(R.id.tvDetailGpsKm)
        val tvBillKm = dialogView.findViewById<TextView>(R.id.tvDetailBillKm)
        val tvDuration = dialogView.findViewById<TextView>(R.id.tvDetailDuration)
        val tvWait = dialogView.findViewById<TextView>(R.id.tvDetailWait)
        val tvTrackCount = dialogView.findViewById<TextView>(R.id.tvDetailTrackCount)
        val tvMode = dialogView.findViewById<TextView>(R.id.tvDetailMode)

        val tvStartName = dialogView.findViewById<TextView>(R.id.tvDetailStartName)
        val tvStartCoord = dialogView.findViewById<TextView>(R.id.tvDetailStart)
        val tvEndName = dialogView.findViewById<TextView>(R.id.tvDetailEndName)
        val tvEndCoord = dialogView.findViewById<TextView>(R.id.tvDetailEnd)

        val trackPreview = dialogView.findViewById<TrackPreviewView>(R.id.trackPreviewView)
        val tvTrackSummary = dialogView.findViewById<TextView>(R.id.tvDetailTrackSummary)
        val breakdownContainer = dialogView.findViewById<LinearLayout>(R.id.detailBreakdownContainer)

        val dateStr = DateFormat.format("yyyy-MM-dd HH:mm", o.createdAt).toString()
        tvTotal.text = String.format(Locale.US, "¥ %.2f", o.total)
        tvSubtitle.text = "$dateStr · 计价模板：${o.template.name}"
        tvModeBadge.text = if (o.night) "夜间时段" else "白天时段"

        tvGpsKm.text = String.format(Locale.US, "%.2f 公里", o.gpsKm)
        tvBillKm.text = String.format(Locale.US, "%.2f 公里", o.correctedKm)

        val durationMs = (o.endTime - o.startTime).coerceAtLeast(0L)
        tvDuration.text = formatDuration(durationMs)
        tvWait.text = String.format(Locale.US, "%.1f 分钟", o.waitMin)
        tvTrackCount.text = "${o.effectiveRawTrackCount()} 个点"
        tvMode.text = if (o.night) "夜间时段" else "白天时段"

        val sLat = o.effectiveStartLat()
        val sLng = o.effectiveStartLng()
        val eLat = o.effectiveEndLat()
        val eLng = o.effectiveEndLng()

        var startName = o.startName
        if (startName.isBlank() && o.hasStart()) {
            startName = ReverseGeocoder.getCachedName(ctx, sLat, sLng)
        }

        var endName = o.endName
        if (endName.isBlank() && o.hasEnd()) {
            endName = ReverseGeocoder.getCachedName(ctx, eLat, eLng)
        }

        if (o.hasStart()) {
            tvStartName.text = if (startName.isNotBlank()) startName else "正在解析起点地点..."
            tvStartCoord.text = ReverseGeocoder.formatCoord(sLat, sLng)
        } else {
            tvStartName.text = "未记录起点"
            tvStartCoord.text = "无坐标数据"
        }

        if (o.hasEnd()) {
            tvEndName.text = if (endName.isNotBlank()) endName else "正在解析终点地点..."
            tvEndCoord.text = ReverseGeocoder.formatCoord(eLat, eLng)
        } else {
            tvEndName.text = "未记录终点"
            tvEndCoord.text = "无坐标数据"
        }

        val previewPoints = buildPreviewPoints(o)
        trackPreview.setTrack(previewPoints)

        tvTrackSummary.text = when {
            o.track.isNotEmpty() -> String.format(
                Locale.US,
                "已保留轨迹：原始采样 %d 个点，展示 %d 个点",
                o.effectiveRawTrackCount(),
                o.track.size
            )
            previewPoints.isNotEmpty() -> "仅保留起终点坐标，无中间轨迹点"
            else -> "本单未记录有效 GPS 轨迹"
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
            "起步价",
            "含 ${formatNum(o.template.startKm)} 公里",
            String.format(Locale.US, "¥ %.2f", b.start)
        )
        addRow(
            breakdownContainer,
            "超出里程费",
            String.format(Locale.US, "%.2f 公里 × ¥%.2f", overKm, o.template.kmPrice),
            String.format(Locale.US, "¥ %.2f", b.kmFee)
        )
        addRow(
            breakdownContainer,
            "等候费",
            String.format(
                Locale.US,
                "超出 %.1f 分钟 × ¥%.2f",
                extraWaitMin,
                o.template.waitPricePerMin
            ),
            String.format(Locale.US, "¥ %.2f", b.waitFee)
        )
        if (b.nightFee > 0.0) {
            addRow(
                breakdownContainer,
                "夜间加价",
                null,
                String.format(Locale.US, "¥ %.2f", b.nightFee)
            )
        }
        if (b.longTripFee > 0.0) {
            addRow(
                breakdownContainer,
                "远途返程费",
                "超 ${formatNum(o.template.longTripThresholdKm)} 公里部分",
                String.format(Locale.US, "¥ %.2f", b.longTripFee)
            )
        }
        if (b.extraFee > 0.0) {
            addRow(
                breakdownContainer,
                "路桥/停车等额外费",
                null,
                String.format(Locale.US, "¥ %.2f", b.extraFee)
            )
        }
        if (b.discount > 0.0) {
            addRow(
                breakdownContainer,
                "优惠/抹零",
                null,
                String.format(Locale.US, "-¥ %.2f", b.discount)
            )
        }

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setView(dialogView)
            .setPositiveButton("关闭", null)
            .create()

        dialog.setOnShowListener {
            val dm = resources.displayMetrics
            val maxW = (420f * dm.density).toInt()
            val minW = (280f * dm.density).toInt()
            val width = minOf((dm.widthPixels * 0.92f).toInt(), maxW).coerceAtLeast(minW)
            dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        dialog.setOnDismissListener {
            if (activeDialog === dialog) activeDialog = null
            listContainer?.post {
                if (isAdded && view != null) refreshList()
            }
        }

        activeDialog = dialog

        val appCtx = ctx.applicationContext
        if (o.hasStart() && startName.isBlank()) {
            ReverseGeocoder.resolve(appCtx, sLat, sLng) { resolved ->
                if (!isAdded) return@resolve
                val finalName = resolved.ifBlank { "未知地点" }
                if (dialog.isShowing && dialogView.isAttachedToWindow) {
                    tvStartName.text = finalName
                }
                if (resolved.isNotBlank()) {
                    OrderStore.updateLocationNames(
                        appCtx,
                        o.id,
                        startName = resolved,
                        endName = null
                    )
                }
            }
        }

        if (o.hasEnd() && endName.isBlank()) {
            ReverseGeocoder.resolve(appCtx, eLat, eLng) { resolved ->
                if (!isAdded) return@resolve
                val finalName = resolved.ifBlank { "未知地点" }
                if (dialog.isShowing && dialogView.isAttachedToWindow) {
                    tvEndName.text = finalName
                }
                if (resolved.isNotBlank()) {
                    OrderStore.updateLocationNames(
                        appCtx,
                        o.id,
                        startName = null,
                        endName = resolved
                    )
                }
            }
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
        val ctx = context ?: return
        val colorPrimaryText = MaterialColors.getColor(
            ctx,
            com.google.android.material.R.attr.colorOnSurface,
            0xFF221A15.toInt()
        )
        val colorSecondaryText = MaterialColors.getColor(
            ctx,
            com.google.android.material.R.attr.colorOnSurfaceVariant,
            0xFF5E534C.toInt()
        )

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }

        val leftBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                marginEnd = dp(12)
            }
        }

        leftBox.addView(TextView(ctx).apply {
            text = title
            textSize = 14f
            setTextColor(colorPrimaryText)
        })

        if (!formula.isNullOrBlank()) {
            leftBox.addView(TextView(ctx).apply {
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

        val tvRight = TextView(ctx).apply {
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