package com.nabil.ponslauncher.crypto

import com.nabil.ponslauncher.data.ChainSpec
import com.nabil.ponslauncher.data.LendingPosition
import com.nabil.ponslauncher.data.LiquidationOpportunity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Real lending position & liquidation opportunity scanner:
 * - Morpho Blue public GraphQL API (Ethereum 1 & Base 8453) — live-verified 2026-12-28
 * - Aave V3 / Spark on-chain Borrow event log scanner (chunked eth_getLogs over last 50k blocks, no indexer!)
 */
class LendingApiClient(
    private val evmRpc: EvmRpcClient,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMedia = "application/json".toMediaType()
    private val morphoGraphQl = "https://blue-api.morpho.org/graphql"

    /** Official Morpho Blue LIF = min(1.15, 1 / (1 - 0.3 * (1 - lltv))). Returns bonus %. */
    fun morphoLiquidationBonusPct(lltvRaw: String): Double {
        val lltv = lltvRaw.toBigDecimalOrNull()?.divide(BigDecimal.TEN.pow(18))?.toDouble() ?: return 5.0
        val denom = 1.0 - 0.3 * (1.0 - lltv.coerceIn(0.0, 0.999))
        val lif = if (denom > 0.0) (1.0 / denom).coerceAtMost(1.15) else 1.15
        return ((lif - 1.0) * 100.0).coerceAtLeast(0.0)
    }

    private suspend fun queryMorpho(gql: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().put("query", gql)
            val req = Request.Builder()
                .url(morphoGraphQl)
                .post(payload.toString().toRequestBody(jsonMedia))
                .header("Accept", "application/json")
                .header("User-Agent", "PonsFlash/2.0 (Android)")
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Morpho API HTTP ${resp.code}")
                val obj = JSONObject(body)
                obj.optJSONObject("data") ?: error("Morpho API empty data")
            }
        }
    }

    /** Fetch owner's live Morpho Blue positions on Ethereum (1) and Base (8453). */
    suspend fun fetchMorphoUserPositions(ownerEvm: String): Result<List<LendingPosition>> {
        if (!EvmCrypto.isValidAddress(ownerEvm)) return Result.success(emptyList())
        val q = """{ marketPositions(first: 20, where: { chainId_in: [1, 8453], userAddress_in: ["$ownerEvm"] }) { items { healthFactor state { borrowAssetsUsd collateralUsd } market { marketId lltv loanAsset { address symbol } collateralAsset { address symbol } morphoBlue { chain { id } address } } } } }"""
        return queryMorpho(q).map { data ->
            val items = data.optJSONObject("marketPositions")?.optJSONArray("items") ?: return@map emptyList()
            buildList {
                for (i in 0 until items.length()) {
                    val it = items.optJSONObject(i) ?: continue
                    val state = it.optJSONObject("state") ?: continue
                    val mkt = it.optJSONObject("market") ?: continue
                    val colUsd = state.optDouble("collateralUsd", 0.0).takeIf { !it.isNaN() } ?: 0.0
                    val debtUsd = state.optDouble("borrowAssetsUsd", 0.0).takeIf { !it.isNaN() } ?: 0.0
                    if (colUsd < 0.01 && debtUsd < 0.01) continue
                    val hf = if (it.isNull("healthFactor")) Double.POSITIVE_INFINITY else it.optDouble("healthFactor", Double.POSITIVE_INFINITY)
                    val mb = mkt.optJSONObject("morphoBlue")
                    val cidNum = mb?.optJSONObject("chain")?.optInt("id", 1) ?: 1
                    val cid = if (cidNum == 8453) "base" else "eth"
                    val lltvPct = (mkt.optString("lltv").toBigDecimalOrNull()
                        ?.divide(BigDecimal.TEN.pow(16))?.toDouble() ?: 0.0)
                    val loan = mkt.optJSONObject("loanAsset")
                    val col = mkt.optJSONObject("collateralAsset")
                    add(
                        LendingPosition(
                            id = "morpho_${cid}_${mkt.optString("marketId")}",
                            chainId = cid,
                            protocol = "Morpho Blue",
                            poolAddress = mb?.optString("address").orEmpty(),
                            totalCollateralUsd = colUsd,
                            totalDebtUsd = debtUsd,
                            availableBorrowsUsd = ((colUsd * lltvPct / 100.0) - debtUsd).coerceAtLeast(0.0),
                            currentLiquidationThresholdPct = lltvPct,
                            ltvPct = lltvPct,
                            healthFactor = hf,
                            collateralSymbol = col?.optString("symbol").orEmpty().ifBlank { "Collateral" },
                            debtSymbol = loan?.optString("symbol").orEmpty().ifBlank { "Debt" },
                            collateralAssetAddress = col?.optString("address").orEmpty(),
                            debtAssetAddress = loan?.optString("address").orEmpty(),
                            isAaveFork = false,
                            marketId = mkt.optString("marketId")
                        )
                    )
                }
            }
        }
    }

    /** Fetch liquidatable Morpho Blue positions (HF <= 1.0) on Ethereum and Base. */
    suspend fun scanMorphoLiquidations(limit: Int = 15): Result<List<LiquidationOpportunity>> {
        val q = """{ marketPositions(first: $limit, where: { chainId_in: [1, 8453], healthFactor_lte: 1.0, healthFactor_gte: 0.01 }) { items { healthFactor user { address } state { borrowAssets borrowAssetsUsd collateral collateralUsd } market { marketId lltv loanAsset { address symbol decimals } collateralAsset { address symbol decimals } morphoBlue { chain { id } address } } } } }"""
        return queryMorpho(q).map { data ->
            val items = data.optJSONObject("marketPositions")?.optJSONArray("items") ?: return@map emptyList()
            buildList {
                for (i in 0 until items.length()) {
                    val it = items.optJSONObject(i) ?: continue
                    val state = it.optJSONObject("state") ?: continue
                    val mkt = it.optJSONObject("market") ?: continue
                    val debtUsd = state.optDouble("borrowAssetsUsd", 0.0).takeIf { !it.isNaN() } ?: 0.0
                    val colUsd = state.optDouble("collateralUsd", 0.0).takeIf { !it.isNaN() } ?: 0.0
                    if (debtUsd < 1.0) continue
                    val borrower = it.optJSONObject("user")?.optString("address").orEmpty()
                    if (!EvmCrypto.isValidAddress(borrower)) continue
                    val hf = it.optDouble("healthFactor", 0.0)
                    val lltvRaw = mkt.optString("lltv")
                    val bonusPct = morphoLiquidationBonusPct(lltvRaw)
                    val mb = mkt.optJSONObject("morphoBlue")
                    val cidNum = mb?.optJSONObject("chain")?.optInt("id", 1) ?: 1
                    val cid = if (cidNum == 8453) "base" else "eth"
                    val loan = mkt.optJSONObject("loanAsset")
                    val col = mkt.optJSONObject("collateralAsset")
                    val estNet = (debtUsd * bonusPct / 100.0) - (if (cid == "eth") 4.0 else 0.1)
                    add(
                        LiquidationOpportunity(
                            id = "morpho_${cid}_${borrower.takeLast(6)}_${mkt.optString("marketId").takeLast(6)}",
                            chainId = cid,
                            protocol = "Morpho Blue",
                            poolAddress = mb?.optString("address").orEmpty(),
                            borrower = borrower,
                            healthFactor = hf,
                            collateralUsd = colUsd,
                            debtUsd = debtUsd,
                            liquidationBonusPct = bonusPct,
                            estNetUsd = estNet,
                            collateralAssetAddress = col?.optString("address").orEmpty(),
                            collateralSymbol = col?.optString("symbol").orEmpty(),
                            collateralDecimals = col?.optInt("decimals", 18) ?: 18,
                            debtAssetAddress = loan?.optString("address").orEmpty(),
                            debtSymbol = loan?.optString("symbol").orEmpty(),
                            debtDecimals = loan?.optInt("decimals", 6) ?: 6,
                            debtRaw = state.optString("borrowAssets"),
                            marketId = mkt.optString("marketId"),
                            lltvRaw = lltvRaw
                        )
                    )
                }
            }.sortedByDescending { it.estNetUsd }
        }
    }

    /**
     * Indexer-free Aave V3 / Spark liquidation scanner:
     * Queries Borrow events over the last 50,000 blocks via chunked eth_getLogs,
     * extracts unique onBehalfOf borrowers, then ethCallBatch-es getUserAccountData.
     */
    suspend fun scanAaveBorrowersForLiquidations(
        chain: ChainSpec,
        rpcUrl: String,
        maxLookbackBlocks: Long = 50_000L,
        chunkSize: Long = 10_000L
    ): Result<List<LiquidationOpportunity>> = runCatching {
        val pools = ChainRegistry.aavePoolsForChain(chain.id)
        if (pools.isEmpty()) return@runCatching emptyList()
        // Publicnode blocks archive getLogs on Arbitrum; use official fallback if configured
        val logRpc = if (chain.id == "arb" && rpcUrl.contains("publicnode", ignoreCase = true)) {
            chain.fallbackRpcUrls.firstOrNull() ?: rpcUrl
        } else rpcUrl
        val latest = evmRpc.getBlockNumber(logRpc).getOrThrow()
        val start = (latest - maxLookbackBlocks).coerceAtLeast(0L)
        val out = mutableListOf<LiquidationOpportunity>()

        for (pool in pools) {
            val borrowers = linkedSetOf<String>()
            var from = start
            while (from <= latest && borrowers.size < 120) {
                val to = (from + chunkSize - 1L).coerceAtMost(latest)
                val logs = evmRpc.getLogs(
                    rpcUrl = logRpc,
                    address = pool.address,
                    fromBlock = from,
                    toBlock = to,
                    topics = listOf(FlashAbi.AAVE_BORROW_EVENT_TOPIC0)
                ).getOrNull().orEmpty()
                for (log in logs) {
                    // topic[2] is indexed onBehalfOf
                    val tp2 = log.topics.getOrNull(2)?.removePrefix("0x").orEmpty()
                    if (tp2.length == 64) {
                        val addr = "0x" + tp2.substring(24, 64).lowercase(Locale.US)
                        if (EvmCrypto.isValidAddress(addr)) borrowers.add(addr)
                    }
                }
                from = to + 1L
            }
            if (borrowers.isEmpty()) continue
            val list = borrowers.take(80)
            val calls = list.map { it to FlashAbi.aaveGetUserAccountData(it) }
            val results = evmRpc.ethCallBatch(logRpc, calls).getOrNull().orEmpty()
            list.forEachIndexed { idx, borrower ->
                val data = FlashAbi.decodeAaveUserAccountData(results.getOrNull(idx)) ?: return@forEachIndexed
                if (data.totalDebtUsd >= 5.0 && data.healthFactor > 0.0 && data.healthFactor < 1.0) {
                    val bonusPct = 5.0 // Standard Aave V3 / Spark liquidation bonus floor
                    val maxRepayUsd = data.totalDebtUsd * 0.5
                    val gasUsd = if (chain.id == "eth") 4.0 else 0.1
                    out += LiquidationOpportunity(
                        id = "aave_${chain.id}_${pool.id}_${borrower.takeLast(6)}",
                        chainId = chain.id,
                        protocol = pool.name,
                        poolAddress = pool.address,
                        borrower = borrower,
                        healthFactor = data.healthFactor,
                        collateralUsd = data.totalCollateralUsd,
                        debtUsd = data.totalDebtUsd,
                        liquidationBonusPct = bonusPct,
                        estNetUsd = (maxRepayUsd * bonusPct / 100.0) - gasUsd
                    )
                }
            }
        }
        out.sortedByDescending { it.estNetUsd }
    }
}
