package com.example.daijiameter.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.daijiameter.BuildConfig
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {

    private const val VERSION_URL =
        "https://raw.githubusercontent.com/ZH1300/DaijiaMeter/main/version.json"
    private const val DEFAULT_DOWNLOAD_URL =
        "https://github.com/ZH1300/DaijiaMeter/releases/latest"

    data class UpdateInfo(
        val versionCode: Int,
        val versionName: String,
        val downloadUrl: String,
        val notes: String
    )

    fun check(context: Context, callback: (UpdateInfo?) -> Unit) {
        val appCtx = context.applicationContext
        val mainHandler = Handler(Looper.getMainLooper())

        Thread {
            var conn: HttpURLConnection? = null
            var result: UpdateInfo? = null
            try {
                DebugLog.i(appCtx, "UpdateChecker", "start check url=$VERSION_URL")
                conn = (URL(VERSION_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 3000
                    readTimeout = 3000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "DaijiaTool/${BuildConfig.VERSION_NAME}")
                    setRequestProperty("Accept", "application/json")
                }

                if (conn.responseCode in 200..299) {
                    val body = BufferedReader(InputStreamReader(conn.inputStream)).use {
                        it.readText()
                    }
                    val obj = JSONObject(body)
                    val remoteCode = obj.optInt("versionCode", 0)
                    val remoteName = obj.optString("versionName", "")
                    val downloadUrl = obj.optString("downloadUrl", "")
                        .ifBlank { DEFAULT_DOWNLOAD_URL }
                    val notes = obj.optString("notes", "")

                    DebugLog.i(
                        appCtx,
                        "UpdateChecker",
                        "remoteCode=$remoteCode, localCode=${BuildConfig.VERSION_CODE}, remoteName=$remoteName"
                    )

                    if (remoteCode > BuildConfig.VERSION_CODE) {
                        result = UpdateInfo(
                            versionCode = remoteCode,
                            versionName = remoteName.ifBlank { remoteCode.toString() },
                            downloadUrl = downloadUrl,
                            notes = notes
                        )
                    }
                } else {
                    DebugLog.e(
                        appCtx,
                        "UpdateChecker",
                        "http error code=${conn.responseCode}"
                    )
                }
            } catch (e: Exception) {
                DebugLog.e(appCtx, "UpdateChecker", "check failed", e)
            } finally {
                try {
                    conn?.disconnect()
                } catch (e: Exception) {
                    // ignore
                }
            }

            mainHandler.post {
                callback(result)
            }
        }.start()
    }
}