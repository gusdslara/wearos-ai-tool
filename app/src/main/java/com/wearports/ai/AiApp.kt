package com.wearports.ai

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.wearports.ai.core.KeyVault
import com.wearports.ai.core.Prefs
import com.wearports.ai.core.Store
import com.wearports.ai.net.AiService

class AiApp : Application() {
    lateinit var vault: KeyVault; private set
    lateinit var prefs: Prefs; private set
    lateinit var store: Store; private set
    lateinit var ai: AiService; private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        vault = KeyVault(this)
        prefs = Prefs(this)
        store = Store(this)
        ai = AiService(vault, prefs)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_JOBS, "Criações e pesquisas", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    companion object {
        const val CHANNEL_JOBS = "jobs"
        lateinit var instance: AiApp; private set
    }
}
