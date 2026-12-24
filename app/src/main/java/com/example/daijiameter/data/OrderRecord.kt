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
    val track: List<TrackPoint>
) {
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
        val arr = JSONArray()
        for (p in track) {
            arr.put(JSONArray().put(p.lat).put(p.lng).put(p.ts))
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
                        ts = p.optLong(2)
                    )
                )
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
                track = track
            )
        }
    }
}