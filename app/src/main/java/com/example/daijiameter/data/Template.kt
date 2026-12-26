package com.example.daijiameter.data

import org.json.JSONObject

data class Template(
    val id: String = "",
    var name: String = "市区白天",
    var startPrice: Double = 28.0,
    var startKm: Double = 5.0,
    var kmPrice: Double = 3.5,
    var freeWaitMin: Double = 10.0,
    var waitPricePerMin: Double = 1.0,
    var nightEnabled: Boolean = true,
    var nightSurcharge: Double = 20.0,
    var longTripEnabled: Boolean = true,
    var longTripThresholdKm: Double = 20.0,
    var longTripPricePer10Km: Double = 13.0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("startPrice", startPrice)
        put("startKm", startKm)
        put("kmPrice", kmPrice)
        put("freeWaitMin", freeWaitMin)
        put("waitPricePerMin", waitPricePerMin)
        put("nightEnabled", nightEnabled)
        put("nightSurcharge", nightSurcharge)
        put("longTripEnabled", longTripEnabled)
        put("longTripThresholdKm", longTripThresholdKm)
        put("longTripPricePer10Km", longTripPricePer10Km)
    }

    companion object {
        fun fromJson(o: JSONObject): Template = Template(
            id = o.optString("id", ""),
            name = o.optString("name", "市区白天"),
            startPrice = o.optDouble("startPrice", 28.0),
            startKm = o.optDouble("startKm", 5.0),
            kmPrice = o.optDouble("kmPrice", 3.5),
            freeWaitMin = o.optDouble("freeWaitMin", 10.0),
            waitPricePerMin = o.optDouble("waitPricePerMin", 1.0),
            nightEnabled = o.optBoolean("nightEnabled", true),
            nightSurcharge = o.optDouble("nightSurcharge", 20.0),
            longTripEnabled = o.optBoolean("longTripEnabled", true),
            longTripThresholdKm = o.optDouble("longTripThresholdKm", 20.0),
            longTripPricePer10Km = o.optDouble("longTripPricePer10Km", 13.0)
        )
    }
}