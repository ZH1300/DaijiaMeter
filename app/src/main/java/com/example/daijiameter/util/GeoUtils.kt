package com.example.daijiameter.util

import com.example.daijiameter.tracking.TrackingManager.TrackPoint
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object GeoUtils {

    fun haversine(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLng / 2) * sin(dLng / 2)
        return 2 * r * asin(sqrt(a))
    }

    /**
     * 分段抽稀：保留 segmentStart 断点，避免暂停恢复后的轨迹被错误连线。
     */
    fun simplify(points: List<TrackPoint>, epsilonKm: Double): List<TrackPoint> {
        if (points.size <= 2) return points

        val segments = mutableListOf<MutableList<TrackPoint>>()
        var current = mutableListOf<TrackPoint>()
        for (p in points) {
            if (p.segmentStart && current.isNotEmpty()) {
                segments.add(current)
                current = mutableListOf()
            }
            current.add(p)
        }
        if (current.isNotEmpty()) segments.add(current)

        val result = mutableListOf<TrackPoint>()
        for (seg in segments) {
            if (seg.size <= 2) {
                result.addAll(seg)
            } else {
                result.addAll(simplifyInternal(seg, epsilonKm))
            }
        }
        return result
    }

    private fun simplifyInternal(points: List<TrackPoint>, epsilonKm: Double): List<TrackPoint> {
        if (points.size <= 2) return points
        val first = points.first()
        val last = points.last()
        var maxDist = 0.0
        var index = 0

        for (i in 1 until points.size - 1) {
            val d = pointToSegmentKm(points[i], first, last)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }

        return if (maxDist > epsilonKm) {
            val left = simplifyInternal(points.subList(0, index + 1), epsilonKm)
            val right = simplifyInternal(points.subList(index, points.size), epsilonKm)
            left.dropLast(1) + right
        } else {
            listOf(first, last)
        }
    }

    private fun pointToSegmentKm(p: TrackPoint, a: TrackPoint, b: TrackPoint): Double {
        val midLat = Math.toRadians((a.lat + b.lat) / 2.0)
        val kx = 111.32 * cos(midLat)
        val ky = 110.574

        fun x(pt: TrackPoint) = pt.lng * kx
        fun y(pt: TrackPoint) = pt.lat * ky

        val ax = x(a)
        val ay = y(a)
        val bx = x(b)
        val by = y(b)
        val px = x(p)
        val py = y(p)

        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 == 0.0) {
            return sqrt((px - ax) * (px - ax) + (py - ay) * (py - ay))
        }

        val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
        val projX = ax + t * dx
        val projY = ay + t * dy
        val ddx = px - projX
        val ddy = py - projY
        return sqrt(ddx * ddx + ddy * ddy)
    }
}