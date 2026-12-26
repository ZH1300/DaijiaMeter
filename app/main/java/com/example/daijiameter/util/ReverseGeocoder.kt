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
    private const val MAX_NAME_LENGTH = 96
    private const val POSTAL_CODE_PATTERN = "^\\d{6}$"

    private val postalCodeRegex = Regex(POSTAL_CODE_PATTERN)
    private val subdistrictKeys = listOf(
        "suburb", "town", "township", "subdistrict", "village",
        "quarter", "neighbourhood", "hamlet"
    )
    private val poiCategoryKeys = listOf(
        "amenity", "shop", "tourism", "leisure", "office",
        "craft", "historic", "healthcare", "club", "sport"
    )

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun cacheKey(lat: Double, lng: Double): String =
        String.format(Locale.US, "%.5f,%.5f", lat, lng)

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

    /**
     * 返回“主地点 · 省市区街道补充地址”格式的完整名称。
     * 展示层通过 [LocationDisplay.fromFullName] 拆分大小字。
     */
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

    private fun resolveSync(context: Context, lat: Double, lng: Double): String {
        val system = resolveWithSystemGeocoder(context, lat, lng)
        // 系统已经给出精确 POI 与补充地址时不再访问网络。
        if (system.isExactPlace && system.secondary.isNotBlank()) {
            return truncate(system.fullName)
        }

        val network = resolveWithNominatim(lat, lng)
        val best = if (locationScore(network) > locationScore(system)) network else system
        return truncate(best.fullName)
    }

    private fun locationScore(location: LocationDisplay): Int {
        if (location.primary.isBlank()) return 0
        var score = 10
        if (location.isExactPlace) score += 100
        if (location.secondary.isNotBlank()) {
            score += 30 + location.secondary.length.coerceAtMost(40)
        }
        return score
    }

    @Suppress("DEPRECATION")
    private fun resolveWithSystemGeocoder(
        context: Context,
        lat: Double,
        lng: Double
    ): LocationDisplay {
        return try {
            if (!Geocoder.isPresent()) return LocationDisplay("")
            val geocoder = Geocoder(context, Locale.getDefault())
            val address: Address?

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
                address = geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
            }

            formatAddress(address)
        } catch (e: Exception) {
            LocationDisplay("")
        }
    }

    private fun formatAddress(address: Address?): LocationDisplay {
        if (address == null) return LocationDisplay("")

        val feature = cleanPart(address.featureName)
        val premises = cleanPart(address.premises)
        var street = buildStreet(
            cleanPart(address.thoroughfare),
            cleanPart(address.subThoroughfare)
        )
        if (street.isBlank() && LocationDisplay.isStreetName(feature)) {
            street = feature
        }
        if (street.isBlank() && LocationDisplay.isStreetName(premises)) {
            street = premises
        }

        val poi = listOf(feature, premises)
            .firstOrNull {
                it.isNotBlank() &&
                    it != street &&
                    LocationDisplay.isExactPlaceName(it)
            }
            .orEmpty()

        val regions = listOf(
            cleanPart(address.adminArea),
            cleanPart(address.locality),
            cleanPart(address.subAdminArea),
            cleanPart(address.subLocality)
        ).filter { it.isNotBlank() }

        val structured = LocationDisplay.fromParts(
            poiName = poi,
            street = street,
            regionParts = regions
        )
        if (structured.primary.isNotBlank()) return structured

        val rawLine = cleanPart(address.getAddressLine(0))
            .removePrefix("中国")
            .removePrefix("China")
            .trim(' ', ',', '，')
        return if (rawLine.isBlank()) {
            LocationDisplay("")
        } else {
            LocationDisplay.fromFullName(rawLine)
        }
    }

    private fun resolveWithNominatim(lat: Double, lng: Double): LocationDisplay {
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

            if (connection.responseCode !in 200..299) return LocationDisplay("")
            val body = BufferedReader(InputStreamReader(connection.inputStream)).use {
                it.readText()
            }
            val obj = JSONObject(body)
            val displayName = readString(obj, "display_name")
            val displayFallback = locationFromDisplayName(displayName)

            val addr = obj.optJSONObject("address") ?: return displayFallback
            val named = obj.optJSONObject("namedetails")

            fun addrValue(vararg keys: String): String {
                for (key in keys) {
                    val value = readString(addr, key)
                    if (value.isNotBlank()) return value
                }
                return ""
            }

            val displayTokens = parseDisplayTokens(displayName)
            val namedName = listOf(
                readString(named, "name:zh"),
                readString(named, "name"),
                readString(obj, "name")
            ).firstOrNull { it.isNotBlank() }.orEmpty()

            val areaValues = subdistrictKeys
                .map { addrValue(it) }
                .filter { it.isNotBlank() }

            val rawCandidate = namedName.ifBlank { displayTokens.firstOrNull().orEmpty() }
            val hasPoiHint = poiCategoryKeys.any { addrValue(it).isNotBlank() } ||
                addrValue("landuse").lowercase() in setOf("residential", "commercial", "retail") ||
                addrValue("place").lowercase() in setOf("house", "isolated_dwelling")
            // “望京”这类片区名如果正好是街道/社区字段且没有 POI 标签，不能当作精确店铺名。
            val sameAsArea = areaValues.any { it == rawCandidate }
            val poiCandidate = if (sameAsArea && !hasPoiHint) "" else rawCandidate

            val road = addrValue("road", "pedestrian", "footway", "path")
            val houseNumber = addrValue("house_number")
            var street = buildStreet(road, houseNumber)
            if (street.isBlank()) {
                street = displayTokens.firstOrNull {
                    it != poiCandidate &&
                        it != rawCandidate &&
                        LocationDisplay.isStreetName(it)
                }.orEmpty()
            }

            val regionParts = mutableListOf<String>()
            regionParts.add(addrValue("state", "province", "region"))
            regionParts.add(addrValue("city", "municipality"))
            regionParts.add(addrValue("county", "city_district", "district", "borough"))
            for (key in subdistrictKeys) {
                regionParts.add(addrValue(key))
            }

            val structured = LocationDisplay.fromParts(
                poiName = poiCandidate,
                street = street,
                regionParts = regionParts.filter { it.isNotBlank() }
            )
            if (structured.primary.isBlank()) return displayFallback

            // 结构化字段缺少补充地址时，用 display_name 中更完整的地址补足。
            if (
                displayFallback.primary == structured.primary &&
                displayFallback.secondary.length > structured.secondary.length
            ) {
                return displayFallback
            }
            structured
        } catch (e: Exception) {
            LocationDisplay("")
        } finally {
            try {
                connection?.disconnect()
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    private fun locationFromDisplayName(displayName: String): LocationDisplay {
        val tokens = parseDisplayTokens(displayName)
        if (tokens.isEmpty()) return LocationDisplay("")
        return LocationDisplay.fromFullName(tokens.joinToString(" · "))
    }

    private fun parseDisplayTokens(displayName: String): List<String> {
        return displayName.split(',')
            .map(::cleanPart)
            .filter {
                it.isNotBlank() &&
                    !postalCodeRegex.matches(it) &&
                    !it.equals("中国", ignoreCase = true) &&
                    !it.equals("China", ignoreCase = true) &&
                    it != "中华人民共和国"
            }
    }

    private fun buildStreet(road: String, houseNumber: String): String {
        val r = cleanPart(road)
        val n = cleanPart(houseNumber)
        if (r.isBlank()) return n
        if (n.isBlank() || r.contains(n) || r.endsWith("号")) return r
        return r + n
    }

    private fun readString(obj: JSONObject?, key: String): String {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return ""
        return cleanPart(obj.optString(key))
    }

    private fun cleanPart(value: String?): String =
        value?.trim().orEmpty()

    private fun truncate(text: String): String {
        val t = text.trim()
        if (t.length <= MAX_NAME_LENGTH) return t
        return t.substring(0, MAX_NAME_LENGTH - 1) + "…"
    }
}
