package com.example.daijiameter

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.daijiameter.data.Template
import com.example.daijiameter.data.TemplateStore
import com.example.daijiameter.fare.FareEngine
import com.example.daijiameter.tracking.TrackingManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var btnStart: MaterialButton
    private lateinit var cardLiveStatus: MaterialCardView
    private lateinit var tvLiveTitle: TextView
    private lateinit var tvLiveInfo: TextView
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnStart = findViewById(R.id.btnStart)
        cardLiveStatus = findViewById(R.id.cardLiveStatus)
        tvLiveTitle = findViewById(R.id.tvLiveTitle)
        tvLiveInfo = findViewById(R.id.tvLiveInfo)

        btnStart.setOnClickListener { openTripOrResume() }
        cardLiveStatus.setOnClickListener { openTripOrResume() }

        findViewById<MaterialButton>(R.id.btnHistory).setOnClickListener {
            openTab(HistoryActivity::class.java)
        }
        findViewById<MaterialButton>(R.id.btnSettings).setOnClickListener {
            openTab(SettingsActivity::class.java)
        }

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNav)
        bottomNav.selectedItemId = R.id.nav_home
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> true
                R.id.nav_history -> {
                    openTab(HistoryActivity::class.java)
                    true
                }
                R.id.nav_settings -> {
                    openTab(SettingsActivity::class.java)
                    true
                }
                else -> false
            }
        }
    }

    private fun openTripOrResume() {
        val intent = Intent(this, TripActivity::class.java).apply {
            if (TrackingManager.isRunning) {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        }
        startActivity(intent)
    }

    private fun openTab(target: Class<*>) {
        val intent = Intent(this, target)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(intent)
        overridePendingTransition(0, 0)
        finish()
    }

    override fun onResume() {
        super.onResume()
        currentTemplate = TemplateStore.load(this)
        val t = currentTemplate
        val nameText =
            "${t.name} · 起步 ${formatNum(t.startPrice)} 元（含 ${formatNum(t.startKm)} 公里）"
        val nameView = findViewById<TextView>(R.id.tvTemplateName)
        if (nameView.text?.toString() != nameText) nameView.text = nameText

        val detailText = buildString {
            append("里程 ${formatNum(t.kmPrice)} 元/公里 · 免费等候 ${formatNum(t.freeWaitMin)} 分钟 · 等候 ${formatNum(t.waitPricePerMin)} 元/分钟\n")
            append("夜间加价：${if (t.nightEnabled) "${formatNum(t.nightSurcharge)} 元/单" else "未启用"}\n")
            append(
                "远途返程：${
                    if (t.longTripEnabled) {
                        "超 ${formatNum(t.longTripThresholdKm)} 公里后每 10 公里 +${formatNum(t.longTripPricePer10Km)} 元"
                    } else {
                        "未启用"
                    }
                }"
            )
        }
        val detailView = findViewById<TextView>(R.id.tvTemplateDetail)
        if (detailView.text?.toString() != detailText) detailView.text = detailText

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

    private fun refreshRunningState() {
        val running = TrackingManager.isRunning
        val paused = TrackingManager.isPaused
        val template = TrackingManager.templateSnapshot ?: currentTemplate

        val primary = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorPrimary,
            0xFFC25100.toInt()
        )
        val onPrimary = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOnPrimary,
            0xFFFFFFFF.toInt()
        )
        val primaryContainer = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorPrimaryContainer,
            0xFFFFDCC4.toInt()
        )
        val onPrimaryContainer = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOnPrimaryContainer,
            0xFF301400.toInt()
        )

        if (running) {
            cardLiveStatus.visibility = View.VISIBLE
            val km = TrackingManager.gpsKm
            val waitMin = TrackingManager.waitMillis / 60000.0
            val nightNow = isNightNow()
            val estimate = FareEngine.calculate(
                template = template,
                km = km,
                waitMin = waitMin,
                night = nightNow && template.nightEnabled,
                extraFee = 0.0,
                discount = 0.0
            )

            val title = if (paused) "行程已暂停" else "行程计费中"
            if (tvLiveTitle.text?.toString() != title) tvLiveTitle.text = title

            val info = String.format(
                Locale.US,
                "里程 %.2f 公里 · 时长 %s\n预计费用 ¥%.2f（未含附加费）",
                km,
                formatDuration(TrackingManager.elapsedMs()),
                estimate.total
            )
            if (tvLiveInfo.text?.toString() != info) tvLiveInfo.text = info

            if (paused) {
                val target = "已暂停 · 返回计费"
                if (btnStart.text?.toString() != target) {
                    styleStartButton(
                        text = target,
                        iconRes = R.drawable.ic_play,
                        bgColor = primaryContainer,
                        contentColor = onPrimaryContainer
                    )
                }
            } else {
                val target = "计费中 · 返回计费"
                if (btnStart.text?.toString() != target) {
                    styleStartButton(
                        text = target,
                        iconRes = R.drawable.ic_car,
                        bgColor = primary,
                        contentColor = onPrimary
                    )
                }
            }
        } else {
            cardLiveStatus.visibility = View.GONE
            val target = "开始计费"
            if (btnStart.text?.toString() != target) {
                styleStartButton(
                    text = target,
                    iconRes = R.drawable.ic_play,
                    bgColor = primary,
                    contentColor = onPrimary
                )
            }
        }
    }

    private fun styleStartButton(
        text: String,
        iconRes: Int,
        bgColor: Int,
        contentColor: Int
    ) {
        val stateList = ColorStateList.valueOf(contentColor)
        btnStart.text = text
        btnStart.textSize = if (text.length > 6) 17f else 18f
        btnStart.setIconResource(iconRes)
        btnStart.backgroundTintList = ColorStateList.valueOf(bgColor)
        btnStart.setTextColor(stateList)
        btnStart.iconTint = stateList
    }

    private fun isNightNow(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour >= 22 || hour < 6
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