package app.flash.crypto

import java.math.BigInteger
import java.util.Locale

/**
 * Pure-Kotlin ABI encoders for Aave V3 / Spark, Balancer V2, Morpho Blue, and FlashExecutor.sol.
 * Function selectors computed via Keccak-256 (EvmCrypto.functionSelectorHex).
 */
object FlashAbi {

    const val PARASWAP_AUGUSTUS_V6 = "0x6A000F20005980200259B80c5102003040001068"
    const val KYBER_META_ROUTER_V2 = "0x6131B5fae19EA4f9D964eAc0408E4408b66337b5"

    enum class LenderKind(val id: Int) {
        AAVE_V3(0),
        BALANCER_V2(1),
        MORPHO_BLUE(2),
        UNIV4_POOL_MANAGER(3)
    }

    data class ExecutorStep(
        val target: String,
        val approveToken: String = TradeAbi.ZERO,
        val approveSpender: String = TradeAbi.ZERO,
        val approveAmount: BigInteger = BigInteger.ZERO,
        val dataHex: String = "0x",
        /** A1 v2: executor reads balanceOf(approveToken) and writes it into data at [amountOffset]. */
        val useFullBalance: Boolean = false,
        /** Byte offset of the amountIn word in [dataHex], selector included (see UniswapV3 offsets). */
        val amountOffset: Int = 0
    )

    // Aave V3 Borrow event topic0: Borrow(address,address,address,uint256,uint8,uint256,uint16)
    const val AAVE_BORROW_EVENT_TOPIC0 = "0xb3d084820fb1a9decffb176436bd02558d15fac9b0ddfed8c465bc7359d7dce0"

    // Aave V3 / SparkPool
    fun aaveGetPool(): String = "0x" + TradeAbi.sel("getPool()")
    fun aaveFlashLoanPremiumTotal(): String = "0x" + TradeAbi.sel("FLASHLOAN_PREMIUM_TOTAL()")
    fun aaveGetUserAccountData(user: String): String =
        "0x" + TradeAbi.sel("getUserAccountData(address)") + TradeAbi.wordAddr(user)

    fun aaveGetReserveData(asset: String): String =
        "0x" + TradeAbi.sel("getReserveData(address)") + TradeAbi.wordAddr(asset)

    data class AaveReserveTokens(
        val aTokenAddress: String,
        val stableDebtTokenAddress: String,
        val variableDebtTokenAddress: String
    )

    fun decodeAaveReserveData(hex: String?): AaveReserveTokens? {
        // ReserveData struct in Aave V3: words[8]=aToken, words[9]=stableDebt, words[10]=variableDebt
        val w = TradeAbi.words(hex)
        if (w.size < 11) return null
        fun wordToAddr(bi: BigInteger): String = "0x" + bi.toString(16).padStart(64, '0').substring(24, 64)
        return AaveReserveTokens(
            aTokenAddress = wordToAddr(w[8]),
            stableDebtTokenAddress = wordToAddr(w[9]),
            variableDebtTokenAddress = wordToAddr(w[10])
        )
    }

    fun aaveApproveDelegation(delegatee: String, amount: BigInteger): String =
        "0x" + TradeAbi.sel("approveDelegation(address,uint256)") +
            TradeAbi.wordAddr(delegatee) + TradeAbi.word(amount)

    fun aaveBorrowAllowance(fromUser: String, toUser: String): String =
        "0x" + TradeAbi.sel("borrowAllowance(address,address)") +
            TradeAbi.wordAddr(fromUser) + TradeAbi.wordAddr(toUser)

    fun aaveSupply(asset: String, amount: BigInteger, onBehalfOf: String, referralCode: Int = 0): String =
        "0x" + TradeAbi.sel("supply(address,uint256,address,uint16)") +
            TradeAbi.wordAddr(asset) + TradeAbi.word(amount) +
            TradeAbi.wordAddr(onBehalfOf) + TradeAbi.word(referralCode.toLong())

    fun aaveWithdraw(asset: String, amount: BigInteger, to: String): String =
        "0x" + TradeAbi.sel("withdraw(address,uint256,address)") +
            TradeAbi.wordAddr(asset) + TradeAbi.word(amount) + TradeAbi.wordAddr(to)

    fun aaveBorrow(asset: String, amount: BigInteger, interestRateMode: Int = 2, referralCode: Int = 0, onBehalfOf: String): String =
        "0x" + TradeAbi.sel("borrow(address,uint256,uint256,uint16,address)") +
            TradeAbi.wordAddr(asset) + TradeAbi.word(amount) +
            TradeAbi.word(interestRateMode.toLong()) + TradeAbi.word(referralCode.toLong()) +
            TradeAbi.wordAddr(onBehalfOf)

    fun aaveRepay(asset: String, amount: BigInteger, interestRateMode: Int = 2, onBehalfOf: String): String =
        "0x" + TradeAbi.sel("repay(address,uint256,uint256,address)") +
            TradeAbi.wordAddr(asset) + TradeAbi.word(amount) +
            TradeAbi.word(interestRateMode.toLong()) + TradeAbi.wordAddr(onBehalfOf)

    fun aaveLiquidationCall(
        collateralAsset: String,
        debtAsset: String,
        user: String,
        debtToCover: BigInteger,
        receiveAToken: Boolean = false
    ): String =
        "0x" + TradeAbi.sel("liquidationCall(address,address,address,uint256,bool)") +
            TradeAbi.wordAddr(collateralAsset) +
            TradeAbi.wordAddr(debtAsset) +
            TradeAbi.wordAddr(user) +
            TradeAbi.word(debtToCover) +
            TradeAbi.wordBool(receiveAToken)

    fun aaveFlashLoanSimple(
        receiver: String,
        asset: String,
        amount: BigInteger,
        paramsHex: String,
        referralCode: Int = 0
    ): String {
        val tail = TradeAbi.bytesTail(paramsHex)
        return "0x" + TradeAbi.sel("flashLoanSimple(address,address,uint256,bytes,uint16)") +
            TradeAbi.wordAddr(receiver) +
            TradeAbi.wordAddr(asset) +
            TradeAbi.word(amount) +
            TradeAbi.word(5L * 32) +
            TradeAbi.word(referralCode.toLong()) +
            tail
    }

    // Balancer V2 Vault flashLoan(address recipient, address[] tokens, uint256[] amounts, bytes userData)
    fun balancerFlashLoan(
        recipient: String,
        tokens: List<String>,
        amounts: List<BigInteger>,
        userDataHex: String
    ): String {
        require(tokens.size == amounts.size && tokens.isNotEmpty()) { "Token/amount mismatch" }
        val tokensTail = TradeAbi.word(tokens.size.toLong()) + tokens.joinToString("") { TradeAbi.wordAddr(it) }
        val amountsTail = TradeAbi.word(amounts.size.toLong()) + amounts.joinToString("") { TradeAbi.word(it) }
        val userDataTail = TradeAbi.bytesTail(userDataHex)
        val tokensOff = 4L * 32
        val amountsOff = tokensOff + tokensTail.length / 2
        val dataOff = amountsOff + amountsTail.length / 2
        return "0x" + TradeAbi.sel("flashLoan(address,address[],uint256[],bytes)") +
            TradeAbi.wordAddr(recipient) +
            TradeAbi.word(tokensOff) +
            TradeAbi.word(amountsOff) +
            TradeAbi.word(dataOff) +
            tokensTail + amountsTail + userDataTail
    }

    // Morpho Blue flashLoan(address token, uint256 assets, bytes data)
    fun morphoFlashLoan(token: String, assets: BigInteger, dataHex: String): String {
        return "0x" + TradeAbi.sel("flashLoan(address,uint256,bytes)") +
            TradeAbi.wordAddr(token) +
            TradeAbi.word(assets) +
            TradeAbi.word(3L * 32) +
            TradeAbi.bytesTail(dataHex)
    }

    // Morpho Blue liquidate(MarketParams, address borrower, uint256 seizedAssets, uint256 repaidShares, bytes data)
    fun morphoLiquidate(
        loanToken: String,
        collateralToken: String,
        oracle: String,
        irm: String,
        lltv: BigInteger,
        borrower: String,
        seizedAssets: BigInteger,
        repaidShares: BigInteger,
        dataHex: String = "0x"
    ): String {
        val sig = "liquidate((address,address,address,address,uint256),address,uint256,uint256,bytes)"
        return "0x" + TradeAbi.sel(sig) +
            TradeAbi.wordAddr(loanToken) +
            TradeAbi.wordAddr(collateralToken) +
            TradeAbi.wordAddr(oracle) +
            TradeAbi.wordAddr(irm) +
            TradeAbi.word(lltv) +
            TradeAbi.wordAddr(borrower) +
            TradeAbi.word(seizedAssets) +
            TradeAbi.word(repaidShares) +
            TradeAbi.word(9L * 32) +
            TradeAbi.bytesTail(dataHex)
    }

    // ---------- FlashExecutor.sol encoders ----------
    fun executorOwner(): String = "0x" + TradeAbi.sel("owner()")

    /** v2 returns 2; legacy v1 executors revert (no such function) and are treated as version 1. */
    fun executorVersion(): String = "0x" + TradeAbi.sel("executorVersion()")

    fun executorAllowedTargets(target: String): String =
        "0x" + TradeAbi.sel("allowedTargets(address)") + TradeAbi.wordAddr(target)

    fun executorConstructorCalldata(initBytecodeHex: String, initialTargets: List<String>): String {
        val cleanBytecode = initBytecodeHex.trim().removePrefix("0x").removePrefix("0X")
        val arrTail = TradeAbi.word(initialTargets.size.toLong()) +
            initialTargets.joinToString("") { TradeAbi.wordAddr(it) }
        return "0x" + cleanBytecode + TradeAbi.word(32L) + arrTail
    }

    fun executorSetAllowedTarget(target: String, allowed: Boolean): String =
        "0x" + TradeAbi.sel("setAllowedTarget(address,bool)") +
            TradeAbi.wordAddr(target) +
            TradeAbi.wordBool(allowed)

    fun executorSetAllowedTargets(targets: List<String>, allowed: Boolean): String {
        val arrTail = TradeAbi.word(targets.size.toLong()) +
            targets.joinToString("") { TradeAbi.wordAddr(it) }
        return "0x" + TradeAbi.sel("setAllowedTargets(address[],bool)") +
            TradeAbi.word(64L) +
            TradeAbi.wordBool(allowed) +
            arrTail
    }

    fun executorRun(
        lender: String,
        kind: LenderKind,
        asset: String,
        amount: BigInteger,
        steps: List<ExecutorStep>,
        minProfit: BigInteger
    ): String {
        // tuple[] tail for Step(address target, address approveToken, address approveSpender,
        // uint256 approveAmount, bool useFullBalance, uint256 amountOffset, bytes data)
        val encodedSteps = steps.map { s ->
            val dataTail = TradeAbi.bytesTail(s.dataHex)
            TradeAbi.wordAddr(s.target) +
                TradeAbi.wordAddr(s.approveToken) +
                TradeAbi.wordAddr(s.approveSpender) +
                TradeAbi.word(s.approveAmount) +
                TradeAbi.wordBool(s.useFullBalance) +
                TradeAbi.word(s.amountOffset.toLong()) +
                TradeAbi.word(7L * 32) +
                dataTail
        }
        val stepsSb = StringBuilder(TradeAbi.word(encodedSteps.size.toLong()))
        var off = encodedSteps.size * 32L
        encodedSteps.forEach { enc ->
            stepsSb.append(TradeAbi.word(off))
            off += enc.length / 2
        }
        encodedSteps.forEach { stepsSb.append(it) }
        val stepsTail = stepsSb.toString()

        val sig = "run(address,uint8,address,uint256,(address,address,address,uint256,bool,uint256,bytes)[],uint256)"
        return "0x" + TradeAbi.sel(sig) +
            TradeAbi.wordAddr(lender) +
            TradeAbi.word(kind.id.toLong()) +
            TradeAbi.wordAddr(asset) +
            TradeAbi.word(amount) +
            TradeAbi.word(6L * 32) +
            TradeAbi.word(minProfit) +
            stepsTail
    }

    fun executorSweep(token: String, to: String): String =
        "0x" + TradeAbi.sel("sweep(address,address)") + TradeAbi.wordAddr(token) + TradeAbi.wordAddr(to)

    fun executorWithdraw(to: String, amount: BigInteger): String =
        "0x" + TradeAbi.sel("withdraw(address,uint256)") + TradeAbi.wordAddr(to) + TradeAbi.word(amount)

    private val EXECUTOR_ERRORS: Map<String, String> by lazy {
        listOf(
            "NotOwner()" to "Caller is not the FlashExecutor owner.",
            "Reentrant()" to "Reentrancy blocked inside FlashExecutor.",
            "InvalidLender()" to "Callback sender did not match the active flash lender.",
            "InvalidInitiator()" to "Aave callback initiator did not match FlashExecutor.",
            "ZeroAmount()" to "Borrow amount must be greater than zero.",
            "TargetNotAllowed(address)" to "Target contract is not allowlisted on FlashExecutor.",
            "InvalidAmountOffset()" to "Full-balance step has an invalid amount offset.",
            "ZeroBalance()" to "Full-balance step found zero input balance.",
            "InsufficientProfit(uint256,uint256)" to "Result is below the contract's minimum profit.",
            "TransferFailed()" to "ERC-20 transfer or approve returned false."
        ).associate { (sig, msg) -> TradeAbi.sel(sig) to msg }
    }

    /** Router error selectors taken from verified router ABIs / common Solidity custom errors. */
    private val ROUTER_ERRORS: Map<String, String> by lazy {
        listOf(
            "TooLittleReceived()" to "Router refused: output below the minimum (price moved)",
            "TooMuchRequested()" to "Router refused: input above the maximum",
            "InsufficientBalance()" to "Router refused: insufficient token balance",
            "SafeTransferFailed()" to "Router refused: token transfer failed",
            "SafeTransferFromFailed()" to "Router refused: token transferFrom failed",
            "ReentrancyGuardReentrantCall()" to "Router refused: reentrancy guard",
            "TransferFailed()" to "Router refused: token transfer failed",
            "ExecutionFailed(uint256,bytes)" to "Router refused: swap failed inside the router",
            "InsufficientAllowance(uint256)" to "Router refused: allowance too low"
        ).associate { (sig, msg) -> TradeAbi.sel(sig) to msg }
    }

    /**
     * Decodes the args of Error(string). Standard ABI args start with the offset word (0x20);
     * some encoders emit [length][data] directly, so both layouts are accepted. Only printable
     * text is returned (a binary revert payload must not turn into NUL characters).
     */
    private fun decodeErrorString(argsHex: String): String? {
        fun clean(s: String?): String? = s?.takeIf { t -> t.isNotEmpty() && t.all { it.code in 32..126 } }
        clean(TradeAbi.decodeString("0x" + argsHex))?.let { return it }
        clean(TradeAbi.decodeString("0x" + TradeAbi.word(32L) + argsHex))?.let { return it }
        return null
    }

    private fun hexBytesAt(d: String, offsetBytes: Int): String? {
        val start = offsetBytes * 2
        if (start + 64 > d.length) return null
        val len = runCatching { BigInteger(d.substring(start, start + 64), 16).toInt() }.getOrNull() ?: return null
        val dataStart = start + 64
        if (len < 0 || dataStart + len * 2 > d.length) return null
        return d.substring(dataStart, dataStart + len * 2)
    }

    /** Decodes an inner router revert payload (already without the 0x prefix). */
    fun decodeRouterRevert(innerHex: String): String {
        val d = innerHex.removePrefix("0x").lowercase(Locale.US)
        if (d.length < 8) return "Router refused (no reason)"
        val sel = d.substring(0, 8)
        if (sel == "08c379a0") {
            // Error(string) args are [offset=32][length][data]; decodeString reads the offset word itself.
            decodeErrorString(d.substring(8))?.let { return "Router: $it" }
        }
        if (sel == "4e487b71") return "Router arithmetic error (panic)"
        ROUTER_ERRORS[sel]?.let { return it }
        if (sel == TradeAbi.sel("Error(string)")) {
            decodeErrorString(d.substring(8))?.let { return "Router: $it" }
        }
        return "Router refused (code 0x$sel)"
    }

    /**
     * Plain-word revert decoding (A2). Known selectors map to short words; StepFailed's inner
     * reason is decoded too. Unknown selectors show one short line: "Router refused (code 0x...)".
     */
    fun decodeExecutorRevert(rawData: String?, fallback: String = "Simulation reverted"): String {
        val d = rawData?.removePrefix("0x").orEmpty().lowercase(Locale.US)
        if (d.length < 8) return fallback
        val sel = d.substring(0, 8)
        when (sel) {
            TradeAbi.sel("InsufficientProfit(uint256,uint256)") -> {
                if (d.length >= 8 + 128) {
                    val actual = runCatching { BigInteger(d.substring(8, 72), 16) }.getOrNull()
                    val minReq = runCatching { BigInteger(d.substring(72, 136), 16) }.getOrNull()
                    if (actual != null && minReq != null) {
                        return "InsufficientProfit: result is below minProfit (${actual} < ${minReq} raw)"
                    }
                }
                return "InsufficientProfit: result is below minProfit"
            }
            TradeAbi.sel("TargetNotAllowed(address)") -> {
                val addr = if (d.length >= 8 + 64) "0x" + d.substring(32, 72) else ""
                return "TargetNotAllowed: $addr is not allowlisted (use Allow routers)"
            }
            TradeAbi.sel("StepFailed(uint256,bytes)") -> {
                if (d.length >= 8 + 128) {
                    // Strip the 4-byte selector: offsets in the ABI head are relative to the arguments.
                    val args = d.substring(8)
                    val idx = runCatching { BigInteger(args.substring(0, 64), 16) }.getOrNull()?.toInt() ?: 0
                    val off = runCatching { BigInteger(args.substring(64, 128), 16) }.getOrNull()?.toInt() ?: 128
                    val inner = hexBytesAt(args, off)
                    val innerMsg = if (inner != null) decodeRouterRevert(inner) else "Router refused (no reason)"
                    return "Step ${idx + 1} failed: $innerMsg"
                }
                return "Step failed inside the router"
            }
            "08c379a0" -> {
                decodeErrorString(d.substring(8))?.let { return it }
            }
            "4e487b71" -> return "Arithmetic error (panic)"
            TradeAbi.sel("Error(string)") -> {
                decodeErrorString(d.substring(8))?.let { return it }
            }
        }
        EXECUTOR_ERRORS[sel]?.let { return it }
        ROUTER_ERRORS[sel]?.let { return it }
        return "Router refused (code 0x$sel)"
    }

    data class AaveAccountData(
        val totalCollateralUsd: Double,
        val totalDebtUsd: Double,
        val availableBorrowsUsd: Double,
        val currentLiquidationThresholdPct: Double,
        val ltvPct: Double,
        val healthFactor: Double
    )

    fun decodeAaveUserAccountData(hex: String?): AaveAccountData? {
        val w = TradeAbi.words(hex)
        if (w.size < 6) return null
        val base = 1e8
        val hfRaw = w[5]
        val hf = if (hfRaw.bitLength() > 100) Double.POSITIVE_INFINITY
        else hfRaw.toDouble() / 1e18
        return AaveAccountData(
            totalCollateralUsd = w[0].toDouble() / base,
            totalDebtUsd = w[1].toDouble() / base,
            availableBorrowsUsd = w[2].toDouble() / base,
            currentLiquidationThresholdPct = w[3].toDouble() / 100.0,
            ltvPct = w[4].toDouble() / 100.0,
            healthFactor = hf
        )
    }
}
