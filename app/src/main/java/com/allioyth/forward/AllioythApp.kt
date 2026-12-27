package com.allioyth.forward

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.allioyth.forward.data.AllioythDb
import com.allioyth.forward.data.ConfigStore
import com.allioyth.forward.engine.AllioythEngine
import com.allioyth.forward.security.PinManager
import com.allioyth.forward.service.AllioythWatchdogWorker

class AllioythApp : Application() {

    lateinit var config: ConfigStore
        private set
    lateinit var db: AllioythDb
        private set
    lateinit var pinManager: PinManager
        private set
    lateinit var engine: AllioythEngine
        private set

    @Volatile
    private var lastBackgroundMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        instance = this
        config = ConfigStore(this)
        applyThemeMode(config.darkModeEnabled)
        applyLanguage(config.appLanguage)
        db = AllioythDb(this)
        pinManager = PinManager(config)
        engine = AllioythEngine(this, config, db)

        runCatching { AllioythWatchdogWorker.schedule(this) }

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                lastBackgroundMs = System.currentTimeMillis()
                if (config.lockOnBackground && pinManager.isPinEnabled() && config.autoLockTimeoutSec == 0) {
                    pinManager.lockNow()
                }
            }

            override fun onStart(owner: LifecycleOwner) {
                if (config.lockOnBackground && pinManager.isPinEnabled() && lastBackgroundMs > 0L) {
                    val elapsedMs = System.currentTimeMillis() - lastBackgroundMs
                    if (elapsedMs >= config.autoLockTimeoutSec * 1000L) {
                        pinManager.lockNow()
                    }
                }
            }
        })
    }

    companion object {
        lateinit var instance: AllioythApp
            private set

        fun applyThemeMode(darkMode: Boolean) {
            val target = if (darkMode) {
                AppCompatDelegate.MODE_NIGHT_YES
            } else {
                AppCompatDelegate.MODE_NIGHT_NO
            }
            if (AppCompatDelegate.getDefaultNightMode() != target) {
                AppCompatDelegate.setDefaultNightMode(target)
            }
        }

        fun applyLanguage(lang: String) {
            val code = if (lang.equals("bn", true)) "bn" else "en"
            val target = LocaleListCompat.forLanguageTags(code)
            if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != target.toLanguageTags()) {
                AppCompatDelegate.setApplicationLocales(target)
            }
        }
    }
}
