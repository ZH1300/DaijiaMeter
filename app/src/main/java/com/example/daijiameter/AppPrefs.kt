package com.example.daijiameter

import android.content.Context

object AppPrefs {
    private const val PREF_NAME = "daijia_prefs"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    private const val KEY_VOICE = "voice_enabled"
    private const val KEY_LOG_UNLOCKED_LEGACY = "log_entry_unlocked"
    private const val KEY_LOG_ENABLED = "debug_log_enabled"

    /**
     * 日志入口只保存在当前进程内，不能写入 SharedPreferences。
     * 这样划掉最近任务、系统回收进程或退出应用后，入口会自动恢复隐藏。
     */
    @Volatile
    private var logEntryUnlockedInSession = false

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

    fun isLogEntryUnlocked(): Boolean = logEntryUnlockedInSession

    fun setLogEntryUnlocked(context: Context, unlocked: Boolean) {
        logEntryUnlockedInSession = unlocked
        // 清掉旧版本遗留的持久化值，避免升级后仍被误认为已开启。
        prefs(context).edit().remove(KEY_LOG_UNLOCKED_LEGACY).apply()
    }

    fun isLogEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_LOG_ENABLED, false)

    fun setLogEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_LOG_ENABLED, enabled).apply()
    }
}
