package app.flash.scanner

import app.flash.crypto.ChainRegistry
import app.flash.crypto.DexAggregatorClient
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.SolanaRpcClient
import app.flash.data.ChainFamily
import app.flash.data.ChainSpec
import app.flash.data.PriceService
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext

/**
 * Test-only port of the round-4 baseline scanner:
 * one whole wrapped token (1 WETH on EVM, 1 SOL on Solana) through the SAME source round trip
 * (ParaSwap buy + ParaSwap sell, Jupiter buy + Jupiter sell), one size, settings min net.
 * Used by LiveScanProofTest to compare greens found, seconds per cycle and re-quote accuracy.
 */
class BaselineScanner(
    private val aggregators: DexAggregatorClient,
    private val evmRpc: EvmRpcClient,
    private val solRpc: SolanaRpcClient,
    private val prices: PriceService,
    private val rpcUrlFor: (ChainSpec) -> String = { it.defaultRpcUrl }
) {
    data class BaselineOpp(
        val chainId: String,
        val pair: String,
        val route: String,
        val source: String,
        val amountInHuman: Double,
        val grossUsd: Double,
        val loanFeeUsd: Double,
        val gasUsd: Double,
        val netUsd: Double,
        val quoteMs: Long
    ) {
        val isGreen: Boolean get() = netUsd >= 1.0
    }

    data class BaselineCycle(val startedAtMs: Long, val finishedAtMs: Long, val opps: List<BaselineOpp>, val errors: List<String>) {
        val durationMs: Long get() = (finishedAtMs - startedAtMs).coerceAtLeast(1L)
    }

    private val paraChains = setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L)

    suspend fun runCycle(spot: Map<String, Double>): BaselineCycle {
        val start = System.currentTimeMillis()
        val out = mutableListOf<BaselineOpp>()
        val errors = mutableListOf<String>()
        for (ch in ChainRegistry.CHAINS) {
            try {
                when (ch.family) {
                    ChainFamily.EVM -> {
                        if (ch.chainId !in paraChains) continue
                        val tokens = ChainRegistry.tokensForChain(ch.id)
                        val wrapped = tokens.firstOrNull { !it.isStable } ?: continue
                        val stable = tokens.firstOrNull { it.isStable } ?: continue
                        val price = prices.priceForSymbol(ch.id, wrapped.symbol, spot) ?: continue
                        // Round-4 baseline: 1 whole wrapped token.
                        val amountRaw = BigDecimal.ONE.multiply(BigDecimal.TEN.pow(wrapped.decimals)).toBigInteger()
                        val t0 = System.currentTimeMillis()
                        val buy = aggregators.fetchParaSwapQuote(ch, wrapped.address, wrapped.decimals, stable.address, stable.decimals, amountRaw).getOrThrow()
                        val sell = aggregators.fetchParaSwapQuote(ch, stable.address, stable.decimals, wrapped.address, wrapped.decimals, buy.amountOutRaw).getOrThrow()
                        val quoteMs = System.currentTimeMillis() - t0
                        val outHuman = sell.amountOutHuman
                        val gross = (outHuman - 1.0) * price
                        val feeBps = ChainRegistry.lendersForChain(ch.id).filter { it.verified && it.feeBps != null }.minByOrNull { it.feeBps ?: Int.MAX_VALUE }?.feeBps ?: 0
                        val loanFee = 1.0 * price * (feeBps / 10_000.0)
                        val gasWei = evmRpc.getGasPrice(rpcUrlFor(ch)).getOrDefault(BigInteger.ZERO)
                        val gasUsd = gasWei.toBigDecimal().multiply(BigDecimal.valueOf(350_000L))
                            .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble() * (spot[ch.id] ?: 0.0)
                        out += BaselineOpp(ch.id, "${wrapped.symbol}/${stable.symbol}", "ParaSwap round trip", "ParaSwap", 1.0, gross, loanFee, gasUsd, gross - loanFee - gasUsd, quoteMs)
                    }
                    ChainFamily.SOLANA -> {
                        val solPrice = spot["sol"] ?: continue
                        val solMint = "So11111111111111111111111111111111111111112"
                        val usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
                        val amountRaw = BigInteger.TEN.pow(9) // 1 SOL
                        val t0 = System.currentTimeMillis()
                        val buy = aggregators.fetchJupiterQuote(solMint, usdcMint, amountRaw, 6).getOrThrow()
                        val sell = aggregators.fetchJupiterQuote(usdcMint, solMint, buy.amountOutRaw, 9).getOrThrow()
                        val quoteMs = System.currentTimeMillis() - t0
                        val gross = (sell.amountOutHuman - 1.0) * solPrice
                        val feeLamports = 5_000L * 2 + runCatching {
                            val m = solRpc.getMedianPrioritizationFee(rpcUrlFor(ch)).getOrThrow()
                            if (m > 0) (m * 400_000L) / 1_000_000L else 0L
                        }.getOrDefault(0L)
                        val gasUsd = feeLamports.toDouble() / 1e9 * solPrice
                        out += BaselineOpp("sol", "SOL/USDC", "Jupiter round trip", "Jupiter", 1.0, gross, 0.0, gasUsd, gross - gasUsd, quoteMs)
                    }
                    ChainFamily.SUI -> Unit
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                errors += "${ch.name}: ${e.message ?: e::class.simpleName}"
            }
        }
        return BaselineCycle(start, System.currentTimeMillis(), out, errors)
    }

    /** Immediate re-quote of the same round trip for one baseline opportunity. Returns the new net USD or null. */
    suspend fun requote(opp: BaselineOpp, spot: Map<String, Double>): Double? {
        val ch = ChainRegistry.chainById(opp.chainId)
        return runCatching {
            if (ch.family == ChainFamily.SOLANA) {
                val solPrice = spot["sol"] ?: return null
                val solMint = "So11111111111111111111111111111111111111112"
                val usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
                val buy = aggregators.fetchJupiterQuote(solMint, usdcMint, BigInteger.TEN.pow(9), 6).getOrThrow()
                val sell = aggregators.fetchJupiterQuote(usdcMint, solMint, buy.amountOutRaw, 9).getOrThrow()
                val gross = (sell.amountOutHuman - 1.0) * solPrice
                gross - opp.gasUsd
            } else {
                val tokens = ChainRegistry.tokensForChain(ch.id)
                val wrapped = tokens.firstOrNull { !it.isStable } ?: return null
                val stable = tokens.firstOrNull { it.isStable } ?: return null
                val price = prices.priceForSymbol(ch.id, wrapped.symbol, spot) ?: return null
                val raw = BigDecimal.ONE.multiply(BigDecimal.TEN.pow(wrapped.decimals)).toBigInteger()
                val buy = aggregators.fetchParaSwapQuote(ch, wrapped.address, wrapped.decimals, stable.address, stable.decimals, raw).getOrThrow()
                val sell = aggregators.fetchParaSwapQuote(ch, stable.address, stable.decimals, wrapped.address, wrapped.decimals, buy.amountOutRaw).getOrThrow()
                val gross = (sell.amountOutHuman - 1.0) * price
                gross - opp.loanFeeUsd - opp.gasUsd
            }
        }.getOrNull()
    }
}
