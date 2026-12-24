package com.example.daijiameter

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import com.example.daijiameter.tracking.TrackingManager
import com.example.daijiameter.tracking.TrackingService
import java.util.Locale

class TripActivity : Activity() {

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

        findViewById<Button>(R.id.btnWait).setOnClickListener {
            if (TrackingManager.isWaiting) TrackingManager.stopWait() else TrackingManager.startWait()
            refresh()
        }

        findViewById<Button>(R.id.btnFinish).setOnClickListener {
            TrackingManager.finish()
            stopService(Intent(this, TrackingService::class.java))
            startActivity(Intent(this, BillActivity::class.java))
            finish()
        }

        findViewById<Button>(R.id.btnCancel).setOnClickListener {
            TrackingManager.reset()
            stopService(Intent(this, TrackingService::class.java))
            finish()
        }

        ensureStarted()
    }

    private fun ensureStarted() {
        if (!hasLocationPermission()) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                REQ_LOCATION
            )
            return
        }
        startTracking()
    }

    private fun startTracking() {
        if (!TrackingManager.isRunning) TrackingManager.start()
        startForegroundService(Intent(this, TrackingService::class.java))
    }

    private fun hasLocationPermission(): Boolean {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION && grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startTracking()
        } else {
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

    private fun refresh() {
        findViewById<TextView>(R.id.tvGpsKm).text =
            String.format(Locale.US, "%.2f km", TrackingManager.gpsKm)
        findViewById<TextView>(R.id.tvDuration).text =
            "时长 ${formatDuration(TrackingManager.elapsedMs())}"
        findViewById<TextView>(R.id.tvWait).text =
            "等候 ${formatDuration(TrackingManager.waitMillis)}"
        findViewById<Button>(R.id.btnWait).text =
            if (TrackingManager.isWaiting) "结束等候" else "开始等候"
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