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
    var isPaused: Boolean = false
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
    var lastPosition: TrackPoint? = null
        private set

    @Volatile
    var filteredDriftCount: Int = 0
        private set

    @Volatile
    private var waitBaseMillis: Long = 0L

    private var waitStart: Long = 0L
    private var pauseStart: Long = 0L
    private var totalPausedMs: Long = 0L

    private val track = mutableListOf<TrackPoint>()

    private var anchorPoint: TrackPoint? = null
    private var prevAnchor: TrackPoint? = null
    private var pendingPoint: TrackPoint? = null
    private var lastProcessedTs: Long = 0L

    val isWaiting: Boolean
        get() = synchronized(this) { waitStart > 0L }

    val waitMillis: Long
        get() = synchronized(this) {
            waitBaseMillis + if (waitStart > 0L) System.currentTimeMillis() - waitStart else 0L
        }

    @Synchronized
    fun start() {
        isRunning = true
        isPaused = false
        gpsKm = 0.0
        startTime = System.currentTimeMillis()
        endTime = 0L
        waitBaseMillis = 0L
        waitStart = 0L
        pauseStart = 0L
        totalPausedMs = 0L
        lastPosition = null
        filteredDriftCount = 0
        track.clear()
        anchorPoint = null
        prevAnchor = null
        pendingPoint = null
        lastProcessedTs = 0L
    }

    @Synchronized
    fun seed(lat: Double, lng: Double, accuracy: Float, ts: Long) {
        if (!isRunning || anchorPoint != null) return
        if (accuracy > 50f || accuracy <= 0f) return
        val p = TrackPoint(lat, lng, ts, accuracy)
        anchorPoint = p
        lastPosition = p
        track.add(p)
    }

    @Synchronized
    fun pause() {
        if (!isRunning || isPaused) return
        isPaused = true
        pauseStart = System.currentTimeMillis()
    }

    @Synchronized
    fun resume() {
        if (!isRunning || !isPaused) return
        val now = System.currentTimeMillis()
        if (pauseStart > 0L) {
            totalPausedMs += (now - pauseStart).coerceAtLeast(0L)
        }
        pauseStart = 0L
        isPaused = false
    }

    @Synchronized
    fun finish() {
        if (waitStart > 0L) stopWait()
        if (isPaused && pauseStart > 0L) {
            totalPausedMs += (System.currentTimeMillis() - pauseStart).coerceAtLeast(0L)
            pauseStart = 0L
            isPaused = false
        }
        endTime = System.currentTimeMillis()
        isRunning = false
    }

    @Synchronized
    fun reset() {
        isRunning = false
        isPaused = false
        gpsKm = 0.0
        startTime = 0L
        endTime = 0L
        waitBaseMillis = 0L
        waitStart = 0L
        pauseStart = 0L
        totalPausedMs = 0L
        lastPosition = null
        filteredDriftCount = 0
        track.clear()
        anchorPoint = null
        prevAnchor = null
        pendingPoint = null
        lastProcessedTs = 0L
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
        val now = if (endTime > 0L) endTime else System.currentTimeMillis()
        val currentPause = if (isPaused && pauseStart > 0L) {
            (now - pauseStart).coerceAtLeast(0L)
        } else {
            0L
        }
        return (now - start - totalPausedMs - currentPause).coerceAtLeast(0L)
    }

    fun trackSnapshot(): List<TrackPoint> = synchronized(this) { track.toList() }

    fun mapTrackSnapshot(): List<TrackPoint> = synchronized(this) {
        if (track.size <= 200) return track.toList()
        val step = track.size / 200.0
        val result = ArrayList<TrackPoint>(200)
        var i = 0.0
        while (i < track.size) {
            result.add(track[i.toInt().coerceAtMost(track.size - 1)])
            i += step
        }
        val last = track.last()
        if (result.lastOrNull()?.ts != last.ts) result.add(last)
        result
    }

    @Synchronized
    fun onLocation(
        lat: Double,
        lng: Double,
        accuracy: Float,
        ts: Long,
        speedMps: Float = -1f,
        isGps: Boolean = true
    ) {
        if (!isRunning || isPaused) return

        if (accuracy <= 0f || accuracy > 50f) {
            filteredDriftCount++
            return
        }
        if (!isGps && accuracy > 25f) {
            filteredDriftCount++
            return
        }
        if (ts <= lastProcessedTs) return
        lastProcessedTs = ts

        val curr = TrackPoint(lat, lng, ts, accuracy)
        lastPosition = curr

        val anchor = anchorPoint
        if (anchor == null) {
            anchorPoint = curr
            track.add(curr)
            return
        }

        val dtSec = (ts - anchor.ts) / 1000.0
        if (dtSec < 1.0) return

        val rawDistM = GeoUtils.haversine(anchor.lat, anchor.lng, lat, lng) * 1000.0
        val anchorAcc = if (anchor.accuracy > 0f) anchor.accuracy else 20f
        val avgAcc = (anchorAcc + accuracy) / 2f
        val noiseRadiusM = (avgAcc * 1.4).coerceIn(15.0, 45.0)

        val speedKmh = (rawDistM / dtSec) * 3.6
        if (speedKmh > 130.0) {
            filteredDriftCount++
            return
        }

        if (speedMps in 0f..0.25f && rawDistM < noiseRadiusM * 1.5) {
            filteredDriftCount++
            return
        }

        if (rawDistM < noiseRadiusM) {
            filteredDriftCount++
            return
        }

        val prev = prevAnchor
        if (pendingPoint == null && prev != null) {
            val backDistM = GeoUtils.haversine(prev.lat, prev.lng, lat, lng) * 1000.0
            if (backDistM < noiseRadiusM * 1.2) {
                filteredDriftCount++
                return
            }
        }

        val pending = pendingPoint
        if (pending == null) {
            pendingPoint = curr
            return
        }

        val dtPendingSec = (ts - pending.ts) / 1000.0
        if (dtPendingSec < 1.0) return

        val stepPendingM = GeoUtils.haversine(pending.lat, pending.lng, lat, lng) * 1000.0
        val pendingSpeedKmh = (stepPendingM / dtPendingSec) * 3.6
        if (pendingSpeedKmh > 130.0) {
            pendingPoint = curr
            filteredDriftCount++
            return
        }

        if (stepPendingM < noiseRadiusM * 0.35) {
            val fromAnchorM = GeoUtils.haversine(anchor.lat, anchor.lng, lat, lng) * 1000.0
            pendingPoint = if (fromAnchorM < noiseRadiusM * 1.1) null else curr
            filteredDriftCount++
            return
        }

        val d1Km = GeoUtils.haversine(anchor.lat, anchor.lng, pending.lat, pending.lng)
        val d2Km = GeoUtils.haversine(pending.lat, pending.lng, lat, lng)
        gpsKm += d1Km + d2Km

        prevAnchor = anchor
        anchorPoint = curr
        pendingPoint = null
        track.add(pending)
        track.add(curr)
    }
}