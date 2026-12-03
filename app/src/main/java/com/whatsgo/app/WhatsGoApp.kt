package com.whatsgo.app

import android.app.Application
import com.whatsgo.app.core.call.CallManager
import com.whatsgo.app.di.AppContainer

class WhatsGoApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        CallManager.attach(this)
    }
}
