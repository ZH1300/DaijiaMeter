package com.example.daijiameter

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.example.daijiameter.data.Template
import com.example.daijiameter.data.TemplateStore
import com.example.daijiameter.fare.FareEngine
import com.example.daijiameter.tracking.TrackingManager
import com.example.daijiameter.util.DebugLog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import java.util.Calendar
import java.util.Locale

class HomeFragment : Fragment() {

    private var btnStart: MaterialButton? = null
    private var cardLiveStatus: MaterialCardView? = null
    private var tvLiveTitle: TextView? = null
    private var tvLiveInfo: TextView? = null
    private var tvTemplateName: TextView? = null
    private var tvTemplateDetail: TextView? = null

    private var currentTemplate: Template = Template()

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refreshRunningState()
            if (TrackingManager.isRunning) {
                handler.postDelayed(this, 500)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_home, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        btnStart = view.findViewById(R.id.btnStart)
        cardLiveStatus = view.findViewById(R.id.cardLiveStatus)
        tvLiveTitle = view.findViewById(R.id.tvLiveTitle)
        tvLiveInfo = view.findViewById(R.id.tvLiveInfo)
        tvTemplateName = view.findViewById(R.id.tvTemplateName)
        tvTemplateDetail = view.findViewById(R.id.tvTemplateDetail)

        btnStart?.setOnClickListener { openTripOrResume() }
        cardLiveStatus?.setOnClickListener { openTripOrResume() }

        view.findViewById<MaterialButton>(R.id.btnHistory).setOnClickListener {
            (activity as? MainActivity)?.selectTab(R.id.nav_history)
        }
        view.findViewById<MaterialButton>(R.id.btnSettings).setOnClickListener {
            (activity as? MainActivity)?.selectTab(R.id.nav_settings)
        }
        view.findViewById<View>(R.id.cardTemplate).setOnClickListener {
            val ctx = context ?: return@setOnClickListener
            if (TemplateStore.list(ctx).isEmpty()) {
                DebugLog.i(ctx, "Home", "template card click, no templates, open create")
                startActivity(
                    Intent(ctx, TemplateEditActivity::class.java)
                        .putExtra(TemplateEditActivity.EXTRA_NEW_TEMPLATE, true)
                )
            } else {
                (activity as? MainActivity)?.selectTab(R.id.nav_settings)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val ctx = context ?: return
        val hasTemplate = TemplateStore.list(ctx).isNotEmpty()
        currentTemplate = if (hasTemplate) TemplateStore.load(ctx) else Template()
        loadTemplateSummary(hasTemplate)

        refreshRunningState()
        handler.removeCallbacks(ticker)
        if (TrackingManager.isRunning) {
            handler.post(ticker)
        }
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onDestroyView() {
        handler.removeCallbacks(ticker)
        btnStart = null
        cardLiveStatus = null
        tvLiveTitle = null
        tvLiveInfo = null
        tvTemplateName = null
        tvTemplateDetail = null
        super.onDestroyView()
    }

    private fun loadTemplateSummary(hasTemplate: Boolean) {
        val nameView = tvTemplateName ?: return
        val detailView = tvTemplateDetail ?: return

        if (!hasTemplate) {
            nameView.text = "未配置计费模板"
            detailView.text = "点击前往创建计费模板"
            return
        }

        val t = currentTemplate
        nameView.text = t.name

        detailView.text = buildString {
            append(
                "白天：起步 ¥${formatNum(t.dayStartPrice)}（含 ${formatNum(t.startKm)} 公里）· 里程 ¥${formatNum(t.dayKmPrice)}/公里\n"
            )
            if (t.nightEnabled) {
                append(
                    "夜间（${t.nightRangeText()}）：起步 ¥${formatNum(t.nightStartPrice)} · 里程 ¥${formatNum(t.nightKmPrice)}/公里\n"
                )
            } else {
                append("夜间：未启用差异化计费\n")
            }
            append(
                "等候：免费 ${formatNum(t.freeWaitMin)} 分钟，之后 ¥${formatNum(t.waitPricePerMin)}/分钟"
            )
            if (t.longTripEnabled) {
                append(
                    " · 远途：超 ${formatNum(t.longTripThresholdKm)} 公里每 10 公里 +¥${formatNum(t.longTripPricePer10Km)}"
                )
            }
        }
    }

    private fun openTripOrResume() {
        val ctx = context ?: return
        if (TemplateStore.list(ctx).isEmpty()) {
            DebugLog.i(ctx, "Home", "start trip blocked: no templates")
            Toast.makeText(ctx, "请先创建计费模板", Toast.LENGTH_SHORT).show()
            startActivity(
                Intent(ctx, TemplateEditActivity::class.java)
                    .putExtra(TemplateEditActivity.EXTRA_NEW_TEMPLATE, true)
            )
            return
        }
        val intent = Intent(ctx, TripActivity::class.java).apply {
            if (TrackingManager.isRunning) {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        }
        startActivity(intent)
    }

    private fun refreshRunningState() {
        val ctx = context ?: return
        val btn = btnStart ?: return
        val card = cardLiveStatus ?: return
        val titleView = tvLiveTitle ?: return
        val infoView = tvLiveInfo ?: return

        val running = TrackingManager.isRunning
        val paused = TrackingManager.isPaused
        val template = TrackingManager.templateSnapshot ?: currentTemplate

        val primary = MaterialColors.getColor(
            ctx,
            com.google.android.material.R.attr.colorPrimary,
            0xFFC25100.toInt()
        )
        val onPrimary = MaterialColors.getColor(
            ctx,
            com.google.android.material.R.attr.colorOnPrimary,
            0xFFFFFFFF.toInt()
        )
        val primaryContainer = MaterialColors.getColor(
            ctx,
            com.google.android.material.R.attr.colorPrimaryContainer,
            0xFFFFDCC4.toInt()
        )
        val onPrimaryContainer = MaterialColors.getColor(
            ctx,
            com.google.android.material.R.attr.colorOnPrimaryContainer,
            0xFF301400.toInt()
        )

        if (running) {
            card.visibility = View.VISIBLE
            val km = TrackingManager.gpsKm
            val waitMin = TrackingManager.waitMillis / 60000.0
            val nightNow = isNightNow(template)
            val estimate = FareEngine.calculate(
                template = template,
                km = km,
                waitMin = waitMin,
                night = nightNow,
                extraFee = 0.0,
                discount = 0.0
            )

            val title = if (paused) "行程已暂停" else "行程计费中"
            if (titleView.text?.toString() != title) titleView.text = title

            val info = String.format(
                Locale.US,
                "里程 %.2f 公里 · 时长 %s\n预计费用 ¥%.2f（未含附加费）",
                km,
                formatDuration(TrackingManager.elapsedMs()),
                estimate.total
            )
            if (infoView.text?.toString() != info) infoView.text = info

            if (paused) {
                val target = "已暂停 · 返回计费"
                if (btn.text?.toString() != target) {
                    styleStartButton(
                        btn = btn,
                        text = target,
                        iconRes = R.drawable.ic_play,
                        bgColor = primaryContainer,
                        contentColor = onPrimaryContainer
                    )
                }
            } else {
                val target = "计费中 · 返回计费"
                if (btn.text?.toString() != target) {
                    styleStartButton(
                        btn = btn,
                        text = target,
                        iconRes = R.drawable.ic_car,
                        bgColor = primary,
                        contentColor = onPrimary
                    )
                }
            }
        } else {
            card.visibility = View.GONE
            val target = "开始计费"
            if (btn.text?.toString() != target) {
                styleStartButton(
                    btn = btn,
                    text = target,
                    iconRes = R.drawable.ic_play,
                    bgColor = primary,
                    contentColor = onPrimary
                )
            }
        }
    }

    private fun styleStartButton(
        btn: MaterialButton,
        text: String,
        iconRes: Int,
        bgColor: Int,
        contentColor: Int
    ) {
        val stateList = ColorStateList.valueOf(contentColor)
        btn.text = text
        btn.textSize = if (text.length > 6) 17f else 18f
        btn.setIconResource(iconRes)
        btn.backgroundTintList = ColorStateList.valueOf(bgColor)
        btn.setTextColor(stateList)
        btn.iconTint = stateList
    }

    private fun isNightNow(template: Template): Boolean {
        val cal = Calendar.getInstance()
        return FareEngine.isNight(
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            template
        )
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
}