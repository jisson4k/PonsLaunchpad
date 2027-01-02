package app.flash.crypto

import app.flash.data.FlashStrategy
import java.math.BigInteger

/**
 * Flash-loan profit strategies only. Collateral Swap, Debt Swap, Refinance, Leverage Up/Down,
 * Round 11: same-provider/same-router round trips are rejected (owner rule: never build
 * same-pool round trips, both legs would pay the same pool fees).
 */
sealed class StrategyBuildResult {
    data class Ready(
        val steps: List<FlashAbi.ExecutorStep>,
        val routeLabel: String,
        val stepDescriptions: List<String>
    ) : StrategyBuildResult()

    data class Unavailable(val reason: String) : StrategyBuildResult()
}

object FlashStrategyBuilder {
    fun buildArbitrage(
        legA: AggregatedSwapTx,
        legB: AggregatedSwapTx,
        tokenIn: String,
        tokenOut: String,
        amountIn: BigInteger,
        amountOutMid: BigInteger,
        labelIn: String,
        labelOut: String
    ): StrategyBuildResult {
        // Round 11: two legs on the same provider/router are a same-pool round trip. Reject it;
        // the scanner uses a different venue or a different fee tier instead.
        if (legA.provider.equals(legB.provider, ignoreCase = true) && legA.toRouter.equals(legB.toRouter, ignoreCase = true)) {
            return StrategyBuildResult.Unavailable("Same-pool round trip rejected (${legA.provider})")
        }
        val steps = listOf(
            FlashAbi.ExecutorStep(legA.toRouter, tokenIn, legA.approvalSpender, amountIn, legA.dataHex),
            FlashAbi.ExecutorStep(legB.toRouter, tokenOut, legB.approvalSpender, amountOutMid, legB.dataHex)
        )
        val routeLabel = "${legA.provider} → ${legB.provider}"
        return StrategyBuildResult.Ready(
            steps = steps,
            routeLabel = routeLabel,
            stepDescriptions = listOf(
                "Swap $labelIn → $labelOut via ${legA.provider}",
                "Swap $labelOut → $labelIn via ${legB.provider}"
            )
        )
    }

    fun buildTriangularArbitrage(
        legAB: AggregatedSwapTx,
        legBC: AggregatedSwapTx,
        legCA: AggregatedSwapTx,
        tokenA: String,
        tokenB: String,
        tokenC: String,
        amountA: BigInteger,
        amountB: BigInteger,
        amountC: BigInteger,
        labelA: String,
        labelB: String,
        labelC: String
    ): StrategyBuildResult {
        val steps = listOf(
            FlashAbi.ExecutorStep(legAB.toRouter, tokenA, legAB.approvalSpender, amountA, legAB.dataHex),
            FlashAbi.ExecutorStep(legBC.toRouter, tokenB, legBC.approvalSpender, amountB, legBC.dataHex),
            FlashAbi.ExecutorStep(legCA.toRouter, tokenC, legCA.approvalSpender, amountC, legCA.dataHex)
        )
        return StrategyBuildResult.Ready(
            steps = steps,
            routeLabel = "$labelA→$labelB→$labelC→$labelA",
            stepDescriptions = listOf(
                "Leg 1: $labelA → $labelB via ${legAB.provider}",
                "Leg 2: $labelB → $labelC via ${legBC.provider}",
                "Leg 3: $labelC → $labelA via ${legCA.provider}"
            )
        )
    }

    /** Returns an honest disabled label if a strategy is not enable-able on a chain. */
    fun chainSupportNote(@Suppress("UNUSED_PARAMETER") strategy: FlashStrategy, chainId: String): String? = when (chainId) {
        "rh" -> "Robinhood Chain has no verified DEX quote source."
        else -> null
    }
}
