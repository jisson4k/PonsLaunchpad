package app.flash.scanner

import app.flash.crypto.DexAggregatorClient
import app.flash.crypto.EvmCrypto
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.FlashAbi
import app.flash.crypto.LoanSizing
import app.flash.crypto.SolanaRpcClient
import app.flash.crypto.TradeAbi
import app.flash.data.ChainFamily
import app.flash.data.ChainSpec
import app.flash.data.EffectiveChainConfig
import app.flash.data.MultiChainWallet
import app.flash.data.PriceService
import app.flash.data.SwapQuoteResult
import app.flash.crypto.ChainRegistry
import app.flash.data.ScanSizes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class ScannerDeps(
    val aggregators: DexAggregatorClient = DexAggregatorClient(),
    val evmRpc: EvmRpcClient = EvmRpcClient(),
    val solRpc: SolanaRpcClient = SolanaRpcClient(),
    val prices: PriceService = PriceService(),
    val rpcUrlFor: (ChainSpec) -> String = { it.defaultRpcUrl },
    val apiKeys: (String) -> String? = { null },
    val concurrency: Int = 12
)

/**
 * The live multi-size, multi-venue, multi-pair scanner.
 * Every number comes from a live quote and live gas/liquidity read. Nothing is simulated or cached
 * except short-lived spot prices and token metadata.
 */
class FlashScanner(private val deps: ScannerDeps = ScannerDeps()) {
    private val sem = Semaphore(deps.concurrency.coerceAtLeast(1))
    // KyberSwap's public endpoint answers HTTP 429 when hit in bursts: pace those calls to one every 250 ms,
    // and open a 90 s circuit breaker after two consecutive 429s so one rate-limited venue never slows the scan.
    // Pacers only reserve a send slot; the HTTP call itself runs outside the lock, so calls overlap.
    private val kyberPacer = Pacer(KYBER_GAP_MS)
    @Volatile private var kyber429Streak = 0
    @Volatile private var kyberBlockedUntilMs = 0L
    // ParaSwap's public endpoint also answers HTTP 429 when its burst allowance is spent: pace those calls
    // to one every 120 ms and open a 60 s circuit breaker after three consecutive 429s.
    private val paraswapPacer = Pacer(PARASWAP_GAP_MS)
    @Volatile private var paraswap429Streak = 0
    @Volatile private var paraswapBlockedUntilMs = 0L
    private val quotesRequested = AtomicInteger(0)
    private val quotesFailed = AtomicInteger(0)
    private val sourceFailures = ConcurrentHashMap<String, String>()
    private val priceCache = ConcurrentHashMap<String, Double>()
    @Volatile private var priceFetchedAtMs = 0L
    private val gasCache = ConcurrentHashMap<String, Pair<Long, GasInfo>>()
    private val liquidityCache = ConcurrentHashMap<String, Pair<Long, BigInteger>>()

    private suspend fun <T> quote(block: suspend () -> Result<T>): Pair<T?, String?> {
        quotesRequested.incrementAndGet()
        return sem.withPermit {
            val r = runCatching { block() }.getOrElse { Result.failure(it) }
            r.fold(onSuccess = { it to null }, onFailure = { err ->
                quotesFailed.incrementAndGet()
                null to (err.message ?: err::class.simpleName ?: "quote failed")
            })
        }
    }

    private suspend fun spotPrices(): Map<String, Double> {
        // Live spot prices, refreshed every PRICE_TTL_MS; the last good set is kept if a refresh fails.
        if (priceCache.isEmpty() || System.currentTimeMillis() - priceFetchedAtMs > PRICE_TTL_MS) {
            val p = runCatching { deps.prices.fetchNativePricesUsd() }.getOrDefault(emptyMap())
            if (p.isNotEmpty()) {
                priceCache.putAll(p)
                priceFetchedAtMs = System.currentTimeMillis()
            }
        }
        return priceCache.toMap()
    }

    private fun priceFor(chainId: String, symbol: String, spot: Map<String, Double>): Double? =
        runCatching { deps.prices.priceForSymbol(chainId, symbol, spot) }.getOrNull()

    suspend fun scan(
        configs: List<EffectiveChainConfig>,
        wallet: MultiChainWallet?,
        onProgress: (suspend (ScanOpportunity) -> Unit)? = null
    ): ScanResult {
        val started = System.currentTimeMillis()
        quotesRequested.set(0)
        quotesFailed.set(0)
        sourceFailures.clear()
        val spot = spotPrices()
        val errors = ConcurrentHashMap<String, String>()
        val notes = ConcurrentHashMap<String, String>()
        val all = java.util.Collections.synchronizedList(mutableListOf<ScanOpportunity>())
        val chainLastRefresh = ConcurrentHashMap<String, Long>()
        val oppsByDeal = ConcurrentHashMap<String, MutableList<ScanOpportunity>>()
        val dealMeta = ConcurrentHashMap<String, Pair<String, String>>() // dealId -> pairLabel, chainId

        // Majors first: the pacers are FIFO, so Ethereum, Base and Arbitrum get the first quote slots.
        val enabled = configs.filter { it.enabled }.sortedBy { CHAIN_PRIORITY.indexOf(it.chainId).let { i -> if (i < 0) 99 else i } }
        val results = coroutineScope {
            enabled.map { cfg ->
                async(Dispatchers.IO) {
                    val chain = ChainRegistry.chainById(cfg.chainId)
                    val ctx = FamilyContextFactory.build(chain, wallet, deps.apiKeys, cfg.dexSourcesAllowed)
                    // Each pair's results are published the moment its quotes land, not when the whole chain finishes.
                    val emit: suspend (List<ScanOpportunity>) -> Unit = { batch ->
                        batch.forEach { opp ->
                            all += opp
                            oppsByDeal.getOrPut(dealId(opp)) { java.util.Collections.synchronizedList(mutableListOf()) } += opp
                            dealMeta.putIfAbsent(dealId(opp), opp.pairLabel to opp.chainId)
                            runCatching { onProgress?.invoke(opp) }
                        }
                    }
                    try {
                        when (ctx) {
                            is FamilyContext.Evm -> scanEvm(ctx, cfg, spot, errors, emit)
                            is FamilyContext.Solana -> emit(scanSolana(ctx, cfg, spot, errors, notes))
                            is FamilyContext.Sui -> emit(scanSui(ctx, cfg, notes))
                        }
                        chainLastRefresh[chain.id] = System.currentTimeMillis()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errors[chain.id] = "${chain.name}: ${e.message ?: e::class.simpleName}"
                        chainLastRefresh[chain.id] = System.currentTimeMillis()
                    }
                }
            }.awaitAll()
        }
        val finished = System.currentTimeMillis()
        val grouped = oppsByDeal.mapValues { (_, v) -> v.toList() }
        val deals = grouped.map { (id, list) ->
            val best = list.maxByOrNull { it.netProfitUsd }!!
            val bySize = list.groupBy { it.sizeUsd }.map { (_, l) -> l.maxByOrNull { it.netProfitUsd }!! }.sortedBy { it.sizeUsd }
            val meta = dealMeta[id]
            PairDeal(
                id = id,
                chainId = best.chainId,
                chainName = ChainRegistry.chainById(best.chainId).name,
                family = best.family,
                pairLabel = best.pairLabel,
                tokenInSymbol = best.tokenInSymbol,
                tokenOutSymbol = best.tokenOutSymbol,
                best = best,
                bySize = bySize,
                suggestions = emptyList(),
                updatedAtMs = best.quotedAtMs,
                sizesFound = bySize.size,
                totalQuotes = list.size
            )
        }.let { list -> attachSuggestions(list, configs) }
            .sortedWith(compareByDescending<PairDeal> { it.isGreen }.thenByDescending { it.best.netProfitUsd })
        return ScanResult(
            deals = deals,
            opportunities = all.toList(),
            errors = errors.values.toList(),
            notes = notes.values.toList() + sourceFailures.entries.take(4).map { "Quote failures ${it.key}: ${it.value}" },
            startedAtMs = started,
            finishedAtMs = finished,
            chainLastRefreshMs = chainLastRefresh.toMap(),
            quotesRequested = quotesRequested.get(),
            quotesFailed = quotesFailed.get()
        )
    }

    private fun dealId(opp: ScanOpportunity): String =
        "${opp.chainId}_${opp.tokenInSymbol}_${opp.tokenOutSymbol}"

    private fun attachSuggestions(deals: List<PairDeal>, configs: List<EffectiveChainConfig>): List<PairDeal> {
        val minNetByChain = configs.associate { it.chainId to it.minNetUsd }
        return deals.map { deal ->
            val minNet = minNetByChain[deal.chainId] ?: ScanOpportunity.GREEN_MIN_NET_USD
            val lenderChoices = ChainRegistry.lendersForChain(deal.chainId).filter { it.verified && it.feeBps != null }
            deal.copy(suggestions = Suggestions.forDeal(deal, deals, minNet, lenderChoices))
        }
    }

    // ------------------------------------------------------------------ EVM

    private suspend fun scanEvm(
        ctx: FamilyContext.Evm,
        cfg: EffectiveChainConfig,
        spot: Map<String, Double>,
        errors: ConcurrentHashMap<String, String>,
        emit: suspend (List<ScanOpportunity>) -> Unit = {}
    ): List<ScanOpportunity> {
        val chain = ctx.chain
        val name = chain.name
        if (ctx.sources.isEmpty()) {
            errors[chain.id] = "$name: no verified DEX quote source"
            return emptyList()
        }
        val lenders = ChainRegistry.lendersForChain(chain.id)
            .filter { it.verified && it.feeBps != null && (cfg.lendersAllowed == null || it.id in cfg.lendersAllowed) }
        val lender = lenders.minByOrNull { it.feeBps ?: Int.MAX_VALUE }
        if (lender == null) {
            errors[chain.id] = "$name: no verified flash lender"
            return emptyList()
        }
        val wrapped = ctx.tokens.firstOrNull { !it.token.isStable } ?: return emptyList()
        val others = ctx.tokens.filter { it.token.address != wrapped.token.address && (SpotStables.isPriced(it.token.symbol, spot) || it.token.isStable) }
        // The scanner ignores the user's depth/size settings: it always scans the same pair set and size ladder.
        val pairs = others.take(ScanSizes.PAIRS_PER_CHAIN).map { wrapped to it }
        if (pairs.isEmpty()) return emptyList()

        val rpcUrl = deps.rpcUrlFor(chain)
        val nativePrice = spot[chain.id] ?: 0.0
        val gas = evmGas(chain, rpcUrl, nativePrice, cfg.maxGasGwei)
        if (gas == null) {
            errors[chain.id] = "$name: gas price read failed"
        }
        val gasUsd = gas?.usd ?: 0.0
        val gasGwei = gas?.gwei ?: 0.0
        val gasNote = "eth_gasPrice ${"%.4f".format(java.util.Locale.US, gasGwei)} gwei × ${ctx.feeModel.gasUnits} gas" +
            (if (ctx.feeModel.l2DataFeeModeled) " + L2 data fee (estimate)" else "") + " (estimate)"

        val gasPriceWei = gas?.wei
        val l2ExtraUsd = gas?.l2ExtraUsd ?: 0.0
        val totalGasUsd = gasUsd + l2ExtraUsd

        return coroutineScope {
            pairs.map { (tIn, tOut) ->
                async(Dispatchers.IO) {
                    scanEvmPair(ctx, cfg, tIn, tOut, spot, errors, rpcUrl, lender, totalGasUsd, gasNote, gasPriceWei, emit)
                }
            }.awaitAll().flatten()
        }
    }

    private suspend fun scanEvmPair(
        ctx: FamilyContext.Evm,
        cfg: EffectiveChainConfig,
        tIn: EvmToken,
        tOut: EvmToken,
        spot: Map<String, Double>,
        errors: ConcurrentHashMap<String, String>,
        rpcUrl: String,
        lender: app.flash.data.FlashLenderSpec,
        totalGasUsd: Double,
        gasNote: String,
        gasPriceWei: BigInteger?,
        emit: suspend (List<ScanOpportunity>) -> Unit
    ): List<ScanOpportunity> {
        val chain = ctx.chain
        val name = chain.name
        return run {
            val priceIn = priceFor(chain.id, tIn.token.symbol, spot)
            if (priceIn == null || priceIn <= 0.0) {
                errors[chain.id] = "$name: no live price for ${tIn.token.symbol}"
                return emptyList()
            }
            // The lender must hold the borrowed asset: Aave/Spark hold it in the aToken, other lenders in the pool contract.
            val liqKey = "${chain.id}|${lender.id}|${tIn.contract.value}"
            val available = liquidityCache[liqKey]?.takeIf { System.currentTimeMillis() - it.first < LIQUIDITY_TTL_MS }?.second ?: runCatching {
                val holder = if (lender.isAaveFork) {
                    val resData = FlashAbi.decodeAaveReserveData(
                        deps.evmRpc.ethCall(rpcUrl, lender.address, FlashAbi.aaveGetReserveData(tIn.contract.value)).getOrNull()
                    )
                    val aToken = resData?.aTokenAddress.orEmpty()
                    if (EvmCrypto.isValidAddress(aToken) && !aToken.equals(TradeAbi.ZERO, true)) aToken else ""
                } else lender.address
                if (holder.isBlank()) BigInteger.ZERO
                else TradeAbi.words(deps.evmRpc.ethCall(rpcUrl, tIn.contract.value, TradeAbi.erc20BalanceOf(holder)).getOrNull()).firstOrNull() ?: BigInteger.ZERO
            }.getOrDefault(BigInteger.ZERO).also { if (it.signum() > 0) liquidityCache[liqKey] = System.currentTimeMillis() to it }
            if (available.signum() <= 0) {
                errors[chain.id] = "$name: ${lender.name} holds no ${tIn.token.symbol} liquidity"
                return emptyList()
            }
            fun sizedFor(usdList: List<Double>) = usdList.mapNotNull { usd ->
                val conv = LoanSizing.usdToToken(usd, priceIn, tIn.token.decimals) ?: return@mapNotNull null
                val cap = LoanSizing.capByLiquidity(conv.rawAmount, conv.tokenAmount, available, tIn.token.decimals)
                if (cap.amountRaw.signum() <= 0) null
                else Triple(usd, cap.amountRaw, cap.capped)
            }.distinctBy { it.second }
            suspend fun scanSizes(list: List<Triple<Double, BigInteger, Boolean>>) = coroutineScope {
                list.map { (usd, raw, capped) ->
                    async(Dispatchers.IO) {
                        scanEvmSize(ctx, cfg, tIn, tOut, priceIn, usd, raw, capped, lender.id, lender.name, lender.feeBps ?: 0, totalGasUsd, gasNote, gasPriceWei)
                    }
                }.awaitAll()
            }.flatten()
            // Phase 1: a wide ladder ($10k, $100k, $1M, capped by the lender's live liquidity).
            // Manual mode: exactly the owner's loan size, nothing else.
            val first = sizedFor(cfg.sizesUsd)
            val phase1 = scanSizes(first)
            emit(phase1)
            // Phase 2 (Auto only): for pairs with a positive gross spread, fill in the sizes between ($3k, $30k, $300k, $3M).
            if (cfg.sizesUsd != ScanSizes.DEFAULT_USD || phase1.none { it.grossDiffUsd > 0.0 }) return phase1
            val done = first.map { it.second }.toSet()
            val phase2 = scanSizes(sizedFor(ScanSizes.REFINE_USD).filter { it.second !in done })
            emit(phase2)
            return phase1 + phase2
        }
    }

    private suspend fun scanEvmSize(
        ctx: FamilyContext.Evm,
        cfg: EffectiveChainConfig,
        tIn: EvmToken,
        tOut: EvmToken,
        priceIn: Double,
        sizeUsd: Double,
        amountRaw: BigInteger,
        capped: Boolean,
        lenderId: String,
        lenderName: String,
        feeBps: Int,
        gasUsd: Double,
        gasNote: String,
        gasPriceWei: BigInteger?
    ): List<ScanOpportunity> {
        val chain = ctx.chain
        val sources = ctx.sources
        val inDec = tIn.token.decimals
        val outDec = tOut.token.decimals
        val t0 = System.currentTimeMillis()
        val amountHuman = LoanSizing.rawToHuman(amountRaw, inDec)
        val slippageBps = (cfg.slippagePct * 100.0).toInt().coerceIn(5, 2500)

        suspend fun q(src: EvmQuoteSource, from: String, fromDec: Int, to: String, toDec: Int, amt: BigInteger): SwapQuoteResult? {
            val (res, err) = when (src.id) {
                "paraswap" -> run {
                    if (System.currentTimeMillis() < paraswapBlockedUntilMs) {
                        null to "ParaSwap circuit open (HTTP 429 backoff)"
                    } else {
                        run {
                            paraswapPacer.await()
                            val r = quote { deps.aggregators.fetchParaSwapQuote(chain, from, fromDec, to, toDec, amt) }
                            if (r.first == null && r.second?.contains("429") == true) {
                                paraswap429Streak++
                                paraswapPacer.on429(1_500L)
                                // Only a long run of 429s even at the slowest pace opens a short breaker.
                                if (paraswap429Streak >= 8) paraswapBlockedUntilMs = System.currentTimeMillis() + 15_000
                            } else if (r.first != null) {
                                paraswap429Streak = 0
                                paraswapPacer.onSuccess()
                            }
                            r
                        }
                    }
                }
                "kyber" -> run {
                    if (System.currentTimeMillis() < kyberBlockedUntilMs) {
                        null to "KyberSwap circuit open (HTTP 429 backoff)"
                    } else {
                        run {
                            kyberPacer.await()
                            val r = quote { deps.aggregators.fetchKyberQuote(chain, from, to, amt, toDec) }
                            if (r.first == null && r.second?.contains("429") == true) {
                                kyber429Streak++
                                kyberPacer.on429(2_000L)
                                if (kyber429Streak >= 8) kyberBlockedUntilMs = System.currentTimeMillis() + 20_000
                            } else if (r.first != null) {
                                kyber429Streak = 0
                                kyberPacer.onSuccess()
                            }
                            r
                        }
                    }
                }
                "1inch" -> quote { deps.aggregators.fetchOneInchQuote(chain, from, to, amt, toDec) }
                "0x" -> quote { deps.aggregators.fetchZeroExPrice(chain, from, to, amt, toDec) }
                else -> null to "unknown source"
            }
            if (res == null) sourceFailures.putIfAbsent("${chain.id}:${src.id}", err ?: "failed")
            return res
        }

        // Buy leg (tokenIn -> tokenOut) on every source in parallel.
        val buys: List<Pair<EvmQuoteSource, SwapQuoteResult>> = coroutineScope {
            sources.map { src ->
                async(Dispatchers.IO) {
                    q(src, tIn.contract.value, inDec, tOut.contract.value, outDec, amountRaw)?.let { src to it }
                }
            }.awaitAll().filterNotNull()
        }
        if (buys.isEmpty()) return emptyList()

        // Sell legs: each venue's own round trip (S -> W at the bought amount) and every cross-venue combination.
        data class Route(val buySrc: EvmQuoteSource, val sellSrc: EvmQuoteSource, val sellOutHuman: Double)
        // Every sell leg (own round trip and each cross-venue sell) is quoted at the exact bought amount, all at once.
        val routes: List<Route> = coroutineScope {
            buys.flatMap { buy ->
                sources.map { sellSrc ->
                    async(Dispatchers.IO) {
                        q(sellSrc, tOut.contract.value, outDec, tIn.contract.value, inDec, buy.second.amountOutRaw)
                            ?.let { Route(buy.first, sellSrc, it.amountOutHuman) }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        val opps = routes.mapNotNull { route ->
            val buyQuote = buys.firstOrNull { it.first.id == route.buySrc.id }?.second ?: return@mapNotNull null
            val outHuman = route.sellOutHuman
            val grossUsd = (outHuman - amountHuman) * priceIn
            val loanFeeUsd = amountHuman * priceIn * (feeBps / 10_000.0)
            val netUsd = grossUsd - loanFeeUsd - gasUsd
            val kind = if (route.buySrc.id == route.sellSrc.id) RouteKind.ROUND_TRIP else RouteKind.CROSS_VENUE
            val label = if (kind == RouteKind.ROUND_TRIP) "${route.buySrc.name} round trip" else "${route.buySrc.name} buy → ${route.sellSrc.name} sell"
            ScanOpportunity(
                id = "${chain.id}_${tIn.token.symbol}_${tOut.token.symbol}_${sizeUsd.toInt()}_${route.buySrc.id}_${route.sellSrc.id}",
                chainId = chain.id,
                family = ChainFamily.EVM,
                pairLabel = "${tIn.token.symbol}/${tOut.token.symbol}",
                tokenInAddress = tIn.contract.value,
                tokenInSymbol = tIn.token.symbol,
                tokenInDecimals = inDec,
                tokenOutAddress = tOut.contract.value,
                tokenOutSymbol = tOut.token.symbol,
                tokenOutDecimals = outDec,
                sizeUsd = sizeUsd,
                amountInHuman = amountHuman,
                routeLabel = label,
                routeKind = kind,
                legs = listOf(
                    RouteLeg(route.buySrc.name, tIn.token.symbol, tOut.token.symbol, buyQuote.amountOutHuman),
                    RouteLeg(route.sellSrc.name, tOut.token.symbol, tIn.token.symbol, route.sellOutHuman)
                ),
                grossDiffUsd = grossUsd,
                loanFeeBps = feeBps,
                lenderName = lenderName,
                loanFeeLabel = if (feeBps == 0) "$lenderName 0%" else "$lenderName ${feeBps / 100.0}%",
                loanFeeUsd = loanFeeUsd,
                dexFeeNote = "DEX fees are inside the quoted amounts",
                gasUsd = gasUsd,
                gasNote = gasNote,
                netProfitUsd = netUsd,
                quoteTimeMs = 0L,
                quotedAtMs = System.currentTimeMillis(),
                source = listOf(route.buySrc.name, route.sellSrc.name).distinct().joinToString(" + "),
                liquidityCapped = capped,
                buySourceId = route.buySrc.id,
                sellSourceId = route.sellSrc.id
            )
        }
        val elapsed = System.currentTimeMillis() - t0
        return opps.map { it.copy(quoteTimeMs = elapsed) }
    }

    internal data class GasInfo(val usd: Double, val gwei: Double, val wei: BigInteger, val l2ExtraUsd: Double)

    private suspend fun evmGas(chain: ChainSpec, rpcUrl: String, nativePriceUsd: Double, maxGasGwei: Double?): GasInfo? {
        val key = "${chain.id}|$maxGasGwei"
        gasCache[key]?.let { (at, info) -> if (System.currentTimeMillis() - at < GAS_TTL_MS) return info }
        return evmGasLive(chain, rpcUrl, nativePriceUsd, maxGasGwei)?.also { gasCache[key] = System.currentTimeMillis() to it }
    }

    private suspend fun evmGasLive(chain: ChainSpec, rpcUrl: String, nativePriceUsd: Double, maxGasGwei: Double?): GasInfo? {
        val wei = runCatching { deps.evmRpc.getGasPrice(rpcUrl).getOrThrow() }.getOrNull() ?: return null
        val gwei = wei.toBigDecimal().divide(BigDecimal.TEN.pow(9), MathContext.DECIMAL64).toDouble()
        val effectiveWei = if (maxGasGwei != null && gwei > maxGasGwei) {
            BigDecimal.valueOf(maxGasGwei).multiply(BigDecimal.TEN.pow(9)).toBigInteger()
        } else wei
        val gasEth = effectiveWei.toBigDecimal().multiply(BigDecimal.valueOf(350_000L))
            .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
        var usd = gasEth * nativePriceUsd
        var l2Extra = 0.0
        if (chain.id in FamilyContextFactory.L2_CHAINS && nativePriceUsd > 0.0) {
            // Modeled L1 data fee: L1 gas price × 16 gas per calldata byte × ~500 bytes for a 2-leg swap.
            val l1Wei = runCatching {
                deps.evmRpc.getGasPrice("https://ethereum-rpc.publicnode.com").getOrThrow()
            }.getOrNull()
            if (l1Wei != null) {
                val l1Eth = l1Wei.toBigDecimal().multiply(BigDecimal.valueOf(16L * 500L))
                    .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
                l2Extra = l1Eth * nativePriceUsd
            }
        }
        return GasInfo(usd, effectiveWei.toBigDecimal().divide(BigDecimal.TEN.pow(9), MathContext.DECIMAL64).toDouble(), effectiveWei, l2Extra)
    }

    // ------------------------------------------------------------------ Solana

    private suspend fun scanSolana(
        ctx: FamilyContext.Solana,
        cfg: EffectiveChainConfig,
        spot: Map<String, Double>,
        errors: ConcurrentHashMap<String, String>,
        notes: ConcurrentHashMap<String, String>
    ): List<ScanOpportunity> {
        val chain = ctx.chain
        if (ctx.sources.isEmpty()) {
            notes[chain.id] = "Solana scan is off: no verified quote source selected."
            return emptyList()
        }
        val wsol = ctx.tokens.firstOrNull { it.token.address == "So11111111111111111111111111111111111111112" }
        val usdc = ctx.tokens.firstOrNull { it.token.symbol == "USDC" }
        if (wsol == null || usdc == null) return emptyList()
        val solPrice = spot["sol"] ?: run {
            errors[chain.id] = "Solana: no live SOL price"
            return emptyList()
        }
        val rpcUrl = deps.rpcUrlFor(chain)
        val feeLamports = solanaFeeLamports(rpcUrl)
        val feeUsd = feeLamports.toDouble() / 1e9 * solPrice
        val feeNote = "base fee 5,000 lamports × 2 tx + priority fee from getRecentPrioritizationFees (${feeLamports} lamports, estimate)"
        val sizes = cfg.sizesUsd.mapNotNull { usd ->
            LoanSizing.usdToToken(usd, solPrice, wsol.token.decimals)?.let { usd to it.rawAmount }
        }.distinctBy { it.second }
        val result = coroutineScope {
            sizes.map { (usd, raw) ->
                async(Dispatchers.IO) {
                    val (buy, buyErr) = quote {
                        deps.aggregators.fetchJupiterQuote(wsol.mint.value, usdc.mint.value, raw, usdc.token.decimals, (cfg.slippagePct * 100).toInt().coerceIn(5, 2500))
                    }
                    if (buy == null) return@async listOf<ScanOpportunity>()
                    val (sell, _) = quote {
                        deps.aggregators.fetchJupiterQuote(usdc.mint.value, wsol.mint.value, buy.amountOutRaw, wsol.token.decimals, (cfg.slippagePct * 100).toInt().coerceIn(5, 2500))
                    }
                    if (sell == null) return@async listOf<ScanOpportunity>()
                    val amountHuman = LoanSizing.rawToHuman(raw, wsol.token.decimals)
                    val outHuman = LoanSizing.rawToHuman(sell.amountOutRaw, wsol.token.decimals)
                    val grossUsd = (outHuman - amountHuman) * solPrice
                    val netUsd = grossUsd - feeUsd
                    listOf(
                        ScanOpportunity(
                            id = "sol_SOL_USDC_${usd.toInt()}_jupiter_jupiter",
                            chainId = "sol",
                            family = ChainFamily.SOLANA,
                            pairLabel = "SOL/USDC",
                            tokenInAddress = wsol.mint.value,
                            tokenInSymbol = "SOL",
                            tokenInDecimals = wsol.token.decimals,
                            tokenOutAddress = usdc.mint.value,
                            tokenOutSymbol = "USDC",
                            tokenOutDecimals = usdc.token.decimals,
                            sizeUsd = usd,
                            amountInHuman = amountHuman,
                            routeLabel = "Jupiter round trip",
                            routeKind = RouteKind.ROUND_TRIP,
                            legs = listOf(
                                RouteLeg("Jupiter", "SOL", "USDC", buy.amountOutHuman),
                                RouteLeg("Jupiter", "USDC", "SOL", sell.amountOutHuman)
                            ),
                            grossDiffUsd = grossUsd,
                            loanFeeBps = 0,
                            lenderName = "Kamino Lending",
                            loanFeeLabel = "Kamino Lending (fee not published, counted 0)",
                            loanFeeUsd = 0.0,
                            dexFeeNote = "DEX fees are inside the quoted amounts",
                            gasUsd = feeUsd,
                            gasNote = feeNote,
                            netProfitUsd = netUsd,
                            quoteTimeMs = 0L,
                            quotedAtMs = System.currentTimeMillis(),
                            source = "Jupiter",
                            buySourceId = "jupiter",
                            sellSourceId = "jupiter"
                        )
                    )
                }
            }.awaitAll().flatten()
        }
        return result
    }

    private suspend fun solanaFeeLamports(rpcUrl: String): Long {
        val base = 5_000L * 2
        // Median of recent non-zero priority fees (micro-lamports per compute unit) × 400k CU.
        val median = runCatching { deps.solRpc.getMedianPrioritizationFee(rpcUrl).getOrThrow() }.getOrNull() ?: 0L
        if (median > 0L) return base + (median * 400_000L) / 1_000_000L
        return base
    }

    // ------------------------------------------------------------------ Sui

    private suspend fun scanSui(
        ctx: FamilyContext.Sui,
        cfg: EffectiveChainConfig,
        notes: ConcurrentHashMap<String, String>
    ): List<ScanOpportunity> {
        notes[ctx.chain.id] = if (ctx.sources.isEmpty()) {
            "Sui scan is off: no verified Sui DEX quote endpoint (Cetus, DeepBook v3, Turbos and Aftermath do not expose a verified public quote API in this build)."
        } else "Sui scan returned no quotes."
        return emptyList()
    }

    /**
     * Re-quotes one opportunity immediately before execution. Returns null when the re-quote fails.
     * The caller compares the new net against min net and blocks the deal if it is no longer green.
     */
    suspend fun requote(opp: ScanOpportunity, cfg: EffectiveChainConfig, wallet: MultiChainWallet?): ScanOpportunity? {
        val chain = ChainRegistry.chainById(opp.chainId)
        return when (val ctx = FamilyContextFactory.build(chain, wallet, deps.apiKeys, cfg.dexSourcesAllowed)) {
            is FamilyContext.Evm -> {
                val wanted = if (opp.buySourceId.isNotBlank()) ctx.sources.filter { it.id == opp.buySourceId || it.id == opp.sellSourceId } else ctx.sources
                if (wanted.isEmpty()) return null
                val tIn = ctx.tokens.firstOrNull { it.contract.value.equals(opp.tokenInAddress, true) } ?: return null
                val tOut = ctx.tokens.firstOrNull { it.contract.value.equals(opp.tokenOutAddress, true) } ?: return null
                val spot = spotPrices()
                val priceIn = priceFor(chain.id, opp.tokenInSymbol, spot) ?: return null
                val raw = BigDecimal.valueOf(opp.amountInHuman).multiply(BigDecimal.TEN.pow(opp.tokenInDecimals)).toBigInteger()
                if (raw.signum() <= 0) return null
                val gas = evmGas(chain, deps.rpcUrlFor(chain), spot[chain.id] ?: 0.0, cfg.maxGasGwei)
                val totalGas = (gas?.usd ?: 0.0) + (gas?.l2ExtraUsd ?: 0.0)
                val gasNote = gas?.let {
                    "eth_gasPrice ${"%.4f".format(java.util.Locale.US, it.gwei)} gwei × 350000 gas" +
                        (if (chain.id in FamilyContextFactory.L2_CHAINS) " + L2 data fee (estimate)" else "") + " (estimate)"
                } ?: "gas unavailable"
                val list = scanEvmSize(
                    ctx.copy(sources = wanted), cfg, tIn, tOut, priceIn, opp.sizeUsd, raw, false,
                    opp.buySourceId.ifBlank { wanted.first().id }, opp.lenderName, opp.loanFeeBps ?: 0,
                    totalGas, gasNote, gas?.wei
                )
                list.filter { it.buySourceId == opp.buySourceId && it.sellSourceId == opp.sellSourceId }.maxByOrNull { it.netProfitUsd }
                    ?: list.maxByOrNull { it.netProfitUsd }
            }
            is FamilyContext.Solana -> {
                val spot = spotPrices()
                val solPrice = spot["sol"] ?: return null
                val wsol = ctx.tokens.firstOrNull { it.token.address == "So11111111111111111111111111111111111111112" } ?: return null
                val usdc = ctx.tokens.firstOrNull { it.token.symbol == "USDC" } ?: return null
                val raw = BigDecimal.valueOf(opp.amountInHuman).multiply(BigDecimal.TEN.pow(wsol.token.decimals)).toBigInteger()
                val (buy, _) = quote { deps.aggregators.fetchJupiterQuote(wsol.mint.value, usdc.mint.value, raw, usdc.token.decimals, (cfg.slippagePct * 100).toInt().coerceIn(5, 2500)) }
                if (buy == null) return null
                val (sell, _) = quote { deps.aggregators.fetchJupiterQuote(usdc.mint.value, wsol.mint.value, buy.amountOutRaw, wsol.token.decimals, (cfg.slippagePct * 100).toInt().coerceIn(5, 2500)) }
                if (sell == null) return null
                val feeUsd = solanaFeeLamports(deps.rpcUrlFor(chain)).toDouble() / 1e9 * solPrice
                val amountHuman = LoanSizing.rawToHuman(raw, wsol.token.decimals)
                val outHuman = LoanSizing.rawToHuman(sell.amountOutRaw, wsol.token.decimals)
                val grossUsd = (outHuman - amountHuman) * solPrice
                opp.copy(
                    amountInHuman = amountHuman,
                    grossDiffUsd = grossUsd,
                    gasUsd = feeUsd,
                    netProfitUsd = grossUsd - feeUsd,
                    legs = listOf(RouteLeg("Jupiter", "SOL", "USDC", buy.amountOutHuman), RouteLeg("Jupiter", "USDC", "SOL", sell.amountOutHuman)),
                    quotedAtMs = System.currentTimeMillis()
                )
            }
            is FamilyContext.Sui -> null
        }
    }
}

/**
 * Adaptive send pacer: reserves a slot per call (the call itself runs outside the lock, so calls overlap).
 * A 429 doubles the gap (up to maxGapMs) and pauses new slots briefly; each success eases the gap back to base.
 * This keeps a source near its real limit instead of tripping a long circuit breaker.
 */
private class Pacer(private val baseGapMs: Long, private val maxGapMs: Long = 1_200L) {
    private val lock = Mutex()
    private var nextAtMs = 0L
    @Volatile var gapMs: Long = baseGapMs
        private set
    suspend fun await() {
        val waitMs = lock.withLock {
            val now = System.currentTimeMillis()
            val slot = maxOf(now, nextAtMs)
            nextAtMs = slot + gapMs
            slot - now
        }
        if (waitMs > 0) delay(waitMs)
    }
    suspend fun on429(pauseMs: Long) = lock.withLock {
        gapMs = (gapMs * 2).coerceAtMost(maxGapMs)
        nextAtMs = maxOf(nextAtMs, System.currentTimeMillis() + pauseMs)
    }
    fun onSuccess() {
        if (gapMs > baseGapMs) gapMs = maxOf(baseGapMs, gapMs * 9 / 10)
    }
}

private const val PARASWAP_GAP_MS = 120L
private const val KYBER_GAP_MS = 220L
private const val PRICE_TTL_MS = 60_000L
private const val GAS_TTL_MS = 12_000L
private const val LIQUIDITY_TTL_MS = 30_000L
private val CHAIN_PRIORITY = listOf("eth", "base", "arb", "opt", "poly", "bnb", "avax", "sol", "rh", "sui")

private object SpotStables {
    fun isPriced(symbol: String, spot: Map<String, Double>): Boolean =
        symbol.uppercase() in setOf("USDC", "USDT", "DAI", "GHO") ||
            when (symbol.uppercase()) {
                "WETH", "ETH" -> spot["eth"] != null
                "WPOL", "POL" -> spot["poly"] != null
                "WBNB", "BNB" -> spot["bnb"] != null
                "WAVAX", "AVAX" -> spot["avax"] != null
                else -> false
            }
}
