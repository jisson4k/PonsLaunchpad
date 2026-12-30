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
import app.flash.data.FlashStrategy
import app.flash.data.PriceService
import app.flash.data.ScanSizes
import app.flash.data.SwapQuoteResult
import app.flash.data.TokenSpec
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
    val concurrency: Int = 12
)

/**
 * Live streaming scanner. Every number comes from a live quote and a live gas/liquidity read.
 * - No owner scan settings are read: every strategy runs at the full size ladder on every enabled chain.
 * - All chains and pairs run in parallel under a bounded pool; one shared OkHttp client; per-source
 *   token-bucket rate limiters with backoff and skip-on-429.
 * - The size ladder is 1 whole wrapped token, then $1k, $3k, $10k, $30k, $100k, each capped by the
 *   lender's live liquidity. The best net size per pair is shown.
 */
class FlashScanner(private val deps: ScannerDeps = ScannerDeps()) : ScanEngine {
    private val pairSem = Semaphore(deps.concurrency.coerceAtLeast(1))
    private val quoteSem = Semaphore(deps.concurrency.coerceAtLeast(1))
    private val limiters = SourceRateLimiter()
    private val quotesRequested = AtomicInteger(0)
    private val quotesFailed = AtomicInteger(0)
    private val sourceStatus = ConcurrentHashMap<String, String>()

    // Caches: prices and gas for 10 s, decimals forever.
    @Volatile private var spotCache: Map<String, Double> = emptyMap()
    @Volatile private var spotFetchedAtMs: Long = 0L
    private val gasCache = ConcurrentHashMap<String, Pair<Long, GasInfo>>()
    private val decimalsCache = ConcurrentHashMap<String, Int>()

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
        fun costUsd(gasUnits: Long): Double {
            val eth = effectiveWei.toBigDecimal().multiply(BigDecimal.valueOf(gasUnits))
                .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
            return eth * nativeUsd + l2ExtraUsd
        }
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
        val chainLastRefresh = ConcurrentHashMap<String, Long>()
        val pairsScanned = AtomicInteger(0)
        val greens = AtomicInteger(0)

        val spot = spotPrices(request)
        val chains = ChainRegistry.CHAINS.filter { it.id in request.enabledChainIds && it.family == ChainFamily.EVM }

        coroutineScope {
            chains.forEach { chain ->
                launch(Dispatchers.IO) {
                    try {
                        val pairs = scanChain(chain, request, spot, errors, notes) { deal ->
                            if (deal.isGreen) greens.incrementAndGet()
                            pairsScanned.incrementAndGet()
                            send(deal)
                        }
                        if (pairs == 0) {
                            // nothing emitted for this chain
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
            notes = notes.values.toList()
        )
        _lastCycle.value = stats
    }

    private suspend fun spotPrices(request: ScanRequest): Map<String, Double> {
        val now = System.currentTimeMillis()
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

        emitted += coroutineScope {
            stables.map { stable ->
                async(Dispatchers.IO) {
                    pairSem.withPermit {
                        try {
                            val deal = scanPair(chain, rpcUrl, request, spot, wrapped, stable, lender, gas, sources, errors, notes)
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

        // Triangular: WETH -> X -> USDC -> WETH on chains with enough verified tokens.
        if (FlashStrategy.TRIANGULAR in request.strategies) {
            val tri = scanTriangular(chain, rpcUrl, request, spot, tokens, lender, gas, errors)
            tri?.let { emit(it); emitted += 1 }
        }
        if (FlashStrategy.LIQUIDATION in request.strategies) {
            // Liquidations stay off this release: asset resolution/encoding is not live-verified.
            notes["${chain.id}_liq"] = "${chain.name}: liquidations off (collateral/debt asset resolution not verified)"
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
            // Effective next-block price is close to next base fee + tip.
            val eff = fees.nextBaseFee.add(fees.maxPriorityFeePerGas)
            effectiveWei = eff
            gwei = eff.toBigDecimal().divide(BigDecimal.TEN.pow(9), MathContext.DECIMAL64).toDouble()
        } else {
            val wei = deps.evmRpc.getGasPrice(rpcUrl).getOrNull() ?: return null
            effectiveWei = wei
            gwei = wei.toBigDecimal().divide(BigDecimal.TEN.pow(9), MathContext.DECIMAL64).toDouble()
        }
        var l2Extra = 0.0
        var l2Note = ""
        if (chain.id == "base" || chain.id == "opt") {
            // L2 L1-data fee via the verified GasPriceOracle predeploy l1BaseFee() read.
            val l1Base = deps.evmRpc.ethCall(rpcUrl, "0x420000000000000000000000000000000000000F", "0x519b4bd3")
                .getOrNull()?.let { TradeAbi.words(it).firstOrNull() }
            if (l1Base != null) {
                val l1Eth = l1Base.toBigDecimal().multiply(BigDecimal.valueOf(16L * 600L))
                    .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
                l2Extra = l1Eth * nativePrice
                l2Note = " + L2 data fee (est.)"
            }
        }
        val info = GasInfo(
            nativeUsd = nativePrice,
            effectiveWei = effectiveWei,
            gwei = gwei,
            l2ExtraUsd = l2Extra,
            note = "${"%.4f".format(Locale.US, gwei)} gwei × %d gas" +
                (if (l2Extra > 0.0) " + L2 data fee (est.)" else " (est.)")
        )
        gasCache[chain.id] = now to info
        return info
    }

    private suspend fun lenderLiquidity(chain: ChainSpec, rpcUrl: String, lender: app.flash.data.FlashLenderSpec, asset: TokenSpec): BigInteger {
        return runCatching {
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
    }

    private fun decimalsOf(chain: ChainSpec, rpcUrl: String, token: TokenSpec): Int {
        if (token.decimals > 0) return token.decimals
        return decimalsCache.getOrPut("${chain.id}_${token.address.lowercase(Locale.US)}") { 18 }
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
        notes: ConcurrentHashMap<String, String>
    ): Deal? {
        val priceIn = when {
            stable.isStable -> 1.0
            else -> spot[chain.id] ?: 0.0
        }
        if (priceIn <= 0.0) return null
        val available = lenderLiquidity(chain, rpcUrl, lender, wrapped)
        if (available.signum() <= 0) {
            notes["${chain.id}_liq_${stable.symbol}"] = "${chain.name}: ${lender.name} holds no ${wrapped.symbol} liquidity"
            return null
        }
        val inDec = decimalsOf(chain, rpcUrl, wrapped)
        val outDec = decimalsOf(chain, rpcUrl, stable)

        // Full size ladder: 1 whole wrapped token + USD ladder, capped by live lender liquidity.
        val oneTokenRaw = BigInteger.TEN.pow(inDec)
        val requested = mutableListOf(SizeInput(priceIn * ScanSizes.ONE_TOKEN_AMOUNT, oneTokenRaw, false))
        ScanSizes.LADDER_USD.forEach { usd ->
            val conv = LoanSizing.usdToToken(usd, priceIn, inDec) ?: return@forEach
            val cap = LoanSizing.capByLiquidity(conv.rawAmount, conv.tokenAmount, available, inDec)
            if (cap.amountRaw.signum() > 0) requested += SizeInput(usd, cap.amountRaw, cap.capped)
        }
        val sizes = requested.distinctBy { it.raw.toString() }
        if (sizes.isEmpty()) return null

        val sizeOpps = coroutineScope {
            sizes.map { size ->
                async(Dispatchers.IO) {
                    scanSize(chain, rpcUrl, spot, wrapped, stable, lender, gas, sources, priceIn, inDec, outDec, size)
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
        size: SizeInput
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

        val sellJobs = mutableListOf<kotlinx.coroutines.Deferred<ScanOpportunity?>>()
        val results = coroutineScope {
            for (buy in buys) {
                val sellSources = listOf(buy.first) + sources.filter { it != buy.first }
                for (sellSrc in sellSources) {
                    sellJobs += async(Dispatchers.IO) {
                        val sell = quoteOn(sellSrc, chain, rpcUrl, stable.address, outDec, wrapped.address, inDec, buy.second.amountOutRaw)
                            ?: return@async null
                        val kind = if (sellSrc == buy.first) RouteKind.ROUND_TRIP else RouteKind.CROSS_VENUE
                        val gasUsd = gas.costUsd(if (kind == RouteKind.ROUND_TRIP) 320_000L else 380_000L)
                        val grossUsd = (sell.amountOutHuman - amountHuman) * priceIn
                        val feeBps = lender.feeBps ?: 0
                        val loanFeeUsd = amountHuman * priceIn * (feeBps / 10_000.0)
                        val netUsd = grossUsd - loanFeeUsd - gasUsd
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
                            gasNote = gas.note.format(if (kind == RouteKind.ROUND_TRIP) 320_000L else 380_000L),
                            netProfitUsd = netUsd,
                            quoteTimeMs = 0L,
                            quotedAtMs = System.currentTimeMillis(),
                            source = listOf(sourceName(buy.first), sourceName(sellSrc)).distinct().joinToString(" + "),
                            liquidityCapped = size.capped,
                            buySourceId = buy.first,
                            sellSourceId = sellSrc
                        )
                    }
                }
            }
            sellJobs.awaitAll().filterNotNull()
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
        errors: ConcurrentHashMap<String, String>
    ): Deal? {
        val weth = tokens.firstOrNull { it.symbol == "WETH" } ?: return null
        val usdt = tokens.firstOrNull { it.symbol == "USDT" } ?: return null
        val usdc = tokens.firstOrNull { it.symbol == "USDC" } ?: return null
        if (chain.quoterV2.isBlank() && chain.kyberChainSlug.isBlank()) return null
        val priceIn = spot[chain.id] ?: return null
        val sourceId = if (chain.chainId in setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L)) "paraswap" else "kyber"
        if (sourceId == "paraswap" && chain.chainId !in setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L)) return null
        val available = lenderLiquidity(chain, rpcUrl, lender, weth)
        if (available.signum() <= 0) return null
        val inDec = weth.decimals
        val oneRaw = BigInteger.TEN.pow(inDec)
        val sizes = mutableListOf(SizeInput(priceIn, oneRaw, false))
        ScanSizes.LADDER_USD.forEach { usd ->
            val conv = LoanSizing.usdToToken(usd, priceIn, inDec) ?: return@forEach
            val cap = LoanSizing.capByLiquidity(conv.rawAmount, conv.tokenAmount, available, inDec)
            if (cap.amountRaw.signum() > 0) sizes += SizeInput(usd, cap.amountRaw, cap.capped)
        }
        val opps = sizes.distinctBy { it.raw.toString() }.mapNotNull { size ->
            val a1 = quoteOn(sourceId, chain, rpcUrl, weth.address, inDec, usdt.address, usdt.decimals, size.raw) ?: return@mapNotNull null
            val a2 = quoteOn(sourceId, chain, rpcUrl, usdt.address, usdt.decimals, usdc.address, usdc.decimals, a1.amountOutRaw) ?: return@mapNotNull null
            val a3 = quoteOn(sourceId, chain, rpcUrl, usdc.address, usdc.decimals, weth.address, inDec, a2.amountOutRaw) ?: return@mapNotNull null
            val amountHuman = LoanSizing.rawToHuman(size.raw, inDec)
            val grossUsd = (a3.amountOutHuman - amountHuman) * priceIn
            val feeBps = lender.feeBps ?: 0
            val loanFeeUsd = amountHuman * priceIn * (feeBps / 10_000.0)
            val gasUsd = gas.costUsd(520_000L)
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
                loanFeeUsd = loanFeeUsd,
                dexFeeNote = "DEX fees are inside the quoted amounts",
                gasUsd = gasUsd,
                gasNote = gas.note.format(520_000L),
                netProfitUsd = grossUsd - loanFeeUsd - gasUsd,
                quoteTimeMs = 0L,
                quotedAtMs = System.currentTimeMillis(),
                source = sourceName(sourceId),
                liquidityCapped = size.capped,
                buySourceId = sourceId,
                sellSourceId = sourceId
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
                    "kyber" -> withContext0 { deps.aggregators.fetchKyberQuote(chain, tokenIn, tokenOut, amountIn, tokenOutDec) }
                    "uni" -> quoteUniV3(chain, rpcUrl, tokenIn, tokenOut, amountIn, tokenOutDec)
                    else -> Result.failure(IllegalArgumentException("unknown source"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
            result.fold(
                onSuccess = { q ->
                    bucket.onSuccess()
                    sourceStatus[sourceId] = "ok"
                    if (q.amountOutRaw.signum() > 0) q else null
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

    private suspend fun withContext0(block: suspend () -> Result<SwapQuoteResult>): Result<SwapQuoteResult> = block()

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
}
