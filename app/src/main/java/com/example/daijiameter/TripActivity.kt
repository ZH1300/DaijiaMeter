package com.example.daijiameter

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.daijiameter.data.Template
import com.example.daijiameter.data.TemplateStore
import com.example.daijiameter.fare.FareEngine
import com.example.daijiameter.tracking.TrackingManager
import com.example.daijiameter.tracking.TrackingService
import com.example.daijiameter.util.DebugLog
import com.example.daijiameter.util.TripMapRenderer
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

class TripActivity : AppCompatActivity() {

    private lateinit var mapView: WebView
    private lateinit var toolbar: MaterialToolbar
    private lateinit var template: Template

    private var lastThemePayload: String? = null
    private var lastDataSignature: String? = null

    private val handler = Handler(Looper.getMainLooper())
    private val updater = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_trip)

        if (!TrackingManager.isRunning && TemplateStore.list(this).isEmpty()) {
            DebugLog.i(this, "Trip", "start blocked: no templates")
            Toast.makeText(this, "请先创建计费模板", Toast.LENGTH_SHORT).show()
            startActivity(
                Intent(this, TemplateEditActivity::class.java)
                    .putExtra(TemplateEditActivity.EXTRA_NEW_TEMPLATE, true)
            )
            finish()
            return
        }

        template = if (TrackingManager.isRunning) {
            TrackingManager.templateSnapshot ?: TemplateStore.load(this)
        } else {
            TemplateStore.load(this)
        }

        DebugLog.i(
            this,
            "Trip",
            "onCreate template=${template.name}, nightEnabled=${template.nightEnabled}, nightRange=${template.nightRangeText()}"
        )

        toolbar = findViewById(R.id.toolbar)
        toolbar.setNavigationOnClickListener { leaveTripWithHint() }
        toolbar.setOnMenuItemClickListener { item: MenuItem ->
            if (item.itemId == R.id.action_pause) {
                togglePause()
                true
            } else {
                false
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                leaveTripWithHint()
            }
        })

        setupMap()
        bindRuleCard()

        findViewById<MaterialButton>(R.id.btnWait).setOnClickListener {
            if (TrackingManager.isWaiting) {
                TrackingManager.stopWait()
                DebugLog.i(this, "Trip", "stop wait")
            } else {
                TrackingManager.startWait()
                DebugLog.i(this, "Trip", "start wait")
            }
            refresh()
        }

        findViewById<MaterialButton>(R.id.btnPause).setOnClickListener {
            togglePause()
        }

        findViewById<MaterialButton>(R.id.btnFinish).setOnClickListener {
            DebugLog.i(this, "Trip", "finish trip, km=${TrackingManager.gpsKm}")
            TrackingManager.finish()
            stopService(Intent(this, TrackingService::class.java))
            startActivity(Intent(this, BillActivity::class.java))
            finish()
        }

        findViewById<MaterialButton>(R.id.btnCancel).setOnClickListener {
            DebugLog.i(this, "Trip", "cancel trip")
            TrackingManager.reset()
            stopService(Intent(this, TrackingService::class.java))
            finish()
        }

        ensureStarted()
    }

    private fun leaveTripWithHint() {
        if (TrackingManager.isRunning) {
            DebugLog.i(this, "Trip", "leave trip with running state")
            Toast.makeText(
                this,
                "行程仍在计费中，可在首页点击「计费中」返回",
                Toast.LENGTH_SHORT
            ).show()
        }
        finish()
    }

    private fun setupMap() {
        mapView = findViewById(R.id.mapView)
        mapView.setBackgroundColor(Color.TRANSPARENT)
        mapView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        mapView.settings.javaScriptEnabled = true
        mapView.settings.domStorageEnabled = false
        mapView.settings.allowFileAccess = false
        mapView.settings.allowContentAccess = false
        mapView.settings.setSupportZoom(false)
        mapView.settings.builtInZoomControls = false
        mapView.settings.displayZoomControls = false
        mapView.overScrollMode = WebView.OVER_SCROLL_NEVER
        mapView.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                v.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        mapView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                lastThemePayload = null
                lastDataSignature = null
                pushTheme()
                pushTripData()
            }
        }
        mapView.loadDataWithBaseURL(
            "https://webrd01.is.autonavi.com/",
            TripMapRenderer.HTML,
            "text/html",
            "utf-8",
            null
        )
    }

    private fun bindRuleCard() {
        setTextIfChanged(R.id.tvRuleTitle, "计费规则 · ${template.name}")
        setTextIfChanged(
            R.id.tvRuleStart,
            "起步价（含 ${formatNum(template.startKm)} 公里）"
        )

        val startPriceText = if (template.nightEnabled) {
            "白 ¥${formatNum(template.dayStartPrice)} · 夜 ¥${formatNum(template.nightStartPrice)}"
        } else {
            "¥${formatNum(template.dayStartPrice)}"
        }
        setTextIfChanged(R.id.tvRuleStartPrice, startPriceText)

        val kmPriceText = if (template.nightEnabled) {
            "白 ¥${formatNum(template.dayKmPrice)} · 夜 ¥${formatNum(template.nightKmPrice)}"
        } else {
            "¥${formatNum(template.dayKmPrice)}"
        }
        setTextIfChanged(R.id.tvRuleKmPrice, kmPriceText)
        setTextIfChanged(R.id.tvRuleWaitPrice, "¥${formatNum(template.waitPricePerMin)}")
    }

    private fun togglePause() {
        if (TrackingManager.isPaused) {
            TrackingManager.resume()
            DebugLog.i(this, "Trip", "resume billing")
        } else {
            TrackingManager.pause()
            DebugLog.i(this, "Trip", "pause billing")
        }
        refresh()
    }

    private fun ensureStarted() {
        if (!hasLocationPermission()) {
            val perms = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            requestPermissions(perms.toTypedArray(), REQ_LOCATION)
            return
        }
        startTracking()
    }

    private fun startTracking() {
        if (!TrackingManager.isRunning) {
            TrackingManager.start()
            TrackingManager.setTemplate(template)
            TrackingManager.seedFromLastKnown(this)
            DebugLog.i(
                this,
                "Trip",
                "start tracking template=${template.name}, templateId=${template.id}"
            )
            if (AppPrefs.isVoiceEnabled(this)) {
                Toast.makeText(this, "已开始计费，正在记录轨迹", Toast.LENGTH_SHORT).show()
            }
        } else if (TrackingManager.templateSnapshot == null) {
            TrackingManager.setTemplate(template)
        }
        ContextCompat.startForegroundService(this, Intent(this, TrackingService::class.java))
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION && hasLocationPermission()) {
            DebugLog.i(this, "Trip", "location permission granted")
            startTracking()
        } else if (requestCode == REQ_LOCATION) {
            DebugLog.e(this, "Trip", "location permission denied")
            Toast.makeText(this, "需要定位权限才能记录里程与轨迹", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        if (AppPrefs.isKeepScreenOn(this)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        if (::mapView.isInitialized) {
            mapView.onResume()
        }
        handler.post(updater)
    }

    override fun onPause() {
        handler.removeCallbacks(updater)
        if (::mapView.isInitialized) {
            mapView.onPause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        DebugLog.i(this, "Trip", "onDestroy")
        try {
            mapView.stopLoading()
            mapView.removeAllViews()
            mapView.destroy()
        } catch (e: Exception) {
            // ignore
        }
        super.onDestroy()
    }

    private fun refresh() {
        val km = TrackingManager.gpsKm
        val waitMin = TrackingManager.waitMillis / 60000.0
        val nightNow = isNightNow()
        val estimate = FareEngine.calculate(
            template = template,
            km = km,
            waitMin = waitMin,
            night = nightNow,
            extraFee = 0.0,
            discount = 0.0
        )

        setTextIfChanged(
            R.id.tvDuration,
            formatDuration(TrackingManager.elapsedMs(), forceHours = true)
        )
        setTextIfChanged(R.id.tvGpsKm, String.format(Locale.US, "%.2f 公里", km))
        setTextIfChanged(R.id.tvEstimateFare, String.format(Locale.US, "¥%.2f", estimate.total))
        setTextIfChanged(
            R.id.tvWaitInfo,
            "等候时长：${formatDuration(TrackingManager.waitMillis, forceHours = false)}"
        )

        val btnWait = findViewById<MaterialButton>(R.id.btnWait)
        val waitText = if (TrackingManager.isWaiting) "结束等候" else "开始等候"
        if (btnWait.text?.toString() != waitText) {
            btnWait.text = waitText
        }

        val btnPause = findViewById<MaterialButton>(R.id.btnPause)
        val pauseMenuItem = toolbar.menu.findItem(R.id.action_pause)

        if (TrackingManager.isPaused) {
            val pauseText = "继续计费"
            if (btnPause.text?.toString() != pauseText) {
                btnPause.text = pauseText
                btnPause.setIconResource(R.drawable.ic_play)
            }
            pauseMenuItem?.title = "继续"
            setTextIfChanged(
                R.id.tvStatus,
                "计费已暂停 · 已拦截漂移 ${TrackingManager.filteredDriftCount} 次"
            )
        } else {
            val pauseText = "暂停计费"
            if (btnPause.text?.toString() != pauseText) {
                btnPause.text = pauseText
                btnPause.setIconResource(R.drawable.ic_pause)
            }
            pauseMenuItem?.title = "暂停"
            val mode = if (TrackingManager.isWaiting) "等候计时中" else "GPS 轨迹记录中"
            setTextIfChanged(
                R.id.tvStatus,
                "$mode · 已拦截漂移 ${TrackingManager.filteredDriftCount} 次"
            )
        }

        pushTheme()
        pushTripData()
    }

    private fun setTextIfChanged(id: Int, text: String) {
        val tv = findViewById<TextView>(id)
        if (tv.text?.toString() != text) {
            tv.text = text
        }
    }

    private fun isNightNow(): Boolean {
        val cal = Calendar.getInstance()
        return FareEngine.isNight(
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            template
        )
    }

    private fun pushTheme() {
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        val bgColor = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorSurfaceVariant,
            0xFFF4E8E0.toInt()
        )
        val outlineVariant = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOutlineVariant,
            0xFFE2D3C9.toInt()
        )
        val primary = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorPrimary,
            0xFFC25100.toInt()
        )
        val onSurfaceVariant = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOnSurfaceVariant,
            0xFF5E534C.toInt()
        )
        val surface = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorSurface,
            0xFFFFF9F5.toInt()
        )

        val jsonObj = JSONObject().apply {
            put("dark", dark)
            put("bg", colorHex(bgColor))
            put("grid", rgba(outlineVariant, if (dark) 0.7f else 0.8f))
            put("line", colorHex(primary))
            put("start", if (dark) "#6DD58C" else "#1E8E3E")
            put("end", colorHex(primary))
            put("text", colorHex(onSurfaceVariant))
            put("markerRing", colorHex(surface))
            put("accentSoft", rgba(primary, 0.18f))
            put("tileOverlay", if (dark) "rgba(18,14,11,0.48)" else "rgba(0,0,0,0)")
        }

        val payload = jsonObj.toString()
        if (payload != lastThemePayload) {
            lastThemePayload = payload
            mapView.evaluateJavascript("window.setTheme($payload)", null)
        }
    }

    private fun pushTripData() {
        val points = TrackingManager.mapTrackSnapshot()
        val cur = TrackingManager.lastPosition

        val sig = "${points.size}|${points.firstOrNull()?.ts}|${points.lastOrNull()?.ts}|" +
            "${points.count { it.segmentStart }}|${cur?.ts}|${cur?.accuracy}"
        if (sig == lastDataSignature) return
        lastDataSignature = sig

        val arr = JSONArray()
        for (p in points) {
            arr.put(
                JSONArray()
                    .put(p.lat)
                    .put(p.lng)
                    .put(if (p.segmentStart) 1 else 0)
            )
        }

        val root = JSONObject().apply {
            put("track", arr)
            if (cur != null) {
                put("current", JSONObject().put("lat", cur.lat).put("lng", cur.lng))
                put("accuracy", cur.accuracy.toDouble())
            } else {
                put("current", JSONObject.NULL)
                put("accuracy", 0.0)
            }
        }

        val payload = root.toString()
        mapView.evaluateJavascript("window.updateTrip($payload)", null)
    }

    private fun colorHex(color: Int): String =
        String.format(Locale.US, "#%06X", 0xFFFFFF and color)

    private fun rgba(color: Int, alpha: Float): String {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return String.format(Locale.US, "rgba(%d,%d,%d,%.2f)", r, g, b, alpha)
    }

    private fun formatDuration(ms: Long, forceHours: Boolean): String {
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (forceHours || h > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    private fun formatNum(v: Double): String {
        return if (v % 1.0 == 0.0) {
            v.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", v)
        }
    }

    companion object {
        private const val REQ_LOCATION = 1001
    }
}