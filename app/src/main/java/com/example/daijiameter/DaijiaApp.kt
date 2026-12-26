package com.example.daijiameter

import android.app.Application

class DaijiaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // 应用冷启动（大退后重新打开）时关闭隐藏日志入口
        AppPrefs.setLogEntryUnlocked(this, false)
    }
}