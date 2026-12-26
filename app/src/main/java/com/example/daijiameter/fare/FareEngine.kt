package com.example.daijiameter.fare

import com.example.daijiameter.data.Template
import kotlin.math.ceil
import kotlin.math.round

data class FareBreakdown(
    val start: Double,
    val kmFee: Double,
    val waitFee: Double,
    val nightFee: Double,
    val longTripFee: Double,
    val extraFee: Double,
    val discount: Double,
    val total: Double
)

object FareEngine {

    fun isNight(hour: Int, minute: Int, template: Template): Boolean {
        if (!template.nightEnabled) return false
        val cur = hour * 60 + minute
        val start = template.nightStartHour * 60 + template.nightStartMinute
        val end = template.nightEndHour * 60 + template.nightEndMinute
        if (start == end) return false
        return if (start < end) {
            cur in start until end
        } else {
            cur >= start || cur < end
        }
    }

    fun calculate(
        template: Template,
        km: Double,
        waitMin: Double,
        night: Boolean,
        extraFee: Double,
        discount: Double
    ): FareBreakdown {
        val useNight = night && template.nightEnabled
        val startPrice = if (useNight) template.nightStartPrice else template.dayStartPrice
        val kmPrice = if (useNight) template.nightKmPrice else template.dayKmPrice

        val start = round2(startPrice)
        val extraKm = (km - template.startKm).coerceAtLeast(0.0)
        val kmFee = round2(extraKm * kmPrice)
        val waitFee = round2(
            (waitMin - template.freeWaitMin).coerceAtLeast(0.0) * template.waitPricePerMin
        )
        val nightFee = 0.0
        val longTripFee = if (template.longTripEnabled && km > template.longTripThresholdKm) {
            val units = ceil((km - template.longTripThresholdKm) / 10.0)
            round2(units * template.longTripPricePer10Km)
        } else {
            0.0
        }

        val total = round2(
            (start + kmFee + waitFee + nightFee + longTripFee + extraFee - discount)
                .coerceAtLeast(0.0)
        )

        return FareBreakdown(
            start = start,
            kmFee = kmFee,
            waitFee = waitFee,
            nightFee = nightFee,
            longTripFee = longTripFee,
            extraFee = round2(extraFee),
            discount = round2(discount),
            total = total
        )
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}