package com.example.daijiameter.util

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object ReverseGeocoder {

    private const val PREF_NAME = "daijia_geocode_cache"
    private const val MAX_NAME_LENGTH = 48

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val detailKeywords = listOf(
        "小区", "花园", "公寓", "大厦", "广场", "中心", "店", "超市", "酒店", "医院",
        "学校", "银行", "餐厅", "楼", "院", "村", "号", "苑", "府", "城", "里", "湾",
        "园", "座", "栋", "单元", "室", "馆", "站", "码头", "机场", "小吃", "饭店",
        "便利店", "药店", "公司"
    )

    private val adminRoadMarkers = listOf(
        "省", "市", "区", "县", "镇", "乡", "街道", "路", "街", "巷", "道", "村", "社区"
    )

    private fun cacheKey(lat: Double, lng: Double): String =
        String.format(Locale.US, "v2_%.5f,%.5f", lat, lng)

    fun formatCoord(lat: Double, lng: Double): String =
        String.format(Locale.US, "%.5f, %.5f", lat, lng)

    fun getCachedName(context: Context, lat: Double, lng: Double): String {
        if (lat == 0.0 && lng == 0.0) return ""
        return context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(cacheKey(lat, lng), "")
            .orEmpty()
    }

    private fun putCachedName(context: Context, lat: Double, lng: Double, name: String) {
        if (name.isBlank()) return
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(cacheKey(lat, lng), name)
            .apply()
    }

    fun resolve(context: Context, lat: Double, lng: Double, callback: (String) -> Unit) {
        if (lat == 0.0 && lng == 0.0) {
            mainHandler.post { callback("") }
            return
        }
        val cached = getCachedName(context, lat, lng)
        if (cached.isNotBlank()) {
            mainHandler.post { callback(cached) }
            return
        }
        val appCtx = context.applicationContext
        executor.execute {
            val name = resolveSync(appCtx, lat, lng)
            if (name.isNotBlank()) {
                putCachedName(appCtx, lat, lng, name)
            }
            mainHandler.post { callback(name) }
        }
    }

    fun isDetailedName(name: String): Boolean {
        if (name.isBlank()) return false
        if (detailKeywords.any { name.contains(it) }) return true
        if (name.length >= 16) return true
        val hasDigit = name.any { it.isDigit() }
        return hasDigit && name.length >= 10
    }

    /**
     * 拆分地点名：返回 (大字主名称, 小字次级信息)。
     * 优先把小区/店铺/POI 作为主名称；若识别不到，则第一段街道作为主名称。
     */
    fun splitDisplayName(name: String): Pair<String, String> {
        val cleaned = name.trim()
        if (cleaned.isBlank()) return "" to ""

        val parts = cleaned.split("·", "，", ",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (parts.isEmpty()) return "" to ""
        if (parts.size == 1) return parts[0] to ""

        val detailIdx = parts.indexOfFirst { p ->
            detailKeywords.any { p.contains(it) } ||
                (!adminRoadMarkers.any { p.contains(it) } && p.length in 2..16)
        }

        val primary: String
        val secondary: List<String>
        if (detailIdx >= 0) {
            primary = parts[detailIdx]
            secondary = parts.filterIndexed { i, _ -> i != detailIdx }
        } else {
            primary = parts[0]
            secondary = parts.drop(1)
        }
        return primary to secondary.joinToString(" · ")
    }

    private fun resolveSync(context: Context, lat: Double, lng: Double): String {
        val sys = resolveWithSystemGeocoder(context, lat, lng)
        if (sys.isNotBlank() && isDetailedName(sys)) {
            return sys
        }
        val net = resolveWithNominatim(lat, lng)
        if (net.isNotBlank()) {
            if (sys.isBlank() || !isDetailedName(sys)) return net
            return if (net.length > sys.length) net else sys
        }
        return sys
    }

    private fun resolveWithSystemGeocoder(
        context: Context,
        lat: Double,
        lng: Double
    ): String {
        return try {
            if (!Geocoder.isPresent()) return ""
            val geocoder = Geocoder(context, Locale.getDefault())
            var address: Address? = null

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val latch = CountDownLatch(1)
                var result: Address? = null
                geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        result = addresses.firstOrNull()
                        latch.countDown()
                    }

                    override fun onError(errorMessage: String?) {
                        latch.countDown()
                    }
                })
                latch.await(2500, TimeUnit.MILLISECONDS)
                address = result
            } else {
                val list = geocoder.getFromLocation(lat, lng, 1)
                address = list?.firstOrNull()
            }

            formatAddress(address)
        } catch (e: Exception) {
            ""
        }
    }

    private fun formatAddress(address: Address?): String {
        if (address == null) return ""

        val parts = mutableListOf<String>()

        val feature = address.featureName?.trim().orEmpty()
        if (feature.isNotBlank()) parts.add(feature)

        val premises = address.premises?.trim().orEmpty()
        if (premises.isNotBlank() && parts.none { it == premises || it.contains(premises) }) {
            parts.add(premises)
        }

        val subThoroughfare = address.subThoroughfare?.trim().orEmpty()
        val thoroughfare = address.thoroughfare?.trim().orEmpty()
        if (thoroughfare.isNotBlank()) {
            val street = if (subThoroughfare.isNotBlank() && !thoroughfare.contains(subThoroughfare)) {
                "$thoroughfare$subThoroughfare"
            } else {
                thoroughfare
            }
            if (parts.none { it.contains(street) || street.contains(it) }) {
                parts.add(street)
            }
        }

        val subLocality = address.subLocality?.trim().orEmpty()
        if (subLocality.isNotBlank() && parts.none { it.contains(subLocality) || subLocality.contains(it) }) {
            parts.add(subLocality)
        }

        val locality = address.locality?.trim().orEmpty()
        if (locality.isNotBlank() && parts.none { it.contains(locality) || locality.contains(it) }) {
            parts.add(locality)
        }

        if (parts.isNotEmpty()) {
            return truncate(parts.joinToString(" · "))
        }

        val rawLine = address.getAddressLine(0)?.trim().orEmpty()
            .removePrefix("中国")
            .removePrefix("China")
            .trim(' ', ',', '，')
        return truncate(rawLine)
    }

    private fun resolveWithNominatim(lat: Double, lng: Double): String {
        var connection: HttpURLConnection? = null
        return try {
            val latStr = String.format(Locale.US, "%.6f", lat)
            val lngStr = String.format(Locale.US, "%.6f", lng)
            val url = URL(
                "https://nominatim.openstreetmap.org/reverse" +
                    "?format=jsonv2&zoom=18&addressdetails=1&extratags=1&namedetails=1" +
                    "&accept-language=zh-CN&lat=$latStr&lon=$lngStr"
            )
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3000
                readTimeout = 3000
                setRequestProperty("User-Agent", "DaijiaTool/1.7 (Android)")
                setRequestProperty("Accept", "application/json")
            }

            if (connection.responseCode !in 200..299) return ""
            val body = BufferedReader(InputStreamReader(connection.inputStream)).use {
                it.readText()
            }
            val obj = JSONObject(body)
            val addr = obj.optJSONObject("address")
            val named = obj.optJSONObject("namedetails")

            val poiName = named?.optString("name:zh").orEmpty()
                .ifBlank { named?.optString("name").orEmpty() }
                .ifBlank { addr?.optString("amenity").orEmpty() }
                .ifBlank { addr?.optString("shop").orEmpty() }
                .ifBlank { addr?.optString("building").orEmpty() }
                .ifBlank { addr?.optString("office").orEmpty() }
                .ifBlank { addr?.optString("tourism").orEmpty() }
                .ifBlank { addr?.optString("leisure").orEmpty() }
                .ifBlank { addr?.optString("historic").orEmpty() }
                .ifBlank { addr?.optString("natural").orEmpty() }
                .ifBlank { addr?.optString("place").orEmpty() }
                .trim()

            val display = obj.optString("display_name").trim()
            if (display.isNotBlank()) {
                val cleaned = display.split(",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .filter { it != "中国" && it != "China" }
                    .filter { !it.matches(Regex("^\\d{6}$")) }
                    .take(4)

                val list = mutableListOf<String>()
                if (poiName.isNotBlank()) list.add(poiName)
                for (p in cleaned) {
                    if (list.none { it.contains(p) || p.contains(it) }) {
                        list.add(p)
                    }
                }
                if (list.isNotEmpty()) {
                    return truncate(list.take(4).joinToString(" · "))
                }
                return truncate(display)
            }

            if (addr != null) {
                val houseNumber = addr.optString("house_number").trim()
                val road = addr.optString("road").trim()
                    .ifBlank { addr.optString("pedestrian").trim() }
                val neighbourhood = addr.optString("neighbourhood").trim()
                    .ifBlank { addr.optString("suburb").trim() }
                val district = addr.optString("city_district").trim()
                val city = addr.optString("city").trim()
                    .ifBlank { addr.optString("town").trim() }
                    .ifBlank { addr.optString("county").trim() }
                    .ifBlank { addr.optString("state").trim() }

                val parts = mutableListOf<String>()
                if (poiName.isNotBlank()) parts.add(poiName)
                if (road.isNotBlank()) {
                    val street = if (houseNumber.isNotBlank() && !road.contains(houseNumber)) {
                        "$road$houseNumber"
                    } else {
                        road
                    }
                    if (parts.none { it.contains(street) || street.contains(it) }) parts.add(street)
                }
                for (p in listOf(neighbourhood, district, city)) {
                    if (p.isNotBlank() && parts.none { it.contains(p) || p.contains(it) }) {
                        parts.add(p)
                    }
                }
                if (parts.isNotEmpty()) {
                    return truncate(parts.take(4).joinToString(" · "))
                }
            }

            ""
        } catch (e: Exception) {
            ""
        } finally {
            try {
                connection?.disconnect()
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    private fun truncate(text: String): String {
        val t = text.trim()
        if (t.length <= MAX_NAME_LENGTH) return t
        return t.substring(0, MAX_NAME_LENGTH - 1) + "…"
    }
}