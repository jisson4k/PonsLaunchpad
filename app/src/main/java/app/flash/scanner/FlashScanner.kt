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
import app.flash.engine.PoolStateStream
import app.flash.engine.TernarySearch
import app.flash.engine.UniswapV2PoolIndex
import app.flash.engine.UniswapV2Venues
import app.flash.engine.UniswapV3PoolIndex
import app.flash.execution.ExecutionMath
import app.flash.execution.FlashExecutionEngine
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
    /** W1.1: fastest-lane verification engine (same quote/build/eth_call path as execution). */
    private val verifier = FlashExecutionEngine(deps.evmRpc, deps.aggregators)
    /** Round 10 section 3: in-memory Uniswap v3 pool state + local exact-in math per block. */
    private val v3Index = UniswapV3PoolIndex(deps.evmRpc)
    /** Round 10 section 3.2: in-memory Uniswap v2-style pair reserves + local constant-product math. */
    private val v2Index = UniswapV2PoolIndex(deps.evmRpc)
    /** Round 10 section 3.1: WebSocket newHeads + Swap/Sync log streams per chain (public hosts only). */
    private val poolStreams = ConcurrentHashMap<String, PoolStateStream>()
    /** Round 11: per-chain feed status for the status sheet and Settings > Network. */
    private val feedStatus = ConcurrentHashMap<String, String>()

    private fun ensurePoolStream(chain: ChainSpec, rpcUrl: String) {
        if (poolStreams.containsKey(chain.id)) return
        val wsUrl = PoolStateStream.endpointFor(rpcUrl) ?: return
        val stream = PoolStateStream(wsUrl, rpcUrl, v3Index, v2Index, {
            (v3Index.trackedAddresses() + v2Index.trackedAddresses())
        })
        poolStreams[chain.id] = stream
        runCatching { stream.start() }
    }

    // Caches: prices and gas for 10 s, liquidity for 10 s, decimals forever.
    @Volatile private var spotCache: Map<String, Double> = emptyMap()
    @Volatile private var spotFetchedAtMs: Long = 0L
    private val gasCache = ConcurrentHashMap<String, Pair<Long, GasInfo>>()
    private val decimalsCache = ConcurrentHashMap<String, Int>()
    private val liquidityCache = ConcurrentHashMap<String, Pair<Long, BigInteger>>()
    // Round 12 STEP A: never load liquidity from disk cache (stale zeros poisoned prior runs).
    private var liquidityLoadedFromDisk = true

    private val _lastCycle = MutableStateFlow<CycleStats?>(null)
    override val lastCycle: StateFlow<CycleStats?> = _lastCycle.asStateFlow()
    private val _sourceHealth = MutableStateFlow<Map<String, String>>(emptyMap())
    override val sourceHealth: StateFlow<Map<String, String>> = _sourceHealth.asStateFlow()
    private val cycleCounter = AtomicInteger(0)
    private val chainCursor = ConcurrentHashMap<String, AtomicInteger>()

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
        val rpcLatency = ConcurrentHashMap<String, Long>()
        val slowReasons = ConcurrentHashMap<String, String>()
        val verifyMsByChain = ConcurrentHashMap<String, Long>()

        val deadlineAt = started + request.cycleDeadlineMs.coerceAtLeast(1_000L)
        val chains = ChainRegistry.CHAINS.filter { it.id in request.enabledChainIds && it.family == ChainFamily.EVM }

        val spot = withTimeoutOrNull((deadlineAt - System.currentTimeMillis()).coerceAtLeast(500L)) { spotPrices(request) } ?: spotCache

        coroutineScope {
            chains.forEach { chain ->
                launch(Dispatchers.IO) {
                    try {
                        val remaining = (deadlineAt - System.currentTimeMillis()).coerceAtLeast(200L)
                        withTimeoutOrNull(remaining) {
                            scanChain(chain, request, spot, errors, notes, dropped, rpcLatency, slowReasons, verifyMsByChain) { deal ->
                                pairsScanned.incrementAndGet()
                                if (deal.isGreen) greens.incrementAndGet()
                                send(deal)
                            }
                        } ?: run {
                            notes["${chain.id}_deadline"] = "${chain.name}: cycle deadline hit, partial results kept"
                            slowReasons[chain.id] = "${chain.name}: scan cycle hit its ${request.cycleDeadlineMs} ms deadline"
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
            droppedRows = dropped.values.toList(),
            rpcLatencyMsByChain = rpcLatency.toMap(),
            slowReason = slowReasons.values.joinToString("; "),
            verifyMsByChain = verifyMsByChain.toMap(),
            feedStatusByChain = feedStatus.toMap()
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
        for (id in listOf("paraswap", "kyber", "uni", "rpc", "price") + UniswapV2Venues.IDS) {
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
        rpcLatency: ConcurrentHashMap<String, Long>,
        slowReasons: ConcurrentHashMap<String, String>,
        verifyMsByChain: ConcurrentHashMap<String, Long>,
        emit: suspend (Deal) -> Unit
    ): Int {
        val rpcUrl = request.rpcUrls[chain.id]?.takeIf { it.startsWith("http") } ?: chain.defaultRpcUrl
        // Round 10 section 3.1: live pool-state stream when the chain has a verified WebSocket host.
        // Local/fork RPCs are HTTP only, so the indexes fall back to per-block eth_call refresh.
        ensurePoolStream(chain, rpcUrl)
        val nativePrice = spot[chain.id] ?: 0.0
        if (nativePrice <= 0.0) {
            errors[chain.id] = "${chain.name}: no live native price"
            return 0
        }
        val allSources = sourcesFor(chain)
        val sources = if (request.allowAggregators) allSources else allSources.filter { it == "uni" || it in UniswapV2Venues.IDS }
        if (sources.isEmpty()) {
            notes[chain.id] = "${chain.name}: no verified DEX quote source"
            return 0
        }
        // W4.4: measured RPC latency (eth_blockNumber round trip) drives the Slow network line.
        val rpcT0 = System.currentTimeMillis()
        val head = deps.evmRpc.getBlockNumber(rpcUrl)
        val rpcMs = System.currentTimeMillis() - rpcT0
        rpcLatency[chain.id] = rpcMs
        if (head.isFailure) {
            errors[chain.id] = "${chain.name}: RPC down (${head.exceptionOrNull()?.message?.take(60) ?: "timeout"})"
            slowReasons[chain.id] = "${chain.name}: RPC unreachable (${rpcMs} ms)"
            return 0
        }
        val headBlock = head.getOrDefault(0L)
        if (headBlock <= 0L) {
            // Round 11: a card with no block number is never shown.
            errors[chain.id] = "${chain.name}: RPC returned block 0"
            return 0
        }
        if (rpcMs > 2_000L) {
            slowReasons[chain.id] = "${chain.name}: RPC latency ${rpcMs} ms"
        }
        // Round 11 section 1: per-chain feed status (WSS / polling, last block, age, endpoint).
        val stream = poolStreams[chain.id]
        if (stream != null) {
            val last = stream.lastHead.takeIf { it > 0L } ?: headBlock
            val ageSec = if (stream.lastHead > 0L && stream.lastHeadAtMs > 0L) {
                ((System.currentTimeMillis() - stream.lastHeadAtMs).coerceAtLeast(0L) / 1000.0)
            } else 0.0
            feedStatus[chain.id] = "${stream.mode.uppercase(Locale.US)} · blk $last · age ${"%.1f".format(Locale.US, ageSec)}s · ${stream.endpoint} · health ${stream.healthScore}"
        } else {
            feedStatus[chain.id] = "POLLING · blk $headBlock · HTTP $rpcUrl"
        }
        // Round 12 STEP A: warm up lender balances on a possibly lazily-loading fork so the first
        // real read does not come back 0.
        runCatching {
            val warmAsset = ChainRegistry.tokensForChain(chain.id).firstOrNull { it.address.equals(chain.wrappedNative, true) }
            if (warmAsset != null) {
                for (l in ChainRegistry.lendersForChain(chain.id)) {
                    if (l.verified) runCatching { lenderLiquidity(chain, rpcUrl, l, warmAsset) }
                }
            }
        }
        val gas = gasFor(chain, rpcUrl, nativePrice)
        if (gas == null) {
            errors[chain.id] = "${chain.name}: gas fee read failed"
            slowReasons[chain.id] = "${chain.name}: gas fee read timed out"
            return 0
        }
        // A4: small liquid token set per chain (wrapped native + up to two liquid stables), from the
        // verified registry. Every ordered pair (loan asset = start token) and every 3-token loop over
        // the set is generated; nothing is hardcoded to one path.
        val tokens = liquidTokens(chain, spot)
        if (tokens.size < 2) {
            notes[chain.id] = "${chain.name}: fewer than two liquid tokens with a live price"
            return 0
        }
        val pairs = if (FlashStrategy.ARBITRAGE in request.strategies) {
            tokens.flatMap { a -> tokens.filter { b -> b.address != a.address }.map { b -> a to b } }
        } else emptyList()
        val loops = if (FlashStrategy.TRIANGULAR in request.strategies && tokens.size >= 3) {
            mutableListOf<Triple<TokenSpec, TokenSpec, TokenSpec>>().apply {
                for (a in tokens) for (b in tokens) for (c in tokens) {
                    if (a.address == b.address || b.address == c.address || a.address == c.address) continue
                    add(Triple(a, b, c))
                }
            }
        } else emptyList()
        // Fair rotation: one job per chain per cycle, pairs and loops interleaved. The source rate
        // limits (RPC + aggregators) cannot serve every pair and every loop inside one 12 s cycle,
        // so each cycle scans the next job and the following cycles cover the rest. Every deal
        // emitted is freshly quoted in this cycle; nothing stale is re-emitted.
        val jobs = mutableListOf<Any>()
        val maxJobs = maxOf(pairs.size, loops.size)
        for (i in 0 until maxJobs) {
            pairs.getOrNull(i)?.let { jobs += it }
            loops.getOrNull(i)?.let { jobs += it }
        }
        if (jobs.isEmpty()) return 0
        val cursor = chainCursor.getOrPut(chain.id) { AtomicInteger(0) }
        // Round 11: scan more than one route per chain per cycle (bounded), so the status line
        // shows real pair counts and every route family gets coverage. Rotation covers all jobs.
        val start = Math.floorMod(cursor.getAndAdd(MAX_JOBS_PER_CHAIN), jobs.size)
        val picks = (0 until minOf(MAX_JOBS_PER_CHAIN, jobs.size)).map { jobs[(start + it) % jobs.size] }
        val emitted = AtomicInteger(0)
        coroutineScope {
            picks.forEach { job ->
                launch(Dispatchers.IO) {
                    try {
                        val deal = when (job) {
                            is Pair<*, *> -> {
                                @Suppress("UNCHECKED_CAST")
                                val (a, b) = job as Pair<TokenSpec, TokenSpec>
                                scanPair(chain, rpcUrl, request, spot, a, b, gas, sources, errors, notes, dropped, headBlock)
                            }
                            is Triple<*, *, *> -> {
                                @Suppress("UNCHECKED_CAST")
                                val (a, b, c) = job as Triple<TokenSpec, TokenSpec, TokenSpec>
                                scanOneLoop(chain, rpcUrl, request, spot, a, b, c, gas, sources, notes, dropped, headBlock)
                            }
                            else -> null
                        }
                        if (deal != null) {
                            deal.best.verifyMs.takeIf { it > 0 }?.let { verifyMsByChain[chain.id] = it }
                            emit(deal)
                            emitted.incrementAndGet()
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errors["${chain.id}_job"] = "${chain.name}: ${e.message ?: e::class.simpleName}"
                    }
                }
            }
        }
        return emitted.get()
    }

    /** Price of a registry token in USD from live spot prices (wrapped native = chain native price). */
    private fun tokenPriceUsd(chain: ChainSpec, token: TokenSpec, spot: Map<String, Double>): Double? {
        if (token.address.equals(chain.wrappedNative, ignoreCase = true)) return spot[chain.id]?.takeIf { it > 0.0 }
        if (token.symbol == "WETH") return spot["eth"]?.takeIf { it > 0.0 }
        if (token.isStable) return 1.0
        return null
    }

    /** Small liquid token set: wrapped native + up to two liquid stablecoins (USDC, USDT, DAI, GHO). */
    private fun liquidTokens(chain: ChainSpec, spot: Map<String, Double>): List<TokenSpec> {
        val all = ChainRegistry.tokensForChain(chain.id)
        val wrapped = all.firstOrNull { it.address.equals(chain.wrappedNative, true) && tokenPriceUsd(chain, it, spot) != null }
            ?: all.firstOrNull { !it.isStable && tokenPriceUsd(chain, it, spot) != null }
            ?: return emptyList()
        val stables = listOf("USDC", "USDT", "DAI", "GHO").mapNotNull { sym ->
            all.firstOrNull { it.isStable && it.symbol == sym && !it.address.equals(wrapped.address, true) }
        }.take(2)
        return (listOf(wrapped) + stables).distinctBy { it.address.lowercase(Locale.US) }
    }

    private fun sourcesFor(chain: ChainSpec): List<String> {
        val out = mutableListOf<String>()
        if (chain.chainId in setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L, 146L)) out += "paraswap"
        if (chain.kyberChainSlug.isNotBlank()) out += "kyber"
        if (chain.quoterV2.isNotBlank()) out += "uni"
        // Round 10 section 3.2: verified Uniswap v2-style venues (local pair reserves, no HTTP quote).
        out += UniswapV2Venues.venuesFor(chain.id).map { it.id }
        return out
    }

    private fun sourceName(id: String): String = when (id) {
        "paraswap" -> "ParaSwap"
        "kyber" -> "Kyber"
        "uni" -> "Uniswap v3"
        else -> UniswapV2Venues.allVenues().firstOrNull { it.id == id }?.name ?: id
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
        val key = "${chain.id}_${lender.id}_${asset.address.lowercase(Locale.US)}"
        val now = System.currentTimeMillis()
        liquidityCache[key]?.let { (at, v) -> if (now - at < 10_000L && v.signum() > 0) return v }
        // Round 12 STEP A: retry up to 5 times with 500 ms on a zero/null result. Anvil forks load
        // state lazily; a single balanceOf can come back 0 or null on the first touch. Never cache 0.
        var fetched: BigInteger? = null
        for (attempt in 1..5) {
            val res = runCatching {
                TradeAbi.words(deps.evmRpc.ethCall(rpcUrl, asset.address, TradeAbi.erc20BalanceOf(lender.address)).getOrNull()).firstOrNull()
            }.getOrNull()
            if (res != null && res.signum() > 0) { fetched = res; break }
            if (res != null && res.signum() == 0) {
                // Accept a real zero only after the last attempt.
                if (attempt == 5) { fetched = BigInteger.ZERO; break }
            }
            if (attempt < 5) kotlinx.coroutines.delay(500L)
        }
        val value = fetched ?: (liquidityCache[key]?.second ?: BigInteger.ZERO)
        // Round 12 STEP A: never cache a zero balance.
        if (value.signum() > 0) liquidityCache[key] = now to value
        return value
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

    /** Zero-fee lenders first; the loan asset must really be held by the lender on this chain. */
    private suspend fun lenderForAsset(
        chain: ChainSpec,
        rpcUrl: String,
        asset: TokenSpec
    ): Pair<app.flash.data.FlashLenderSpec, BigInteger>? {
        for (l in ChainRegistry.lendersForChain(chain.id)) {
            if (!l.verified || l.feeBps == null) continue
            val bal = lenderLiquidity(chain, rpcUrl, l, asset)
            if (bal.signum() > 0) return l to bal
        }
        return null
    }

    private fun isLocalSource(id: String): Boolean = id == "uni" || id in UniswapV2Venues.IDS

    /** Best local (no HTTP quote) output over the enabled local sources for one leg. */
    private suspend fun localBestOut(
        chain: ChainSpec,
        rpcUrl: String,
        sources: List<String>,
        tokenIn: String,
        tokenOut: String,
        amountIn: BigInteger,
        excludePoolId: String = ""
    ): BigInteger? {
        var best: BigInteger? = null
        for (src in sources) {
            if (src != "uni" && src !in UniswapV2Venues.IDS) continue
            val quote = runCatching {
                when {
                    src == "uni" -> v3Index.quoteExactIn(chain.id, rpcUrl, tokenIn, tokenOut, amountIn, excludePoolId)
                        ?.let { it.amountOut to RouteValidator.uniPoolId(it.fee, tokenIn, tokenOut) }
                    src in UniswapV2Venues.IDS -> v2Index.quoteVenue(chain.id, rpcUrl, src, tokenIn, tokenOut, amountIn)
                        ?.let { it to RouteValidator.v2PoolId(src, tokenIn, tokenOut) }
                    else -> null
                }
            }.getOrNull() ?: continue
            val (out, poolId) = quote
            if (poolId == excludePoolId) continue
            if (out.signum() > 0 && (best == null || out > best)) best = out
        }
        return best
    }

    /**
     * Round 10 section 3.2: size search by optimisation. For a fully-local route (v3 / verified v2
     * venues only, no aggregator HTTP quotes) ternary-search the amountIn that maximises net USD.
     * The returned size is still quoted and verified by the normal scanSize + eth_call gate.
     */
    private suspend fun optimalLocalSize(
        chain: ChainSpec,
        rpcUrl: String,
        tokenA: TokenSpec,
        tokenB: TokenSpec,
        priceA: Double,
        lender: app.flash.data.FlashLenderSpec,
        gas: GasInfo,
        sources: List<String>,
        available: BigInteger,
        request: ScanRequest
    ): SizeInput? {
        if (request.manualLoanSizeUsd != null) return null
        // Round 11: optimise the size on the local pool math for every chain that has at least two
        // local pools. Aggregator sources stay in the ladder; the optimal local size is added.
        if (sources.none { isLocalSource(it) }) return null
        if (tokenA.decimals <= 0 || tokenB.decimals <= 0 || available.signum() <= 0) return null
        val inDec = tokenA.decimals
        val outDec = tokenB.decimals
        val oneToken = BigInteger.TEN.pow(inDec)
        val hiConv = LoanSizing.usdToToken(ScanSizes.LADDER_USD.last() * 4.0, priceA, inDec) ?: return null
        val cap = LoanSizing.capByLiquidity(hiConv.rawAmount, hiConv.tokenAmount, available, inDec)
        if (cap.amountRaw <= oneToken) return null
        val feeBps = lender.feeBps ?: 0
        val gasUsd = gas.costUsd(380_000L)
        suspend fun net(raw: BigInteger): Double {
            val amountHuman = LoanSizing.rawToHuman(raw, inDec)
            // Round 11: buy on one pool, sell on a different pool (never a same-pool round trip).
            val localOnly = sources.filter { isLocalSource(it) }
            var bestNet = Double.NEGATIVE_INFINITY
            for (buySrc in localOnly) {
                val buyQuote = runCatching {
                    when {
                        buySrc == "uni" -> v3Index.quoteExactIn(chain.id, rpcUrl, tokenA.address, tokenB.address, raw)
                            ?.let { it.amountOut to RouteValidator.uniPoolId(it.fee, tokenA.address, tokenB.address) }
                        buySrc in UniswapV2Venues.IDS -> v2Index.quoteVenue(chain.id, rpcUrl, buySrc, tokenA.address, tokenB.address, raw)
                            ?.let { it to RouteValidator.v2PoolId(buySrc, tokenA.address, tokenB.address) }
                        else -> null
                    }
                }.getOrNull() ?: continue
                val (buyOut, buyPool) = buyQuote
                val sellOut = localBestOut(chain, rpcUrl, localOnly, tokenB.address, tokenA.address, buyOut, excludePoolId = buyPool) ?: continue
                val finalHuman = LoanSizing.rawToHuman(sellOut, inDec)
                val n = ExecutionMath.netUsd(finalHuman, amountHuman, priceA, feeBps, gasUsd, 0.0)
                if (n > bestNet) bestNet = n
            }
            return bestNet
        }
        val best = TernarySearch.maxOn(oneToken, cap.amountRaw, 24) { raw -> net(raw) } ?: return null
        val bestNet = net(best)
        if (!bestNet.isFinite() || bestNet <= 0.0) return null
        val human = LoanSizing.rawToHuman(best, inDec)
        if (human <= 0.0 || !human.isFinite()) return null
        return SizeInput(priceA * human, best, cap.capped && best >= cap.amountRaw)
    }

    /**
     * W1.1/W1.2/W1.3: latest-block verification gate. A positive-net row is shown green ONLY after:
     * fresh quotes for every leg at the latest block, the exact executor calldata is built, and
     * eth_call of that transaction from the owner wallet at the latest block returns success.
     * Otherwise the row stays a candidate (amber, never green) with a one-line reason.
     * Runs immediately after the quote (fast lane), so candidate -> verified green needs no
     * extra cycle. Tries up to the top 3 positive-net rows before giving up.
     */
    private suspend fun verifyBest(
        opps: List<ScanOpportunity>,
        chain: ChainSpec,
        rpcUrl: String,
        spot: Map<String, Double>,
        request: ScanRequest,
        headBlock: Long
    ): ScanOpportunity? {
        val ranked = opps.sortedByDescending { it.netProfitUsd }
        val top = ranked.firstOrNull() ?: return null
        // Round 11: every shown card carries a real block number. Never return block 0.
        val block = if (headBlock > 0L) headBlock else deps.evmRpc.getBlockNumber(rpcUrl).getOrDefault(0L)
        if (block <= 0L) return null
        val stamped = ranked.map { if (it.verifiedBlock > 0L) it else it.copy(verifiedBlock = block) }
        val topRow = stamped.first()
        if (topRow.netProfitUsd <= 0.0 || !topRow.netProfitUsd.isFinite()) {
            return topRow.copy(verified = false, candidate = false, skipReason = "", verifiedBlock = block, verifiedAtMs = System.currentTimeMillis())
        }
        val executor = request.executorByChain[chain.id].orEmpty()
        val owner = request.walletAddress
        if (executor.isBlank() || !EvmCrypto.isValidAddress(executor) || owner.isBlank() || !EvmCrypto.isValidAddress(owner)) {
            return topRow.copy(verified = false, candidate = true, skipReason = "No executor (deploy to arm)", verifiedBlock = block, verifiedAtMs = System.currentTimeMillis(), verifyMs = 0L)
        }
        val nativeUsd = spot[chain.id] ?: 0.0
        val override = request.verifyStateOverrideByChain[chain.id]
        var lastFail: ScanOpportunity? = null
        for (cand in stamped.filter { it.netProfitUsd > 0.0 }.take(3)) {
            val t0 = System.currentTimeMillis()
            val v = try {
                verifier.verifyGreen(cand, chain, rpcUrl, nativeUsd, executor, owner, request.slippageBps, override)
            } catch (e: Exception) {
                app.flash.execution.FlashExecutionEngine.VerifyResult(false, e.message?.take(100) ?: "verify error", shortReason = "Verify error")
            }
            val elapsed = System.currentTimeMillis() - t0
            val seenBlock = if (v.block > 0L) v.block else block
            if (v.ok) {
                return cand.copy(
                    verified = true, candidate = false, verifiedBlock = seenBlock, verifiedAtMs = System.currentTimeMillis(),
                    skipReason = "", verifyMs = elapsed
                )
            }
            lastFail = cand.copy(
                verified = false, candidate = true, verifiedBlock = seenBlock, verifiedAtMs = System.currentTimeMillis(),
                skipReason = v.shortReason.ifBlank { v.reason.take(48) }, verifyMs = elapsed
            )
        }

        return lastFail ?: topRow.copy(
            verified = false, candidate = true, skipReason = "Verify failed", verifiedBlock = block, verifiedAtMs = System.currentTimeMillis(), verifyMs = 0L
        )
    }

    private suspend fun scanPair(
        chain: ChainSpec,
        rpcUrl: String,
        request: ScanRequest,
        spot: Map<String, Double>,
        tokenA: TokenSpec,
        tokenB: TokenSpec,
        gas: GasInfo,
        sources: List<String>,
        errors: ConcurrentHashMap<String, String>,
        notes: ConcurrentHashMap<String, String>,
        dropped: ConcurrentHashMap<String, String>,
        headBlock: Long
    ): Deal? {
        val priceA = tokenPriceUsd(chain, tokenA, spot) ?: return null
        val priceB = tokenPriceUsd(chain, tokenB, spot) ?: return null
        val lenderPair = lenderForAsset(chain, rpcUrl, tokenA) ?: run {
            notes["${chain.id}_liq_${tokenA.symbol}_${tokenB.symbol}"] = "${chain.name}: no verified lender holds ${tokenA.symbol}"
            return null
        }
        val (lender, available) = lenderPair
        val inDec = tokenA.decimals
        val outDec = tokenB.decimals
        val baseSizes = sizeInputs(priceA, inDec, available, request)
        if (baseSizes.isEmpty()) return null
        // Round 10 section 3.2: for fully-local routes add the profit-maximising size found by
        // discrete ternary search (the ladder sizes stay so the curve is still sampled).
        val optimal = runCatching {
            optimalLocalSize(chain, rpcUrl, tokenA, tokenB, priceA, lender, gas, sources, available, request)
        }.getOrNull()
        val sizes = if (optimal != null) (baseSizes + optimal).distinctBy { it.raw.toString() } else baseSizes

        val sizeOpps = coroutineScope {
            sizes.map { size ->
                async(Dispatchers.IO) {
                    scanSize(chain, rpcUrl, spot, tokenA, tokenB, priceA, priceB, lender, gas, sources, size, request.slippageBps, dropped)
                }
            }.awaitAll()
        }
        // Round 11: every row carries the chain head block at quote time (never block 0).
        val all = sizeOpps.flatten().filter { it.amountInRaw.isNotBlank() }.map {
            if (it.verifiedBlock > 0L) it else it.copy(verifiedBlock = headBlock)
        }
        if (all.isEmpty()) return null
        val best = verifyBest(all, chain, rpcUrl, spot, request, headBlock) ?: return null
        val bySize = all.groupBy { it.sizeUsd }.map { (_, l) -> l.maxByOrNull { it.netProfitUsd }!! }.sortedBy { it.sizeUsd }
            .map { row -> if (row.id == best.id) best else row.copy(verified = false, candidate = true, skipReason = "Candidate (not verified)") }
        return Deal(
            id = "${chain.id}_${tokenA.symbol}_${tokenB.symbol}",
            chainId = chain.id,
            chainName = chain.name,
            family = ChainFamily.EVM,
            pairLabel = "${tokenA.symbol}/${tokenB.symbol}",
            strategy = FlashStrategy.ARBITRAGE,
            tokenInSymbol = tokenA.symbol,
            tokenOutSymbol = tokenB.symbol,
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
        tokenA: TokenSpec,
        tokenB: TokenSpec,
        priceA: Double,
        priceB: Double,
        lender: app.flash.data.FlashLenderSpec,
        gas: GasInfo,
        sources: List<String>,
        size: SizeInput,
        slippageBps: Int,
        dropped: ConcurrentHashMap<String, String>
    ): List<ScanOpportunity> {
        val t0 = System.currentTimeMillis()
        val inDec = tokenA.decimals
        val outDec = tokenB.decimals
        val amountHuman = LoanSizing.rawToHuman(size.raw, inDec)
        if (amountHuman <= 0.0) return emptyList()

        val buys: List<Pair<String, SwapQuoteResult>> = coroutineScope {
            sources.map { src ->
                async(Dispatchers.IO) {
                    quoteOn(src, chain, rpcUrl, tokenA.address, inDec, tokenB.address, outDec, size.raw)?.let { src to it }
                }
            }.awaitAll().filterNotNull()
        }
        if (buys.isEmpty()) return emptyList()

        // Best DEX per leg: quote every source for the buy leg, take the best output, then quote
        // every source for the sell leg at that output (Uniswap V3 sells the full balance; the
        // other sources sell the minOut amount with real dust). 6 quotes per size keeps a pair
        // inside the per-cycle deadline and the per-source rate limits.
        val buy = buys.maxByOrNull { it.second.amountOutRaw } ?: return emptyList()
        val buyPoolId = buy.second.poolId.ifBlank { buy.first }
        val minBuyRaw = ExecutionMath.minOut(buy.second.amountOutRaw, slippageBps)
        if (minBuyRaw.signum() <= 0) return emptyList()
        val minBuyHuman = LoanSizing.rawToHuman(minBuyRaw, outDec)
        val results: List<ScanOpportunity> = coroutineScope {
            sources.map { sellSrc ->
                async(Dispatchers.IO) {
                    val fullBalance = ExecutionMath.supportsFullBalance(sellSrc)
                    val sellAmountRaw = if (fullBalance) buy.second.amountOutRaw else minBuyRaw
                    val sell = quoteOn(sellSrc, chain, rpcUrl, tokenB.address, outDec, tokenA.address, inDec, sellAmountRaw)
                        ?: return@async null
                    // Round 11: never build a same-pool round trip. The two legs must hit two
                    // different pools (different venue, or a different fee tier of the same pair).
                    val sellPoolId = sell.poolId.ifBlank { sellSrc }
                    if (!RouteValidator.twoLegValid(buyPoolId, sellPoolId)) return@async null
                    val dustUsd = if (fullBalance) 0.0 else (buy.second.amountOutHuman - minBuyHuman) * priceB
                    val kind = RouteKind.CROSS_VENUE
                    val gasUnits = if (buy.first == "uni" && sellSrc == "uni") 300_000L else 380_000L
                    val gasUsd = gas.costUsd(gasUnits)
                    val feeBps = lender.feeBps ?: 0
                    val netUsd = ExecutionMath.netUsd(
                        finalOutHuman = sell.amountOutHuman,
                        amountInHuman = amountHuman,
                        tokenPriceUsd = priceA,
                        loanFeeBps = feeBps,
                        gasUsd = gasUsd,
                        dustLossUsd = dustUsd
                    )
                    val grossUsd = (sell.amountOutHuman - amountHuman) * priceA
                    val gate = ExecutionMath.sanityFailure(
                        netUsd = netUsd,
                        grossUsd = grossUsd,
                        sizeUsd = size.sizeUsd,
                        tokenInDecimals = inDec,
                        tokenOutDecimals = outDec,
                        registryInDecimals = tokenA.decimals.takeIf { it > 0 },
                        registryOutDecimals = tokenB.decimals.takeIf { it > 0 },
                        quoteTokensMatch = true
                    )
                    // P1.a: the 2%-of-size cap guards against bad quotes, but it must NOT delete a
                    // deal. Above the cap the row stays as a candidate that needs proof; if the
                    // exact executor calldata passes eth_call at the latest block it is a real green.
                    val capOnly = gate != null && gate.contains("exceeds")
                    if (gate != null && !capOnly) {
                        dropped["${chain.id}_${tokenA.symbol}_${tokenB.symbol}_$buyPoolId@${sellPoolId}_${size.sizeUsd.toInt()}"] =
                            "${chain.name} ${tokenA.symbol}/${tokenB.symbol} ${ScanSizes.format(size.sizeUsd)}: dropped ($gate)"
                        return@async null
                    }
                    val loanFeeUsd = ExecutionMath.loanFeeTokens(amountHuman, feeBps) * priceA
                    val buyLabel = venueLabel(buy.second, buy.first)
                    val sellLabel = venueLabel(sell, sellSrc)
                    val label = "$buyLabel → $sellLabel"
                    ScanOpportunity(
                        id = "${chain.id}_${tokenA.symbol}_${tokenB.symbol}_${size.sizeUsd.toInt()}_${buyPoolId}@${sellPoolId}",
                        chainId = chain.id,
                        pairLabel = "${tokenA.symbol}/${tokenB.symbol}",
                        strategy = FlashStrategy.ARBITRAGE,
                        tokenInAddress = tokenA.address,
                        tokenInSymbol = tokenA.symbol,
                        tokenInDecimals = inDec,
                        tokenOutAddress = tokenB.address,
                        tokenOutSymbol = tokenB.symbol,
                        tokenOutDecimals = outDec,
                        sizeUsd = size.sizeUsd,
                        amountInHuman = amountHuman,
                        amountInRaw = size.raw.toString(),
                        routeLabel = label,
                        routeKind = kind,
                        legs = listOf(
                            RouteLeg(buyLabel, tokenA.symbol, tokenB.symbol, buy.second.amountOutHuman),
                            RouteLeg(sellLabel, tokenB.symbol, tokenA.symbol, sell.amountOutHuman)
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
                        source = listOf(buyLabel, sellLabel).distinct().joinToString(" + "),
                        liquidityCapped = size.capped,
                        buySourceId = buy.first,
                        sellSourceId = sellSrc,
                        dustLossUsd = dustUsd,
                        slippageBps = slippageBps,
                        legSourceIds = listOf(buy.first, sellSrc),
                        fullBalanceLegs = listOf(false, fullBalance),
                        verified = !capOnly,
                        candidate = capOnly,
                        skipReason = if (capOnly) (gate ?: "") else "",
                        verifiedBlock = 0L,
                        verifiedAtMs = 0L,
                        legPoolIds = listOf(buyPoolId, sellPoolId)
                    )
                }
            }.awaitAll().filterNotNull()
        }
        val elapsed = System.currentTimeMillis() - t0
        return results.map { it.copy(quoteTimeMs = elapsed) }
    }

    /** A4: one 3-token loop (ordered rotation) over the liquid token set, best DEX per leg mixed. */
    private suspend fun scanOneLoop(
        chain: ChainSpec,
        rpcUrl: String,
        request: ScanRequest,
        spot: Map<String, Double>,
        a: TokenSpec,
        b: TokenSpec,
        c: TokenSpec,
        gas: GasInfo,
        sources: List<String>,
        notes: ConcurrentHashMap<String, String>,
        dropped: ConcurrentHashMap<String, String>,
        headBlock: Long
    ): Deal? {
        val priceA = tokenPriceUsd(chain, a, spot) ?: return null
        val priceB = tokenPriceUsd(chain, b, spot) ?: return null
        val priceC = tokenPriceUsd(chain, c, spot) ?: return null
        val lenderPair = lenderForAsset(chain, rpcUrl, a) ?: run {
            notes["${chain.id}_liq_${a.symbol}_${b.symbol}_${c.symbol}"] = "${chain.name}: no verified lender holds ${a.symbol}"
            return null
        }
        val (lender, available) = lenderPair
        val sizes = sizeInputs(priceA, a.decimals, available, request).take(4)
        if (sizes.isEmpty()) return null
        val opps = coroutineScope {
            sizes.map { size ->
                async(Dispatchers.IO) {
                    scanLoopSize(chain, rpcUrl, a, b, c, priceA, priceB, priceC, lender, gas, sources, size, request.slippageBps, dropped)
                }
            }.awaitAll().filterNotNull()
        }
        if (opps.isEmpty()) return null
        val stamped = opps.map { if (it.verifiedBlock > 0L) it else it.copy(verifiedBlock = headBlock) }
        val best = verifyBest(stamped, chain, rpcUrl, spot, request, headBlock) ?: return null
        val verifiedBySize = opps.sortedBy { it.sizeUsd }
            .map { row -> if (row.id == best.id) best else row.copy(verified = false, candidate = true, skipReason = "Candidate (not verified)") }
        return Deal(
            id = "${chain.id}_LOOP_${a.symbol}_${b.symbol}_${c.symbol}",
            chainId = chain.id,
            chainName = chain.name,
            family = ChainFamily.EVM,
            pairLabel = "${a.symbol}/${b.symbol}/${c.symbol}",
            strategy = FlashStrategy.TRIANGULAR,
            tokenInSymbol = a.symbol,
            tokenOutSymbol = a.symbol,
            best = best,
            bySize = verifiedBySize,
            updatedAtMs = best.quotedAtMs,
            sizesFound = opps.size,
            totalQuotes = opps.size
        )
    }

    private suspend fun scanLoopSize(
        chain: ChainSpec,
        rpcUrl: String,
        a: TokenSpec,
        b: TokenSpec,
        c: TokenSpec,
        priceA: Double,
        priceB: Double,
        priceC: Double,
        lender: app.flash.data.FlashLenderSpec,
        gas: GasInfo,
        sources: List<String>,
        size: SizeInput,
        slippageBps: Int,
        dropped: ConcurrentHashMap<String, String>
    ): ScanOpportunity? {
        val amountHuman = LoanSizing.rawToHuman(size.raw, a.decimals)
        if (amountHuman <= 0.0) return null
        val t0 = System.currentTimeMillis()
        suspend fun bestQuote(tokenIn: TokenSpec, tokenOut: TokenSpec, amountIn: BigInteger): Pair<String, SwapQuoteResult>? =
            coroutineScope {
                sources.map { src ->
                    async(Dispatchers.IO) {
                        quoteOn(src, chain, rpcUrl, tokenIn.address, tokenIn.decimals, tokenOut.address, tokenOut.decimals, amountIn)?.let { src to it }
                    }
                }.awaitAll().filterNotNull().maxByOrNull { it.second.amountOutRaw }
            }
        val leg1 = bestQuote(a, b, size.raw) ?: return null
        val q1 = leg1.second.amountOutRaw
        val min1 = ExecutionMath.minOut(q1, slippageBps)
        if (min1.signum() <= 0) return null
        // Leg 2: Uniswap V3 spends the full balance leg 1 delivered (no haircut); other sources use minOut.
        val leg2Candidates = coroutineScope {
            sources.map { src ->
                async(Dispatchers.IO) {
                    val amt = if (ExecutionMath.supportsFullBalance(src)) q1 else min1
                    quoteOn(src, chain, rpcUrl, b.address, b.decimals, c.address, c.decimals, amt)?.let { src to it }
                }
            }.awaitAll().filterNotNull()
        }
        val leg2 = leg2Candidates.maxByOrNull { it.second.amountOutRaw } ?: return null
        val full2 = ExecutionMath.supportsFullBalance(leg2.first)
        val q2 = leg2.second.amountOutRaw
        val min2 = ExecutionMath.minOut(q2, slippageBps)
        if (min2.signum() <= 0) return null
        val leg3Candidates = coroutineScope {
            sources.map { src ->
                async(Dispatchers.IO) {
                    val amt = if (ExecutionMath.supportsFullBalance(src)) q2 else min2
                    quoteOn(src, chain, rpcUrl, c.address, c.decimals, a.address, a.decimals, amt)?.let { src to it }
                }
            }.awaitAll().filterNotNull()
        }
        val leg3 = leg3Candidates.maxByOrNull { it.second.amountOutRaw } ?: return null
        val full3 = ExecutionMath.supportsFullBalance(leg3.first)
        val q1Human = LoanSizing.rawToHuman(q1, b.decimals)
        val q2Human = LoanSizing.rawToHuman(q2, c.decimals)
        val dustUsd = ExecutionMath.routeDustLossUsd(
            quotedOutsHuman = listOf(q1Human, q2Human),
            slippageBps = slippageBps,
            pricesUsd = listOf(priceB, priceC),
            fullBalanceNext = listOf(full2, full3)
        )
        val feeBps = lender.feeBps ?: 0
        val allUni = leg1.first == "uni" && leg2.first == "uni" && leg3.first == "uni"
        val gasUnits = if (allUni) 480_000L else 560_000L
        val gasUsd = gas.costUsd(gasUnits)
        val netUsd = ExecutionMath.netUsd(leg3.second.amountOutHuman, amountHuman, priceA, feeBps, gasUsd, dustUsd)
        val grossUsd = (leg3.second.amountOutHuman - amountHuman) * priceA
        val gate = ExecutionMath.sanityFailure(
            netUsd = netUsd, grossUsd = grossUsd, sizeUsd = size.sizeUsd,
            tokenInDecimals = a.decimals, tokenOutDecimals = a.decimals,
            registryInDecimals = a.decimals, registryOutDecimals = a.decimals,
            quoteTokensMatch = true
        )
        val capOnly = gate != null && gate.contains("exceeds")
        if (gate != null && !capOnly) {
            dropped["${chain.id}_LOOP_${a.symbol}_${b.symbol}_${c.symbol}_${size.sizeUsd.toInt()}"] =
                "${chain.name} ${a.symbol}/${b.symbol}/${c.symbol} ${ScanSizes.format(size.sizeUsd)}: dropped ($gate)"
            return null
        }
        val srcNames = listOf(leg1.first, leg2.first, leg3.first)
        val legPoolIds = listOf(
            leg1.second.poolId.ifBlank { leg1.first + ":" + listOf(a.address, b.address).sorted().joinToString("|") },
            leg2.second.poolId.ifBlank { leg2.first + ":" + listOf(b.address, c.address).sorted().joinToString("|") },
            leg3.second.poolId.ifBlank { leg3.first + ":" + listOf(c.address, a.address).sorted().joinToString("|") }
        )
        // Round 11: a triangle must hit three different pools (at least two distinct venues/pools).
        if (!RouteValidator.triangularValid(legPoolIds)) return null
        val legLabels = listOf(
            venueLabel(leg1.second, leg1.first), venueLabel(leg2.second, leg2.first), venueLabel(leg3.second, leg3.first)
        )
        val routeLabel = legLabels.joinToString(" → ")
        return ScanOpportunity(
            id = "${chain.id}_LOOP_${a.symbol}_${b.symbol}_${c.symbol}_${size.sizeUsd.toInt()}_${legPoolIds.joinToString("-")}",
            chainId = chain.id,
            pairLabel = "${a.symbol}/${b.symbol}/${c.symbol}",
            strategy = FlashStrategy.TRIANGULAR,
            tokenInAddress = a.address,
            tokenInSymbol = a.symbol,
            tokenInDecimals = a.decimals,
            tokenOutAddress = a.address,
            tokenOutSymbol = a.symbol,
            tokenOutDecimals = a.decimals,
            sizeUsd = size.sizeUsd,
            amountInHuman = amountHuman,
            amountInRaw = size.raw.toString(),
            routeLabel = routeLabel,
            routeKind = RouteKind.TRIANGULAR,
            legs = listOf(
                RouteLeg(legLabels[0], a.symbol, b.symbol, leg1.second.amountOutHuman),
                RouteLeg(legLabels[1], b.symbol, c.symbol, leg2.second.amountOutHuman),
                RouteLeg(legLabels[2], c.symbol, a.symbol, leg3.second.amountOutHuman)
            ),
            grossDiffUsd = grossUsd,
            loanFeeBps = feeBps,
            lenderId = lender.id,
            lenderName = lender.name,
            loanFeeLabel = if (feeBps == 0) "${lender.name} 0%" else "${lender.name} ${feeBps / 100.0}%",
            loanFeeUsd = ExecutionMath.loanFeeTokens(amountHuman, feeBps) * priceA,
            dexFeeNote = "DEX fees are inside the quoted amounts",
            gasUsd = gasUsd,
            gasNote = gas.note.format(gasUnits),
            netProfitUsd = netUsd,
            quoteTimeMs = System.currentTimeMillis() - t0,
            quotedAtMs = System.currentTimeMillis(),
            source = legLabels.distinct().joinToString(" + "),
            liquidityCapped = size.capped,
            buySourceId = leg1.first,
            sellSourceId = leg3.first,
            dustLossUsd = dustUsd,
            slippageBps = slippageBps,
            legSourceIds = srcNames,
            fullBalanceLegs = listOf(false, full2, full3),
            verified = !capOnly,
            candidate = capOnly,
            skipReason = if (capOnly) (gate ?: "") else "",
            verifiedBlock = 0L,
            verifiedAtMs = 0L,
            legPoolIds = legPoolIds
        )
    }

    /** Venue label with the pool fee tier for Uniswap v3 (e.g. "Uniswap v3 0.05%"). */
    private fun venueLabel(q: SwapQuoteResult, src: String): String =
        if (src == "uni" && q.feeTier > 0) {
            "${sourceName(src)} ${"%.2f".format(Locale.US, q.feeTier / 10_000.0)}%"
        } else sourceName(src)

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
                    in UniswapV2Venues.IDS -> quoteUniV2(chain, rpcUrl, sourceId, tokenIn, tokenOut, amountIn, tokenOutDec)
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
        // Round 10 section 3.2: local pool-state discovery first (no off-chain quote). The
        // QuoterV2 batch below stays as the fallback for chains/pools the index does not know.
        if (deps.evmRpc != null && UniswapV3PoolIndex.FACTORY.containsKey(chain.id)) {
            runCatching { v3Index.quoteExactIn(chain.id, rpcUrl, tokenIn, tokenOut, amountIn) }.getOrNull()?.let { local ->
                if (local.amountOut.signum() > 0) {
                    val h = local.amountOut.toBigDecimal().divide(BigDecimal.TEN.pow(outDec), MathContext.DECIMAL64).toDouble()
                    return Result.success(
                        SwapQuoteResult(
                            provider = "Uniswap v3",
                            amountOutRaw = local.amountOut,
                            amountOutHuman = h,
                            routerTarget = "",
                            rawJson = "",
                            feeTier = local.fee,
                            poolId = RouteValidator.uniPoolId(local.fee, tokenIn, tokenOut)
                        )
                    )
                }
            }
        }
        // One JSON-RPC batch for all fee tiers instead of one round trip per tier.
        val tiers = UniswapV3.FEE_TIERS
        val batch = deps.evmRpc.ethCallBatch(
            rpcUrl,
            tiers.map { fee -> chain.quoterV2 to UniswapV3.quoterCallData(tokenIn, tokenOut, amountIn, fee) }
        ).getOrNull()
        val responses: List<String?> = if (batch != null && batch.size == tiers.size) {
            batch
        } else {
            tiers.map { fee ->
                deps.evmRpc.ethCall(rpcUrl, chain.quoterV2, UniswapV3.quoterCallData(tokenIn, tokenOut, amountIn, fee)).getOrNull()
            }
        }
        for (i in tiers.indices) {
            val out = UniswapV3.decodeQuote(responses.getOrNull(i)) ?: continue
            if (out.signum() > 0 && (bestOut == null || out > bestOut)) {
                bestOut = out
                bestFee = tiers[i]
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
                feeTier = bestFee,
                poolId = RouteValidator.uniPoolId(bestFee, tokenIn, tokenOut)
            )
        )
    }

    /** Round 10 section 3.2: local Uniswap v2-style pair reserves quote (no HTTP quote). */
    private suspend fun quoteUniV2(
        chain: ChainSpec,
        rpcUrl: String,
        venueId: String,
        tokenIn: String,
        tokenOut: String,
        amountIn: BigInteger,
        outDec: Int
    ): Result<SwapQuoteResult> {
        val venue = UniswapV2Venues.venueById(chain.id, venueId)
            ?: return Result.failure(IllegalArgumentException("$venueId is not a verified v2 venue on ${chain.name}"))
        val out = runCatching { v2Index.quoteVenue(chain.id, rpcUrl, venueId, tokenIn, tokenOut, amountIn) }.getOrNull()
            ?: return Result.failure(IllegalStateException("${venue.name}: no pair/reserves for this token pair"))
        val human = out.toBigDecimal().divide(BigDecimal.TEN.pow(outDec), MathContext.DECIMAL64).toDouble()
        return Result.success(
            SwapQuoteResult(
                provider = venue.name,
                amountOutRaw = out,
                amountOutHuman = human,
                routerTarget = venue.router,
                rawJson = "",
                feeTier = 0,
                poolId = RouteValidator.v2PoolId(venueId, tokenIn, tokenOut)
            )
        )
    }

    companion object {
        const val ARB_NODE_INTERFACE = "0x00000000000000000000000000000000000000C8"
        /** Round 11: routes scanned per chain per cycle (bounded so a cycle stays inside deadline). */
        const val MAX_JOBS_PER_CHAIN = 4
    }
}
