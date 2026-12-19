package com.abdullahaziz.logicheck

import android.app.Application
import com.abdullahaziz.logicheck.data.LogiCheckDatabase
import com.abdullahaziz.logicheck.data.SettingsPrefs

class LogiCheckApp : Application() {
    lateinit var database: LogiCheckDatabase
        private set

    lateinit var settingsPrefs: SettingsPrefs
        private set

    override fun onCreate() {
        super.onCreate()
        database = LogiCheckDatabase.getInstance(this)
        settingsPrefs = SettingsPrefs(this)
    }
}
