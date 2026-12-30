package app.flash

import android.app.Application
import android.os.StrictMode
import app.flash.util.CrashReporter

class PonsFlashApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        // JVM Robolectric and instrumented tests run against the debug build and write shared prefs on the main thread.
        val isRobolectric = runCatching { Class.forName("org.robolectric.Robolectric") }.isSuccess
        val isInstrumented = runCatching { Class.forName("androidx.test.platform.app.InstrumentationRegistry") }.isSuccess
        if (BuildConfig.DEBUG && !isRobolectric && !isInstrumented) {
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
