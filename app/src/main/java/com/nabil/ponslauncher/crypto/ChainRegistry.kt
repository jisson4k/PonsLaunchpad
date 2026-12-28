package com.nabil.ponslauncher.crypto

import com.nabil.ponslauncher.data.ChainFamily
import com.nabil.ponslauncher.data.ChainSpec
import com.nabil.ponslauncher.data.FlashLenderSpec
import com.nabil.ponslauncher.data.TokenSpec

/**
 * Official chain definitions, live-verified flash lenders (ordered zero-fee first),
 * and canonical ERC-20 / SPL / Sui coin registries.
 * Unverified entries stay visible with verified = false ("Not verified yet").
 */
object ChainRegistry {
    val CHAINS: List<ChainSpec> = listOf(
        ChainSpec(
            id = "eth",
            name = "Ethereum",
            family = ChainFamily.EVM,
            chainId = 1L,
            nativeSymbol = "ETH",
            nativeDecimals = 18,
            defaultRpcUrl = "https://ethereum-rpc.publicnode.com",
            fallbackRpcUrls = listOf("https://eth.drpc.org", "https://cloudflare-eth.com"),
            explorerBaseUrl = "https://etherscan.io",
            dexScreenerId = "ethereum",
            kyberChainSlug = "ethereum",
            wrappedNative = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
            uniV4PoolManager = "0x000000000004444c5dc75cB358380D2e3dE08A90"
        ),
        ChainSpec(
            id = "base",
            name = "Base",
            family = ChainFamily.EVM,
            chainId = 8453L,
            nativeSymbol = "ETH",
            nativeDecimals = 18,
            defaultRpcUrl = "https://base-rpc.publicnode.com",
            fallbackRpcUrls = listOf("https://mainnet.base.org"),
            explorerBaseUrl = "https://basescan.org",
            dexScreenerId = "base",
            kyberChainSlug = "base",
            wrappedNative = "0x4200000000000000000000000000000000000006",
            uniV4PoolManager = "0x498581fF718922c3f8e6A244956aF099B2652b2b"
        ),
        ChainSpec(
            id = "arb",
            name = "Arbitrum One",
            family = ChainFamily.EVM,
            chainId = 42161L,
            nativeSymbol = "ETH",
            nativeDecimals = 18,
            defaultRpcUrl = "https://arbitrum-one-rpc.publicnode.com",
            fallbackRpcUrls = listOf("https://arb1.arbitrum.io/rpc"),
            explorerBaseUrl = "https://arbiscan.io",
            dexScreenerId = "arbitrum",
            kyberChainSlug = "arbitrum",
            wrappedNative = "0x82aF49447D8a07e3bd95BD0d56f35241523fBab1",
            uniV4PoolManager = "0x360E68faCcca8cA495c1B759Fd9EEe466db9FB32"
        ),
        ChainSpec(
            id = "opt",
            name = "Optimism",
            family = ChainFamily.EVM,
            chainId = 10L,
            nativeSymbol = "ETH",
            nativeDecimals = 18,
            defaultRpcUrl = "https://optimism-rpc.publicnode.com",
            fallbackRpcUrls = listOf("https://mainnet.optimism.io"),
            explorerBaseUrl = "https://optimistic.etherscan.io",
            dexScreenerId = "optimism",
            kyberChainSlug = "optimism",
            wrappedNative = "0x4200000000000000000000000000000000000006",
            uniV4PoolManager = "0x9a13F98Cb987694C9F086b1F5eB990EeA8264Ec3"
        ),
        ChainSpec(
            id = "poly",
            name = "Polygon",
            family = ChainFamily.EVM,
            chainId = 137L,
            nativeSymbol = "POL",
            nativeDecimals = 18,
            defaultRpcUrl = "https://polygon-bor-rpc.publicnode.com",
            fallbackRpcUrls = listOf("https://polygon-rpc.com"),
            explorerBaseUrl = "https://polygonscan.com",
            dexScreenerId = "polygon",
            kyberChainSlug = "polygon",
            wrappedNative = "0x0d500B1d8E8eF31E21C99d1Db9A6444d3ADf1270",
            uniV4PoolManager = "0x67366782805870060151383F4BbFF9daB53e5cD6"
        ),
        ChainSpec(
            id = "bnb",
            name = "BNB Chain",
            family = ChainFamily.EVM,
            chainId = 56L,
            nativeSymbol = "BNB",
            nativeDecimals = 18,
            defaultRpcUrl = "https://bsc-rpc.publicnode.com",
            fallbackRpcUrls = listOf("https://bsc-dataseed.binance.org"),
            explorerBaseUrl = "https://bscscan.com",
            dexScreenerId = "bsc",
            kyberChainSlug = "bsc",
            wrappedNative = "0xbb4CdB9CBd36B01bD1cBaEBF2De08d9173bc095c",
            uniV4PoolManager = "0x28e2Ea090877bF75740558f6BFB36A5ffeE9e9dF"
        ),
        ChainSpec(
            id = "avax",
            name = "Avalanche",
            family = ChainFamily.EVM,
            chainId = 43114L,
            nativeSymbol = "AVAX",
            nativeDecimals = 18,
            defaultRpcUrl = "https://avalanche-c-chain-rpc.publicnode.com",
            fallbackRpcUrls = listOf("https://api.avax.network/ext/bc/C/rpc"),
            explorerBaseUrl = "https://snowtrace.io",
            dexScreenerId = "avalanche",
            kyberChainSlug = "avalanche",
            wrappedNative = "0xB31f66AA3C1e785363F0875A1B74E27b85FD66c7",
            uniV4PoolManager = "0x06380C0e0912312B5150364B9DC4542BA0DbBc85"
        ),
        ChainSpec(
            id = "rh",
            name = "Robinhood Chain",
            family = ChainFamily.EVM,
            chainId = 4663L,
            nativeSymbol = "ETH",
            nativeDecimals = 18,
            defaultRpcUrl = "https://rpc.mainnet.chain.robinhood.com",
            fallbackRpcUrls = listOf("https://rpc.robinhoodchain.org"),
            explorerBaseUrl = "https://explorer.robinhoodchain.org",
            dexScreenerId = "robinhood",
            kyberChainSlug = "",
            wrappedNative = "0x0000000000000000000000000000000000000000",
            uniV4PoolManager = TradeAbi.EXPECTED_POOL_MANAGER
        ),
        ChainSpec(
            id = "sol",
            name = "Solana",
            family = ChainFamily.SOLANA,
            chainId = 0L,
            nativeSymbol = "SOL",
            nativeDecimals = 9,
            defaultRpcUrl = "https://api.mainnet-beta.solana.com",
            fallbackRpcUrls = emptyList(),
            explorerBaseUrl = "https://solscan.io",
            dexScreenerId = "solana",
            kyberChainSlug = "",
            wrappedNative = "So11111111111111111111111111111111111111112",
            uniV4PoolManager = ""
        ),
        ChainSpec(
            id = "sui",
            name = "Sui",
            family = ChainFamily.SUI,
            chainId = 0L,
            nativeSymbol = "SUI",
            nativeDecimals = 9,
            defaultRpcUrl = "https://graphql.mainnet.sui.io/graphql",
            fallbackRpcUrls = emptyList(),
            explorerBaseUrl = "https://suiscan.xyz/mainnet",
            dexScreenerId = "sui",
            kyberChainSlug = "",
            wrappedNative = "0x2::sui::SUI",
            uniV4PoolManager = ""
        )
    )

    val TOKENS: List<TokenSpec> = listOf(
        // Ethereum
        TokenSpec("eth", "WETH", "Wrapped Ether", "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2", 18),
        TokenSpec("eth", "USDC", "USD Coin", "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", 6, true),
        TokenSpec("eth", "USDT", "Tether USD", "0xdAC17F958D2ee523a2206206994597C13D831ec7", 6, true),
        TokenSpec("eth", "DAI", "Dai Stablecoin", "0x6B175474E89094C44Da98b954EedeAC495271d0F", 18, true),
        TokenSpec("eth", "GHO", "GHO Stablecoin", "0x40D16FC0246aD3160Ccc09B8D0D3A2cD28aE6C2f", 18, true),
        // Base
        TokenSpec("base", "WETH", "Wrapped Ether", "0x4200000000000000000000000000000000000006", 18),
        TokenSpec("base", "USDC", "USD Coin", "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", 6, true),
        // Arbitrum
        TokenSpec("arb", "WETH", "Wrapped Ether", "0x82aF49447D8a07e3bd95BD0d56f35241523fBab1", 18),
        TokenSpec("arb", "USDC", "USD Coin", "0xaf88d065e77c8cC2239327C5EDb3A432268e5831", 6, true),
        TokenSpec("arb", "USDT", "Tether USD", "0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9", 6, true),
        // Optimism
        TokenSpec("opt", "WETH", "Wrapped Ether", "0x4200000000000000000000000000000000000006", 18),
        TokenSpec("opt", "USDC", "USD Coin", "0x0b2C639c533813f4Aa9D7837CAf62653d097Ff85", 6, true),
        // Polygon
        TokenSpec("poly", "WPOL", "Wrapped POL", "0x0d500B1d8E8eF31E21C99d1Db9A6444d3ADf1270", 18),
        TokenSpec("poly", "USDC", "USD Coin", "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359", 6, true),
        TokenSpec("poly", "WETH", "Wrapped Ether", "0x7ceB23fD6bC0adD59E62ac25578270cFf1b9f619", 18),
        // BNB
        TokenSpec("bnb", "WBNB", "Wrapped BNB", "0xbb4CdB9CBd36B01bD1cBaEBF2De08d9173bc095c", 18),
        TokenSpec("bnb", "USDC", "USD Coin", "0x8AC76a51cc950d9822D68b83fE1Ad97B32Cd580d", 18, true),
        TokenSpec("bnb", "USDT", "Tether USD", "0x55d398326f99059fF775485246999027B3197955", 18, true),
        // Avalanche
        TokenSpec("avax", "WAVAX", "Wrapped AVAX", "0xB31f66AA3C1e785363F0875A1B74E27b85FD66c7", 18),
        TokenSpec("avax", "USDC", "USD Coin", "0xB97EF9Ef8734C71904D8002F8b6Bc66Dd9c48a6E", 6, true),
        // Solana
        TokenSpec("sol", "SOL", "Wrapped SOL", "So11111111111111111111111111111111111111112", 9),
        TokenSpec("sol", "USDC", "USD Coin", "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", 6, true),
        // Sui
        TokenSpec("sui", "SUI", "Sui", "0x2::sui::SUI", 9),
        TokenSpec("sui", "USDC", "USD Coin", "0xdba34672e30cb065b1f93e3ab55318768fd6fef66c15942c9f7cb846e2f900e7::usdc::USDC", 6, true)
    )

    /**
     * Lenders ordered zero-fee first within each chain.
     * Unverified lenders stay visible with verified = false ("Not verified yet").
     */
    val FLASH_LENDERS: List<FlashLenderSpec> = listOf(
        // Ethereum (zero-fee first)
        FlashLenderSpec(
            id = "eth_balancer_v2",
            chainId = "eth",
            name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            feeBps = 0,
            callbackName = "receiveFlashLoan",
            verified = true,
            verificationNote = "Live bytecode verified (24,512 bytes)",
            supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "eth_morpho_blue",
            chainId = "eth",
            name = "Morpho Blue",
            address = "0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb",
            feeBps = 0,
            callbackName = "onMorphoFlashLoan",
            verified = true,
            verificationNote = "Live bytecode verified (15,623 bytes)"
        ),
        FlashLenderSpec(
            id = "eth_spark",
            chainId = "eth",
            name = "SparkLend (Aave v3 fork)",
            address = "0xC13e21B648A5Ee794902342038FF3aDAB66BE987",
            providerAddress = "0x02C3eA4e34C0cBd694D2adFa2c690EECbC1793eE",
            feeBps = 0,
            callbackName = "executeOperation",
            verified = true,
            verificationNote = "Live getPool() & FLASHLOAN_PREMIUM_TOTAL() = 0 bps",
            isAaveFork = true,
            supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "eth_dss_flash",
            chainId = "eth",
            name = "Maker / Sky DssFlash (DAI)",
            address = "0x60744434d6339a6B27d73d9Eda62b6F66a0a04FA",
            feeBps = 0,
            callbackName = "onFlashLoan",
            verified = true,
            verificationNote = "Live bytecode verified (6,740 bytes)"
        ),
        FlashLenderSpec(
            id = "eth_gho_minter",
            chainId = "eth",
            name = "GHO FlashMinter",
            address = "0xb639D208Bcf0589D54FaC24E655C79EC529762B8",
            feeBps = 0,
            callbackName = "onFlashLoan",
            verified = true,
            verificationNote = "Live bytecode verified (3,828 bytes)"
        ),
        FlashLenderSpec(
            id = "eth_aave_v3",
            chainId = "eth",
            name = "Aave V3",
            address = "0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2",
            providerAddress = "0x2f39d218133AFaB8F2B819B1066c7E434Ad94E9e",
            feeBps = 5,
            callbackName = "executeOperation",
            verified = true,
            verificationNote = "Live getPool() & FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true,
            supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "eth_euler_v2",
            chainId = "eth",
            name = "Euler V2",
            address = "",
            feeBps = null,
            callbackName = "onFlashLoan",
            verified = false,
            verificationNote = "Not verified yet — dynamic per-vault factory"
        ),
        // Base
        FlashLenderSpec(
            id = "base_balancer_v2",
            chainId = "base",
            name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            feeBps = 0,
            callbackName = "receiveFlashLoan",
            verified = true,
            verificationNote = "Canonical Vault deployment",
            supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "base_morpho_blue",
            chainId = "base",
            name = "Morpho Blue",
            address = "0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb",
            feeBps = 0,
            callbackName = "onMorphoFlashLoan",
            verified = true,
            verificationNote = "Canonical Morpho Blue deployment"
        ),
        FlashLenderSpec(
            id = "base_aave_v3",
            chainId = "base",
            name = "Aave V3",
            address = "0xA238Dd80C259a72e81d7e4664a9801593F98d1c5",
            providerAddress = "0xe20fCBdBfFC4Dd138cE8b2E6FBb6CB49777ad64D",
            feeBps = 5,
            callbackName = "executeOperation",
            verified = true,
            verificationNote = "Live getPool() & FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true,
            supportsMultiAsset = true
        ),
        // Arbitrum
        FlashLenderSpec(
            id = "arb_balancer_v2",
            chainId = "arb",
            name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            feeBps = 0,
            callbackName = "receiveFlashLoan",
            verified = true,
            verificationNote = "Canonical Vault deployment",
            supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "arb_aave_v3",
            chainId = "arb",
            name = "Aave V3",
            address = "0x794a61358D6845594F94dc1DB02A252b5b4814aD",
            providerAddress = "0xa97684ead0e402dC232d5A977953DF7ECBaB3CDb",
            feeBps = 5,
            callbackName = "executeOperation",
            verified = true,
            verificationNote = "Live getPool() & FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true,
            supportsMultiAsset = true
        ),
        // Optimism
        FlashLenderSpec(
            id = "opt_balancer_v2",
            chainId = "opt",
            name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            feeBps = 0,
            callbackName = "receiveFlashLoan",
            verified = true,
            verificationNote = "Canonical Vault deployment",
            supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "opt_aave_v3",
            chainId = "opt",
            name = "Aave V3",
            address = "0x794a61358D6845594F94dc1DB02A252b5b4814aD",
            providerAddress = "0xa97684ead0e402dC232d5A977953DF7ECBaB3CDb",
            feeBps = 5,
            callbackName = "executeOperation",
            verified = true,
            verificationNote = "Live getPool() & FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true,
            supportsMultiAsset = true
        ),
        // Polygon
        FlashLenderSpec(
            id = "poly_balancer_v2",
            chainId = "poly",
            name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            feeBps = 0,
            callbackName = "receiveFlashLoan",
            verified = true,
            verificationNote = "Canonical Vault deployment",
            supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "poly_aave_v3",
            chainId = "poly",
            name = "Aave V3",
            address = "0x794a61358D6845594F94dc1DB02A252b5b4814aD",
            providerAddress = "0xa97684ead0e402dC232d5A977953DF7ECBaB3CDb",
            feeBps = 5,
            callbackName = "executeOperation",
            verified = true,
            verificationNote = "Live getPool() & FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true,
            supportsMultiAsset = true
        ),
        // BNB
        FlashLenderSpec(
            id = "bnb_aave_v3",
            chainId = "bnb",
            name = "Aave V3",
            address = "0x6807dc923806fe8Fd134338EABCA509979a7e0cB",
            providerAddress = "0xff75B6da14FfbbfD355Daf7a2731456b3562Ba6D",
            feeBps = 5,
            callbackName = "executeOperation",
            verified = true,
            verificationNote = "Live getPool() & FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true,
            supportsMultiAsset = true
        ),
        // Avalanche
        FlashLenderSpec(
            id = "avax_aave_v3",
            chainId = "avax",
            name = "Aave V3",
            address = "0x794a61358D6845594F94dc1DB02A252b5b4814aD",
            providerAddress = "0xa97684ead0e402dC232d5A977953DF7ECBaB3CDb",
            feeBps = 5,
            callbackName = "executeOperation",
            verified = true,
            verificationNote = "Live getPool() & FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true,
            supportsMultiAsset = true
        ),
        // Solana
        FlashLenderSpec(
            id = "sol_kamino",
            chainId = "sol",
            name = "Kamino Lending",
            address = "KLend2g3cP87fffoy8q1mQqGKjrxjC8boSyAYavgmjD",
            feeBps = null,
            callbackName = "flash_borrow_reserve_liquidity",
            verified = true,
            verificationNote = "Solana executable program verified live"
        ),
        FlashLenderSpec(
            id = "sol_marginfi",
            chainId = "sol",
            name = "MarginFi v2",
            address = "MFv2hWf31Z9kbCa1snEPYctwafyhdvnV7FZnsebVacA",
            feeBps = null,
            callbackName = "lending_account_start_flashloan",
            verified = true,
            verificationNote = "Solana executable program verified live"
        ),
        FlashLenderSpec(
            id = "sol_save",
            chainId = "sol",
            name = "Save (Solend)",
            address = "So1endDq2YkqhipRh3WViPa8hdiSpxWy6z3Z6tMCpAo",
            feeBps = null,
            callbackName = "FlashBorrowReserveLiquidity",
            verified = true,
            verificationNote = "Solana executable program verified live"
        ),
        // Sui
        FlashLenderSpec(
            id = "sui_deepbook_v3",
            chainId = "sui",
            name = "DeepBook v3",
            address = "0x2c8d603bc51326b8c13cef9dd07031a408a48dddb541963357661df5d3204809",
            feeBps = null,
            callbackName = "borrow_flashloan_base/quote",
            verified = true,
            verificationNote = "Verified Move package via Sui GraphQL"
        ),
        FlashLenderSpec(
            id = "sui_cetus",
            chainId = "sui",
            name = "Cetus CLMM",
            address = "0x1eabed72c53feb3805120a081dc15963c204dc8d091542592abaf7a35689b2fb",
            feeBps = null,
            callbackName = "flash_swap",
            verified = true,
            verificationNote = "Verified Move package via Sui GraphQL"
        ),
        FlashLenderSpec(
            id = "sui_scallop",
            chainId = "sui",
            name = "Scallop Core",
            address = "0xefe8b36d5b2e43728cc323298626b83177803521d195cfb11e15b910e892fddf",
            feeBps = null,
            callbackName = "borrow_flash_loan",
            verified = true,
            verificationNote = "Verified Move package via Sui GraphQL"
        ),
        FlashLenderSpec(
            id = "sui_navi",
            chainId = "sui",
            name = "Navi Lending",
            address = "0xd899cf7d2b5db716bd2cf55599fb0d5ee38a3061e7b6bb6eebf73fa5bc4c815",
            feeBps = null,
            callbackName = "flash_loan",
            verified = false,
            verificationNote = "Not verified yet — Sui GraphQL returned null"
        )
    )

    fun chainById(id: String): ChainSpec = CHAINS.firstOrNull { it.id == id } ?: CHAINS.first()

    fun tokensForChain(chainId: String): List<TokenSpec> = TOKENS.filter { it.chainId == chainId }

    fun lendersForChain(chainId: String): List<FlashLenderSpec> =
        FLASH_LENDERS.filter { it.chainId == chainId }
            .sortedWith(compareByDescending<FlashLenderSpec> { it.verified }.thenBy { it.feeBps ?: Int.MAX_VALUE })

    fun aavePoolsForChain(chainId: String): List<FlashLenderSpec> =
        FLASH_LENDERS.filter { it.chainId == chainId && it.isAaveFork && it.verified }

    fun allowlistedTargetsForChain(chainId: String): List<String> = when (chainId) {
        "eth" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45", // Uniswap SwapRouter02
            "0xBA12222222228d8Ba445958a75a0704d566BF2C8", // Balancer V2 Vault
            "0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb", // Morpho Blue
            "0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2", // Aave V3 Pool
            "0xC13e21B648A5Ee794902342038FF3aDAB66BE987"  // SparkLend Pool
        )
        "base" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x2626664c2603336E57B271c5C0b26F421741e481", // Uniswap SwapRouter02
            "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            "0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb",
            "0xA238Dd80C259a72e81d7e4664a9801593F98d1c5"
        )
        "arb" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45",
            "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            "0x794a61358D6845594F94dc1DB02A252b5b4814aD"
        )
        "rh" -> listOf(
            TradeAbi.UNIVERSAL_ROUTER,
            TradeAbi.PERMIT2,
            TradeAbi.EXPECTED_POOL_MANAGER
        )
        else -> listOf(FlashAbi.PARASWAP_AUGUSTUS_V6, FlashAbi.KYBER_META_ROUTER_V2)
    }.distinct()
}
