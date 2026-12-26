package com.example.daijiameter.tracking

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import com.example.daijiameter.AppPrefs
import com.example.daijiameter.TripActivity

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
        if (intent == null && !TrackingManager.isRunning) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            startForegroundCompat()
        } catch (e: SecurityException) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!updatesRequested) {
            updatesRequested = true
            TrackingManager.seedFromLastKnown(this)

            try {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    2000L,
                    0f,
                    locationListener,
                    Looper.getMainLooper()
                )
            } catch (e: Exception) {
                // ignore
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
                // ignore
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        try {
            locationManager.removeUpdates(locationListener)
        } catch (e: Exception) {
            // ignore
        }
        if (TrackingManager.isRunning) {
            TrackingManager.pause()
        }
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 计费服务仍在运行时划掉最近任务，进程可能不会立刻退出，需要主动锁定日志入口。
        AppPrefs.setLogEntryUnlocked(applicationContext, false)
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat() {
        val openIntent = Intent(this, TripActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("代驾工具计费中")
            .setContentText("正在记录并校准 GPS 轨迹")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        val notification: Notification = builder.build()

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
