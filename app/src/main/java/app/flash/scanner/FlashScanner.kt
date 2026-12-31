package app.flash.scanner

import app.flash.crypto.ChainRegistry
import app.flash.crypto.DexAggregatorClient
import app.flash.crypto.EvmCrypto
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.FlashAbi
import app.flash.crypto.LoanSizing
import app.flash.crypto.TradeAbi
import app.flash.crypto.UniswapV3
import app.flash.data.ChainFamily
import app.flash.data.ChainSpec
import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy
import app.flash.data.PriceService
import app.flash.data.ScanCacheStore
import app.flash.data.ScanSizes
import app.flash.data.SwapQuoteResult
import app.flash.data.TokenSpec
import app.flash.execution.ExecutionMath
import app.flash.net.SourceRateLimiter
import app.flash.net.TokenBucket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class ScannerDeps(
    val aggregators: DexAggregatorClient = DexAggregatorClient(),
    val evmRpc: EvmRpcClient = EvmRpcClient(),
    val prices: PriceService = PriceService(),
    val concurrency: Int = 12,
    /** D3: price/liquidity caches persisted to disk so a relaunch starts warm. */
    val cache: ScanCacheStore? = null
)

/**
 * Live streaming scanner (v1.3.0). Every number comes from a live quote and a live gas/liquidity read.
 * - A2: every leg is sized on the previous leg's minimum guaranteed output
 *   (quoted out x (1 - slippage)), exactly like the executor. Dust is counted in the net.
 * - A4: every row passes sanity gates (net <= 2% of size, registry decimals, quote token match)
 *   before it can show; dropped rows are logged in the scan status sheet.
 * - B2: green when net after loan fee, gas and dust is above $0.
 * - D1: hard per-cycle deadline (12 s); partial results are kept.
 */
class FlashScanner(private val deps: ScannerDeps = ScannerDeps()) : ScanEngine {
    private val pairSem = Semaphore(deps.concurrency.coerceAtLeast(1))
    private val quoteSem = Semaphore(deps.concurrency.coerceAtLeast(1))
    private val limiters = SourceRateLimiter()
    private val quotesRequested = AtomicInteger(0)
    private val quotesFailed = AtomicInteger(0)
    private val sourceStatus = ConcurrentHashMap<String, String>()

    // Caches: prices and gas for 10 s, liquidity for 10 s, decimals forever.
    @Volatile private var spotCache: Map<String, Double> = emptyMap()
    @Volatile private var spotFetchedAtMs: Long = 0L
    private val gasCache = ConcurrentHashMap<String, Pair<Long, GasInfo>>()
    private val decimalsCache = ConcurrentHashMap<String, Int>()
    private val liquidityCache = ConcurrentHashMap<String, Pair<Long, BigInteger>>()
    private var liquidityLoadedFromDisk = false

    private val _lastCycle = MutableStateFlow<CycleStats?>(null)
    override val lastCycle: StateFlow<CycleStats?> = _lastCycle.asStateFlow()
    private val _sourceHealth = MutableStateFlow<Map<String, String>>(emptyMap())
    override val sourceHealth: StateFlow<Map<String, String>> = _sourceHealth.asStateFlow()
    private val cycleCounter = AtomicInteger(0)

    private data class GasInfo(
        val nativeUsd: Double,
        val effectiveWei: BigInteger,
        val gwei: Double,
        val l2ExtraUsd: Double,
        val note: String
    ) {
        fun costUsd(gasUnits: Long): Double = ExecutionMath.gasUsd(gasUnits, effectiveWei, nativeUsd) + l2ExtraUsd
    }

    private data class SizeInput(val sizeUsd: Double, val raw: BigInteger, val capped: Boolean)

    override fun scan(request: ScanRequest): Flow<Deal> = channelFlow {
        val started = System.currentTimeMillis()
        val cycle = cycleCounter.incrementAndGet()
        quotesRequested.set(0)
        quotesFailed.set(0)
        sourceStatus.clear()
        val errors = ConcurrentHashMap<String, String>()
        val notes = ConcurrentHashMap<String, String>()
        val dropped = ConcurrentHashMap<String, String>()
        val chainLastRefresh = ConcurrentHashMap<String, Long>()
        val pairsScanned = AtomicInteger(0)
        val greens = AtomicInteger(0)

        val deadlineAt = started + request.cycleDeadlineMs.coerceAtLeast(1_000L)
        val chains = ChainRegistry.CHAINS.filter { it.id in request.enabledChainIds && it.family == ChainFamily.EVM }

        val spot = withTimeoutOrNull((deadlineAt - System.currentTimeMillis()).coerceAtLeast(500L)) { spotPrices(request) } ?: spotCache

        coroutineScope {
            chains.forEach { chain ->
                launch(Dispatchers.IO) {
                    try {
                        val remaining = (deadlineAt - System.currentTimeMillis()).coerceAtLeast(200L)
                        withTimeoutOrNull(remaining) {
                            scanChain(chain, request, spot, errors, notes, dropped) { deal ->
                                pairsScanned.incrementAndGet()
                                if (deal.isGreen) greens.incrementAndGet()
                                send(deal)
                            }
                        } ?: run {
                            notes["${chain.id}_deadline"] = "${chain.name}: cycle deadline hit, partial results kept"
                            chainLastRefresh[chain.id] = System.currentTimeMillis()
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errors[chain.id] = "${chain.name}: ${e.message ?: e::class.simpleName}"
                    } finally {
                        chainLastRefresh[chain.id] = System.currentTimeMillis()
                    }
                }
            }
        }

        persistCaches()
        val finished = System.currentTimeMillis()
        updateSourceHealth()
        val stats = CycleStats(
            cycleNumber = cycle,
            startedAtMs = started,
            finishedAtMs = finished,
            durationMs = (finished - started).coerceAtLeast(1L),
            pairsScanned = pairsScanned.get(),
            greens = greens.get(),
            quotesRequested = quotesRequested.get(),
            quotesFailed = quotesFailed.get(),
            sourceHealth = _sourceHealth.value,
            chainLastRefreshMs = chainLastRefresh.toMap(),
            errors = errors.values.toList(),
            notes = notes.values.toList(),
            droppedRows = dropped.values.toList()
        )
        _lastCycle.value = stats
    }

    private fun persistCaches() {
        val cache = deps.cache ?: return
        if (spotCache.isNotEmpty()) runCatching { cache.saveSpot(spotCache, spotFetchedAtMs) }
        if (liquidityCache.isNotEmpty()) {
            val entries = HashMap<String, BigInteger>()
            val at = HashMap<String, Long>()
            liquidityCache.forEach { (k, v) -> entries[k] = v.second; at[k] = v.first }
            runCatching { cache.saveLiquidity(entries, at) }
        }
    }

    private suspend fun spotPrices(@Suppress("UNUSED_PARAMETER") request: ScanRequest): Map<String, Double> {
        val now = System.currentTimeMillis()
        if (spotCache.isEmpty() && deps.cache != null) {
            val (disk, at) = deps.cache.loadSpot()
            if (disk.isNotEmpty()) {
                spotCache = disk
                spotFetchedAtMs = at
            }
        }
        if (spotCache.isNotEmpty() && now - spotFetchedAtMs < 10_000L) return spotCache
        val p = runCatching { deps.prices.fetchNativePricesUsd() }.getOrDefault(emptyMap())
        if (p.isNotEmpty()) {
            spotCache = p
            spotFetchedAtMs = now
        }
        return spotCache
    }

    private fun updateSourceHealth() {
        val out = LinkedHashMap<String, String>()
        for (id in listOf("paraswap", "kyber", "uni", "rpc", "price")) {
            val b: TokenBucket = limiters.bucket(id)
            val status = sourceStatus[id] ?: b.status()
            if (status != "ok") out[id] = status
        }
        _sourceHealth.value = out
    }

    private suspend fun scanChain(
        chain: ChainSpec,
        request: ScanRequest,
        spot: Map<String, Double>,
        errors: ConcurrentHashMap<String, String>,
        notes: ConcurrentHashMap<String, String>,
        dropped: ConcurrentHashMap<String, String>,
        emit: suspend (Deal) -> Unit
    ): Int {
        val rpcUrl = request.rpcUrls[chain.id]?.takeIf { it.startsWith("http") } ?: chain.defaultRpcUrl
        val nativePrice = spot[chain.id] ?: 0.0
        if (nativePrice <= 0.0) {
            errors[chain.id] = "${chain.name}: no live native price"
            return 0
        }
        val sources = sourcesFor(chain)
        if (sources.isEmpty()) {
            notes[chain.id] = "${chain.name}: no verified DEX quote source"
            return 0
        }
        val lender = ChainRegistry.lendersForChain(chain.id)
            .firstOrNull { it.verified && it.feeBps != null }
        if (lender == null) {
            notes[chain.id] = "${chain.name}: no verified flash lender"
            return 0
        }
        val gas = gasFor(chain, rpcUrl, nativePrice)
        if (gas == null) {
            errors[chain.id] = "${chain.name}: gas fee read failed"
            return 0
        }
        val tokens = ChainRegistry.tokensForChain(chain.id)
        val wrapped = tokens.firstOrNull { !it.isStable } ?: return 0
        val stables = tokens.filter { it.address != wrapped.address && it.isStable }
        var emitted = 0

        if (FlashStrategy.ARBITRAGE in request.strategies) {
            emitted += coroutineScope {
                stables.map { stable ->
                    async(Dispatchers.IO) {
                        pairSem.withPermit {
                            try {
                                val deal = scanPair(chain, rpcUrl, request, spot, wrapped, stable, lender, gas, sources, errors, notes, dropped)
                                if (deal != null) {
                                    emit(deal)
                                    1
                                } else 0
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                errors["${chain.id}_${stable.symbol}"] = "${chain.name} ${wrapped.symbol}/${stable.symbol}: ${e.message ?: e::class.simpleName}"
                                0
                            }
                        }
                    }
                }.awaitAll().sum()
            }
        }

        // Triangular: WETH -> USDT -> USDC -> WETH on chains with enough verified tokens.
        if (FlashStrategy.TRIANGULAR in request.strategies) {
            val tri = scanTriangular(chain, rpcUrl, request, spot, tokens, lender, gas, notes, dropped)
            tri?.let { emit(it); emitted += 1 }
        }
        return emitted
    }

    private fun sourcesFor(chain: ChainSpec): List<String> {
        val out = mutableListOf<String>()
        if (chain.chainId in setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L)) out += "paraswap"
        if (chain.kyberChainSlug.isNotBlank()) out += "kyber"
        if (chain.quoterV2.isNotBlank()) out += "uni"
        return out
    }

    private fun sourceName(id: String): String = when (id) {
        "paraswap" -> "ParaSwap"
        "kyber" -> "Kyber"
        "uni" -> "Uniswap v3"
        else -> id
    }

    private suspend fun gasFor(chain: ChainSpec, rpcUrl: String, nativePrice: Double): GasInfo? {
        val now = System.currentTimeMillis()
        gasCache[chain.id]?.let { (at, info) -> if (now - at < 10_000L) return info }
        val fees = deps.evmRpc.getEip1559Fees(rpcUrl).getOrNull()
        val effectiveWei: BigInteger
        val gwei: Double
        if (fees != null) {
            val eff = fees.nextBaseFee.add(fees.maxPriorityFeePerGas)
            effectiveWei = eff
            gwei = eff.toBigDecimal().divide(BigDecimal.TEN.pow(9), MathContext.DECIMAL64).toDouble()
        } else {
            val wei = deps.evmRpc.getGasPrice(rpcUrl).getOrNull() ?: return null
            effectiveWei = wei
            gwei = wei.toBigDecimal().divide(BigDecimal.TEN.pow(9), MathContext.DECIMAL64).toDouble()
        }
        var l2Extra = 0.0
        if (chain.id == "base" || chain.id == "opt") {
            // L2 L1 data fee pre-estimate via Base GasPriceOracle l1BaseFee() (0x4200...000F).
            // The executor uses the exact getL1Fee(bytes) read for the real transaction (A3).
            val l1Base = deps.evmRpc.ethCall(rpcUrl, "0x420000000000000000000000000000000000000F", "0x519b4bd3")
                .getOrNull()?.let { TradeAbi.words(it).firstOrNull() }
            if (l1Base != null) {
                val l1Eth = l1Base.toBigDecimal().multiply(BigDecimal.valueOf(16L * 600L))
                    .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
                l2Extra = l1Eth * nativePrice
            }
        } else if (chain.id == "arb") {
            // Arbitrum NodeInterface gasEstimateComponents(to, false, data): the L1 component is
            // gasEstimateForL1 * baseFee (docs.arbitrum.io/arbitrum-essentials/how-to-estimate-gas).
            val data = executorCallDataForL1(chain)
            val res = deps.evmRpc.ethCall(rpcUrl, ARB_NODE_INTERFACE, data).getOrNull()
            val w = TradeAbi.words(res)
            if (w.size >= 3) {
                val l1Wei = w[1].multiply(w[2])
                l2Extra = l1Wei.toBigDecimal().divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble() * nativePrice
            }
        }
        val info = GasInfo(
            nativeUsd = nativePrice,
            effectiveWei = effectiveWei,
            gwei = gwei,
            l2ExtraUsd = l2Extra,
            note = "${"%.4f".format(Locale.US, gwei)} gwei × %d gas" +
                (if (l2Extra > 0.0) " + L1 data fee (est.)" else " (est.)")
        )
        gasCache[chain.id] = now to info
        return info
    }

    /** Calldata for the Arbitrum L1 fee pre-check: gasEstimateComponents(to, false, data). */
    private fun executorCallDataForL1(chain: ChainSpec): String {
        val router = when (chain.id) {
            "arb" -> "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45"
            else -> ""
        }
        return "0x" + TradeAbi.sel("gasEstimateComponents(address,bool,bytes)") +
            TradeAbi.wordAddr(router) + TradeAbi.wordBool(false) + TradeAbi.word(3L * 32) +
            TradeAbi.bytesTail("0x" + "00".repeat(64))
    }

    private suspend fun lenderLiquidity(chain: ChainSpec, rpcUrl: String, lender: app.flash.data.FlashLenderSpec, asset: TokenSpec): BigInteger {
        if (!liquidityLoadedFromDisk) {
            liquidityLoadedFromDisk = true
            deps.cache?.let { c ->
                val (amounts, at) = c.loadLiquidity()
                amounts.forEach { (k, v) -> liquidityCache[k] = (at[k] ?: 0L) to v }
            }
        }
        val key = "${chain.id}_${lender.id}_${asset.address.lowercase(Locale.US)}"
        val now = System.currentTimeMillis()
        liquidityCache[key]?.let { (at, v) -> if (now - at < 10_000L) return v }
        val fetched = runCatching {
            val holder = if (lender.isAaveFork) {
                val resData = FlashAbi.decodeAaveReserveData(
                    deps.evmRpc.ethCall(rpcUrl, lender.address, FlashAbi.aaveGetReserveData(asset.address)).getOrNull()
                )
                resData?.aTokenAddress?.takeIf { EvmCrypto.isValidAddress(it) } ?: ""
            } else lender.address
            if (holder.isBlank()) BigInteger.ZERO
            else TradeAbi.words(deps.evmRpc.ethCall(rpcUrl, asset.address, TradeAbi.erc20BalanceOf(holder)).getOrNull()).firstOrNull()
                ?: BigInteger.ZERO
        }.getOrDefault(BigInteger.ZERO)
        liquidityCache[key] = now to fetched
        return fetched
    }

    private fun decimalsOf(chain: ChainSpec, @Suppress("UNUSED_PARAMETER") rpcUrl: String, token: TokenSpec): Int {
        if (token.decimals > 0) return token.decimals
        return decimalsCache.getOrPut("${chain.id}_${token.address.lowercase(Locale.US)}") { 18 }
    }

    private fun sizeInputs(priceIn: Double, inDec: Int, available: BigInteger, request: ScanRequest): List<SizeInput> {
        val manual = request.manualLoanSizeUsd
        if (manual != null) {
            val conv = LoanSizing.usdToToken(manual, priceIn, inDec) ?: return emptyList()
            val cap = LoanSizing.capByLiquidity(conv.rawAmount, conv.tokenAmount, available, inDec)
            return if (cap.amountRaw.signum() > 0) listOf(SizeInput(manual, cap.amountRaw, cap.capped)) else emptyList()
        }
        val oneTokenRaw = BigInteger.TEN.pow(inDec)
        val requested = mutableListOf(SizeInput(priceIn * ScanSizes.ONE_TOKEN_AMOUNT, oneTokenRaw, false))
        ScanSizes.LADDER_USD.forEach { usd ->
            val conv = LoanSizing.usdToToken(usd, priceIn, inDec) ?: return@forEach
            val cap = LoanSizing.capByLiquidity(conv.rawAmount, conv.tokenAmount, available, inDec)
            if (cap.amountRaw.signum() > 0) requested += SizeInput(usd, cap.amountRaw, cap.capped)
        }
        return requested.distinctBy { it.raw.toString() }
    }

    private suspend fun scanPair(
        chain: ChainSpec,
        rpcUrl: String,
        request: ScanRequest,
        spot: Map<String, Double>,
        wrapped: TokenSpec,
        stable: TokenSpec,
        lender: app.flash.data.FlashLenderSpec,
        gas: GasInfo,
        sources: List<String>,
        errors: ConcurrentHashMap<String, String>,
        notes: ConcurrentHashMap<String, String>,
        dropped: ConcurrentHashMap<String, String>
    ): Deal? {
        val priceIn = if (wrapped.isStable) 1.0 else spot[chain.id] ?: 0.0
        if (priceIn <= 0.0) return null
        val available = lenderLiquidity(chain, rpcUrl, lender, wrapped)
        if (available.signum() <= 0) {
            notes["${chain.id}_liq_${stable.symbol}"] = "${chain.name}: ${lender.name} holds no ${wrapped.symbol} liquidity"
            return null
        }
        val inDec = decimalsOf(chain, rpcUrl, wrapped)
        val outDec = decimalsOf(chain, rpcUrl, stable)
        val sizes = sizeInputs(priceIn, inDec, available, request)
        if (sizes.isEmpty()) return null

        val sizeOpps = coroutineScope {
            sizes.map { size ->
                async(Dispatchers.IO) {
                    scanSize(chain, rpcUrl, spot, wrapped, stable, lender, gas, sources, priceIn, inDec, outDec, size, request.slippageBps, dropped)
                }
            }.awaitAll()
        }
        val all = sizeOpps.flatten().filter { it.amountInRaw.isNotBlank() }
        if (all.isEmpty()) return null
        val best = all.maxByOrNull { it.netProfitUsd } ?: return null
        val bySize = all.groupBy { it.sizeUsd }.map { (_, l) -> l.maxByOrNull { it.netProfitUsd }!! }.sortedBy { it.sizeUsd }
        return Deal(
            id = "${chain.id}_${wrapped.symbol}_${stable.symbol}",
            chainId = chain.id,
            chainName = chain.name,
            family = ChainFamily.EVM,
            pairLabel = "${wrapped.symbol}/${stable.symbol}",
            strategy = best.strategy,
            tokenInSymbol = wrapped.symbol,
            tokenOutSymbol = stable.symbol,
            best = best,
            bySize = bySize,
            updatedAtMs = best.quotedAtMs,
            sizesFound = bySize.size,
            totalQuotes = all.size
        )
    }

    private suspend fun scanSize(
        chain: ChainSpec,
        rpcUrl: String,
        spot: Map<String, Double>,
        wrapped: TokenSpec,
        stable: TokenSpec,
        lender: app.flash.data.FlashLenderSpec,
        gas: GasInfo,
        sources: List<String>,
        priceIn: Double,
        inDec: Int,
        outDec: Int,
        size: SizeInput,
        slippageBps: Int,
        dropped: ConcurrentHashMap<String, String>
    ): List<ScanOpportunity> {
        val t0 = System.currentTimeMillis()
        val amountHuman = LoanSizing.rawToHuman(size.raw, inDec)
        if (amountHuman <= 0.0) return emptyList()

        val buys: List<Pair<String, SwapQuoteResult>> = coroutineScope {
            sources.map { src ->
                async(Dispatchers.IO) {
                    quoteOn(src, chain, rpcUrl, wrapped.address, inDec, stable.address, outDec, size.raw)?.let { src to it }
                }
            }.awaitAll().filterNotNull()
        }
        if (buys.isEmpty()) return emptyList()

        val results = coroutineScope {
            buys.map { buy ->
                async(Dispatchers.IO) {
                    // A2: the sell leg is sized on the BUY leg's minimum guaranteed output,
                    // not on its quoted output. The (quoted - minimum) dust stays in the executor.
                    val minBuyRaw = ExecutionMath.minOut(buy.second.amountOutRaw, slippageBps)
                    if (minBuyRaw.signum() <= 0) return@async null
                    val minBuyHuman = LoanSizing.rawToHuman(minBuyRaw, outDec)
                    val dustUsd = (buy.second.amountOutHuman - minBuyHuman) * 1.0
                    val sellSources = listOf(buy.first) + sources.filter { it != buy.first }
                    sellSources.mapNotNull { sellSrc ->
                        val sell = quoteOn(sellSrc, chain, rpcUrl, stable.address, outDec, wrapped.address, inDec, minBuyRaw)
                            ?: return@mapNotNull null
                        val kind = if (sellSrc == buy.first) RouteKind.ROUND_TRIP else RouteKind.CROSS_VENUE
                        val gasUnits = if (kind == RouteKind.ROUND_TRIP) 320_000L else 380_000L
                        val gasUsd = gas.costUsd(gasUnits)
                        val feeBps = lender.feeBps ?: 0
                        val netUsd = ExecutionMath.netUsd(
                            finalOutHuman = sell.amountOutHuman,
                            amountInHuman = amountHuman,
                            tokenPriceUsd = priceIn,
                            loanFeeBps = feeBps,
                            gasUsd = gasUsd,
                            dustLossUsd = dustUsd
                        )
                        val grossUsd = (sell.amountOutHuman - amountHuman) * priceIn
                        val gate = ExecutionMath.sanityFailure(
                            netUsd = netUsd,
                            grossUsd = grossUsd,
                            sizeUsd = size.sizeUsd,
                            tokenInDecimals = inDec,
                            tokenOutDecimals = outDec,
                            registryInDecimals = wrapped.decimals.takeIf { it > 0 },
                            registryOutDecimals = stable.decimals.takeIf { it > 0 },
                            quoteTokensMatch = true
                        )
                        if (gate != null) {
                            dropped["${chain.id}_${wrapped.symbol}_${stable.symbol}_${buy.first}_$sellSrc"] =
                                "${chain.name} ${wrapped.symbol}/${stable.symbol} ${ScanSizes.format(size.sizeUsd)}: dropped ($gate)"
                            return@mapNotNull null
                        }
                        val loanFeeUsd = ExecutionMath.loanFeeTokens(amountHuman, feeBps) * priceIn
                        val label = if (kind == RouteKind.ROUND_TRIP) "${sourceName(buy.first)} round trip"
                        else "${sourceName(buy.first)} → ${sourceName(sellSrc)}"
                        ScanOpportunity(
                            id = "${chain.id}_${wrapped.symbol}_${stable.symbol}_${size.sizeUsd.toInt()}_${buy.first}_${sellSrc}",
                            chainId = chain.id,
                            pairLabel = "${wrapped.symbol}/${stable.symbol}",
                            strategy = FlashStrategy.ARBITRAGE,
                            tokenInAddress = wrapped.address,
                            tokenInSymbol = wrapped.symbol,
                            tokenInDecimals = inDec,
                            tokenOutAddress = stable.address,
                            tokenOutSymbol = stable.symbol,
                            tokenOutDecimals = outDec,
                            sizeUsd = size.sizeUsd,
                            amountInHuman = amountHuman,
                            amountInRaw = size.raw.toString(),
                            routeLabel = label,
                            routeKind = kind,
                            legs = listOf(
                                RouteLeg(sourceName(buy.first), wrapped.symbol, stable.symbol, buy.second.amountOutHuman),
                                RouteLeg(sourceName(sellSrc), stable.symbol, wrapped.symbol, sell.amountOutHuman)
                            ),
                            grossDiffUsd = grossUsd,
                            loanFeeBps = feeBps,
                            lenderId = lender.id,
                            lenderName = lender.name,
                            loanFeeLabel = if (feeBps == 0) "${lender.name} 0%" else "${lender.name} ${feeBps / 100.0}%",
                            loanFeeUsd = loanFeeUsd,
                            dexFeeNote = "DEX fees are inside the quoted amounts",
                            gasUsd = gasUsd,
                            gasNote = gas.note.format(gasUnits),
                            netProfitUsd = netUsd,
                            quoteTimeMs = 0L,
                            quotedAtMs = System.currentTimeMillis(),
                            source = listOf(sourceName(buy.first), sourceName(sellSrc)).distinct().joinToString(" + "),
                            liquidityCapped = size.capped,
                            buySourceId = buy.first,
                            sellSourceId = sellSrc,
                            dustLossUsd = dustUsd,
                            slippageBps = slippageBps
                        )
                    }
                }
            }.awaitAll().filterNotNull().flatten()
        }
        val elapsed = System.currentTimeMillis() - t0
        return results.map { it.copy(quoteTimeMs = elapsed) }
    }

    private suspend fun scanTriangular(
        chain: ChainSpec,
        rpcUrl: String,
        request: ScanRequest,
        spot: Map<String, Double>,
        tokens: List<TokenSpec>,
        lender: app.flash.data.FlashLenderSpec,
        gas: GasInfo,
        notes: ConcurrentHashMap<String, String>,
        dropped: ConcurrentHashMap<String, String>
    ): Deal? {
        val weth = tokens.firstOrNull { it.symbol == "WETH" } ?: return null
        val usdt = tokens.firstOrNull { it.symbol == "USDT" } ?: return null
        val usdc = tokens.firstOrNull { it.symbol == "USDC" } ?: return null
        if (chain.quoterV2.isBlank() && chain.kyberChainSlug.isBlank()) return null
        val priceIn = spot[chain.id] ?: return null
        val sourceId = if (chain.chainId in setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L)) "paraswap" else "kyber"
        val available = lenderLiquidity(chain, rpcUrl, lender, weth)
        if (available.signum() <= 0) return null
        val inDec = weth.decimals
        val sizes = sizeInputs(priceIn, inDec, available, request)
        val slippageBps = request.slippageBps
        val opps = sizes.mapNotNull { size ->
            val a1 = quoteOn(sourceId, chain, rpcUrl, weth.address, inDec, usdt.address, usdt.decimals, size.raw) ?: return@mapNotNull null
            // A2: chain each leg on the previous leg's minimum guaranteed output.
            val m1 = ExecutionMath.minOut(a1.amountOutRaw, slippageBps)
            val a2 = quoteOn(sourceId, chain, rpcUrl, usdt.address, usdt.decimals, usdc.address, usdc.decimals, m1) ?: return@mapNotNull null
            val m2 = ExecutionMath.minOut(a2.amountOutRaw, slippageBps)
            val a3 = quoteOn(sourceId, chain, rpcUrl, usdc.address, usdc.decimals, weth.address, inDec, m2) ?: return@mapNotNull null
            val amountHuman = LoanSizing.rawToHuman(size.raw, inDec)
            val m1Human = LoanSizing.rawToHuman(m1, usdt.decimals)
            val m2Human = LoanSizing.rawToHuman(m2, usdc.decimals)
            val dustUsd = (a1.amountOutHuman - m1Human) * 1.0 + (a2.amountOutHuman - m2Human) * 1.0
            val feeBps = lender.feeBps ?: 0
            val gasUsd = gas.costUsd(520_000L)
            val netUsd = ExecutionMath.netUsd(a3.amountOutHuman, amountHuman, priceIn, feeBps, gasUsd, dustUsd)
            val grossUsd = (a3.amountOutHuman - amountHuman) * priceIn
            val gate = ExecutionMath.sanityFailure(
                netUsd = netUsd,
                grossUsd = grossUsd,
                sizeUsd = size.sizeUsd,
                tokenInDecimals = inDec,
                tokenOutDecimals = weth.decimals,
                registryInDecimals = weth.decimals,
                registryOutDecimals = weth.decimals,
                quoteTokensMatch = true
            )
            if (gate != null) {
                dropped["${chain.id}_TRI_${size.sizeUsd.toInt()}"] =
                    "${chain.name} ${weth.symbol}/${usdt.symbol}/${usdc.symbol} ${ScanSizes.format(size.sizeUsd)}: dropped ($gate)"
                return@mapNotNull null
            }
            ScanOpportunity(
                id = "${chain.id}_TRI_${weth.symbol}_${usdt.symbol}_${usdc.symbol}_${size.sizeUsd.toInt()}",
                chainId = chain.id,
                pairLabel = "${weth.symbol}/${usdt.symbol}/${usdc.symbol}",
                strategy = FlashStrategy.TRIANGULAR,
                tokenInAddress = weth.address,
                tokenInSymbol = weth.symbol,
                tokenInDecimals = inDec,
                tokenOutAddress = weth.address,
                tokenOutSymbol = weth.symbol,
                tokenOutDecimals = inDec,
                sizeUsd = size.sizeUsd,
                amountInHuman = amountHuman,
                amountInRaw = size.raw.toString(),
                routeLabel = "${sourceName(sourceId)} triangle",
                routeKind = RouteKind.TRIANGULAR,
                legs = listOf(
                    RouteLeg(sourceName(sourceId), weth.symbol, usdt.symbol, a1.amountOutHuman),
                    RouteLeg(sourceName(sourceId), usdt.symbol, usdc.symbol, a2.amountOutHuman),
                    RouteLeg(sourceName(sourceId), usdc.symbol, weth.symbol, a3.amountOutHuman)
                ),
                grossDiffUsd = grossUsd,
                loanFeeBps = feeBps,
                lenderId = lender.id,
                lenderName = lender.name,
                loanFeeLabel = if (feeBps == 0) "${lender.name} 0%" else "${lender.name} ${feeBps / 100.0}%",
                loanFeeUsd = ExecutionMath.loanFeeTokens(amountHuman, feeBps) * priceIn,
                dexFeeNote = "DEX fees are inside the quoted amounts",
                gasUsd = gasUsd,
                gasNote = gas.note.format(520_000L),
                netProfitUsd = netUsd,
                quoteTimeMs = 0L,
                quotedAtMs = System.currentTimeMillis(),
                source = sourceName(sourceId),
                liquidityCapped = size.capped,
                buySourceId = sourceId,
                sellSourceId = sourceId,
                dustLossUsd = dustUsd,
                slippageBps = slippageBps
            )
        }
        if (opps.isEmpty()) return null
        val best = opps.maxByOrNull { it.netProfitUsd } ?: return null
        return Deal(
            id = "${chain.id}_TRI_${weth.symbol}_${usdt.symbol}_${usdc.symbol}",
            chainId = chain.id,
            chainName = chain.name,
            family = ChainFamily.EVM,
            pairLabel = "${weth.symbol}/${usdt.symbol}/${usdc.symbol}",
            strategy = FlashStrategy.TRIANGULAR,
            tokenInSymbol = weth.symbol,
            tokenOutSymbol = weth.symbol,
            best = best,
            bySize = opps.sortedBy { it.sizeUsd },
            updatedAtMs = best.quotedAtMs,
            sizesFound = opps.size,
            totalQuotes = opps.size
        )
    }

    /**
     * A4: the quote's srcToken/destToken must equal what was asked. ParaSwap returns
     * priceRoute.srcToken/destToken; Kyber returns routeSummary.tokenIn/tokenOut. Uniswap v3 is
     * quoted directly against the asked tokens.
     */
    private fun quoteTokensMatch(sourceId: String, rawJson: String, tokenIn: String, tokenOut: String): Boolean {
        if (rawJson.isBlank()) return true
        return runCatching {
            val o = JSONObject(rawJson)
            when (sourceId) {
                "paraswap" -> {
                    val pr = o.optJSONObject("priceRoute") ?: o
                    pr.optString("srcToken").equals(tokenIn, ignoreCase = true) &&
                        pr.optString("destToken").equals(tokenOut, ignoreCase = true)
                }
                "kyber" -> {
                    val data = o.optJSONObject("data") ?: o
                    val rs = data.optJSONObject("routeSummary") ?: data
                    val s = rs.optString("tokenIn")
                    val d = rs.optString("tokenOut")
                    s.isBlank() || (s.equals(tokenIn, ignoreCase = true) && d.equals(tokenOut, ignoreCase = true))
                }
                else -> true
            }
        }.getOrDefault(false)
    }

    /** Quotes one leg on one source. Never throws: failures mark the source and return null. */
    private suspend fun quoteOn(
        sourceId: String,
        chain: ChainSpec,
        rpcUrl: String,
        tokenIn: String,
        tokenInDec: Int,
        tokenOut: String,
        tokenOutDec: Int,
        amountIn: BigInteger
    ): SwapQuoteResult? {
        val bucket = limiters.bucket(sourceId)
        if (!bucket.acquire()) {
            sourceStatus[sourceId] = bucket.status()
            return null
        }
        return quoteSem.withPermit {
            quotesRequested.incrementAndGet()
            val result: Result<SwapQuoteResult> = try {
                when (sourceId) {
                    "paraswap" -> deps.aggregators.fetchParaSwapQuote(chain, tokenIn, tokenInDec, tokenOut, tokenOutDec, amountIn)
                    "kyber" -> deps.aggregators.fetchKyberQuote(chain, tokenIn, tokenOut, amountIn, tokenOutDec)
                    "uni" -> quoteUniV3(chain, rpcUrl, tokenIn, tokenOut, amountIn, tokenOutDec)
                    else -> Result.failure(IllegalArgumentException("unknown source"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
            result.fold(
                onSuccess = { q ->
                    if (q.amountOutRaw.signum() > 0 && quoteTokensMatch(sourceId, q.rawJson, tokenIn, tokenOut)) {
                        bucket.onSuccess()
                        sourceStatus[sourceId] = "ok"
                        q
                    } else {
                        quotesFailed.incrementAndGet()
                        if (q.amountOutRaw.signum() > 0) bucket.onFailure("quote token mismatch")
                        sourceStatus[sourceId] = bucket.status()
                        null
                    }
                },
                onFailure = { err ->
                    quotesFailed.incrementAndGet()
                    val msg = err.message ?: err::class.simpleName ?: "failed"
                    if (msg.contains("429") || msg.contains("rate", ignoreCase = true)) {
                        val retry = Regex("(?i)retry-after[:= ]+(\\d+)").find(msg)?.groupValues?.getOrNull(1)?.toLongOrNull()?.times(1000L)
                        bucket.onRateLimited(retry)
                    } else {
                        bucket.onFailure(msg.take(80))
                    }
                    sourceStatus[sourceId] = bucket.status()
                    null
                }
            )
        }
    }

    private suspend fun quoteUniV3(
        chain: ChainSpec,
        rpcUrl: String,
        tokenIn: String,
        tokenOut: String,
        amountIn: BigInteger,
        outDec: Int
    ): Result<SwapQuoteResult> {
        if (chain.quoterV2.isBlank()) return Result.failure(IllegalArgumentException("Uniswap v3 not verified on ${chain.name}"))
        var bestOut: BigInteger? = null
        var bestFee = 0
        for (fee in UniswapV3.FEE_TIERS) {
            val data = UniswapV3.quoterCallData(tokenIn, tokenOut, amountIn, fee)
            val res = deps.evmRpc.ethCall(rpcUrl, chain.quoterV2, data).getOrNull() ?: continue
            val out = UniswapV3.decodeQuote(res) ?: continue
            if (out.signum() > 0 && (bestOut == null || out > bestOut)) {
                bestOut = out
                bestFee = fee
            }
        }
        val outRaw = bestOut ?: return Result.failure(IllegalStateException("Uniswap v3: no pool for fee tiers"))
        val human = outRaw.toBigDecimal().divide(BigDecimal.TEN.pow(outDec), MathContext.DECIMAL64).toDouble()
        return Result.success(
            SwapQuoteResult(
                provider = "Uniswap v3",
                amountOutRaw = outRaw,
                amountOutHuman = human,
                routerTarget = "",
                rawJson = "",
                feeTier = bestFee
            )
        )
    }

    companion object {
        const val ARB_NODE_INTERFACE = "0x00000000000000000000000000000000000000C8"
    }
}
