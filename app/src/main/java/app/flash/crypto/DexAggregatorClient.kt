package app.flash.crypto

import app.flash.data.ChainSpec
import app.flash.data.SwapQuoteResult
import app.flash.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext

data class AggregatedSwapTx(
    val provider: String,
    val toRouter: String,
    val dataHex: String,
    val valueWei: BigInteger,
    val approvalSpender: String
)

/**
 * DEX aggregator quote and build client. Only sources verified live in Round 6 are wired:
 * ParaSwap / Velora (no key) and KyberSwap Aggregator (no key). 0x and 1inch need a key and
 * their build endpoints are not live-verified in this build, so they stay off (see ADDRESSES.md).
 * All calls share one OkHttp client with a 4 s call timeout.
 */
class RateLimitedException(msg: String) : RuntimeException(msg)

class DexAggregatorClient(
    private val apiKeys: (String) -> String? = { null },
    private val http: OkHttpClient = Http.shared
) {
    private val jsonMedia = "application/json".toMediaType()

    private fun paraswapChainSupported(chain: ChainSpec): Boolean =
        chain.chainId in setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L)

    suspend fun fetchKyberQuote(
        chain: ChainSpec,
        tokenIn: String,
        tokenOut: String,
        amountInRaw: BigInteger,
        decimalsOut: Int
    ): Result<SwapQuoteResult> = withContext(Dispatchers.IO) {
        if (chain.kyberChainSlug.isBlank()) return@withContext Result.failure(IllegalArgumentException("Unsupported chain"))
        runCatching {
            val url = "https://aggregator-api.kyberswap.com/${chain.kyberChainSlug}/api/v1/routes" +
                "?tokenIn=$tokenIn&tokenOut=$tokenOut&amountIn=$amountInRaw"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("x-client-id", "flash-app")
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("KyberSwap HTTP ${resp.code}" + (resp.header("Retry-After")?.let { " retry-after=$it" } ?: ""))
                val data = JSONObject(body).getJSONObject("data")
                val summary = data.getJSONObject("routeSummary")
                val router = data.optString("routerAddress", FlashAbi.KYBER_META_ROUTER_V2)
                val outRaw = BigInteger(summary.getString("amountOut"))
                val outHuman = BigDecimal(outRaw).divide(BigDecimal.TEN.pow(decimalsOut), MathContext.DECIMAL64).toDouble()
                val gas = summary.optString("gas").toLongOrNull() ?: 0L
                val impact = summary.optDouble("priceImpact", 0.0).takeIf { !it.isNaN() } ?: 0.0
                SwapQuoteResult(
                    provider = "Kyber",
                    amountOutRaw = outRaw,
                    amountOutHuman = outHuman,
                    estimatedGas = gas,
                    routerTarget = router,
                    rawJson = data.toString(),
                    priceImpactPct = impact
                )
            }
        }
    }

    suspend fun buildKyberTx(
        chain: ChainSpec,
        routeDataJson: String,
        senderAddress: String,
        recipientAddress: String,
        slippageBps: Int = 100
    ): Result<AggregatedSwapTx> = withContext(Dispatchers.IO) {
        // Retry on 429 with exponential backoff so a rate-limited build is never recorded as a
        // permanent failure for a green deal.
        var lastErr: Throwable? = null
        for (attempt in 0 until 4) {
            val res = runCatching {
                val data = JSONObject(routeDataJson)
                val payload = JSONObject().apply {
                    put("routeSummary", data.getJSONObject("routeSummary"))
                    put("sender", senderAddress)
                    put("recipient", recipientAddress)
                    put("slippageTolerance", slippageBps)
                }
                val url = "https://aggregator-api.kyberswap.com/${chain.kyberChainSlug}/api/v1/route/build"
                val req = Request.Builder()
                    .url(url)
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .header("Accept", "application/json")
                    .header("x-client-id", "flash-app")
                    .build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        if (resp.code == 429) throw RateLimitedException("KyberSwap build HTTP 429" + (resp.header("Retry-After")?.let { " retry-after=$it" } ?: ""))
                        error("KyberSwap build HTTP ${resp.code}" + (resp.header("Retry-After")?.let { " retry-after=$it" } ?: "") + ": ${body.take(140)}")
                    }
                    val d = JSONObject(body).getJSONObject("data")
                    val router = d.getString("routerAddress")
                    val dataHex = d.getString("data")
                    val value = d.optString("transactionValue", "0").toBigIntegerOrNull() ?: BigInteger.ZERO
                    AggregatedSwapTx("Kyber", router, dataHex, value, router)
                }
            }
            if (res.isSuccess) return@withContext res
            lastErr = res.exceptionOrNull()
            val msg = lastErr?.message.orEmpty()
            if (msg.contains("429") || msg.contains("rate", ignoreCase = true) || lastErr is RateLimitedException) {
                kotlinx.coroutines.delay(4_000L * (attempt + 1))
            } else break
        }
        Result.failure(lastErr ?: IllegalStateException("Kyber build failed"))
    }

    suspend fun fetchParaSwapQuote(
        chain: ChainSpec,
        tokenIn: String,
        decimalsIn: Int,
        tokenOut: String,
        decimalsOut: Int,
        amountInRaw: BigInteger
    ): Result<SwapQuoteResult> = withContext(Dispatchers.IO) {
        if (!paraswapChainSupported(chain)) {
            return@withContext Result.failure(IllegalArgumentException("Unsupported chain"))
        }
        runCatching {
            val url = "https://api.paraswap.io/prices/?srcToken=$tokenIn&destToken=$tokenOut" +
                "&amount=$amountInRaw&srcDecimals=$decimalsIn&destDecimals=$decimalsOut" +
                "&side=SELL&network=${chain.chainId}"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "Flash/1.3 (Android)")
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("ParaSwap HTTP ${resp.code}" + (resp.header("Retry-After")?.let { " retry-after=$it" } ?: ""))
                val pr = JSONObject(body).getJSONObject("priceRoute")
                val outRaw = BigInteger(pr.getString("destAmount"))
                val outHuman = BigDecimal(outRaw).divide(BigDecimal.TEN.pow(decimalsOut), MathContext.DECIMAL64).toDouble()
                val gas = pr.optString("gasCost").toLongOrNull() ?: 0L
                val router = pr.optString("contractAddress", FlashAbi.PARASWAP_AUGUSTUS_V6)
                SwapQuoteResult(
                    provider = "ParaSwap",
                    amountOutRaw = outRaw,
                    amountOutHuman = outHuman,
                    estimatedGas = gas,
                    routerTarget = router,
                    rawJson = pr.toString()
                )
            }
        }
    }

    suspend fun buildParaSwapTx(
        chain: ChainSpec,
        priceRouteJson: String,
        slippageBps: Int = 100,
        userAddress: String,
        ignoreChecks: Boolean = true
    ): Result<AggregatedSwapTx> = withContext(Dispatchers.IO) {
        // Retry on 429 with exponential backoff so a rate-limited build is never recorded as a
        // permanent failure for a green deal.
        var lastErr: Throwable? = null
        for (attempt in 0 until 4) {
            val res = runCatching {
                val pr = JSONObject(priceRouteJson)
                val destAmt = BigInteger(pr.getString("destAmount"))
                val minDest = destAmt.multiply(BigInteger.valueOf((10_000 - slippageBps).coerceAtLeast(1).toLong()))
                    .divide(BigInteger.valueOf(10_000L))
                val payload = JSONObject().apply {
                    put("srcToken", pr.getString("srcToken"))
                    put("destToken", pr.getString("destToken"))
                    put("srcAmount", pr.getString("srcAmount"))
                    put("destAmount", minDest.toString())
                    put("priceRoute", pr)
                    put("userAddress", userAddress)
                    put("partner", "flashapp")
                }
                val url = "https://api.paraswap.io/transactions/${chain.chainId}?ignoreChecks=$ignoreChecks"
                val req = Request.Builder()
                    .url(url)
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .header("Accept", "application/json")
                    .header("User-Agent", "Flash/1.3 (Android)")
                    .build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        if (resp.code == 429) throw RateLimitedException("ParaSwap build HTTP 429" + (resp.header("Retry-After")?.let { " retry-after=$it" } ?: ""))
                        error("ParaSwap build HTTP ${resp.code}" + (resp.header("Retry-After")?.let { " retry-after=$it" } ?: "") + ": ${body.take(140)}")
                    }
                    val tx = JSONObject(body)
                    val to = tx.getString("to")
                    val data = tx.getString("data")
                    val value = tx.optString("value", "0").toBigIntegerOrNull() ?: BigInteger.ZERO
                    val spender = pr.optString("tokenTransferProxy", to).ifBlank { to }
                    AggregatedSwapTx("ParaSwap", to, data, value, spender)
                }
            }
            if (res.isSuccess) return@withContext res
            lastErr = res.exceptionOrNull()
            val msg = lastErr?.message.orEmpty()
            if (msg.contains("429") || msg.contains("rate", ignoreCase = true) || lastErr is RateLimitedException) {
                kotlinx.coroutines.delay(4_000L * (attempt + 1))
            } else break
        }
        Result.failure(lastErr ?: IllegalStateException("ParaSwap build failed"))
    }
}
