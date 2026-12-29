package com.nabil.ponslauncher

import android.app.Application
import com.nabil.ponslauncher.util.CrashReporter

class PonsFlashApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { CrashReporter.install(this) }
    }
}
