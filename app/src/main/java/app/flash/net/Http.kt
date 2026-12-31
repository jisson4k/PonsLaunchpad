package app.flash.net

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * D2: every OkHttp client has a callTimeout of about 20 s. The scanner also enforces a hard
 * 12 s per-cycle deadline (D1), so one slow call can never freeze the scan loop.
 */
object Http {
    val shared: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Longer per-call timeout for transaction builds, deploys and receipt polling (still ~20 s). */
    val slow: OkHttpClient = shared.newBuilder()
        .callTimeout(25, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
}
