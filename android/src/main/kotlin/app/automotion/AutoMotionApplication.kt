package app.automotion

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import app.automotion.aiassistant.DisplayScaleManager
import app.automotion.i18n.inAppLanguage

class AutoMotionApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(DisplayScaleManager.wrapContext(base).inAppLanguage())
    }

    override fun onCreate() {
        super.onCreate()
        DisplayScaleManager.syncApplication(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        DisplayScaleManager.syncApplication(this, newConfig)
    }
}
