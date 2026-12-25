package com.example.daijiameter.tracking

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.example.daijiameter.data.Template
import com.example.daijiameter.util.GeoUtils

object TrackingManager {

    data class TrackPoint(
        val lat: Double,
        val lng: Double,
        val ts: Long,
        val accuracy: Float = 0f,
        val segmentStart: Boolean = false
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
    var templateSnapshot: Template? = null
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

    private var isMoving: Boolean = false
    private val pendingRun = mutableListOf<TrackPoint>()
    private var lowSpeedCount: Int = 0
    private var lastMoveConfirmTs: Long = 0L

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
        templateSnapshot = null
        track.clear()
        anchorPoint = null
        prevAnchor = null
        pendingPoint = null
        lastProcessedTs = 0L
        isMoving = false
        pendingRun.clear()
        lowSpeedCount = 0
        lastMoveConfirmTs = 0L
    }

    @Synchronized
    fun setTemplate(template: Template) {
        templateSnapshot = template
    }

    @Synchronized
    fun seedDisplay(lat: Double, lng: Double, accuracy: Float, ts: Long) {
        if (!isRunning) return
        if (accuracy <= 0f || accuracy > 150f) return
        if (lastPosition != null) return
        lastPosition = TrackPoint(lat, lng, ts, accuracy, segmentStart = false)
    }

    @Synchronized
    fun seed(lat: Double, lng: Double, accuracy: Float, ts: Long) {
        if (!isRunning || anchorPoint != null) return
        if (accuracy <= 0f || accuracy > 25f) return
        val p = TrackPoint(lat, lng, ts, accuracy, segmentStart = true)
        anchorPoint = p
        lastPosition = p
        track.add(p)
        lastProcessedTs = maxOf(lastProcessedTs, ts)
        lastMoveConfirmTs = ts
        isMoving = false
        pendingRun.clear()
        pendingPoint = null
        lowSpeedCount = 0
    }

    fun seedFromLastKnown(context: Context) {
        if (!isRunning) return
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        val candidates = mutableListOf<Location>()

        for (provider in listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER
        )) {
            try {
                lm.getLastKnownLocation(provider)?.let { candidates.add(it) }
            } catch (e: SecurityException) {
                // ignore
            } catch (e: Exception) {
                // ignore
            }
        }

        if (candidates.isEmpty()) return
        val now = System.currentTimeMillis()

        val display = candidates
            .filter {
                val age = now - it.time
                age in -60_000L..120_000L &&
                    it.hasAccuracy() && it.accuracy in 1f..150f
            }
            .maxByOrNull { it.time }

        if (display != null && lastPosition == null) {
            seedDisplay(display.latitude, display.longitude, display.accuracy, display.time)
        }

        val fresh = candidates
            .filter {
                val age = now - it.time
                age in 0L..15_000L &&
                    it.provider == LocationManager.GPS_PROVIDER &&
                    it.hasAccuracy() && it.accuracy in 1f..25f
            }
            .maxByOrNull { it.time }

        if (fresh != null && anchorPoint == null) {
            seed(fresh.latitude, fresh.longitude, fresh.accuracy, fresh.time)
        }
    }

    @Synchronized
    fun pause() {
        if (!isRunning || isPaused) return
        if (waitStart > 0L) stopWait()
        isPaused = true
        pauseStart = System.currentTimeMillis()
        pendingPoint = null
        pendingRun.clear()
        isMoving = false
        lowSpeedCount = 0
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

        anchorPoint = null
        prevAnchor = null
        pendingPoint = null
        pendingRun.clear()
        isMoving = false
        lowSpeedCount = 0
        lastMoveConfirmTs = 0L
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
        templateSnapshot = null
        track.clear()
        anchorPoint = null
        prevAnchor = null
        pendingPoint = null
        lastProcessedTs = 0L
        isMoving = false
        pendingRun.clear()
        lowSpeedCount = 0
        lastMoveConfirmTs = 0L
    }

    @Synchronized
    fun startWait() {
        if (!isRunning || isPaused) return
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
        val result = ArrayList<TrackPoint>(200)
        val step = track.size / 180.0
        var nextSample = 0.0
        for (i in track.indices) {
            val p = track[i]
            val force = i == 0 || p.segmentStart || i == track.lastIndex
            if (force || i >= nextSample) {
                if (result.isEmpty() ||
                    result.last().ts != p.ts ||
                    result.last().segmentStart != p.segmentStart
                ) {
                    result.add(p)
                }
                if (i >= nextSample) nextSample += step
            }
        }
        if (result.isNotEmpty() && result.last().ts != track.last().ts) {
            result.add(track.last())
        }
        result
    }

    private fun distanceMeters(a: TrackPoint, b: TrackPoint): Double =
        GeoUtils.haversine(a.lat, a.lng, b.lat, b.lng) * 1000.0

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

        if (!isGps) {
            if (anchorPoint == null && lastPosition == null && accuracy in 1f..80f) {
                seedDisplay(lat, lng, accuracy, ts)
            }
            return
        }

        if (ts <= lastProcessedTs) return
        lastProcessedTs = ts

        val maxAcc = if (anchorPoint == null) 40f else 30f
        if (accuracy <= 0f || accuracy > maxAcc) {
            filteredDriftCount++
            return
        }

        val curr = TrackPoint(lat, lng, ts, accuracy, segmentStart = false)
        val anchor = anchorPoint
        if (anchor == null) {
            val start = curr.copy(segmentStart = true)
            anchorPoint = start
            lastPosition = start
            isMoving = false
            pendingRun.clear()
            pendingPoint = null
            lowSpeedCount = 0
            lastMoveConfirmTs = ts
            track.add(start)
            return
        }

        val dtSec = (ts - anchor.ts) / 1000.0
        if (dtSec < 1.0) return

        val rawDistM = distanceMeters(anchor, curr)
        val anchorAcc = if (anchor.accuracy > 0f) anchor.accuracy else 20f
        val avgAcc = (anchorAcc + accuracy) / 2f

        val speedKmh = if (dtSec > 0.0) (rawDistM / dtSec) * 3.6 else 0.0
        if (speedKmh > 130.0) {
            filteredDriftCount++
            return
        }

        if (dtSec > 20.0 && isMoving) {
            val noise = (avgAcc * 1.05f).coerceIn(10f, 25f)
            val breakPoint = curr.copy(segmentStart = true)
            if (rawDistM > noise * 2) {
                gpsKm += rawDistM / 1000.0
            }
            anchorPoint = breakPoint
            lastPosition = breakPoint
            prevAnchor = null
            pendingPoint = null
            pendingRun.clear()
            isMoving = false
            lowSpeedCount = 0
            lastMoveConfirmTs = ts
            track.add(breakPoint)
            return
        }

        if (!isMoving) {
            val stationaryNoise = (avgAcc * 1.8f).coerceIn(20f, 45f)
            if (speedMps in 0f..0.8f && rawDistM < stationaryNoise * 1.2) {
                filteredDriftCount++
                return
            }
            if (rawDistM < stationaryNoise) {
                filteredDriftCount++
                return
            }

            pendingRun.add(curr)
            while (pendingRun.size > 2 && ts - pendingRun.first().ts > 12_000L) {
                pendingRun.removeAt(0)
            }
            if (pendingRun.size < 4) return

            val runFirst = pendingRun.first()
            val runLast = pendingRun.last()
            val runDurationSec = (runLast.ts - runFirst.ts) / 1000.0
            if (runDurationSec < 6.0) return

            var runPathOnly = 0.0
            var validSteps = true
            for (i in 1 until pendingRun.size) {
                val d = distanceMeters(pendingRun[i - 1], pendingRun[i])
                if (d < 1.5) validSteps = false
                runPathOnly += d
            }
            val straightDistM = distanceMeters(runFirst, runLast)
            val straightness = if (runPathOnly > 0.0) straightDistM / runPathOnly else 0.0
            val runAvgSpeedKmh = (straightDistM / runDurationSec) * 3.6
            val totalFromAnchor = distanceMeters(anchor, runLast)
            val enoughDistance = totalFromAnchor >= maxOf(stationaryNoise * 2.0, 40.0)

            if (validSteps && enoughDistance &&
                runAvgSpeedKmh >= 4.0 && runAvgSpeedKmh <= 120.0 &&
                straightness >= 0.85
            ) {
                val path = mutableListOf<TrackPoint>()
                path.add(anchor)
                path.addAll(pendingRun)
                val simplified = GeoUtils.simplify(path, 0.005)

                var addedM = 0.0
                for (i in 1 until simplified.size) {
                    addedM += distanceMeters(simplified[i - 1], simplified[i])
                }
                gpsKm += addedM / 1000.0

                prevAnchor = anchor
                val newAnchor = simplified.last()
                anchorPoint = newAnchor
                lastPosition = newAnchor
                isMoving = true
                lowSpeedCount = 0
                lastMoveConfirmTs = newAnchor.ts

                for (i in 1 until simplified.size) {
                    track.add(simplified[i].copy(segmentStart = false))
                }
                pendingRun.clear()
                pendingPoint = null
            } else if (pendingRun.size >= 8) {
                val last = pendingRun.last()
                pendingRun.clear()
                pendingRun.add(last)
            }
            return
        }

        val movingNoise = (avgAcc * 1.05f).coerceIn(10f, 25f)

        if (ts - lastMoveConfirmTs > 25_000L && rawDistM < movingNoise * 3) {
            isMoving = false
            pendingRun.clear()
            pendingPoint = null
            lowSpeedCount = 0
            prevAnchor = null
            lastPosition = anchor
            filteredDriftCount++
            return
        }

        if (rawDistM < movingNoise) {
            filteredDriftCount++
            lowSpeedCount++
            if (lowSpeedCount >= 4) {
                isMoving = false
                pendingRun.clear()
                pendingPoint = null
                lowSpeedCount = 0
                prevAnchor = null
                lastPosition = anchor
            }
            return
        }

        if (speedMps in 0f..0.3f && rawDistM < movingNoise * 1.8) {
            filteredDriftCount++
            lowSpeedCount++
            if (lowSpeedCount >= 4) {
                isMoving = false
                pendingRun.clear()
                pendingPoint = null
                lowSpeedCount = 0
                prevAnchor = null
                lastPosition = anchor
            }
            return
        }

        val pending = pendingPoint
        if (pending == null) {
            if (rawDistM >= movingNoise * 1.2) {
                pendingPoint = curr
            }
            return
        }

        if (ts - pending.ts > 10_000L) {
            pendingPoint = curr
            filteredDriftCount++
            return
        }

        val dtPendingSec = (ts - pending.ts) / 1000.0
        if (dtPendingSec < 1.0) return

        val stepM = distanceMeters(pending, curr)
        val stepSpeedKmh = (stepM / dtPendingSec) * 3.6
        if (stepSpeedKmh > 130.0) {
            pendingPoint = curr
            filteredDriftCount++
            return
        }

        if (stepM < movingNoise * 0.35) {
            filteredDriftCount++
            return
        }

        val distPendingFromAnchor = distanceMeters(anchor, pending)
        val distCurrFromAnchor = distanceMeters(anchor, curr)
        if (distCurrFromAnchor <= distPendingFromAnchor + movingNoise * 0.15) {
            filteredDriftCount++
            return
        }

        val directM = distanceMeters(anchor, curr)
        val viaM = distPendingFromAnchor + stepM
        val detourM = viaM - directM
        val simplifyThreshold = maxOf(5.0, movingNoise * 0.3)

        if (detourM < simplifyThreshold) {
            gpsKm += directM / 1000.0
            prevAnchor = anchor
            anchorPoint = curr
            lastPosition = curr
            pendingPoint = null
            lowSpeedCount = 0
            lastMoveConfirmTs = ts
            track.add(curr.copy(segmentStart = false))
        } else {
            gpsKm += viaM / 1000.0
            prevAnchor = anchor
            anchorPoint = curr
            lastPosition = curr
            pendingPoint = null
            lowSpeedCount = 0
            lastMoveConfirmTs = ts
            track.add(pending.copy(segmentStart = false))
            track.add(curr.copy(segmentStart = false))
        }
    }
}