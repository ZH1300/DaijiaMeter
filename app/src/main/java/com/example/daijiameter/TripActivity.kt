package com.example.daijiameter

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.daijiameter.tracking.TrackingManager
import com.example.daijiameter.tracking.TrackingService
import com.example.daijiameter.util.TripMapRenderer
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class TripActivity : AppCompatActivity() {

    private lateinit var mapView: WebView
    private var lastMapPayload: String? = null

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

        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener {
            finish()
        }

        setupMap()

        findViewById<MaterialButton>(R.id.btnWait).setOnClickListener {
            if (TrackingManager.isWaiting) TrackingManager.stopWait() else TrackingManager.startWait()
            refresh()
        }

        findViewById<MaterialButton>(R.id.btnFinish).setOnClickListener {
            TrackingManager.finish()
            stopService(Intent(this, TrackingService::class.java))
            startActivity(Intent(this, BillActivity::class.java))
            finish()
        }

        findViewById<MaterialButton>(R.id.btnCancel).setOnClickListener {
            TrackingManager.reset()
            stopService(Intent(this, TrackingService::class.java))
            finish()
        }

        ensureStarted()
    }

    private fun setupMap() {
        mapView = findViewById(R.id.mapView)
        mapView.setBackgroundColor(Color.TRANSPARENT)
        mapView.settings.javaScriptEnabled = true
        mapView.settings.domStorageEnabled = false
        mapView.settings.allowFileAccess = false
        mapView.settings.allowContentAccess = false
        mapView.loadDataWithBaseURL(
            "https://webrd01.is.autonavi.com/",
            TripMapRenderer.HTML,
            "text/html",
            "utf-8",
            null
        )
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
        if (!TrackingManager.isRunning) TrackingManager.start()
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
            startTracking()
        } else if (requestCode == REQ_LOCATION) {
            Toast.makeText(this, "需要定位权限才能记录里程", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(updater)
    }

    override fun onPause() {
        handler.removeCallbacks(updater)
        super.onPause()
    }

    override fun onDestroy() {
        try {
            mapView.destroy()
        } catch (e: Exception) {
            // ignore
        }
        super.onDestroy()
    }

    private fun refresh() {
        findViewById<TextView>(R.id.tvGpsKm).text =
            String.format(Locale.US, "%.2f km", TrackingManager.gpsKm)
        findViewById<TextView>(R.id.tvDuration).text =
            formatDuration(TrackingManager.elapsedMs())
        findViewById<TextView>(R.id.tvWait).text =
            formatDuration(TrackingManager.waitMillis)

        val btnWait = findViewById<MaterialButton>(R.id.btnWait)
        val tvStatus = findViewById<TextView>(R.id.tvStatus)
        val baseStatus = if (TrackingManager.isWaiting) "等候计时中" else "GPS 轨迹记录中"
        tvStatus.text = baseStatus + " · 防漂移校准已开启（拦截漂移 " + TrackingManager.filteredDriftCount + " 次）"

        btnWait.text = if (TrackingManager.isWaiting) "结束等候" else "开始等候"

        updateMapIfNeeded()
    }

    private fun updateMapIfNeeded() {
        val points = TrackingManager.mapTrackSnapshot()
        val cur = TrackingManager.lastPosition

        val arr = JSONArray()
        for (p in points) {
            arr.put(JSONArray().put(p.lat).put(p.lng))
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
        if (payload != lastMapPayload) {
            lastMapPayload = payload
            mapView.evaluateJavascript("window.updateTrip(" + payload + ")", null)
        }
    }

    private fun formatDuration(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
        } else {
            String.format(Locale.US, "%02d:%02d", m, sec)
        }
    }

    companion object {
        private const val REQ_LOCATION = 1001
    }
}