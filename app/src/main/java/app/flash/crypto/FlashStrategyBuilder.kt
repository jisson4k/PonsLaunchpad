package app.flash.crypto

import app.flash.data.FlashStrategy
import java.math.BigInteger

/**
 * Flash-loan profit strategies only. Collateral Swap, Debt Swap, Refinance, Leverage Up/Down,
 * Close Position and Custom Steps are cut in 1.2.0. Same-aggregator round trips are allowed.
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
        val steps = listOf(
            FlashAbi.ExecutorStep(legA.toRouter, tokenIn, legA.approvalSpender, amountIn, legA.dataHex),
            FlashAbi.ExecutorStep(legB.toRouter, tokenOut, legB.approvalSpender, amountOutMid, legB.dataHex)
        )
        val routeLabel = if (legA.provider.equals(legB.provider, ignoreCase = true)) {
            "${legA.provider} round trip"
        } else "${legA.provider} → ${legB.provider}"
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
    fun chainSupportNote(strategy: FlashStrategy, chainId: String): String? = when {
        strategy == FlashStrategy.LIQUIDATION ->
            "Liquidations are off this release: collateral/debt asset resolution is not live-verified."
        chainId == "rh" -> "Robinhood Chain has no verified DEX quote source."
        else -> null
    }
}
