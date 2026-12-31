package app.flash.execution

import app.flash.crypto.AggregatedSwapTx
import app.flash.crypto.ChainRegistry
import app.flash.crypto.DexAggregatorClient
import app.flash.crypto.Eip1559Fees
import app.flash.crypto.EvmCrypto
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.FlashAbi
import app.flash.crypto.LoanSizing
import app.flash.crypto.TradeAbi
import app.flash.crypto.UniswapV3
import app.flash.data.ChainSpec
import app.flash.data.FlashSettings
import app.flash.data.SwapQuoteResult
import app.flash.data.TokenSpec
import app.flash.scanner.Deal
import app.flash.scanner.RouteKind
import app.flash.scanner.ScanOpportunity
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.util.Locale

/**
 * B1: one pipeline for every send (manual tap and Auto Flash):
 *  1. Re-quote all legs fresh at send time; reject quotes older than 3 s.
 *  2. Build calldata from those fresh quotes, A2 sizing: each leg sized on the previous leg's
 *     minimum guaranteed output (quoted out x (1 - slippage)). Dust is counted in net.
 *  3. Net = final out - loan in - loan fee - gas (A3: live native USD + L1 data fee) - dust.
 *  4. eth_call / eth_estimateGas the exact executor tx (same from, same calldata, latest block).
 *     If it reverts, do not send; decode the reason. Retry steps 1-4 once with a fresh quote.
 *  5. minProfit = expected token profit minus a 10% safety margin, so the contract reverts
 *     instead of losing money.
 *  6. Send: Flashbots Protect on Ethereum, normal sequencer RPC on Base and Arbitrum.
 *  7. Track the receipt and record real numbers (expected net, actual profit, gas paid).
 */
class FlashExecutionEngine(
    private val evmRpc: EvmRpcClient = EvmRpcClient(),
    private val aggregators: DexAggregatorClient = DexAggregatorClient(),
    val nonceManager: NonceManager = NonceManager.withRpc(evmRpc),
    private val clock: () -> Long = System::currentTimeMillis
) : ExecutionEngine {
    private val transferTopic = "0xddf252ad1be2c89b69c2b068fc378daa952ba7f163c4a11628f55a4df523b3ef"

    private data class BuiltLeg(
        val quote: SwapQuoteResult,
        val tx: AggregatedSwapTx,
        val tokenIn: String,
        val tokenInDecimals: Int,
        val tokenOut: String,
        val tokenOutDecimals: Int,
        val amountIn: BigInteger,
        val minOut: BigInteger,
        val fetchedAtMs: Long,
        /** A1 v2: executor patches amountIn from balanceOf(this) at [amountOffset]. */
        val useFullBalance: Boolean = false,
        val amountOffset: Int = 0
    )

    private data class QuoteBuild(
        val legs: List<BuiltLeg>,
        val finalOutHuman: Double,
        val finalOutRaw: BigInteger,
        val dustLossUsd: Double,
        val oldestQuoteAtMs: Long,
        val quoteMs: Long = 0L,
        val buildMs: Long = 0L
    )

    private fun swapRouter02(chainId: String): String = when (chainId) {
        "eth" -> "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45"
        "base" -> "0x2626664c2603336E57B271c5C0b26F421741e481"
        "arb" -> "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45"
        else -> ""
    }

    private fun sourceIdFor(name: String): String = when {
        name.contains("ParaSwap", ignoreCase = true) -> "paraswap"
        name.contains("Kyber", ignoreCase = true) -> "kyber"
        name.contains("Uniswap", ignoreCase = true) -> "uni"
        else -> name.lowercase(Locale.US)
    }

    private suspend fun freshQuote(
        sourceId: String,
        chain: ChainSpec,
        rpcUrl: String,
        tokenIn: String,
        tokenInDec: Int,
        tokenOut: String,
        tokenOutDec: Int,
        amountIn: BigInteger,
        slippageBps: Int,
        executor: String,
        useFullBalance: Boolean = false
    ): BuiltLeg {
        val fetchedAt = clock()
        val q = when (sourceId) {
            "paraswap" -> aggregators.fetchParaSwapQuote(chain, tokenIn, tokenInDec, tokenOut, tokenOutDec, amountIn).getOrThrow()
            "kyber" -> aggregators.fetchKyberQuote(chain, tokenIn, tokenOut, amountIn, tokenOutDec).getOrThrow()
            "uni" -> {
                var best: BigInteger? = null
                var fee = 0
                for (tier in UniswapV3.FEE_TIERS) {
                    val res = evmRpc.ethCall(rpcUrl, chain.quoterV2, UniswapV3.quoterCallData(tokenIn, tokenOut, amountIn, tier)).getOrNull() ?: continue
                    val out = UniswapV3.decodeQuote(res) ?: continue
                    if (out.signum() > 0 && (best == null || out > best)) {
                        best = out
                        fee = tier
                    }
                }
                val outRaw = best ?: error("Uniswap v3: no pool")
                SwapQuoteResult(
                    provider = "Uniswap v3",
                    amountOutRaw = outRaw,
                    amountOutHuman = outRaw.toBigDecimal().divide(BigDecimal.TEN.pow(tokenOutDec), MathContext.DECIMAL64).toDouble(),
                    feeTier = fee
                )
            }
            else -> error("Quote source $sourceId is off")
        }
        val minOut = ExecutionMath.minOut(q.amountOutRaw, slippageBps)
        require(minOut.signum() > 0) { "Quote returned zero minimum out" }
        val tx: AggregatedSwapTx = when (sourceId) {
            "paraswap" -> aggregators.buildParaSwapTx(chain, q.rawJson, slippageBps, executor, ignoreChecks = true).getOrThrow()
            "kyber" -> aggregators.buildKyberTx(chain, q.rawJson, executor, executor, slippageBps).getOrThrow()
            "uni" -> {
                val router = swapRouter02(chain.id)
                require(router.isNotBlank()) { "Uniswap SwapRouter02 is not verified on ${chain.name}" }
                // A1 full-balance leg: amountIn word is overwritten by FlashExecutor from
                // balanceOf(this); the placeholder is zero. Offset 132 (verified, see UniswapV3).
                val data = UniswapV3.exactInputSingleData(
                    tokenIn, tokenOut, q.feeTier, executor,
                    if (useFullBalance) BigInteger.ZERO else amountIn, minOut
                )
                AggregatedSwapTx("Uniswap v3", router, data, BigInteger.ZERO, router)
            }
            else -> error("No builder for $sourceId")
        }
        val full = useFullBalance && sourceId == "uni"
        return BuiltLeg(
            q, tx, tokenIn, tokenInDec, tokenOut, tokenOutDec, amountIn, minOut, fetchedAt,
            useFullBalance = full,
            amountOffset = if (full) UniswapV3.EXACT_INPUT_SINGLE_AMOUNT_OFFSET else 0
        )
    }

    /** USD price of a route token: stables are $1, wrapped native/ETH uses the live native USD price. */
    private fun tokenUsd(symbol: String, nativePriceUsd: Double): Double = when (symbol.uppercase(Locale.US)) {
        "USDC", "USDT", "DAI", "GHO", "USDG" -> 1.0
        else -> nativePriceUsd
    }

    private fun human(raw: BigInteger, decimals: Int): Double =
        raw.toBigDecimal().divide(BigDecimal.TEN.pow(decimals), MathContext.DECIMAL64).toDouble()

    /**
     * A1/A2/A3: fresh quotes + executor steps sized exactly the way the contract runs them.
     * - If a leg is Uniswap V3 (verified amountIn offset), it spends the FULL balance the previous
     *   leg delivered: useFullBalance = true and the previous intermediate carries no dust.
     * - Every other source keeps Option 1: sized on the previous leg's minOut, with real dust
     *   valued at the intermediate token's own USD price.
     * Per-leg sources come from the scanner (legSourceIds), so mixed DEX routes run in one tx.
     */
    private suspend fun buildFreshQuotes(opportunity: ScanOpportunity, ctx: ExecutionContext, registry: List<TokenSpec>): QuoteBuild {
        val t0 = clock()
        val chain = ctx.chain
        val s = ctx.slippageBps
        val nativeUsd = ctx.priceInUsd
        val legs = mutableListOf<BuiltLeg>()
        var dust = 0.0
        val sourceIds: List<String>
        val specs: List<TokenSpec>
        if (opportunity.routeKind == RouteKind.TRIANGULAR) {
            val fallback = opportunity.buySourceId.ifBlank { sourceIdFor(opportunity.source) }
            sourceIds = opportunity.legSourceIds.takeIf { it.size == 3 } ?: List(3) { fallback }
            val syms = listOf(opportunity.tokenInSymbol) + opportunity.legs.map { it.toSymbol }
            require(syms.size == 4) { "Triangular route needs 3 legs" }
            specs = syms.map { sym -> registry.firstOrNull { it.symbol == sym } ?: error("Unknown token $sym") }
        } else {
            val buySrc = opportunity.buySourceId.ifBlank { sourceIdFor(opportunity.source.substringBefore(" + ")) }
            val sellSrc = opportunity.sellSourceId.ifBlank { buySrc }
            sourceIds = opportunity.legSourceIds.takeIf { it.size == 2 } ?: listOf(buySrc, sellSrc)
            specs = listOf(
                registry.firstOrNull { it.symbol == opportunity.tokenInSymbol } ?: error("Unknown token ${opportunity.tokenInSymbol}"),
                registry.firstOrNull { it.symbol == opportunity.tokenOutSymbol } ?: error("Unknown token ${opportunity.tokenOutSymbol}"),
                registry.firstOrNull { it.symbol == opportunity.tokenInSymbol } ?: error("Unknown token ${opportunity.tokenInSymbol}")
            )
        }
        var amount = opportunity.amountInRaw.toBigInteger()
        for (i in sourceIds.indices) {
            val src = sourceIds[i]
            val full = i > 0 && ExecutionMath.supportsFullBalance(src)
            val leg = freshQuote(
                src, chain, ctx.rpcUrl,
                specs[i].address, specs[i].decimals,
                specs[i + 1].address, specs[i + 1].decimals,
                amount, s, ctx.executorAddress, useFullBalance = full
            )
            legs += leg
            if (i < sourceIds.lastIndex) {
                val nextFull = ExecutionMath.supportsFullBalance(sourceIds[i + 1])
                if (!nextFull) {
                    dust += (leg.quote.amountOutHuman - human(leg.minOut, specs[i + 1].decimals)) *
                        tokenUsd(specs[i + 1].symbol, nativeUsd)
                }
                amount = if (nextFull) leg.quote.amountOutRaw else leg.minOut
            }
        }
        val last = legs.last()
        val finalOutHuman = human(last.quote.amountOutRaw, last.tokenOutDecimals)
        val grouped = legs.groupBy { it.fetchedAtMs }
        val quoteMs = (grouped.values.maxOfOrNull { g -> g.maxByOrNull { it.quote.amountOutRaw }!!.fetchedAtMs } ?: t0) - t0
        val built = clock()
        return QuoteBuild(
            legs = legs,
            finalOutHuman = finalOutHuman,
            finalOutRaw = last.quote.amountOutRaw,
            dustLossUsd = dust,
            oldestQuoteAtMs = legs.minOf { it.fetchedAtMs },
            quoteMs = quoteMs.coerceAtLeast(0L),
            buildMs = (built - t0).coerceAtLeast(0L)
        )
    }

    private fun stepFor(leg: BuiltLeg): FlashAbi.ExecutorStep = FlashAbi.ExecutorStep(
        target = leg.tx.toRouter,
        approveToken = leg.tokenIn,
        approveSpender = leg.tx.approvalSpender,
        approveAmount = if (leg.useFullBalance) BigInteger.ZERO else leg.amountIn,
        dataHex = leg.tx.dataHex,
        useFullBalance = leg.useFullBalance,
        amountOffset = leg.amountOffset
    )

    /** A3: exact L1 data fee from verified predeploys (Base GasPriceOracle, Arbitrum NodeInterface). */
    private suspend fun l1FeeWei(chain: ChainSpec, rpcUrl: String, executor: String, calldata: String): BigInteger {
        return runCatching {
            when (chain.id) {
                "base", "opt" -> {
                    // Base GasPriceOracle predeploy 0x4200...000F: getL1Fee(bytes) (verified source).
                    val data = "0x" + TradeAbi.sel("getL1Fee(bytes)") + TradeAbi.bytesTail(calldata)
                    val res = evmRpc.ethCall(rpcUrl, "0x420000000000000000000000000000000000000F", data).getOrNull()
                    TradeAbi.words(res).firstOrNull() ?: BigInteger.ZERO
                }
                "arb" -> {
                    // Arbitrum NodeInterface 0x...00C8: gasEstimateComponents(to, false, data)
                    // returns (gasEstimate, gasEstimateForL1, baseFee, l1BaseFeeEstimate).
                    // docs.arbitrum.io/arbitrum-essentials/how-to-estimate-gas: L1C = gasEstimateForL1 * baseFee.
                    val data = "0x" + TradeAbi.sel("gasEstimateComponents(address,bool,bytes)") +
                        TradeAbi.wordAddr(executor) + TradeAbi.wordBool(false) + TradeAbi.word(3L * 32) +
                        TradeAbi.bytesTail(calldata)
                    val res = evmRpc.ethCall(rpcUrl, "0x00000000000000000000000000000000000000C8", data).getOrNull()
                    val w = TradeAbi.words(res)
                    if (w.size >= 3) w[1].multiply(w[2]) else BigInteger.ZERO
                }
                else -> BigInteger.ZERO
            }
        }.getOrDefault(BigInteger.ZERO)
    }

    data class SimResult(
        val ok: Boolean,
        val reason: String,
        val netUsd: Double? = null,
        val gasUnits: Long? = null,
        val calldataBytes: Int = 0,
        val raw: String = "",
        val calldata: String = "",
        val expectedNetUsd: Double? = null,
        val quoteMs: Long = 0L,
        val buildMs: Long = 0L,
        val simMs: Long = 0L,
        val finalOutHuman: Double = 0.0
    )

    /** Build the exact FlashExecutor.run calldata for a scanned opportunity (fresh quotes, A1 sizing,
     *  minProfit guard). Shared by the live-scan proof and the fork execution proof. */
    suspend fun buildExecutorCall(
        opportunity: ScanOpportunity,
        chain: ChainSpec,
        rpcUrl: String,
        nativePriceUsd: Double,
        executor: String,
        from: String,
        slippageBps: Int
    ): Result<Pair<FlashAbi.LenderKind, String>> = runCatching {
        val ctx = ExecutionContext(
            walletAddress = from, privateKeyHex = "", executorAddress = executor, chain = chain,
            rpcUrl = rpcUrl, sendRpcUrl = rpcUrl, slippageBps = slippageBps, minNetUsd = 0.0,
            priceInUsd = nativePriceUsd, isAuto = true
        )
        val registry = ChainRegistry.tokensForChain(chain.id)
        val lender = ChainRegistry.lenderById(chain.id, opportunity.lenderId)
            ?: ChainRegistry.lendersForChain(chain.id).firstOrNull { it.verified && it.feeBps != null }
            ?: error("no lender")
        val kind = when {
            lender.name.contains("Balancer", true) -> FlashAbi.LenderKind.BALANCER_V2
            lender.name.contains("Morpho", true) -> FlashAbi.LenderKind.MORPHO_BLUE
            else -> FlashAbi.LenderKind.AAVE_V3
        }
        val feeBps = opportunity.loanFeeBps ?: lender.feeBps ?: 0
        val amountInRaw = opportunity.amountInRaw.toBigInteger()
        val amountInHuman = LoanSizing.rawToHuman(amountInRaw, opportunity.tokenInDecimals)
        val build = buildFreshQuotes(opportunity, ctx, registry)
        val minProfitRaw = ExecutionMath.contractMinProfitRaw(build.finalOutHuman, amountInHuman, feeBps, opportunity.tokenInDecimals)
        val steps = build.legs.map { stepFor(it) }
        val calldata = FlashAbi.executorRun(lender.address, kind, opportunity.tokenInAddress, amountInRaw, steps, minProfitRaw)
        kind to calldata
    }

    /**
     * Runs the same B1 quote -> A1/A2 calldata -> eth_call simulation as execute(), but never signs
     * or sends. Used by the live scan proof to simulate every green deal with an eth_call.
     * [stateOverride] lets the proof place the executor runtime at [executor] with its
     * allowedTargets set (JSON-RPC eth_call state override), so no live deployment is needed.
     */
    suspend fun simulateOnly(
        opportunity: ScanOpportunity,
        chain: ChainSpec,
        rpcUrl: String,
        nativePriceUsd: Double,
        executor: String,
        from: String,
        slippageBps: Int,
        stateOverride: org.json.JSONObject? = null
    ): SimResult {
        val ctx = ExecutionContext(
            walletAddress = from,
            privateKeyHex = "",
            executorAddress = executor,
            chain = chain,
            rpcUrl = rpcUrl,
            sendRpcUrl = rpcUrl,
            slippageBps = slippageBps,
            minNetUsd = 0.0,
            priceInUsd = nativePriceUsd,
            isAuto = true
        )
        val registry = ChainRegistry.tokensForChain(chain.id)
        val lender = ChainRegistry.lenderById(chain.id, opportunity.lenderId)
            ?: ChainRegistry.lendersForChain(chain.id).firstOrNull { it.verified && it.feeBps != null }
            ?: return SimResult(false, "no lender")
        val kind = when {
            lender.name.contains("Balancer", true) -> FlashAbi.LenderKind.BALANCER_V2
            lender.name.contains("Morpho", true) -> FlashAbi.LenderKind.MORPHO_BLUE
            else -> FlashAbi.LenderKind.AAVE_V3
        }
        val feeBps = opportunity.loanFeeBps ?: lender.feeBps ?: 0
        val amountInRaw = opportunity.amountInRaw.toBigInteger()
        val amountInHuman = LoanSizing.rawToHuman(amountInRaw, opportunity.tokenInDecimals)
        val build = try {
            buildFreshQuotes(opportunity, ctx, registry)
        } catch (e: Exception) {
            return SimResult(false, "Re-quote failed: ${e.message?.take(100) ?: "error"}")
        }
        val minProfitRaw = ExecutionMath.contractMinProfitRaw(build.finalOutHuman, amountInHuman, feeBps, opportunity.tokenInDecimals)
        val steps = build.legs.map { stepFor(it) }
        val calldata = FlashAbi.executorRun(lender.address, kind, opportunity.tokenInAddress, amountInRaw, steps, minProfitRaw)
        val tokenPrice = tokenUsd(opportunity.tokenInSymbol, nativePriceUsd)
        val gasUsd = ExecutionMath.gasUsd(320_000L, BigInteger.valueOf(1_000_000_000L), nativePriceUsd)
        val net = ExecutionMath.netUsd(build.finalOutHuman, amountInHuman, tokenPrice, feeBps, gasUsd, build.dustLossUsd)
        val simStart = clock()
        val call = evmRpc.ethCall(rpcUrl, executor, calldata, from = from, gasLimit = 25_000_000L, stateOverride = stateOverride)
        val simMs = clock() - simStart
        return if (call.isSuccess) {
            SimResult(true, "ok", net, 320_000L, (calldata.length - 2) / 2, call.getOrDefault(""), calldata, net, build.quoteMs, build.buildMs, simMs, build.finalOutHuman)
        } else {
            SimResult(false, call.exceptionOrNull()?.message?.take(200) ?: "Simulation reverted", net, 320_000L, (calldata.length - 2) / 2, "", calldata, net, build.quoteMs, build.buildMs, simMs, build.finalOutHuman)
        }
    }

    override suspend fun execute(deal: Deal, opportunity: ScanOpportunity, ctx: ExecutionContext): ExecOutcome {
        val id = deal.id
        suspend fun phase(p: ExecPhase, label: String, txHash: String = "", net: Double? = null) {
            ctx.onPhase(ExecBadge(id, p, label, txHash, if (txHash.isNotBlank()) "${ctx.chain.explorerBaseUrl}/tx/$txHash" else "", net))
        }
        phase(ExecPhase.SIGNING, "Signing…")
        if (ctx.executorAddress.isBlank() || !EvmCrypto.isValidAddress(ctx.executorAddress)) {
            return ExecOutcome(false, true, "no executor", message = "Executor not found on ${ctx.chain.name}")
        }
        val chain = ctx.chain
        val executor = ctx.executorAddress
        val registry = ChainRegistry.tokensForChain(chain.id)
        val lender = ChainRegistry.lenderById(chain.id, opportunity.lenderId)
            ?: ChainRegistry.lendersForChain(chain.id).firstOrNull { it.verified && it.feeBps != null }
            ?: return ExecOutcome(false, true, "no lender", message = "No verified lender")
        val kind = when {
            lender.name.contains("Balancer", true) -> FlashAbi.LenderKind.BALANCER_V2
            lender.name.contains("Morpho", true) -> FlashAbi.LenderKind.MORPHO_BLUE
            else -> FlashAbi.LenderKind.AAVE_V3
        }
        val feeBps = opportunity.loanFeeBps ?: lender.feeBps ?: 0
        val amountInRaw = opportunity.amountInRaw.toBigInteger()
        val amountInHuman = LoanSizing.rawToHuman(amountInRaw, opportunity.tokenInDecimals)
        val minNetUsd = ctx.minNetUsd
        val tExecuteStart = clock()
        var tQuoteBuild = tExecuteStart
        var tSimulated = tExecuteStart
        var tSigned = tExecuteStart
        var tSent = tExecuteStart

        var lastRevert = ""
        // B1: if simulation fails, retry steps 1-4 once with a fresh quote, then give up.
        for (attempt in 0 until 2) {
            // 1. Fresh quotes + 2. A2-sized legs.
            val build: QuoteBuild? = try {
                buildFreshQuotes(opportunity, ctx, registry)
            } catch (e: Exception) {
                lastRevert = "Re-quote failed: ${e.message?.take(80) ?: "stale"}"
                if (attempt == 0) continue else break
            }
            if (build == null || clock() - build.oldestQuoteAtMs > FlashSettings.QUOTE_MAX_AGE_AT_SEND_MS) {
                lastRevert = "Quote older than 3 s"
                if (attempt == 0) continue else break
            }
            tQuoteBuild = clock()
            // 3. Fees + net (gas model for the pre-check; exact gas after estimate).
            val fees: Eip1559Fees = evmRpc.getEip1559Fees(ctx.rpcUrl).getOrElse {
                val gp = evmRpc.getGasPrice(ctx.rpcUrl).getOrElse {
                    return ExecOutcome(false, true, "stale", message = "Fee read failed")
                }
                val tip = gp.divide(BigInteger.TEN).coerceAtLeast(BigInteger.valueOf(100_000_000L))
                Eip1559Fees(gp.multiply(BigInteger.valueOf(2)).coerceAtLeast(tip), tip, gp)
            }
            val effectivePrice = fees.nextBaseFee.add(fees.maxPriorityFeePerGas)
            val modelGasUnits = when (opportunity.routeKind) {
                RouteKind.TRIANGULAR -> 520_000L
                RouteKind.CROSS_VENUE -> 380_000L
                else -> 320_000L
            }
            // A3: gas is always priced with the live native-token USD price (ETH), never tokenIn.
            val nativePriceUsd = ctx.priceInUsd
            // A2: net math uses the loan token's own USD price; gas uses the native-token price.
            val tokenInPriceUsd = tokenUsd(opportunity.tokenInSymbol, nativePriceUsd)
            val preGasUsd = ExecutionMath.gasUsd(modelGasUnits, effectivePrice, nativePriceUsd)
            val preNetUsd = ExecutionMath.netUsd(build.finalOutHuman, amountInHuman, tokenInPriceUsd, feeBps, preGasUsd, build.dustLossUsd)
            if (!preNetUsd.isFinite() || preNetUsd <= minNetUsd) {
                phase(ExecPhase.SKIPPED, "Skipped (below min net)")
                return ExecOutcome(
                    false, true, "below min",
                    message = "Fresh net ${ScanSizesFormat.usd(preNetUsd)} <= min ${ScanSizesFormat.usd(minNetUsd)} (loan ${ScanSizesFormat.usd(amountInHuman * tokenInPriceUsd)})",
                    expectedNetUsd = preNetUsd
                )
            }
            // 5. minProfit = expected token profit minus a safety margin.
            val minProfitRaw = ExecutionMath.contractMinProfitRaw(build.finalOutHuman, amountInHuman, feeBps, opportunity.tokenInDecimals)
            val steps = build.legs.map { stepFor(it) }
            val calldata = FlashAbi.executorRun(lender.address, kind, opportunity.tokenInAddress, amountInRaw, steps, minProfitRaw)

            // 4. Simulate the exact executor tx (same from, same calldata, latest) and estimate gas.
            val callResult = evmRpc.ethCall(ctx.rpcUrl, executor, calldata, from = ctx.walletAddress)
            if (callResult.isFailure) {
                lastRevert = callResult.exceptionOrNull()?.message?.take(160) ?: "Simulation reverted"
                if (attempt == 0) continue else break
            }
            val gasEstimate = evmRpc.estimateGas(ctx.rpcUrl, ctx.walletAddress, executor, calldata).getOrElse { err ->
                lastRevert = err.message?.take(160) ?: "Gas estimation reverted"
                if (attempt == 0) null else null
            }
            if (gasEstimate == null) {
                if (clock() - build.oldestQuoteAtMs > FlashSettings.QUOTE_MAX_AGE_AT_SEND_MS) break
                // estimateGas failed on this attempt: loop retries once with a fresh quote.
                continue
            }
            // 3. Exact gas USD: estimateGas units x effective price x native USD + exact L1 data fee.
            val l1Fee = l1FeeWei(chain, ctx.rpcUrl, executor, calldata)
            val gasUnits = gasEstimate.toLong()
            val gasUsd = ExecutionMath.gasUsd(gasUnits, effectivePrice, nativePriceUsd, l1Fee)
            val freshNetUsd = ExecutionMath.netUsd(build.finalOutHuman, amountInHuman, tokenInPriceUsd, feeBps, gasUsd, build.dustLossUsd)
            if (!freshNetUsd.isFinite() || freshNetUsd <= minNetUsd) {
                phase(ExecPhase.SKIPPED, "Skipped (below min net)")
                return ExecOutcome(
                    false, true, "below min",
                    message = "Fresh net ${ScanSizesFormat.usd(freshNetUsd)} <= min ${ScanSizesFormat.usd(minNetUsd)} after gas ${ScanSizesFormat.usd(gasUsd)}",
                    expectedNetUsd = freshNetUsd
                )
            }
            if (clock() - build.oldestQuoteAtMs > FlashSettings.QUOTE_MAX_AGE_AT_SEND_MS) {
                lastRevert = "Quote older than 3 s at send time"
                if (attempt == 0) continue else break
            }
            tSimulated = clock()
            val gasLimit = gasEstimate.multiply(BigInteger.valueOf(120)).divide(BigInteger.valueOf(100))

            // 6. Nonce, sign with the active wallet key from Keystore, send.
            val nonce = try {
                nonceManager.next(chain.chainId, ctx.rpcUrl, ctx.walletAddress)
            } catch (e: Exception) {
                phase(ExecPhase.SKIPPED, "Skipped (nonce)")
                return ExecOutcome(false, true, "failed", message = "Nonce read failed: ${e.message}", expectedNetUsd = freshNetUsd)
            }
            val (signed, _) = try {
                EvmCrypto.signEip1559Transaction(
                    privateKeyHex = ctx.privateKeyHex,
                    chainId = chain.chainId,
                    nonce = nonce,
                    maxPriorityFeePerGas = fees.maxPriorityFeePerGas,
                    maxFeePerGas = fees.maxFeePerGas,
                    gasLimit = gasLimit,
                    toAddress = executor,
                    valueWei = BigInteger.ZERO,
                    dataHex = calldata
                )
            } catch (e: Exception) {
                phase(ExecPhase.SKIPPED, "Skipped (sign failed)")
                return ExecOutcome(false, true, "failed", message = "Signing failed: ${e.message}", expectedNetUsd = freshNetUsd)
            }
            tSigned = clock()
            val txHash = evmRpc.sendRawTransaction(ctx.sendRpcUrl, signed).getOrElse { err ->
                nonceManager.resync(chain.chainId, ctx.walletAddress)
                phase(ExecPhase.SKIPPED, "Skipped (send failed)")
                return ExecOutcome(false, true, "failed", message = "Send failed: ${err.message}", expectedNetUsd = freshNetUsd)
            }
            tSent = clock()
            phase(ExecPhase.SENT, "Sent", txHash)

            // 7. Track the receipt (A5 continues in the background if this poll times out).
            val l2 = chain.id in setOf("base", "arb", "opt")
            val pollEvery = if (l2) 2_000L else 6_000L
            var receipt: app.flash.crypto.EvmReceipt? = null
            val pollEnd = clock() + 60_000L
            while (clock() < pollEnd) {
                receipt = evmRpc.getTransactionReceipt(ctx.rpcUrl, txHash).getOrNull()
                if (receipt != null) break
                delay(pollEvery)
            }
            val explorer = "${chain.explorerBaseUrl}/tx/$txHash"
            if (receipt == null) {
                return ExecOutcome(true, false, "pending", txHash, explorer, null, 0.0, "Sent, receipt pending: $txHash", expectedNetUsd = freshNetUsd)
            }
            val gasEth = receipt.gasUsed.multiply(receipt.effectiveGasPrice).toBigDecimal()
                .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
            val l1Eth = l1Fee.toBigDecimal().divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
            val gasPaidUsd = gasEth * nativePriceUsd + l1Eth * nativePriceUsd
            if (!receipt.statusOk) {
                val msg = "Reverted on-chain ($txHash)"
                phase(ExecPhase.FAILED, "Reverted · gas ${ScanSizesFormat.usd(gasPaidUsd)}", txHash)
                return ExecOutcome(false, false, "reverted", txHash, explorer, null, gasPaidUsd, msg, expectedNetUsd = freshNetUsd)
            }
            val ownerTopic = "0x" + TradeAbi.wordAddr(ctx.walletAddress).takeLast(40).padStart(64, '0')
            val execTopic = "0x" + TradeAbi.wordAddr(executor).takeLast(40).padStart(64, '0')
            var realizedTokensRaw = BigInteger.ZERO
            for (log in receipt.logs) {
                if (!log.address.equals(opportunity.tokenInAddress, true)) continue
                if (log.topics.size < 3) continue
                if (!log.topics[0].equals(transferTopic, true)) continue
                if (!log.topics[1].equals(execTopic, true)) continue
                if (!log.topics[2].equals(ownerTopic, true)) continue
                val amt = TradeAbi.words(log.data).firstOrNull() ?: continue
                realizedTokensRaw = realizedTokensRaw.add(amt)
            }
            val realizedUsd: Double? = if (realizedTokensRaw.signum() > 0) {
                val tokens = LoanSizing.rawToHuman(realizedTokensRaw, opportunity.tokenInDecimals)
                tokens * tokenInPriceUsd - gasPaidUsd
            } else null
            val label = if (realizedUsd != null) "Landed ${if (realizedUsd >= 0) "+" else ""}${ScanSizesFormat.usd(realizedUsd)} ✓" else "Landed ✓"
            phase(ExecPhase.DONE, label, txHash, realizedUsd)
            val tReceipt = clock()
            val timings = linkedMapOf(
                "quote_build" to (tQuoteBuild - tExecuteStart).coerceAtLeast(0L),
                "simulate" to (tSimulated - tQuoteBuild).coerceAtLeast(0L),
                "sign" to (tSigned - tSimulated).coerceAtLeast(0L),
                "send" to (tSent - tSigned).coerceAtLeast(0L),
                "receipt" to (tReceipt - tSent).coerceAtLeast(0L),
                "quote_to_sent" to (tSent - tExecuteStart).coerceAtLeast(0L)
            )
            return ExecOutcome(true, false, "done", txHash, explorer, realizedUsd, gasPaidUsd, "Confirmed", expectedNetUsd = freshNetUsd, stageTimingsMs = timings)
        }
        // Simulation/re-quote failed on both attempts: give up on this deal for this block.
        val reason = lastRevert.ifBlank { "Simulation reverted" }
        phase(ExecPhase.SKIPPED, "Skipped (${reason.take(48)})")
        return ExecOutcome(false, true, "sim failed", message = reason)
    }
}

private object ScanSizesFormat {
    fun usd(v: Double): String = app.flash.data.ScanSizes.format(kotlin.math.round(v * 100.0) / 100.0)
}
