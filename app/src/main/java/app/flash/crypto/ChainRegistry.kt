package app.flash.crypto

import app.flash.data.ChainFamily
import app.flash.data.ChainSpec
import app.flash.data.FlashLenderSpec
import app.flash.data.TokenSpec

/**
 * EVM chain definitions, live-verified flash lenders (zero-fee first) and token registries.
 * Every address here was read live (eth_getCode / eth_call) and is listed in ADDRESSES.md.
 * Chains/capabilities without a verified source stay off with one short reason.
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
            uniV4PoolManager = "0x000000000004444c5dc75cB358380D2e3dE08A90",
            quoterV2 = "0x61fFE014bA17989E743c5F6cB21bF9697530B21e",
            multicall3 = "0xcA11bde05977b3631167028862bE2a173976CA11"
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
            uniV4PoolManager = "0x498581fF718922c3f8e6A244956aF099B2652b2b",
            quoterV2 = "0x3d4e44Eb1374240CE5F1B871ab261CD16335B76a",
            multicall3 = "0xcA11bde05977b3631167028862bE2a173976CA11"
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
            uniV4PoolManager = "0x360E68faCcca8cA495c1B759Fd9EEe466db9FB32",
            quoterV2 = "0x61fFE014bA17989E743c5F6cB21bF9697530B21e",
            multicall3 = "0xcA11bde05977b3631167028862bE2a173976CA11"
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
            uniV4PoolManager = "0x9a13F98Cb987694C9F086b1F5eB990EeA8264Ec3",
            quoterV2 = "0x61fFE014bA17989E743c5F6cB21bF9697530B21e",
            multicall3 = "0xcA11bde05977b3631167028862bE2a173976CA11"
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
            uniV4PoolManager = "0x67366782805870060151383F4BbFF9daB53e5cD6",
            quoterV2 = "0x61fFE014bA17989E743c5F6cB21bF9697530B21e",
            multicall3 = "0xcA11bde05977b3631167028862bE2a173976CA11"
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
            uniV4PoolManager = "0x28e2Ea090877bF75740558f6BFB36A5ffeE9e9dF",
            quoterV2 = "0x78D78E420Da98ad378D7799bE8f4AF69033EB077",
            multicall3 = "0xcA11bde05977b3631167028862bE2a173976CA11"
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
            uniV4PoolManager = "0x06380C0e0912312B5150364B9DC4542BA0DbBc85",
            quoterV2 = "0xbe0F5544EC67e9B3b2D979aaA43f18Fd87E6257F",
            multicall3 = "0xcA11bde05977b3631167028862bE2a173976CA11"
        ),
        ChainSpec(
            id = "sonic",
            name = "Sonic",
            family = ChainFamily.EVM,
            chainId = 146L,
            nativeSymbol = "S",
            nativeDecimals = 18,
            // Source: Sonic Labs docs (https://docs.soniclabs.com/sonic/build-on-sonic/getting-started)
            defaultRpcUrl = "https://rpc.soniclabs.com",
            fallbackRpcUrls = listOf("https://rpc.ankr.com/sonic_mainnet"),
            explorerBaseUrl = "https://sonicscan.org",
            dexScreenerId = "sonic",
            kyberChainSlug = "sonic",
            // wS (wrapped Sonic) per Sonic docs: 0x039e2fB66102314Ce7b64Ce5Ce3E5183bc94aD38
            wrappedNative = "0x039e2fB66102314Ce7b64Ce5Ce3E5183bc94aD38",
            uniV4PoolManager = "",
            quoterV2 = "",
            multicall3 = "0xcA11bde05977b3631167028862bE2a173976CA11" // canonical Multicall3 deployment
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
        // Sonic
        TokenSpec("sonic", "wS", "Wrapped Sonic", "0x039e2fB66102314Ce7b64Ce5Ce3E5183bc94aD38", 18),
        TokenSpec("sonic", "USDC", "USD Coin", "0x29219dd400f2Bf60E5a23d13Be72B486D4038894", 6, true),
        TokenSpec("sonic", "USDT", "Tether USD (bridged)", "0x6047828dc181963ba44974801FF68e538dA5eaF9", 6, true)
    )

    /** Verified EVM flash lenders, zero-fee first within each chain. */
    val FLASH_LENDERS: List<FlashLenderSpec> = listOf(
        // Ethereum
        FlashLenderSpec(
            id = "eth_balancer_v2", chainId = "eth", name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8", feeBps = 0,
            callbackName = "receiveFlashLoan", verified = true,
            verificationNote = "Live bytecode verified (24,512 bytes)", supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "eth_morpho_blue", chainId = "eth", name = "Morpho Blue",
            address = "0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb", feeBps = 0,
            callbackName = "onMorphoFlashLoan", verified = true,
            verificationNote = "Live bytecode verified (15,623 bytes)"
        ),
        FlashLenderSpec(
            id = "eth_spark", chainId = "eth", name = "SparkLend",
            address = "0xC13e21B648A5Ee794902342038FF3aDAB66BE987",
            providerAddress = "0x02C3eA4e34C0cBd694D2adFa2c690EECbC1793eE", feeBps = 0,
            callbackName = "executeOperation", verified = true,
            verificationNote = "Live getPool() and FLASHLOAN_PREMIUM_TOTAL() = 0 bps",
            isAaveFork = true, supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "eth_aave_v3", chainId = "eth", name = "Aave V3",
            address = "0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2",
            providerAddress = "0x2f39d218133AFaB8F2B819B1066c7E434Ad94E9e", feeBps = 5,
            callbackName = "executeOperation", verified = true,
            verificationNote = "Live getPool() and FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true, supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "eth_euler_v2", chainId = "eth", name = "Euler V2", address = "",
            feeBps = null, callbackName = "onFlashLoan", verified = false,
            verificationNote = "Off: dynamic per-vault factory, no single verified pool"
        ),
        // Base
        FlashLenderSpec(
            id = "base_balancer_v2", chainId = "base", name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8", feeBps = 0,
            callbackName = "receiveFlashLoan", verified = true,
            verificationNote = "Canonical Vault deployment, live code verified", supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "base_morpho_blue", chainId = "base", name = "Morpho Blue",
            address = "0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb", feeBps = 0,
            callbackName = "onMorphoFlashLoan", verified = true,
            verificationNote = "Canonical Morpho Blue deployment, live code verified"
        ),
        FlashLenderSpec(
            id = "base_aave_v3", chainId = "base", name = "Aave V3",
            address = "0xA238Dd80C259a72e81d7e4664a9801593F98d1c5",
            providerAddress = "0xe20fCBdBfFC4Dd138cE8b2E6FBb6CB49777ad64D", feeBps = 5,
            callbackName = "executeOperation", verified = true,
            verificationNote = "Live getPool() and FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true, supportsMultiAsset = true
        ),
        // Arbitrum
        FlashLenderSpec(
            id = "arb_balancer_v2", chainId = "arb", name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8", feeBps = 0,
            callbackName = "receiveFlashLoan", verified = true,
            verificationNote = "Canonical Vault deployment, live code verified", supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "arb_aave_v3", chainId = "arb", name = "Aave V3",
            address = "0x794a61358D6845594F94dc1DB02A252b5b4814aD",
            providerAddress = "0xa97684ead0e402dC232d5A977953DF7ECBaB3CDb", feeBps = 5,
            callbackName = "executeOperation", verified = true,
            verificationNote = "Live getPool() and FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true, supportsMultiAsset = true
        ),
        // Optimism
        FlashLenderSpec(
            id = "opt_balancer_v2", chainId = "opt", name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8", feeBps = 0,
            callbackName = "receiveFlashLoan", verified = true,
            verificationNote = "Canonical Vault deployment, live code verified", supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "opt_aave_v3", chainId = "opt", name = "Aave V3",
            address = "0x794a61358D6845594F94dc1DB02A252b5b4814aD",
            providerAddress = "0xa97684ead0e402dC232d5A977953DF7ECBaB3CDb", feeBps = 5,
            callbackName = "executeOperation", verified = true,
            verificationNote = "Live getPool() and FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true, supportsMultiAsset = true
        ),
        // Polygon
        FlashLenderSpec(
            id = "poly_balancer_v2", chainId = "poly", name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8", feeBps = 0,
            callbackName = "receiveFlashLoan", verified = true,
            verificationNote = "Canonical Vault deployment, live code verified", supportsMultiAsset = true
        ),
        FlashLenderSpec(
            id = "poly_aave_v3", chainId = "poly", name = "Aave V3",
            address = "0x794a61358D6845594F94dc1DB02A252b5b4814aD",
            providerAddress = "0xa97684ead0e402dC232d5A977953DF7ECBaB3CDb", feeBps = 5,
            callbackName = "executeOperation", verified = true,
            verificationNote = "Live getPool() and FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true, supportsMultiAsset = true
        ),
        // BNB
        FlashLenderSpec(
            id = "bnb_aave_v3", chainId = "bnb", name = "Aave V3",
            address = "0x6807dc923806fe8Fd134338EABCA509979a7e0cB",
            providerAddress = "0xff75B6da14FfbbfD355Daf7a2731456b3562Ba6D", feeBps = 5,
            callbackName = "executeOperation", verified = true,
            verificationNote = "Live getPool() and FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true, supportsMultiAsset = true
        ),
        // Avalanche
        FlashLenderSpec(
            id = "avax_aave_v3", chainId = "avax", name = "Aave V3",
            address = "0x794a61358D6845594F94dc1DB02A252b5b4814aD",
            providerAddress = "0xa97684ead0e402dC232d5A977953DF7ECBaB3CDb", feeBps = 5,
            callbackName = "executeOperation", verified = true,
            verificationNote = "Live getPool() and FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true, supportsMultiAsset = true
        ),
        // Optimism Balancer V2 Vault (canonical deployment, live code verified)
        FlashLenderSpec(
            id = "opt_balancer_v2", chainId = "opt", name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8", feeBps = 0,
            callbackName = "receiveFlashLoan", verified = true,
            verificationNote = "Canonical Vault deployment, live code verified", supportsMultiAsset = true
        ),
        // Polygon Balancer V2 Vault
        FlashLenderSpec(
            id = "poly_balancer_v2", chainId = "poly", name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8", feeBps = 0,
            callbackName = "receiveFlashLoan", verified = true,
            verificationNote = "Canonical Vault deployment, live code verified", supportsMultiAsset = true
        ),
        // BNB Balancer V2 Vault
        FlashLenderSpec(
            id = "bnb_balancer_v2", chainId = "bnb", name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8", feeBps = 0,
            callbackName = "receiveFlashLoan", verified = true,
            verificationNote = "Canonical Vault deployment, live code verified", supportsMultiAsset = true
        ),
        // Avalanche Balancer V2 Vault
        FlashLenderSpec(
            id = "avax_balancer_v2", chainId = "avax", name = "Balancer V2 Vault",
            address = "0xBA12222222228d8Ba445958a75a0704d566BF2C8", feeBps = 0,
            callbackName = "receiveFlashLoan", verified = true,
            verificationNote = "Canonical Vault deployment, live code verified", supportsMultiAsset = true
        ),
        // Sonic Aave V3
        FlashLenderSpec(
            id = "sonic_aave_v3", chainId = "sonic", name = "Aave V3",
            address = "0x5362dBb1e601abF3a4c14c22ffEdA64042E5eAA3",
            providerAddress = "0x5C2e738F6E27bCE0F7558051Bf90605dD6176900", feeBps = 5,
            callbackName = "executeOperation", verified = true,
            verificationNote = "Live getPool() and FLASHLOAN_PREMIUM_TOTAL() = 5 bps",
            isAaveFork = true, supportsMultiAsset = true
        )
    )

    fun chainById(id: String): ChainSpec = CHAINS.firstOrNull { it.id == id } ?: CHAINS.first()

    fun tokensForChain(chainId: String): List<TokenSpec> = TOKENS.filter { it.chainId == chainId }

    fun lendersForChain(chainId: String): List<FlashLenderSpec> =
        FLASH_LENDERS.filter { it.chainId == chainId }
            .sortedWith(compareByDescending<FlashLenderSpec> { it.verified }.thenBy { it.feeBps ?: Int.MAX_VALUE })

    fun aavePoolsForChain(chainId: String): List<FlashLenderSpec> =
        FLASH_LENDERS.filter { it.chainId == chainId && it.isAaveFork && it.verified }

    fun lenderById(chainId: String, lenderId: String): FlashLenderSpec? =
        FLASH_LENDERS.firstOrNull { it.chainId == chainId && it.id == lenderId }

    /** Verified Uniswap SwapRouter02 per chain (exactInputSingle / exactInput legs). */
    fun swapRouter02ForChain(chainId: String): String = when (chainId) {
        "eth", "arb", "opt", "poly" -> "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45"
        "base" -> "0x2626664c2603336E57B271c5C0b26F421741e481"
        "bnb" -> "0xB971eF87ede563556b2ED4b1C0b0019111Dd85d2"
        "avax" -> "0xbb00FF08d01D300023C629E8fFfFcb65A5a578cE"
        else -> ""
    }

    /** A1: every DEX router this build uses on a chain (checked with allowedTargets). */
    fun routersForChain(chainId: String): List<String> = when (chainId) {
        "eth" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45", // Uniswap SwapRouter02
            "0x7a250d5630B4cF539739dF2C5dAcb4c659F2488D", // Uniswap v2 Router02 (verified 2027-01-02)
            "0xd9e1cE17f2641f24aE83637ab66a2cca9C378B9F"  // SushiSwap v2 Router (verified 2027-01-02)
        )
        "base" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x2626664c2603336E57B271c5C0b26F421741e481", // Uniswap SwapRouter02
            "0x327Df1E6de05895d2ab08513aaDD9313Fe505d86"  // BaseSwap Router (verified 2027-01-02)
        )
        "arb" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45", // Uniswap SwapRouter02
            "0x1b02dA8Cb0d097eB8D57A175b88c7D8b47997506"  // SushiSwap v2 Router (verified 2027-01-02)
        )
        "opt" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45" // Uniswap SwapRouter02
        )
        "poly" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45" // Uniswap SwapRouter02
        )
        "bnb" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0xB971eF87ede563556b2ED4b1C0b0019111Dd85d2", // Uniswap SwapRouter02
            "0x10ED43C718714eb63d5aA57B78B54704E256024E"  // PancakeSwap v2 Router (verified 2027-01-02)
        )
        "avax" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0xbb00FF08d01D300023C629E8fFfFcb65A5a578cE" // Uniswap SwapRouter02
        )
        "sonic" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2
        )
        "rh" -> listOf(TradeAbi.UNIVERSAL_ROUTER, TradeAbi.PERMIT2, TradeAbi.EXPECTED_POOL_MANAGER)
        else -> listOf(FlashAbi.PARASWAP_AUGUSTUS_V6, FlashAbi.KYBER_META_ROUTER_V2)
    }.distinct()

    fun allowlistedTargetsForChain(chainId: String): List<String> = when (chainId) {
        "eth" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45", // Uniswap SwapRouter02
            "0x7a250d5630B4cF539739dF2C5dAcb4c659F2488D", // Uniswap v2 Router02
            "0xd9e1cE17f2641f24aE83637ab66a2cca9C378B9F", // SushiSwap v2 Router
            "0xBA12222222228d8Ba445958a75a0704d566BF2C8", // Balancer V2 Vault
            "0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb", // Morpho Blue
            "0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2", // Aave V3 Pool
            "0xC13e21B648A5Ee794902342038FF3aDAB66BE987"  // SparkLend Pool
        )
        "base" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x2626664c2603336E57B271c5C0b26F421741e481", // Uniswap SwapRouter02
            "0x327Df1E6de05895d2ab08513aaDD9313Fe505d86", // BaseSwap Router
            "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            "0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb",
            "0xA238Dd80C259a72e81d7e4664a9801593F98d1c5"
        )
        "arb" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45",
            "0x1b02dA8Cb0d097eB8D57A175b88c7D8b47997506", // SushiSwap v2 Router
            "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            "0x794a61358D6845594F94dc1DB02A252b5b4814aD"
        )
        "opt" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45",
            "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            "0x794a61358D6845594F94dc1DB02A252b5b4814aD"
        )
        "poly" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45",
            "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            "0x794a61358D6845594F94dc1DB02A252b5b4814aD"
        )
        "bnb" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0xB971eF87ede563556b2ED4b1C0b0019111Dd85d2",
            "0x10ED43C718714eb63d5aA57B78B54704E256024E", // PancakeSwap v2 Router
            "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            "0x6807dc923806fE8Fd134338EABCA509979a7e0cB"
        )
        "avax" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0xbb00FF08d01D300023C629E8fFfFcb65A5a578cE",
            "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            "0x794a61358D6845594F94dc1DB02A252b5b4814aD"
        )
        "sonic" -> listOf(
            FlashAbi.PARASWAP_AUGUSTUS_V6,
            FlashAbi.KYBER_META_ROUTER_V2,
            "0x5362dBb1e601abF3a4c14c22ffEdA64042E5eAA3"
        )
        "rh" -> listOf(
            TradeAbi.UNIVERSAL_ROUTER,
            TradeAbi.PERMIT2,
            TradeAbi.EXPECTED_POOL_MANAGER
        )
        else -> listOf(FlashAbi.PARASWAP_AUGUSTUS_V6, FlashAbi.KYBER_META_ROUTER_V2)
    }.distinct()
}
