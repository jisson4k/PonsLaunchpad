package com.nabil.ponslauncher.crypto

import com.nabil.ponslauncher.data.CustomFlashStep
import com.nabil.ponslauncher.data.CustomStepKind
import com.nabil.ponslauncher.data.FlashStrategy
import java.math.BigInteger

/**
 * Result of building FlashExecutor steps for a specific strategy.
 * Unavailable strategies carry an exact human-readable reason and never fall back to arbitrage steps.
 */
sealed class StrategyBuildResult {
    data class Ready(
        val steps: List<FlashAbi.ExecutorStep>,
        val routeLabel: String,
        val stepDescriptions: List<String>
    ) : StrategyBuildResult()

    data class Unavailable(val reason: String) : StrategyBuildResult()
}

/**
 * Pure-Kotlin distinct step builders for all 9 FlashStrategy modes.
 * Every encoder uses exact Keccak-256 ABI selectors and real swap/lending calldata.
 */
object FlashStrategyBuilder {

    /**
     * 1. Arbitrage: two distinct venues (leg A router != leg B router).
     */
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
        if (legA.provider.equals(legB.provider, ignoreCase = true)) {
            return StrategyBuildResult.Unavailable(
                "Arbitrage requires two distinct venues (got ${legA.provider} for both legs)."
            )
        }
        val steps = listOf(
            FlashAbi.ExecutorStep(legA.toRouter, tokenIn, legA.approvalSpender, amountIn, legA.dataHex),
            FlashAbi.ExecutorStep(legB.toRouter, tokenOut, legB.approvalSpender, amountOutMid, legB.dataHex)
        )
        return StrategyBuildResult.Ready(
            steps = steps,
            routeLabel = "${legA.provider} → ${legB.provider}",
            stepDescriptions = listOf(
                "Swap $labelIn → $labelOut via ${legA.provider}",
                "Swap $labelOut → $labelIn via ${legB.provider}"
            )
        )
    }

    /**
     * 2. Triangular Arbitrage: 3 real legs A → B → C → A.
     */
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

    /**
     * 3. Liquidation: Aave V3 / Spark liquidationCall + swap seized collateral back to debt asset.
     */
    fun buildAaveLiquidation(
        poolAddress: String,
        collateralAsset: String,
        debtAsset: String,
        borrower: String,
        debtToCover: BigInteger,
        swapCollateralToDebt: AggregatedSwapTx,
        seizedCollateralEstimate: BigInteger,
        collateralLabel: String,
        debtLabel: String
    ): StrategyBuildResult {
        if (!EvmCrypto.isValidAddress(borrower) || !EvmCrypto.isValidAddress(poolAddress)) {
            return StrategyBuildResult.Unavailable("Valid borrower and Aave/Spark pool address required.")
        }
        val liqData = FlashAbi.aaveLiquidationCall(collateralAsset, debtAsset, borrower, debtToCover, receiveAToken = false)
        val steps = listOf(
            FlashAbi.ExecutorStep(
                target = poolAddress,
                approveToken = debtAsset,
                approveSpender = poolAddress,
                approveAmount = debtToCover,
                dataHex = liqData
            ),
            FlashAbi.ExecutorStep(
                target = swapCollateralToDebt.toRouter,
                approveToken = collateralAsset,
                approveSpender = swapCollateralToDebt.approvalSpender,
                approveAmount = seizedCollateralEstimate,
                dataHex = swapCollateralToDebt.dataHex
            )
        )
        return StrategyBuildResult.Ready(
            steps = steps,
            routeLabel = "Liquidate ${borrower.take(8)}… → ${swapCollateralToDebt.provider}",
            stepDescriptions = listOf(
                "Aave liquidationCall on ${borrower.take(10)}… ($debtLabel)",
                "Swap seized $collateralLabel → $debtLabel via ${swapCollateralToDebt.provider}"
            )
        )
    }

    /**
     * 4. Collateral Swap (Aave V3 / Spark):
     * Requires owner to have approved aToken transferFrom to FlashExecutor in Positions first.
     */
    fun buildCollateralSwapForExecutor(
        poolAddress: String,
        aTokenAddress: String,
        executorAddress: String,
        oldCollateral: String,
        newCollateral: String,
        amount: BigInteger,
        swapOldToNew: AggregatedSwapTx,
        newCollateralOut: BigInteger,
        owner: String,
        oldLabel: String,
        newLabel: String
    ): StrategyBuildResult {
        if (!EvmCrypto.isValidAddress(aTokenAddress) || !EvmCrypto.isValidAddress(executorAddress)) {
            return StrategyBuildResult.Unavailable("Missing aToken or executor address.")
        }
        val steps = listOf(
            // 1. Supply flash-borrowed newCollateral on behalf of owner
            FlashAbi.ExecutorStep(
                target = poolAddress,
                approveToken = newCollateral,
                approveSpender = poolAddress,
                approveAmount = newCollateralOut,
                dataHex = FlashAbi.aaveSupply(newCollateral, newCollateralOut, owner)
            ),
            // 2. Pull owner's aToken (requires prior approve in Positions)
            FlashAbi.ExecutorStep(
                target = aTokenAddress,
                dataHex = TradeAbi.erc20TransferFrom(owner, executorAddress, amount)
            ),
            // 3. Withdraw oldCollateral to FlashExecutor
            FlashAbi.ExecutorStep(
                target = poolAddress,
                dataHex = FlashAbi.aaveWithdraw(oldCollateral, amount, executorAddress)
            ),
            // 4. Swap oldCollateral → newCollateral to repay flash loan
            FlashAbi.ExecutorStep(
                target = swapOldToNew.toRouter,
                approveToken = oldCollateral,
                approveSpender = swapOldToNew.approvalSpender,
                approveAmount = amount,
                dataHex = swapOldToNew.dataHex
            )
        )
        return StrategyBuildResult.Ready(
            steps = steps,
            routeLabel = "Collateral $oldLabel → $newLabel",
            stepDescriptions = listOf(
                "Supply $newLabel on behalf of owner",
                "Pull owner a$oldLabel (requires aToken approve)",
                "Withdraw $oldLabel from pool",
                "Swap $oldLabel → $newLabel via ${swapOldToNew.provider}"
            )
        )
    }

    /**
     * 5. Debt Swap (Aave V3 / Spark):
     * Requires owner to have called variableDebtToken.approveDelegation(executor, amount) in Positions first.
     */
    fun buildDebtSwap(
        poolAddress: String,
        oldDebt: String,
        newDebt: String,
        oldDebtAmount: BigInteger,
        newDebtBorrowAmount: BigInteger,
        swapNewToOld: AggregatedSwapTx,
        owner: String,
        oldLabel: String,
        newLabel: String
    ): StrategyBuildResult {
        val steps = listOf(
            // 1. Swap flash-borrowed newDebt → oldDebt
            FlashAbi.ExecutorStep(
                target = swapNewToOld.toRouter,
                approveToken = newDebt,
                approveSpender = swapNewToOld.approvalSpender,
                approveAmount = newDebtBorrowAmount,
                dataHex = swapNewToOld.dataHex
            ),
            // 2. Repay owner's oldDebt
            FlashAbi.ExecutorStep(
                target = poolAddress,
                approveToken = oldDebt,
                approveSpender = poolAddress,
                approveAmount = oldDebtAmount,
                dataHex = FlashAbi.aaveRepay(oldDebt, oldDebtAmount, 2, owner)
            ),
            // 3. Borrow newDebt on behalf of owner to repay flash loan (requires approveDelegation)
            FlashAbi.ExecutorStep(
                target = poolAddress,
                dataHex = FlashAbi.aaveBorrow(newDebt, newDebtBorrowAmount, 2, 0, owner)
            )
        )
        return StrategyBuildResult.Ready(
            steps = steps,
            routeLabel = "Debt $oldLabel → $newLabel",
            stepDescriptions = listOf(
                "Swap flash-borrowed $newLabel → $oldLabel via ${swapNewToOld.provider}",
                "Repay owner's $oldLabel debt",
                "Borrow $newLabel on behalf of owner (requires credit delegation)"
            )
        )
    }

    /**
     * 6. Refinance (Aave V3 → Spark on Ethereum or compatible Aave-fork pair).
     */
    fun buildRefinanceAavePair(
        sourcePool: String,
        destPool: String,
        sourceAToken: String,
        executorAddress: String,
        collateralAsset: String,
        debtAsset: String,
        collateralAmount: BigInteger,
        debtAmount: BigInteger,
        owner: String,
        sourceName: String,
        destName: String
    ): StrategyBuildResult {
        if (sourcePool.equals(destPool, ignoreCase = true)) {
            return StrategyBuildResult.Unavailable("Source and destination pools must differ for Refinance.")
        }
        val steps = listOf(
            FlashAbi.ExecutorStep(
                target = sourcePool,
                approveToken = debtAsset,
                approveSpender = sourcePool,
                approveAmount = debtAmount,
                dataHex = FlashAbi.aaveRepay(debtAsset, debtAmount, 2, owner)
            ),
            FlashAbi.ExecutorStep(
                target = sourceAToken,
                dataHex = TradeAbi.erc20TransferFrom(owner, executorAddress, collateralAmount)
            ),
            FlashAbi.ExecutorStep(
                target = sourcePool,
                dataHex = FlashAbi.aaveWithdraw(collateralAsset, collateralAmount, executorAddress)
            ),
            FlashAbi.ExecutorStep(
                target = destPool,
                approveToken = collateralAsset,
                approveSpender = destPool,
                approveAmount = collateralAmount,
                dataHex = FlashAbi.aaveSupply(collateralAsset, collateralAmount, owner)
            ),
            FlashAbi.ExecutorStep(
                target = destPool,
                dataHex = FlashAbi.aaveBorrow(debtAsset, debtAmount, 2, 0, owner)
            )
        )
        return StrategyBuildResult.Ready(
            steps = steps,
            routeLabel = "Refinance $sourceName → $destName",
            stepDescriptions = listOf(
                "Repay debt on $sourceName",
                "Pull owner aToken from $sourceName",
                "Withdraw collateral from $sourceName",
                "Supply collateral to $destName",
                "Borrow debt on $destName to repay flash loan"
            )
        )
    }

    /**
     * 7. Leverage Up (flash-borrow debt → swap to collateral → supply → borrow debt to repay).
     */
    fun buildLeverageUp(
        poolAddress: String,
        collateralAsset: String,
        debtAsset: String,
        borrowAmount: BigInteger,
        swapDebtToCollateral: AggregatedSwapTx,
        collateralOut: BigInteger,
        owner: String,
        collateralLabel: String,
        debtLabel: String
    ): StrategyBuildResult {
        val steps = listOf(
            FlashAbi.ExecutorStep(
                target = swapDebtToCollateral.toRouter,
                approveToken = debtAsset,
                approveSpender = swapDebtToCollateral.approvalSpender,
                approveAmount = borrowAmount,
                dataHex = swapDebtToCollateral.dataHex
            ),
            FlashAbi.ExecutorStep(
                target = poolAddress,
                approveToken = collateralAsset,
                approveSpender = poolAddress,
                approveAmount = collateralOut,
                dataHex = FlashAbi.aaveSupply(collateralAsset, collateralOut, owner)
            ),
            FlashAbi.ExecutorStep(
                target = poolAddress,
                dataHex = FlashAbi.aaveBorrow(debtAsset, borrowAmount, 2, 0, owner)
            )
        )
        return StrategyBuildResult.Ready(
            steps = steps,
            routeLabel = "Leverage Up $collateralLabel/$debtLabel",
            stepDescriptions = listOf(
                "Swap flash-borrowed $debtLabel → $collateralLabel via ${swapDebtToCollateral.provider}",
                "Supply $collateralLabel on behalf of owner",
                "Borrow $debtLabel on behalf of owner to repay loan"
            )
        )
    }

    /**
     * 8. Close Position (flash-borrow debt → repay → pull aToken → withdraw collateral → swap to debt).
     */
    fun buildClosePosition(
        poolAddress: String,
        aTokenAddress: String,
        executorAddress: String,
        collateralAsset: String,
        debtAsset: String,
        debtAmount: BigInteger,
        collateralAmount: BigInteger,
        swapCollateralToDebt: AggregatedSwapTx,
        owner: String,
        collateralLabel: String,
        debtLabel: String
    ): StrategyBuildResult {
        if (!EvmCrypto.isValidAddress(aTokenAddress)) {
            return StrategyBuildResult.Unavailable("Could not resolve aToken address for $collateralLabel.")
        }
        val steps = listOf(
            FlashAbi.ExecutorStep(
                target = poolAddress,
                approveToken = debtAsset,
                approveSpender = poolAddress,
                approveAmount = debtAmount,
                dataHex = FlashAbi.aaveRepay(debtAsset, debtAmount, 2, owner)
            ),
            FlashAbi.ExecutorStep(
                target = aTokenAddress,
                dataHex = TradeAbi.erc20TransferFrom(owner, executorAddress, collateralAmount)
            ),
            FlashAbi.ExecutorStep(
                target = poolAddress,
                dataHex = FlashAbi.aaveWithdraw(collateralAsset, collateralAmount, executorAddress)
            ),
            FlashAbi.ExecutorStep(
                target = swapCollateralToDebt.toRouter,
                approveToken = collateralAsset,
                approveSpender = swapCollateralToDebt.approvalSpender,
                approveAmount = collateralAmount,
                dataHex = swapCollateralToDebt.dataHex
            )
        )
        return StrategyBuildResult.Ready(
            steps = steps,
            routeLabel = "Close $collateralLabel/$debtLabel",
            stepDescriptions = listOf(
                "Repay owner's $debtLabel debt",
                "Pull owner's a$collateralLabel (requires aToken approve)",
                "Withdraw $collateralLabel to executor",
                "Swap $collateralLabel → $debtLabel via ${swapCollateralToDebt.provider}"
            )
        )
    }

    /**
     * 9. Custom Steps: encodes each user-configured step using the exact same verified builders.
     */
    fun buildCustomStep(
        step: CustomFlashStep,
        poolAddress: String,
        executorAddress: String,
        tokenInAddr: String,
        tokenOutAddr: String,
        amountRaw: BigInteger,
        owner: String,
        swapTx: AggregatedSwapTx? = null
    ): Result<FlashAbi.ExecutorStep> = runCatching {
        when (step.kind) {
            CustomStepKind.SWAP -> {
                val tx = swapTx ?: error("Swap step requires a live aggregator quote.")
                FlashAbi.ExecutorStep(tx.toRouter, tokenInAddr, tx.approvalSpender, amountRaw, tx.dataHex)
            }
            CustomStepKind.SUPPLY -> FlashAbi.ExecutorStep(
                poolAddress, tokenInAddr, poolAddress, amountRaw,
                FlashAbi.aaveSupply(tokenInAddr, amountRaw, owner)
            )
            CustomStepKind.BORROW -> FlashAbi.ExecutorStep(
                poolAddress, dataHex = FlashAbi.aaveBorrow(tokenInAddr, amountRaw, 2, 0, owner)
            )
            CustomStepKind.REPAY -> FlashAbi.ExecutorStep(
                poolAddress, tokenInAddr, poolAddress, amountRaw,
                FlashAbi.aaveRepay(tokenInAddr, amountRaw, 2, owner)
            )
            CustomStepKind.WITHDRAW -> FlashAbi.ExecutorStep(
                poolAddress, dataHex = FlashAbi.aaveWithdraw(tokenInAddr, amountRaw, executorAddress)
            )
            CustomStepKind.LIQUIDATE -> {
                require(EvmCrypto.isValidAddress(step.protocol)) { "Enter borrower 0x address in protocol field for Liquidate." }
                FlashAbi.ExecutorStep(
                    poolAddress, tokenInAddr, poolAddress, amountRaw,
                    FlashAbi.aaveLiquidationCall(tokenOutAddr, tokenInAddr, step.protocol, amountRaw, false)
                )
            }
        }
    }

    /** Returns an honest disabled label if a strategy requires chain/protocol prerequisites. */
    fun chainSupportNote(strategy: FlashStrategy, chainId: String): String? {
        val evmFlashReady = chainId in setOf("eth", "base", "arb")
        val rhReady = chainId == "rh"
        return when {
            rhReady && strategy !in setOf(FlashStrategy.ARBITRAGE, FlashStrategy.CUSTOM) ->
                "Robinhood Chain supports PoolManager unlock flash callbacks; Aave-based strategies unavailable (no Aave pool on chain 4663)."
            !evmFlashReady && !rhReady ->
                "On-chain eth_call execution enabled on Ethereum, Base, Arbitrum, and Robinhood Chain."
            strategy == FlashStrategy.REFINANCE && chainId != "eth" ->
                "Refinance requires two verified lending pools on the same chain (Aave V3 ↔ Spark on Ethereum)."
            else -> null
        }
    }
}
