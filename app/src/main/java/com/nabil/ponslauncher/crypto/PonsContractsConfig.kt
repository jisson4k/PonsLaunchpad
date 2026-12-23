package com.nabil.ponslauncher.crypto

/**
 * Official Pons V3 contract configuration on Robinhood Chain (chain ID 4663 / 0x1237).
 *
 * Only the verified factory proxy address is hardcoded.
 * All peripheral contract addresses (memeHook, feeEscrow, buybackVault, locker, and
 * per-token hookOf) are dynamically read from the factory on-chain via eth_call.
 *
 * Verified ABI notes:
 * - transferCreatorFeeRecipient(address token, address newRecipient) is checked at runtime
 *   via eth_call simulation before enabling the UI button.
 * - No buyback toggle setter is published; the UI keeps it disabled ("Not available yet").
 */
object PonsContractsConfig {
    const val CHAIN_ID: Long = 4663L
    const val CHAIN_ID_HEX: String = "0x1237"

    /** Verified Pons V3 Launch Factory proxy on Robinhood Chain (4663). */
    const val FACTORY_PROXY: String = "0x134216dE473810945cD63d6c874e7a5c42E64ced"

    /** Factory view and write function signatures. */
    object FactoryAbi {
        const val MEME_HOOK = "memeHook"
        const val FEE_ESCROW = "feeEscrow"
        const val BUYBACK_VAULT = "buybackVault"
        const val LOCKER = "locker"
        const val HOOK_OF = "hookOf"
        const val TRANSFER_CREATOR_FEE_RECIPIENT = "transferCreatorFeeRecipient"
    }

    /** Per-token Hook ABI view functions for fees not yet swept to FeeEscrow. */
    object HookAbi {
        const val PENDING_FEES = "pendingFees"                 // pendingFees(bytes32 poolId, address currency) -> uint256
        const val PENDING_CREATOR_TAX = "pendingCreatorTax"    // pendingCreatorTax(bytes32 poolId, address currency) -> uint256
    }

    /** Official FeeEscrow ABI function names. */
    object FeeEscrowAbi {
        const val BALANCE_OF = "balanceOf"               // balanceOf(address) -> uint256
        const val BALANCE_OF_TOKEN = "balanceOfToken"    // balanceOfToken(address,address) -> uint256
        const val CLAIM = "claim"                        // claim()
        const val CLAIM_AMOUNT = "claim"                 // claim(uint256)
        const val CLAIM_TO = "claimTo"                   // claimTo(address,uint256)
        const val CLAIM_TOKEN = "claimToken"             // claimToken(address)
        const val CLAIM_TOKEN_AMOUNT = "claimToken"      // claimToken(address,uint256)
        const val CLAIM_TOKEN_TO = "claimTokenTo"        // claimTokenTo(address,address,uint256)
    }

    /** Official BuybackVault ABI function names. */
    object BuybackVaultAbi {
        const val TOTAL_LOCKED = "totalLocked"           // totalLocked(address) -> uint256
        const val TOTAL_RELEASED = "totalReleased"       // totalReleased(address) -> uint256
        const val VESTED_AMOUNT = "vestedAmount"         // vestedAmount(address) -> uint256
        const val RELEASABLE = "releasable"              // releasable(address) -> uint256
        const val VESTING_START = "vestingStart"         // vestingStart(address) -> uint256
        const val RELEASE = "release"                    // release(address)
    }

    /** Cached contract addresses resolved on-chain from FACTORY_PROXY. */
    data class ResolvedContracts(
        val memeHook: String = "",
        val feeEscrow: String = "",
        val buybackVault: String = "",
        val locker: String = "",
        val resolvedAtMillis: Long = 0L
    ) {
        val isReady: Boolean
            get() = isValidAddress(feeEscrow) && isValidAddress(buybackVault)

        val isFresh: Boolean
            get() = isReady && (System.currentTimeMillis() - resolvedAtMillis) < 24L * 60L * 60L * 1000L
    }

    fun isValidAddress(address: String?): Boolean {
        if (address.isNullOrBlank()) return false
        val clean = address.trim()
        return clean.matches(Regex("^0x[0-9a-fA-F]{40}$")) &&
            !clean.equals("0x0000000000000000000000000000000000000000", ignoreCase = true)
    }
}
