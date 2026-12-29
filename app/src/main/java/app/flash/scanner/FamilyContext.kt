package app.flash.scanner

import app.flash.crypto.ChainRegistry
import app.flash.crypto.EvmCrypto
import app.flash.data.ChainFamily
import app.flash.data.ChainSpec
import app.flash.data.MultiChainWallet
import app.flash.data.TokenSpec

/**
 * Typed per-family model. An EVM address, token or source cannot be placed in a Solana or Sui
 * context: each family has its own value types, token list, quote sources and fee model.
 * The dispatcher in [FlashScanner] is an exhaustive `when` over this sealed interface.
 */
sealed interface FamilyContext {
    val chain: ChainSpec
    val family: ChainFamily

    /** EVM family: 20-byte 0x addresses, ERC-20 tokens, gas-price fee model. */
    data class Evm(
        override val chain: ChainSpec,
        val account: EvmAddress,
        val tokens: List<EvmToken>,
        val sources: List<EvmQuoteSource>,
        val feeModel: EvmFeeModel
    ) : FamilyContext {
        override val family: ChainFamily get() = ChainFamily.EVM
    }

    /** Solana family: Base58 addresses, SPL mints, lamport fee model. */
    data class Solana(
        override val chain: ChainSpec,
        val account: SolanaAddress,
        val tokens: List<SolanaToken>,
        val sources: List<String>,
        val feeModel: SolanaFeeModel
    ) : FamilyContext {
        override val family: ChainFamily get() = ChainFamily.SOLANA
    }

    /** Sui family: 0x object/package addresses, coin types, MIST fee model. */
    data class Sui(
        override val chain: ChainSpec,
        val account: SuiAddress,
        val tokens: List<SuiToken>,
        val sources: List<String>,
        val feeModel: SuiFeeModel
    ) : FamilyContext {
        override val family: ChainFamily get() = ChainFamily.SUI
    }
}

@JvmInline
value class EvmAddress(val value: String) {
    init {
        require(value.isEmpty() || EvmCrypto.isValidAddress(value)) { "Not an EVM address: $value" }
    }
}

@JvmInline
value class SolanaAddress(val value: String) {
    init {
        require(value.isEmpty() || (value.length in 32..44 && !value.startsWith("0x"))) { "Not a Solana address: $value" }
    }
}

@JvmInline
value class SuiAddress(val value: String) {
    init {
        require(value.isEmpty() || value == "0x" || value.startsWith("0x") && !value.contains(".")) { "Not a Sui address: $value" }
    }
}

data class EvmToken(val token: TokenSpec, val contract: EvmAddress)
data class SolanaToken(val token: TokenSpec, val mint: SolanaAddress)
data class SuiToken(val token: TokenSpec, val coinType: SuiAddress)

data class EvmQuoteSource(val id: String, val name: String)
data class EvmFeeModel(val gasUnits: Long, val l2DataFeeModeled: Boolean, val maxGasGwei: Double?)
data class SolanaFeeModel(val baseFeeLamportsPerTx: Long, val computeUnits: Long, val txCount: Int)
data class SuiFeeModel(val dryRunRequired: Boolean)

/** Builds the typed context for a chain. Tokens come only from the matching family chain's registry. */
object FamilyContextFactory {
    fun build(
        chain: ChainSpec,
        wallet: MultiChainWallet?,
        apiKeys: (String) -> String? = { null },
        enabledSourceIds: Set<String>? = null
    ): FamilyContext = when (chain.family) {
        ChainFamily.EVM -> {
            val tokens = ChainRegistry.tokensForChain(chain.id).map { EvmToken(it, EvmAddress(it.address)) }
            val sources = ScanSourceRegistry.evmSourcesFor(chain, apiKeys)
                .filter { enabledSourceIds == null || it.id in enabledSourceIds }
            FamilyContext.Evm(
                chain = chain,
                account = EvmAddress(wallet?.evmAddress.orEmpty()),
                tokens = tokens,
                sources = sources,
                feeModel = EvmFeeModel(gasUnits = 350_000L, l2DataFeeModeled = chain.id in L2_CHAINS, maxGasGwei = null)
            )
        }
        ChainFamily.SOLANA -> {
            val tokens = ChainRegistry.tokensForChain(chain.id)
                .filter { it.symbol != "SOL" || it.address.startsWith("So111") }
                .map { SolanaToken(it, SolanaAddress(it.address)) }
            val sources = ScanSourceRegistry.solanaSources().filter { enabledSourceIds == null || it in enabledSourceIds }
            FamilyContext.Solana(
                chain = chain,
                account = SolanaAddress(wallet?.solanaAddress.orEmpty()),
                tokens = tokens,
                sources = sources,
                feeModel = SolanaFeeModel(baseFeeLamportsPerTx = 5_000L, computeUnits = 400_000L, txCount = 2)
            )
        }
        ChainFamily.SUI -> {
            val tokens = ChainRegistry.tokensForChain(chain.id).map { SuiToken(it, SuiAddress(it.address)) }
            val sources = ScanSourceRegistry.suiSources().filter { enabledSourceIds == null || it in enabledSourceIds }
            FamilyContext.Sui(
                chain = chain,
                account = SuiAddress(wallet?.suiAddress.orEmpty()),
                tokens = tokens,
                sources = sources,
                feeModel = SuiFeeModel(dryRunRequired = true)
            )
        }
    }

    val L2_CHAINS: Set<String> = setOf("base", "arb", "opt")
}

/** Verified quote sources per family. Only sources with a live-verified public quote endpoint are listed. */
object ScanSourceRegistry {
    val ALL_EVM: List<EvmQuoteSource> = listOf(
        EvmQuoteSource("paraswap", "ParaSwap"),
        EvmQuoteSource("kyber", "KyberSwap"),
        EvmQuoteSource("1inch", "1inch"),
        EvmQuoteSource("0x", "0x")
    )

    private val PARASWAP_CHAIN_IDS = setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L)
    private val ONEINCH_CHAIN_IDS = setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L)
    private val ZEROX_CHAIN_IDS = setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L)

    fun evmSourcesFor(chain: ChainSpec, apiKeys: (String) -> String? = { null }): List<EvmQuoteSource> = buildList {
        if (chain.chainId in PARASWAP_CHAIN_IDS) add(ALL_EVM.first { it.id == "paraswap" })
        if (chain.kyberChainSlug.isNotBlank()) add(ALL_EVM.first { it.id == "kyber" })
        if (chain.chainId in ONEINCH_CHAIN_IDS && !apiKeys("oneinch").isNullOrBlank()) add(ALL_EVM.first { it.id == "1inch" })
        if (chain.chainId in ZEROX_CHAIN_IDS && !apiKeys("zerox").isNullOrBlank()) add(ALL_EVM.first { it.id == "0x" })
    }

    /** Jupiter is the only verified Solana quote API in this build. */
    fun solanaSources(): List<String> = listOf("jupiter")

    /** No verified Sui DEX quote endpoint (Cetus/DeepBook indexers are not quote APIs). */
    fun suiSources(): List<String> = emptyList()
}
