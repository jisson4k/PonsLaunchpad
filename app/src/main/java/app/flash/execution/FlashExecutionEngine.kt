package app.flash.execution

import app.flash.crypto.AggregatedSwapTx
import app.flash.crypto.ChainRegistry
import app.flash.crypto.DexAggregatorClient
import app.flash.crypto.EvmCrypto
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.FlashAbi
import app.flash.crypto.LoanSizing
import app.flash.crypto.TradeAbi
import app.flash.crypto.UniswapV3
import app.flash.data.ChainSpec
import app.flash.data.FlashStrategy
import app.flash.data.SwapQuoteResult
import app.flash.scanner.Deal
import app.flash.scanner.RouteKind
import app.flash.scanner.ScanOpportunity
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.util.Locale

/**
 * Real execution engine used by Auto Flash and the manual button:
 * re-quote + build fresh calldata -> FlashExecutor.run -> eth_estimateGas -> EIP-1559 sign ->
 * send (Flashbots Protect on Ethereum, chain RPC on L2s) -> poll receipt -> realized net from
 * Transfer logs. Nothing is sent when the re-quote is stale or the simulation reverts.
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
        val amountIn: BigInteger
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
        amountIn: BigInteger
    ): SwapQuoteResult {
        return when (sourceId) {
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
    }

    private suspend fun buildLeg(
        sourceId: String,
        chain: ChainSpec,
        rpcUrl: String,
        executor: String,
        slippageBps: Int,
        tokenIn: String,
        tokenInDec: Int,
        tokenOut: String,
        tokenOutDec: Int,
        amountIn: BigInteger
    ): BuiltLeg {
        val q = freshQuote(sourceId, chain, rpcUrl, tokenIn, tokenInDec, tokenOut, tokenOutDec, amountIn)
        val tx: AggregatedSwapTx = when (sourceId) {
            "paraswap" -> aggregators.buildParaSwapTx(chain, q.rawJson, slippageBps, executor, ignoreChecks = true).getOrThrow()
            "kyber" -> aggregators.buildKyberTx(chain, q.rawJson, executor, executor, slippageBps).getOrThrow()
            "uni" -> {
                val router = swapRouter02(chain.id)
                require(router.isNotBlank()) { "Uniswap SwapRouter02 is not verified on ${chain.name}" }
                val minOut = q.amountOutRaw.multiply(BigInteger.valueOf((10_000 - slippageBps).coerceAtLeast(1).toLong()))
                    .divide(BigInteger.valueOf(10_000L))
                val data = UniswapV3.exactInputSingleData(tokenIn, tokenOut, q.feeTier, executor, amountIn, minOut)
                AggregatedSwapTx("Uniswap v3", router, data, BigInteger.ZERO, router)
            }
            else -> error("No builder for $sourceId")
        }
        return BuiltLeg(q, tx, tokenIn, tokenInDec, tokenOut, tokenOutDec, amountIn)
    }

    private fun stepFor(leg: BuiltLeg): FlashAbi.ExecutorStep = FlashAbi.ExecutorStep(
        target = leg.tx.toRouter,
        approveToken = leg.tokenIn,
        approveSpender = leg.tx.approvalSpender,
        approveAmount = leg.amountIn,
        dataHex = leg.tx.dataHex
    )

    override suspend fun execute(deal: Deal, opportunity: ScanOpportunity, ctx: ExecutionContext): ExecOutcome {
        val id = deal.id
        suspend fun phase(p: ExecPhase, label: String, txHash: String = "", net: Double? = null) {
            ctx.onPhase(ExecBadge(id, p, label, txHash, if (txHash.isNotBlank()) "${ctx.chain.explorerBaseUrl}/tx/$txHash" else "", net))
        }
        val age = clock() - opportunity.quotedAtMs
        if (opportunity.strategy == FlashStrategy.LIQUIDATION) {
            return ExecOutcome(false, true, "off", message = "Liquidations are off")
        }
        phase(ExecPhase.SIGNING, "Signing…")
        if (ctx.executorAddress.isBlank() || !EvmCrypto.isValidAddress(ctx.executorAddress)) {
            return ExecOutcome(false, true, "no executor", message = "Deploy FlashExecutor first")
        }

        // 1. Re-quote and build fresh calldata for every leg.
        val chain = ctx.chain
        val executor = ctx.executorAddress
        val tokenRegistry = ChainRegistry.tokensForChain(chain.id)
        val built: List<BuiltLeg> = try {
            if (opportunity.routeKind == RouteKind.TRIANGULAR) {
                val sourceId = opportunity.buySourceId.ifBlank { sourceIdFor(opportunity.source) }
                val syms = listOf(opportunity.tokenInSymbol) + opportunity.legs.map { it.toSymbol }
                require(syms.size == 4) { "Triangular route needs 3 legs" }
                val specs = syms.map { s -> tokenRegistry.firstOrNull { it.symbol == s } ?: error("Unknown token $s") }
                var amount = opportunity.amountInRaw.toBigInteger()
                val legs = mutableListOf<BuiltLeg>()
                for (i in 0 until 3) {
                    val leg = buildLeg(sourceId, chain, ctx.rpcUrl, executor, ctx.slippageBps,
                        specs[i].address, specs[i].decimals, specs[i + 1].address, specs[i + 1].decimals, amount)
                    legs += leg
                    amount = leg.quote.amountOutRaw
                }
                legs
            } else {
                val buySrc = opportunity.buySourceId.ifBlank { sourceIdFor(opportunity.source.substringBefore(" + ")) }
                val sellSrc = opportunity.sellSourceId.ifBlank { buySrc }
                val amount = opportunity.amountInRaw.toBigInteger()
                val buy = buildLeg(buySrc, chain, ctx.rpcUrl, executor, ctx.slippageBps,
                    opportunity.tokenInAddress, opportunity.tokenInDecimals,
                    opportunity.tokenOutAddress, opportunity.tokenOutDecimals, amount)
                val sellAmt = buy.quote.amountOutRaw
                val sell = buildLeg(sellSrc, chain, ctx.rpcUrl, executor, ctx.slippageBps,
                    opportunity.tokenOutAddress, opportunity.tokenOutDecimals,
                    opportunity.tokenInAddress, opportunity.tokenInDecimals, sellAmt)
                listOf(buy, sell)
            }
        } catch (e: Exception) {
            phase(ExecPhase.SKIPPED, "Skipped (stale)")
            return ExecOutcome(false, true, "stale", message = "Re-quote failed: ${e.message ?: "stale"}")
        }

        // 2. Fresh net check.
        val amountInHuman = LoanSizing.rawToHuman(opportunity.amountInRaw.toBigInteger(), opportunity.tokenInDecimals)
        val finalOutHuman = built.last().quote.amountOutHuman
        val grossUsd = (finalOutHuman - amountInHuman) * ctx.priceInUsd
        val feeBps = opportunity.loanFeeBps ?: 0
        val loanFeeUsd = amountInHuman * ctx.priceInUsd * (feeBps / 10_000.0)
        val gasUnitsModel = when (opportunity.routeKind) {
            RouteKind.TRIANGULAR -> 520_000L
            RouteKind.CROSS_VENUE -> 380_000L
            else -> 320_000L
        }

        val fees = evmRpc.getEip1559Fees(ctx.rpcUrl).getOrElse {
            val gp = evmRpc.getGasPrice(ctx.rpcUrl).getOrElse { return ExecOutcome(false, true, "stale", message = "Fee read failed") }
            val tip = gp.divide(BigInteger.TEN).coerceAtLeast(BigInteger.valueOf(100_000_000L))
            app.flash.crypto.Eip1559Fees(gp.multiply(BigInteger.valueOf(2)).coerceAtLeast(tip), tip, gp)
        }
        val effectivePrice = fees.nextBaseFee.add(fees.maxPriorityFeePerGas)
        val nativePrice = if (opportunity.tokenInSymbol.equals(chain.nativeSymbol, true) || opportunity.tokenInSymbol.startsWith("W")) {
            ctx.priceInUsd
        } else ctx.priceInUsd * 0.05
        val gasUsdModel = effectivePrice.toBigDecimal().multiply(BigDecimal.valueOf(gasUnitsModel))
            .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble() * nativePrice
        val freshNetUsd = grossUsd - loanFeeUsd - gasUsdModel
        if (!freshNetUsd.isFinite() || freshNetUsd < ctx.minNetUsd) {
            phase(ExecPhase.SKIPPED, "Skipped (stale)")
            return ExecOutcome(false, true, "stale", message = "Fresh net ${ScanSizesFormat.usd(freshNetUsd)} < min ${ScanSizesFormat.usd(ctx.minNetUsd)} (quote age ${age} ms)")
        }

        // 3. Build FlashExecutor call and estimate gas.
        val lender = ChainRegistry.lenderById(chain.id, opportunity.lenderId)
            ?: ChainRegistry.lendersForChain(chain.id).firstOrNull { it.verified && it.feeBps != null }
            ?: return ExecOutcome(false, true, "no lender", message = "No verified lender")
        val kind = when {
            lender.isAaveFork -> FlashAbi.LenderKind.AAVE_V3
            lender.name.contains("Balancer", true) -> FlashAbi.LenderKind.BALANCER_V2
            lender.name.contains("Morpho", true) -> FlashAbi.LenderKind.MORPHO_BLUE
            else -> FlashAbi.LenderKind.AAVE_V3
        }
        val steps = built.map { stepFor(it) }
        val minProfitRaw = BigDecimal.valueOf(ctx.minNetUsd)
            .divide(BigDecimal.valueOf(ctx.priceInUsd).max(BigDecimal.valueOf(1e-9)), MathContext.DECIMAL64)
            .multiply(BigDecimal.TEN.pow(opportunity.tokenInDecimals))
            .toBigInteger().max(BigInteger.ZERO)
        val calldata = FlashAbi.executorRun(lender.address, kind, opportunity.tokenInAddress, opportunity.amountInRaw.toBigInteger(), steps, minProfitRaw)

        val gasEstimate = evmRpc.estimateGas(ctx.rpcUrl, ctx.walletAddress, executor, calldata).getOrElse { err ->
            val msg = err.message ?: "estimation reverted"
            phase(ExecPhase.SKIPPED, "Skipped (sim failed)")
            return ExecOutcome(false, true, "sim failed", message = msg)
        }
        val gasLimit = gasEstimate.multiply(BigInteger.valueOf(120)).divide(BigInteger.valueOf(100))

        // 4. Nonce, sign with the active wallet key from Keystore.
        val nonce = try {
            nonceManager.next(chain.chainId, ctx.rpcUrl, ctx.walletAddress)
        } catch (e: Exception) {
            phase(ExecPhase.SKIPPED, "Skipped (failed)")
            return ExecOutcome(false, true, "failed", message = "Nonce read failed: ${e.message}")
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
            phase(ExecPhase.SKIPPED, "Skipped (failed)")
            return ExecOutcome(false, true, "failed", message = "Signing failed: ${e.message}")
        }

        // 5. Send: Flashbots Protect on Ethereum mainnet, chain RPC on L2s.
        val txHash = evmRpc.sendRawTransaction(ctx.sendRpcUrl, signed).getOrElse { err ->
            nonceManager.resync(chain.chainId, ctx.walletAddress)
            phase(ExecPhase.SKIPPED, "Skipped (failed)")
            return ExecOutcome(false, true, "failed", message = "Send failed: ${err.message}")
        }
        phase(ExecPhase.SENT, "Sent", txHash)

        // 6. Poll receipt and compute realized net from Transfer logs.
        val l2 = chain.id in setOf("base", "arb", "opt")
        var receipt: app.flash.crypto.EvmReceipt? = null
        for (attempt in 0 until 45) {
            receipt = evmRpc.getTransactionReceipt(ctx.rpcUrl, txHash).getOrNull()
            if (receipt != null) break
            delay(if (l2) 1_000L else 1_500L)
        }
        val explorer = "${chain.explorerBaseUrl}/tx/$txHash"
        if (receipt == null) {
            return ExecOutcome(true, false, "pending", txHash, explorer, null, 0.0, "Sent, receipt pending: $txHash")
        }
        val gasEth = receipt.gasUsed.multiply(receipt.effectiveGasPrice).toBigDecimal()
            .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
        val gasPaidUsd = gasEth * nativePrice
        if (!receipt.statusOk) {
            phase(ExecPhase.FAILED, "Skipped (failed)", txHash)
            return ExecOutcome(false, false, "reverted", txHash, explorer, null, gasPaidUsd, "Transaction reverted: $txHash")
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
            tokens * ctx.priceInUsd - gasPaidUsd
        } else null
        val label = if (realizedUsd != null) "${if (realizedUsd >= 0) "+" else ""}${ScanSizesFormat.usd(realizedUsd)} ✓" else "Sent ✓"
        phase(ExecPhase.DONE, label, txHash, realizedUsd)
        return ExecOutcome(true, false, "done", txHash, explorer, realizedUsd, gasPaidUsd, "Confirmed")
    }
}

private object ScanSizesFormat {
    fun usd(v: Double): String = app.flash.data.ScanSizes.format(kotlin.math.round(v * 100.0) / 100.0)
}
