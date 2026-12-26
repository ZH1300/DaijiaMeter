package com.example.daijiameter.data

import org.json.JSONObject
import java.util.Locale

data class Template(
    val id: String = "",
    var name: String = "市区白天",
    var dayStartPrice: Double = 28.0,
    var startKm: Double = 5.0,
    var dayKmPrice: Double = 3.5,
    var freeWaitMin: Double = 10.0,
    var waitPricePerMin: Double = 1.0,
    var nightEnabled: Boolean = true,
    var nightStartHour: Int = 22,
    var nightStartMinute: Int = 0,
    var nightEndHour: Int = 6,
    var nightEndMinute: Int = 0,
    var nightStartPrice: Double = 35.0,
    var nightKmPrice: Double = 4.5,
    var longTripEnabled: Boolean = true,
    var longTripThresholdKm: Double = 20.0,
    var longTripPricePer10Km: Double = 13.0
) {
    // 兼容旧代码引用
    val startPrice: Double get() = dayStartPrice
    val kmPrice: Double get() = dayKmPrice
    val nightSurcharge: Double
        get() = (nightStartPrice - dayStartPrice).coerceAtLeast(0.0)

    fun nightRangeText(): String = String.format(
        Locale.US,
        "%02d:%02d–%02d:%02d",
        nightStartHour,
        nightStartMinute,
        nightEndHour,
        nightEndMinute
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("dayStartPrice", dayStartPrice)
        put("startPrice", dayStartPrice)
        put("startKm", startKm)
        put("dayKmPrice", dayKmPrice)
        put("kmPrice", dayKmPrice)
        put("freeWaitMin", freeWaitMin)
        put("waitPricePerMin", waitPricePerMin)
        put("nightEnabled", nightEnabled)
        put("nightStartHour", nightStartHour)
        put("nightStartMinute", nightStartMinute)
        put("nightEndHour", nightEndHour)
        put("nightEndMinute", nightEndMinute)
        put("nightStartPrice", nightStartPrice)
        put("nightKmPrice", nightKmPrice)
        put("nightSurcharge", nightSurcharge)
        put("longTripEnabled", longTripEnabled)
        put("longTripThresholdKm", longTripThresholdKm)
        put("longTripPricePer10Km", longTripPricePer10Km)
    }

    companion object {
        fun fromJson(o: JSONObject): Template {
            val legacyStart = o.optDouble("startPrice", 28.0)
            val legacyKm = o.optDouble("kmPrice", 3.5)
            val dayStart = o.optDouble("dayStartPrice", legacyStart)
            val dayKm = o.optDouble("dayKmPrice", legacyKm)
            val legacySurcharge = o.optDouble("nightSurcharge", 0.0)
            val nightStart = if (o.has("nightStartPrice")) {
                o.optDouble("nightStartPrice", legacyStart + legacySurcharge)
            } else {
                legacyStart + legacySurcharge
            }
            val nightKm = if (o.has("nightKmPrice")) {
                o.optDouble("nightKmPrice", legacyKm)
            } else {
                legacyKm
            }

            return Template(
                id = o.optString("id", ""),
                name = o.optString("name", "市区白天"),
                dayStartPrice = dayStart,
                startKm = o.optDouble("startKm", 5.0),
                dayKmPrice = dayKm,
                freeWaitMin = o.optDouble("freeWaitMin", 10.0),
                waitPricePerMin = o.optDouble("waitPricePerMin", 1.0),
                nightEnabled = o.optBoolean("nightEnabled", true),
                nightStartHour = o.optInt("nightStartHour", 22).coerceIn(0, 23),
                nightStartMinute = o.optInt("nightStartMinute", 0).coerceIn(0, 59),
                nightEndHour = o.optInt("nightEndHour", 6).coerceIn(0, 23),
                nightEndMinute = o.optInt("nightEndMinute", 0).coerceIn(0, 59),
                nightStartPrice = nightStart,
                nightKmPrice = nightKm,
                longTripEnabled = o.optBoolean("longTripEnabled", true),
                longTripThresholdKm = o.optDouble("longTripThresholdKm", 20.0),
                longTripPricePer10Km = o.optDouble("longTripPricePer10Km", 13.0)
            )
        }
    }
}