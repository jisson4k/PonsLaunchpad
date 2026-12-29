package app.flash

import android.app.Application
import app.flash.util.CrashReporter

class PonsFlashApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { CrashReporter.install(this) }
    }
}
