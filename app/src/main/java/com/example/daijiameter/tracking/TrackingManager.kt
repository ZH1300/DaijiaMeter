package com.example.daijiameter.tracking

import com.example.daijiameter.util.GeoUtils
import kotlin.math.max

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
    var lastPosition: TrackPoint? = null
        private set

    @Volatile
    var filteredDriftCount: Int = 0
        private set

    @Volatile
    private var waitBaseMillis: Long = 0L

    private var waitStart: Long = 0L

    private val track = mutableListOf<TrackPoint>()

    // 已确认的稳定锚点：里程累计基准
    private var anchorPoint: TrackPoint? = null
    // 上一确认锚点：用于识别 GPS 从 B 跳回 A 的回跳漂移
    private var prevAnchor: TrackPoint? = null
    // 待确认点：单点超过静止半径时先挂起，下一点延续才确认
    private var pendingPoint: TrackPoint? = null
    // 最近处理过的时间戳，过滤重复/乱序回调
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
        gpsKm = 0.0
        startTime = System.currentTimeMillis()
        endTime = 0L
        waitBaseMillis = 0L
        waitStart = 0L
        lastPosition = null
        filteredDriftCount = 0
        track.clear()
        anchorPoint = null
        prevAnchor = null
        pendingPoint = null
        lastProcessedTs = 0L
    }

    /**
     * 用最近一次已知位置作为初始锚点，不累计任何里程。
     */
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
        val end = if (endTime > 0L) endTime else System.currentTimeMillis()
        return (end - start).coerceAtLeast(0L)
    }

    fun trackSnapshot(): List<TrackPoint> = synchronized(this) { track.toList() }

    /**
     * 地图展示用的抽稀快照，最多返回约 200 个点，避免 WebView 频繁传大 JSON。
     */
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

    /**
     * 静止漂移校准后的位置回调。
     *
     * 校准策略：
     * 1. 精度差、非 GPS 且精度差、超速跳变直接丢弃；
     * 2. 动态噪声半径 noiseRadius = avg(accuracy) * 1.4，限制在 15~45 米；
     * 3. 未超过噪声半径时不累计、不移动锚点，防止原地抖动链式累加；
     * 4. 单点超过噪声半径先挂起为 pending，下一点同向延续才确认累计；
     * 5. 若跳回上一锚点附近，视为回跳漂移并忽略。
     */
    @Synchronized
    fun onLocation(
        lat: Double,
        lng: Double,
        accuracy: Float,
        ts: Long,
        speedMps: Float = -1f,
        isGps: Boolean = true
    ) {
        if (!isRunning) return

        // 1. 精度与来源过滤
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

        // 2. 异常跳变过滤：超过 130km/h
        val speedKmh = (rawDistM / dtSec) * 3.6
        if (speedKmh > 130.0) {
            filteredDriftCount++
            return
        }

        // 3. 系统报告静止且位移未明显超出噪声
        if (speedMps in 0f..0.25f && rawDistM < noiseRadiusM * 1.5) {
            filteredDriftCount++
            return
        }

        // 4. 未超出静止抖动半径：不累计、不移动锚点
        if (rawDistM < noiseRadiusM) {
            filteredDriftCount++
            return
        }

        // 5. 回跳检测：防止从 A 到 B 后又跳回 A 造成二次累计
        val prev = prevAnchor
        if (pendingPoint == null && prev != null) {
            val backDistM = GeoUtils.haversine(prev.lat, prev.lng, lat, lng) * 1000.0
            if (backDistM < noiseRadiusM * 1.2) {
                filteredDriftCount++
                return
            }
        }

        // 6. 连续点确认：单点超过阈值先挂起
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

        // 确认点与待确认点几乎重叠，说明可能是原地大漂移
        if (stepPendingM < noiseRadiusM * 0.35) {
            val fromAnchorM = GeoUtils.haversine(anchor.lat, anchor.lng, lat, lng) * 1000.0
            pendingPoint = if (fromAnchorM < noiseRadiusM * 1.1) null else curr
            filteredDriftCount++
            return
        }

        // 7. 确认有效位移：累计 anchor -> pending -> curr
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