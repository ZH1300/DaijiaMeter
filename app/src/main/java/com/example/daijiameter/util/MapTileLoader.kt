package com.example.daijiameter.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

object MapTileLoader {

    private const val FAIL_BACKOFF_MS = 30_000L
    private const val CACHE_MAX_BYTES = 32 * 1024 * 1024

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "MapTileLoader").apply { isDaemon = true }
    }
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val failedAt = ConcurrentHashMap<String, Long>()

    private val cache: LruCache<String, Bitmap> =
        object : LruCache<String, Bitmap>(CACHE_MAX_BYTES) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }

    private fun key(z: Int, x: Int, y: Int) = "$z/$x/$y"

    fun get(z: Int, x: Int, y: Int): Bitmap? {
        val bmp = cache.get(key(z, x, y))
        if (bmp != null && !bmp.isRecycled) return bmp
        return null
    }

    fun request(z: Int, x: Int, y: Int, onLoaded: () -> Unit) {
        val k = key(z, x, y)
        val cached = cache.get(k)
        if (cached != null && !cached.isRecycled) {
            mainHandler.post(onLoaded)
            return
        }

        val now = System.currentTimeMillis()
        val failed = failedAt[k]
        if (failed != null && now - failed < FAIL_BACKOFF_MS) return
        if (!inFlight.add(k)) return

        executor.execute {
            val bmp = downloadTile(z, x, y)
            mainHandler.post {
                inFlight.remove(k)
                if (bmp != null) {
                    cache.put(k, bmp)
                    onLoaded()
                } else {
                    if (failedAt.size > 200) failedAt.clear()
                    failedAt[k] = System.currentTimeMillis()
                }
            }
        }
    }

    private fun downloadTile(z: Int, x: Int, y: Int): Bitmap? {
        val server = 1 + ((x + y) % 4)
        val urlString =
            "https://webrd0$server.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=$x&y=$y&z=$z"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 2500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "DaijiaTool/1.7")
                setRequestProperty("Accept", "image/*")
            }
            if (conn.responseCode !in 200..299) {
                null
            } else {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                conn.inputStream.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            }
        } catch (e: Exception) {
            null
        } finally {
            try {
                conn?.disconnect()
            } catch (e: Exception) {
                // ignore
            }
        }
    }
}