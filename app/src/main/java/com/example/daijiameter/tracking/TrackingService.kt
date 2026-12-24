package com.example.daijiameter.tracking

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper

class TrackingService : Service() {

    private lateinit var locationManager: LocationManager
    private var updatesRequested = false

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val acc = if (location.hasAccuracy()) location.accuracy else 999f
            val speed = if (location.hasSpeed()) location.speed else -1f
            val isGps = location.provider == LocationManager.GPS_PROVIDER
            TrackingManager.onLocation(
                lat = location.latitude,
                lng = location.longitude,
                accuracy = acc,
                ts = location.time,
                speedMps = speed,
                isGps = isGps
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()

        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!updatesRequested) {
            updatesRequested = true
            seedFromLastKnown()

            try {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    3000L,
                    0f,
                    locationListener,
                    Looper.getMainLooper()
                )
            } catch (e: Exception) {
                // 忽略单 provider 不可用
            }
            try {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    5000L,
                    0f,
                    locationListener,
                    Looper.getMainLooper()
                )
            } catch (e: Exception) {
                // 忽略单 provider 不可用
            }
        }

        return START_STICKY
    }

    private fun seedFromLastKnown() {
        try {
            val now = System.currentTimeMillis()
            val lastGps = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val lastNet = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            val best = listOfNotNull(lastGps, lastNet)
                .filter { now - it.time <= 60_000L }
                .maxByOrNull { it.time }
                ?: return
            val acc = if (best.hasAccuracy()) best.accuracy else 30f
            TrackingManager.seed(best.latitude, best.longitude, acc, best.time)
        } catch (e: SecurityException) {
            // 无权限时不做种子锚点
        } catch (e: Exception) {
            // ignore
        }
    }

    override fun onDestroy() {
        try {
            locationManager.removeUpdates(locationListener)
        } catch (e: Exception) {
            // ignore
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat() {
        val notification: Notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("代驾计价中")
            .setContentText("正在记录并校准 GPS 轨迹")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "代驾定位",
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "daijia_tracking"
        private const val NOTIFICATION_ID = 1001
    }
}