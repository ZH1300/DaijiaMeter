package com.example.daijiameter.tracking

import com.example.daijiameter.util.GeoUtils

object TrackingManager {

    data class TrackPoint(
        val lat: Double,
        val lng: Double,
        val ts: Long,
        val accuracy: Float = 0f
    )

    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile
    var gpsKm: Double = 0.0
        private set

    @Volatile
    var startTime: Long = 0L
        private set

    @Volatile
    var endTime: Long = 0L
        private set

    @Volatile
    private var waitBaseMillis: Long = 0L

    private var waitStart: Long = 0L

    private val track = mutableListOf<TrackPoint>()
    private var lastAccepted: TrackPoint? = null

    val isWaiting: Boolean
        get() = synchronized(this) { waitStart > 0L }

    val waitMillis: Long
        get() = synchronized(this) {
            waitBaseMillis + if (waitStart > 0L) System.currentTimeMillis() - waitStart else 0L
        }

    @Synchronized
    fun start() {
        isRunning = true
        gpsKm = 0.0
        startTime = System.currentTimeMillis()
        endTime = 0L
        waitBaseMillis = 0L
        waitStart = 0L
        track.clear()
        lastAccepted = null
    }

    @Synchronized
    fun finish() {
        if (waitStart > 0L) stopWait()
        endTime = System.currentTimeMillis()
        isRunning = false
    }

    @Synchronized
    fun reset() {
        isRunning = false
        gpsKm = 0.0
        startTime = 0L
        endTime = 0L
        waitBaseMillis = 0L
        waitStart = 0L
        track.clear()
        lastAccepted = null
    }

    @Synchronized
    fun startWait() {
        if (waitStart == 0L) waitStart = System.currentTimeMillis()
    }

    @Synchronized
    fun stopWait() {
        if (waitStart > 0L) {
            waitBaseMillis += System.currentTimeMillis() - waitStart
            waitStart = 0L
        }
    }

    fun elapsedMs(): Long {
        val start = startTime
        if (start == 0L) return 0L
        val end = if (endTime > 0L) endTime else System.currentTimeMillis()
        return (end - start).coerceAtLeast(0L)
    }

    fun trackSnapshot(): List<TrackPoint> = synchronized(this) { track.toList() }

    fun onLocation(lat: Double, lng: Double, accuracy: Float, ts: Long) {
        if (!isRunning) return
        if (accuracy > 50f) return

        synchronized(this) {
            val p = TrackPoint(lat, lng, ts, accuracy)
            val last = lastAccepted
            if (last != null) {
                val dist = GeoUtils.haversine(last.lat, last.lng, lat, lng)
                val dtSec = (ts - last.ts) / 1000.0
                if (dtSec > 0.0) {
                    val speedKmh = dist / (dtSec / 3600.0)
                    if (speedKmh > 120.0) return
                }
                if (dist < 0.005 && dtSec < 30.0) return
                gpsKm += dist
            }
            track.add(p)
            lastAccepted = p
        }
    }
}