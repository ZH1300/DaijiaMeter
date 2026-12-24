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
    private const val MAX_NAME_LENGTH = 38

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun cacheKey(lat: Double, lng: Double): String =
        String.format(Locale.US, "%.4f,%.4f", lat, lng)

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

    private fun resolveSync(context: Context, lat: Double, lng: Double): String {
        val sys = resolveWithSystemGeocoder(context, lat, lng)
        if (sys.isNotBlank()) return sys

        val net = resolveWithNominatim(lat, lng)
        if (net.isNotBlank()) return net

        return ""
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
                latch.await(1800, TimeUnit.MILLISECONDS)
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

        val rawLine = address.getAddressLine(0)?.trim().orEmpty()
        if (rawLine.isNotBlank()) {
            val cleaned = rawLine
                .removePrefix("中国")
                .removePrefix("China")
                .trim(' ', ',', '，')
            return truncate(cleaned)
        }

        val parts = listOfNotNull(
            address.adminArea,
            address.locality ?: address.subAdminArea,
            address.subLocality,
            address.thoroughfare,
            address.featureName
        ).map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        return truncate(parts.joinToString(" "))
    }

    private fun resolveWithNominatim(lat: Double, lng: Double): String {
        var connection: HttpURLConnection? = null
        return try {
            val latStr = String.format(Locale.US, "%.6f", lat)
            val lngStr = String.format(Locale.US, "%.6f", lng)
            val url = URL(
                "https://nominatim.openstreetmap.org/reverse" +
                    "?format=jsonv2&zoom=18&addressdetails=1&accept-language=zh-CN" +
                    "&lat=$latStr&lon=$lngStr"
            )
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2200
                readTimeout = 2200
                setRequestProperty("User-Agent", "DaijiaMeter/1.3 (Android)")
                setRequestProperty("Accept", "application/json")
            }

            if (connection.responseCode !in 200..299) return ""
            val body = BufferedReader(InputStreamReader(connection.inputStream)).use {
                it.readText()
            }
            val obj = JSONObject(body)

            val addr = obj.optJSONObject("address")
            if (addr != null) {
                val city = addr.optString("city")
                    .ifBlank { addr.optString("town") }
                    .ifBlank { addr.optString("county") }
                    .ifBlank { addr.optString("state") }
                val district = addr.optString("city_district")
                    .ifBlank { addr.optString("suburb") }
                val road = addr.optString("road")
                val neigh = addr.optString("neighbourhood")
                val poi = addr.optString("amenity")
                    .ifBlank { addr.optString("building") }
                    .ifBlank { addr.optString("shop") }

                val parts = listOf(city, district, road, neigh, poi)
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()

                if (parts.isNotEmpty()) {
                    return truncate(parts.joinToString(" · "))
                }
            }

            truncate(obj.optString("display_name").trim())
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