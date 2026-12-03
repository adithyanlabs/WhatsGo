package com.whatsgo.app

import android.app.Application
import com.whatsgo.app.core.crash.CrashLog
import com.whatsgo.app.di.AppContainer

class WhatsGoApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        // the engine is opened later, off the main thread: see MainActivity
        container = AppContainer(this)
    }
}
