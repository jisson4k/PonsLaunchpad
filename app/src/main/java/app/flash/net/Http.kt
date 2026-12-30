package app.flash.net

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** One shared OkHttp client for the scanner, RPC and price calls: connection pool, HTTP/2, gzip, 4 s call timeout. */
object Http {
    val shared: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Slightly longer timeout for transaction builds, deploys and receipt polling. */
    val slow: OkHttpClient = shared.newBuilder()
        .callTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
}
