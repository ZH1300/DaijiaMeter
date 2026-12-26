package com.example.daijiameter

import android.content.Context

object AppPrefs {
    private const val PREF_NAME = "daijia_prefs"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    private const val KEY_VOICE = "voice_enabled"
    private const val KEY_LOG_UNLOCKED = "log_entry_unlocked"
    private const val KEY_LOG_ENABLED = "debug_log_enabled"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun isKeepScreenOn(context: Context): Boolean =
        prefs(context).getBoolean(KEY_KEEP_SCREEN_ON, true)

    fun setKeepScreenOn(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEEP_SCREEN_ON, enabled).apply()
    }

    fun isVoiceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VOICE, true)

    fun setVoiceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_VOICE, enabled).apply()
    }

    fun isLogEntryUnlocked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_LOG_UNLOCKED, false)

    fun setLogEntryUnlocked(context: Context, unlocked: Boolean) {
        prefs(context).edit().putBoolean(KEY_LOG_UNLOCKED, unlocked).apply()
    }

    fun isLogEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_LOG_ENABLED, false)

    fun setLogEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_LOG_ENABLED, enabled).apply()
    }
}