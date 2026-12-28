package com.nabil.ponslauncher.crypto

import com.nabil.ponslauncher.data.ChainSpec
import com.nabil.ponslauncher.data.SwapQuoteResult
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
import java.util.concurrent.TimeUnit

data class AggregatedSwapTx(
    val provider: String,
    val toRouter: String,
    val dataHex: String,
    val valueWei: BigInteger,
    val approvalSpender: String
)

/**
 * Public no-key DEX aggregator quote & tx builder client:
 * - EVM: ParaSwap / Velora v5 (primary, quotes + POST /transactions/{network}) and KyberSwap v1
 * - Solana: Jupiter Quote API v1
 */
class DexAggregatorClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMedia = "application/json".toMediaType()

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
                .header("x-client-id", "pons-flash")
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("KyberSwap HTTP ${resp.code}")
                val data = JSONObject(body).getJSONObject("data")
                val summary = data.getJSONObject("routeSummary")
                val router = data.optString("routerAddress", FlashAbi.KYBER_META_ROUTER_V2)
                val outRaw = BigInteger(summary.getString("amountOut"))
                val outHuman = BigDecimal(outRaw).divide(BigDecimal.TEN.pow(decimalsOut), MathContext.DECIMAL64).toDouble()
                val gas = summary.optString("gas").toLongOrNull() ?: 0L
                val impact = summary.optDouble("priceImpact", 0.0).takeIf { !it.isNaN() } ?: 0.0
                SwapQuoteResult(
                    provider = "KyberSwap",
                    amountOutRaw = outRaw,
                    amountOutHuman = outHuman,
                    estimatedGas = gas,
                    routerTarget = router,
                    rawJson = summary.toString(),
                    priceImpactPct = impact
                )
            }
        }
    }

    suspend fun buildKyberTx(
        chain: ChainSpec,
        routeSummaryJson: String,
        senderAddress: String,
        recipientAddress: String,
        slippageBps: Int = 100
    ): Result<AggregatedSwapTx> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("routeSummary", JSONObject(routeSummaryJson))
                put("sender", senderAddress)
                put("recipient", recipientAddress)
                put("slippageTolerance", slippageBps)
            }
            val url = "https://aggregator-api.kyberswap.com/${chain.kyberChainSlug}/api/v1/route/build"
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMedia))
                .header("Accept", "application/json")
                .header("x-client-id", "pons-flash")
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("KyberSwap build HTTP ${resp.code}")
                val d = JSONObject(body).getJSONObject("data")
                val router = d.getString("routerAddress")
                val dataHex = d.getString("data")
                val value = d.optString("transactionValue", "0").toBigIntegerOrNull() ?: BigInteger.ZERO
                AggregatedSwapTx("KyberSwap", router, dataHex, value, router)
            }
        }
    }

    suspend fun fetchParaSwapQuote(
        chain: ChainSpec,
        tokenIn: String,
        decimalsIn: Int,
        tokenOut: String,
        decimalsOut: Int,
        amountInRaw: BigInteger
    ): Result<SwapQuoteResult> = withContext(Dispatchers.IO) {
        if (chain.chainId !in setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L)) {
            return@withContext Result.failure(IllegalArgumentException("Unsupported chain"))
        }
        runCatching {
            val url = "https://api.paraswap.io/prices/?srcToken=$tokenIn&destToken=$tokenOut" +
                "&amount=$amountInRaw&srcDecimals=$decimalsIn&destDecimals=$decimalsOut" +
                "&side=SELL&network=${chain.chainId}"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "PonsFlash/2.0 (Android)")
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("ParaSwap HTTP ${resp.code}")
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
        runCatching {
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
                put("partner", "ponsflash")
            }
            val url = "https://api.paraswap.io/transactions/${chain.chainId}?ignoreChecks=$ignoreChecks"
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMedia))
                .header("Accept", "application/json")
                .header("User-Agent", "PonsFlash/2.0 (Android)")
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("ParaSwap build HTTP ${resp.code}: ${body.take(140)}")
                val tx = JSONObject(body)
                val to = tx.getString("to")
                val data = tx.getString("data")
                val value = tx.optString("value", "0").toBigIntegerOrNull() ?: BigInteger.ZERO
                val spender = pr.optString("tokenTransferProxy", to).ifBlank { to }
                AggregatedSwapTx("ParaSwap", to, data, value, spender)
            }
        }
    }

    suspend fun fetchJupiterQuote(
        inputMint: String,
        outputMint: String,
        amountInRaw: BigInteger,
        decimalsOut: Int,
        slippageBps: Int = 100
    ): Result<SwapQuoteResult> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://lite-api.jup.ag/swap/v1/quote" +
                "?inputMint=$inputMint&outputMint=$outputMint&amount=$amountInRaw&slippageBps=$slippageBps"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "PonsFlash/2.0 (Android)")
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Jupiter HTTP ${resp.code}")
                val o = JSONObject(body)
                val outRaw = BigInteger(o.getString("outAmount"))
                val outHuman = BigDecimal(outRaw).divide(BigDecimal.TEN.pow(decimalsOut), MathContext.DECIMAL64).toDouble()
                val impact = o.optString("priceImpactPct").toDoubleOrNull() ?: 0.0
                SwapQuoteResult(
                    provider = "Jupiter v1",
                    amountOutRaw = outRaw,
                    amountOutHuman = outHuman,
                    rawJson = body,
                    priceImpactPct = impact * 100.0
                )
            }
        }
    }

    suspend fun buildJupiterSwapTransaction(
        quoteResponseJson: String,
        userPublicKey: String,
        priorityFeeMicroLamports: Long = 0L
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("userPublicKey", userPublicKey)
                put("quoteResponse", JSONObject(quoteResponseJson))
                put("wrapAndUnwrapSol", true)
                put("dynamicComputeUnitLimit", true)
                if (priorityFeeMicroLamports > 0L) {
                    put("computeUnitPriceMicroLamports", priorityFeeMicroLamports)
                }
            }
            val req = Request.Builder()
                .url("https://lite-api.jup.ag/swap/v1/swap")
                .post(payload.toString().toRequestBody(jsonMedia))
                .header("Accept", "application/json")
                .header("User-Agent", "PonsFlash/2.0 (Android)")
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Jupiter swap build HTTP ${resp.code}: ${body.take(140)}")
                val txB64 = JSONObject(body).optString("swapTransaction")
                require(txB64.isNotBlank()) { "Jupiter returned empty swapTransaction" }
                txB64
            }
        }
    }
}
