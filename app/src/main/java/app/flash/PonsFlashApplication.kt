package app.flash

import android.app.Application
import android.os.StrictMode
import app.flash.util.CrashReporter

class PonsFlashApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        if (BuildConfig.DEBUG) {
            // Debug builds: any network or disk work on the main thread crashes so it is caught early.
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectNetwork()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .penaltyDeath()
                    .build()
            )
        }
    }
}
