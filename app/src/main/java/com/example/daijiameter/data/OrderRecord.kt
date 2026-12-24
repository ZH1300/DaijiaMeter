package com.example.daijiameter.data

import com.example.daijiameter.tracking.TrackingManager.TrackPoint
import org.json.JSONArray
import org.json.JSONObject

data class OrderRecord(
    val id: String,
    val createdAt: Long,
    val startTime: Long,
    val endTime: Long,
    val gpsKm: Double,
    val correctedKm: Double,
    val waitMin: Double,
    val night: Boolean,
    val extraFee: Double,
    val discount: Double,
    val total: Double,
    val breakdownText: String,
    val template: Template,
    val track: List<TrackPoint>,
    val startLat: Double = 0.0,
    val startLng: Double = 0.0,
    val endLat: Double = 0.0,
    val endLng: Double = 0.0,
    val rawTrackCount: Int = 0,
    val startName: String = "",
    val endName: String = ""
) {
    fun hasStart(): Boolean =
        effectiveStartLat() != 0.0 || effectiveStartLng() != 0.0

    fun hasEnd(): Boolean =
        effectiveEndLat() != 0.0 || effectiveEndLng() != 0.0

    fun effectiveStartLat(): Double =
        if (startLat != 0.0 || startLng != 0.0) startLat else track.firstOrNull()?.lat ?: 0.0

    fun effectiveStartLng(): Double =
        if (startLat != 0.0 || startLng != 0.0) startLng else track.firstOrNull()?.lng ?: 0.0

    fun effectiveEndLat(): Double =
        if (endLat != 0.0 || endLng != 0.0) endLat else track.lastOrNull()?.lat ?: 0.0

    fun effectiveEndLng(): Double =
        if (endLat != 0.0 || endLng != 0.0) endLng else track.lastOrNull()?.lng ?: 0.0

    fun effectiveRawTrackCount(): Int =
        if (rawTrackCount > 0) rawTrackCount else track.size

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("createdAt", createdAt)
        put("startTime", startTime)
        put("endTime", endTime)
        put("gpsKm", gpsKm)
        put("correctedKm", correctedKm)
        put("waitMin", waitMin)
        put("night", night)
        put("extraFee", extraFee)
        put("discount", discount)
        put("total", total)
        put("breakdownText", breakdownText)
        put("template", template.toJson())
        put("startLat", startLat)
        put("startLng", startLng)
        put("endLat", endLat)
        put("endLng", endLng)
        put("rawTrackCount", rawTrackCount)
        put("startName", startName)
        put("endName", endName)

        val arr = JSONArray()
        for (p in track) {
            arr.put(
                JSONArray()
                    .put(p.lat)
                    .put(p.lng)
                    .put(p.ts)
                    .put(p.segmentStart)
            )
        }
        put("track", arr)
    }

    companion object {
        fun fromJson(o: JSONObject): OrderRecord {
            val template = o.optJSONObject("template")?.let { Template.fromJson(it) } ?: Template()
            val track = mutableListOf<TrackPoint>()
            val arr = o.optJSONArray("track") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val p = arr.optJSONArray(i) ?: continue
                track.add(
                    TrackPoint(
                        lat = p.optDouble(0),
                        lng = p.optDouble(1),
                        ts = p.optLong(2),
                        accuracy = 0f,
                        segmentStart = p.optBoolean(3, false)
                    )
                )
            }

            val firstTrack = track.firstOrNull()
            val lastTrack = track.lastOrNull()

            val sLatRaw = o.optDouble("startLat", Double.NaN)
            val sLngRaw = o.optDouble("startLng", Double.NaN)
            val eLatRaw = o.optDouble("endLat", Double.NaN)
            val eLngRaw = o.optDouble("endLng", Double.NaN)

            val hasStoredStart = !sLatRaw.isNaN() && !sLngRaw.isNaN()
            val hasStoredEnd = !eLatRaw.isNaN() && !eLngRaw.isNaN()

            val startLat = if (hasStoredStart) sLatRaw else (firstTrack?.lat ?: 0.0)
            val startLng = if (hasStoredStart) sLngRaw else (firstTrack?.lng ?: 0.0)
            val endLat = if (hasStoredEnd) eLatRaw else (lastTrack?.lat ?: 0.0)
            val endLng = if (hasStoredEnd) eLngRaw else (lastTrack?.lng ?: 0.0)

            val rawCount = o.optInt("rawTrackCount", 0).let {
                if (it > 0) it else track.size
            }

            return OrderRecord(
                id = o.optString("id"),
                createdAt = o.optLong("createdAt"),
                startTime = o.optLong("startTime"),
                endTime = o.optLong("endTime"),
                gpsKm = o.optDouble("gpsKm", 0.0),
                correctedKm = o.optDouble("correctedKm", 0.0),
                waitMin = o.optDouble("waitMin", 0.0),
                night = o.optBoolean("night", false),
                extraFee = o.optDouble("extraFee", 0.0),
                discount = o.optDouble("discount", 0.0),
                total = o.optDouble("total", 0.0),
                breakdownText = o.optString("breakdownText", ""),
                template = template,
                track = track,
                startLat = startLat,
                startLng = startLng,
                endLat = endLat,
                endLng = endLng,
                rawTrackCount = rawCount,
                startName = o.optString("startName", ""),
                endName = o.optString("endName", "")
            )
        }
    }
}