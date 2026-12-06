package net.damoon.launcher

import android.app.Application
import net.damoon.launcher.core.Paths

class DamoonApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Paths.init(this)
    }
}
