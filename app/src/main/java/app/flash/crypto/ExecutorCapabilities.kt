package app.flash.crypto

import app.flash.data.FlashStrategy

/**
 * Round 10 section 6.5: what a deployed FlashExecutor can run, read from the chain.
 *
 * The v4 executor (executorVersion() = 4, flash-v1.6.0) adds these callbacks; their selectors are
 * verified with `cast sig` against the contracts/src/FlashExecutor.sol ABI:
 *  - uniswapV2Call(address,uint256,uint256,bytes)        -> 0x10d1e85c
 *  - uniswapV3FlashCallback(uint256,uint256,bytes)       -> 0xe9cbafb0
 *  - onFlashLoan(address,address,uint256,uint256,bytes)  -> 0x23e30c8b
 * Older executors (v1-v3) have only the Aave/Balancer/Morpho/v4-pool loan paths and therefore
 * support Arbitrage and Triangle. Every strategy from Legacy to Liquidation is gated on v4.
 */
object ExecutorCapabilities {
    const val SEL_UNI_V2_CALLBACK = "10d1e85c"
    const val SEL_UNI_V3_FLASH_CALLBACK = "e9cbafb0"
    const val SEL_ERC3156_ON_FLASH_LOAN = "23e30c8b"

    val V4_SELECTORS: List<String> = listOf(
        SEL_UNI_V2_CALLBACK,
        SEL_UNI_V3_FLASH_CALLBACK,
        SEL_ERC3156_ON_FLASH_LOAN
    )

    /** Strategies any executor version can run (run + allowed Steps). */
    val BASIC_STRATEGIES: Set<FlashStrategy> = setOf(FlashStrategy.ARBITRAGE, FlashStrategy.TRIANGULAR)

    /** True when the runtime bytecode carries every v4 callback selector. */
    fun isV4Runtime(runtimeCode: String?): Boolean {
        val clean = runtimeCode.orEmpty().lowercase().replace("0x", "")
        if (clean.length < 100) return false
        return V4_SELECTORS.all { clean.contains(it) }
    }

    /** Strategies supported by an executor with this on-chain version and runtime bytecode. */
    fun strategiesFor(version: Int, supportsV4Runtime: Boolean): Set<FlashStrategy> =
        if (version >= 4 && supportsV4Runtime) FlashStrategy.entries.toSet() else BASIC_STRATEGIES

    /** Human list of support an outdated executor is missing (for the Deployment page). */
    fun missingFeatures(version: Int, supportsV4Runtime: Boolean): List<String> {
        if (version >= 4 && supportsV4Runtime) return emptyList()
        if (version >= 4) return listOf("v4 flash-loan callbacks (Uniswap v2/v3 flash swap, ERC-3156)")
        return listOf("v4 flash-loan callbacks and strategies (Legacy, Peg, Vault rate, Keeper, Liquidation)")
    }

    /** Reason shown on a greyed strategy chip/card when this chain's executor cannot run it. */
    fun blockReason(strategy: FlashStrategy, version: Int, chainName: String, supportsV4Runtime: Boolean): String? =
        if (strategy in strategiesFor(version, supportsV4Runtime)) null
        else "${strategy.label} needs executor v4 on $chainName (found v$version). Open Settings > Contracts to upgrade."

    /**
     * Round 11: short pill on the card. The scanner and the strategy toggles are never blocked;
     * only the Flash button and Auto Flash need executor v4.
     */
    fun flashGateReason(strategy: FlashStrategy, version: Int, supportsV4Runtime: Boolean): String? =
        if (strategy in strategiesFor(version, supportsV4Runtime)) null else "needs executor v4 to flash"
}
