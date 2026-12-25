package com.example.daijiameter.util

import android.content.Context
import com.example.daijiameter.AppPrefs
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DebugLog {

    private const val FILE_NAME = "debug_log.txt"
    private const val MAX_SIZE_BYTES = 256 * 1024L
    private const val KEEP_SIZE_BYTES = 128 * 1024L
    private val lock = Any()

    private fun logFile(context: Context): File =
        File(context.applicationContext.filesDir, FILE_NAME)

    fun i(context: Context, tag: String, message: String) {
        write(context, "I", tag, message, null)
    }

    fun e(context: Context, tag: String, message: String, throwable: Throwable? = null) {
        write(context, "E", tag, message, throwable)
    }

    private fun write(
        context: Context,
        level: String,
        tag: String,
        message: String,
        throwable: Throwable?
    ) {
        if (!AppPrefs.isLogEnabled(context)) return

        synchronized(lock) {
            try {
                val file = logFile(context)
                val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
                    .format(Date())
                val line = buildString {
                    append(time)
                    append(" ")
                    append(level)
                    append("/")
                    append(tag)
                    append(": ")
                    append(message)
                    if (throwable != null) {
                        append("\n")
                        append(throwable.stackTraceToString())
                    }
                    append("\n")
                }
                file.appendText(line, Charsets.UTF_8)

                if (file.length() > MAX_SIZE_BYTES) {
                    val bytes = file.readBytes()
                    val start = (bytes.size.toLong() - KEEP_SIZE_BYTES)
                        .coerceAtLeast(0L)
                        .toInt()
                    val tail = bytes.copyOfRange(start, bytes.size)
                    file.writeBytes(tail)
                }
            } catch (e: Exception) {
                // 日志失败不影响主流程
            }
        }
    }

    fun read(context: Context): String {
        synchronized(lock) {
            return try {
                val file = logFile(context)
                if (!file.exists()) "" else file.readText(Charsets.UTF_8)
            } catch (e: Exception) {
                ""
            }
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            try {
                val file = logFile(context)
                if (file.exists()) file.writeText("")
            } catch (e: Exception) {
                // ignore
            }
        }
    }
}