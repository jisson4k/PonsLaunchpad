package com.nabil.ponslauncher.crypto

import com.nabil.ponslauncher.data.PairAssetsCatalog
import com.nabil.ponslauncher.data.RpcEndpoint
import com.nabil.ponslauncher.data.SendAsset
import com.nabil.ponslauncher.data.TradeQuote
import com.nabil.ponslauncher.data.TradeSide
import com.nabil.ponslauncher.data.TradeStepStatus
import com.nabil.ponslauncher.data.TradeTokenInfo
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext

data class RpcCtx(val endpoints: List<RpcEndpoint>, val activeRpcId: String, val autoFallback: Boolean)

/**
 * Buy / sell on Pons v3 pools through the Uniswap v4 UniversalRouter, and plain sends.
 * Everything is read from chain at runtime and signed locally with the active wallet's key.
 */
class TradeEngine(private val rpc: RobinhoodRpcClient) {

    private suspend fun batch(ctx: RpcCtx, calls: List<Pair<String, String>>): List<String?> =
        rpc.ethCallBatch(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, calls).getOrThrow()

    private suspend fun ethBalance(ctx: RpcCtx, wallet: String): BigInteger =
        rpc.getEthBalanceWei(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, wallet).getOrThrow()

    private fun uint(hex: String?): BigInteger? = TradeAbi.words(hex).firstOrNull()

    suspend fun loadTokenInfo(ctx: RpcCtx, token: String, wallet: String, logoUrl: String?, pairUsdLookup: (String) -> Double?): TradeTokenInfo {
        val f = PonsContractsConfig.FACTORY_PROXY
        val r = batch(
            ctx,
            listOf(
                token to TradeAbi.erc20Name(),
                token to TradeAbi.erc20Symbol(),
                token to TradeAbi.erc20Decimals(),
                token to TradeAbi.erc20BalanceOf(wallet),
                f to TradeAbi.factoryGetLaunchedToken(token),
                f to TradeAbi.factoryHookOf(token),
                f to TradeAbi.factoryPoolManager()
            )
        )
        val symbol = TradeAbi.decodeString(r[1]) ?: throw IllegalStateException("Not an ERC-20 token (no symbol())")
        val name = TradeAbi.decodeString(r[0]) ?: symbol
        val decimals = uint(r[2])?.toInt() ?: throw IllegalStateException("Not an ERC-20 token (no decimals())")
        val tokenBal = uint(r[3]) ?: BigInteger.ZERO
        val ethBal = ethBalance(ctx, wallet)
        val base = TradeTokenInfo(
            tokenAddress = token, name = name, symbol = symbol, decimals = decimals, logoUrl = logoUrl,
            supported = false, tokenBalanceWei = tokenBal, ethBalanceWei = ethBal
        )
        val unsupported = "Trading not supported for this token yet"

        val lt = TradeAbi.words(r[4])
        val hook = TradeAbi.words(r[5]).firstOrNull()?.let { TradeAbi.wordToAddress(it) }
        val pm = TradeAbi.words(r[6]).firstOrNull()?.let { TradeAbi.wordToAddress(it) }
        if (lt.size < 15 || lt[14] != BigInteger.ONE || hook == null || hook.equals(TradeAbi.ZERO, true)) {
            return base.copy(unsupportedReason = unsupported)
        }
        if (pm == null || !pm.equals(TradeAbi.EXPECTED_POOL_MANAGER, true)) {
            return base.copy(unsupportedReason = "Trading disabled: unexpected PoolManager on factory")
        }
        val pairToken = TradeAbi.wordToAddress(lt[4])
        val fee = lt[6].toInt()
        val tickSpacing = lt[7].let { if (it.testBit(255)) it.subtract(BigInteger.ONE.shiftLeft(256)) else it }.toInt()
        val pk = TradeAbi.sortedPoolKey(token, pairToken, fee, tickSpacing, hook)
        val poolId = pk.poolIdHex()
        val isEth = pairToken.equals(TradeAbi.ZERO, true)

        val calls = mutableListOf(
            hook to TradeAbi.hookLaunches(poolId),
            TradeAbi.STATE_VIEW to TradeAbi.stateViewSlot0(poolId)
        )
        if (!isEth) {
            calls += pairToken to TradeAbi.erc20Symbol()
            calls += pairToken to TradeAbi.erc20Decimals()
            calls += pairToken to TradeAbi.erc20BalanceOf(wallet)
        }
        val r2 = batch(ctx, calls)
        val launch = TradeAbi.words(r2[0])
        if (launch.size < 13 || !TradeAbi.wordToAddress(launch[2]).equals(token, true)) {
            return base.copy(unsupportedReason = "$unsupported (pool not found on hook)")
        }
        val sqrtP = TradeAbi.words(r2[1]).firstOrNull() ?: BigInteger.ZERO
        if (sqrtP.signum() == 0) return base.copy(unsupportedReason = "$unsupported (pool not initialized)")

        val pairSymbol = if (isEth) "ETH" else TradeAbi.decodeString(r2[2]) ?: (PairAssetsCatalog.byAddress(pairToken)?.symbol ?: "PAIR")
        val pairDecimals = if (isEth) 18 else uint(r2[3])?.toInt() ?: 18
        val pairBal = if (isEth) ethBal else uint(r2[4]) ?: BigInteger.ZERO

        // price of currency0 in currency1 = (sqrtP / 2^96)^2, adjusted for decimals
        val mc = MathContext(30)
        val ratio = BigDecimal(sqrtP).divide(BigDecimal(BigInteger.ONE.shiftLeft(96)), mc)
        val raw1per0 = ratio.multiply(ratio, mc)
        val tokenIs0 = pk.currency0.equals(token, true)
        val dec0 = if (tokenIs0) decimals else pairDecimals
        val dec1 = if (tokenIs0) pairDecimals else decimals
        val adj1per0 = raw1per0.multiply(BigDecimal.TEN.pow(dec0 - dec1, mc), mc)
        val priceInPair = if (tokenIs0) adj1per0.toDouble()
        else if (adj1per0.signum() == 0) null else BigDecimal.ONE.divide(adj1per0, mc).toDouble()

        return base.copy(
            supported = true,
            unsupportedReason = null,
            pairToken = if (isEth) PairAssetsCatalog.ZERO_ADDRESS else pairToken,
            pairSymbol = pairSymbol,
            pairDecimals = pairDecimals,
            hook = hook,
            fee = fee,
            tickSpacing = tickSpacing,
            poolIdHex = poolId,
            creatorTaxBps = launch[6].toInt(),
            hookFeeBps = launch[9].toInt(),
            priceInPair = priceInPair,
            pairUsdPrice = pairUsdLookup(pairToken),
            pairBalanceWei = pairBal
        )
    }

    fun poolKey(info: TradeTokenInfo): TradeAbi.PoolKey {
        val pair = if (info.isEthPair) TradeAbi.ZERO else info.pairToken
        return TradeAbi.sortedPoolKey(info.tokenAddress, pair, info.fee, info.tickSpacing, info.hook!!)
    }

    fun zeroForOne(info: TradeTokenInfo, side: TradeSide): Boolean {
        val pk = poolKey(info)
        val inCur = if (side == TradeSide.BUY) (if (info.isEthPair) TradeAbi.ZERO else info.pairToken) else info.tokenAddress
        return pk.currency0.equals(inCur, true)
    }

    suspend fun quote(ctx: RpcCtx, info: TradeTokenInfo, side: TradeSide, amountIn: BigInteger, slippageBps: Int): TradeQuote {
        require(info.supported && info.hook != null && info.poolIdHex != null) { "Trading not supported for this token yet" }
        val pk = poolKey(info)
        val zfo = zeroForOne(info, side)
        val r = batch(
            ctx,
            listOf(
                TradeAbi.QUOTER to TradeAbi.quoteExactInputSingle(pk, zfo, amountIn),
                info.hook!! to TradeAbi.hookSnipeTax(info.poolIdHex!!, zfo)
            )
        )
        val out = uint(r[0]) ?: throw IllegalStateException("No quote: the pool rejected this amount. Try a smaller amount.")
        val snipe = uint(r[1])?.toInt() ?: 0
        val minOut = out.multiply(BigInteger.valueOf((10_000 - slippageBps).toLong())).divide(BigInteger.valueOf(10_000))
        return TradeQuote(side, amountIn, out, minOut, snipe)
    }

    private suspend fun waitReceipt(ctx: RpcCtx, hash: String): Boolean {
        repeat(60) {
            delay(2000)
            val rc = rpc.getTransactionReceipt(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, hash)
            if (rc != null) {
                if (rc.failed) throw IllegalStateException("Transaction reverted on-chain ($hash)")
                return true
            }
        }
        throw IllegalStateException("No receipt after 2 minutes for $hash")
    }

    private suspend fun send(ctx: RpcCtx, pk: String, from: String, to: String, data: String, value: BigInteger = BigInteger.ZERO): String =
        when (val res = rpc.sendSignedTransaction(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, pk, from, to, data, value)) {
            is TxBroadcastResult.Success -> res.txHash
            is TxBroadcastResult.Error -> throw IllegalStateException(res.message)
        }

    /**
     * Runs approvals (if needed), simulates, then sends the swap. Returns the swap tx hash.
     * onStep(id, status, detail) reports progress for "erc20", "permit2", "swap".
     */
    suspend fun executeSwap(
        ctx: RpcCtx,
        privateKeyHex: String,
        wallet: String,
        info: TradeTokenInfo,
        quote: TradeQuote,
        onStep: (String, TradeStepStatus, String) -> Unit
    ): String {
        val pk = poolKey(info)
        val zfo = zeroForOne(info, quote.side)
        val inCur = if (zfo) pk.currency0 else pk.currency1
        val nativeIn = inCur.equals(TradeAbi.ZERO, true)
        val amountIn = quote.amountInWei
        require(amountIn <= TradeAbi.MAX_UINT128) { "Amount too large" }

        if (nativeIn) {
            onStep("erc20", TradeStepStatus.SKIPPED, "Not needed for ETH")
            onStep("permit2", TradeStepStatus.SKIPPED, "Not needed for ETH")
        } else {
            // 1) token.approve(Permit2, amount) if allowance is low
            onStep("erc20", TradeStepStatus.RUNNING, "Checking allowance")
            val allowance = uint(
                rpc.ethCall(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, inCur, TradeAbi.erc20Allowance(wallet, TradeAbi.PERMIT2)).getOrThrow()
            ) ?: BigInteger.ZERO
            if (allowance < amountIn) {
                val h = send(ctx, privateKeyHex, wallet, inCur, TradeAbi.erc20Approve(TradeAbi.PERMIT2, amountIn))
                onStep("erc20", TradeStepStatus.RUNNING, "Waiting for ${h.take(10)}…")
                waitReceipt(ctx, h)
                onStep("erc20", TradeStepStatus.DONE, "Approved")
            } else onStep("erc20", TradeStepStatus.DONE, "Already approved")

            // 2) Permit2.approve(token, router, uint160 amount, uint48 expiration) if low
            onStep("permit2", TradeStepStatus.RUNNING, "Checking Permit2")
            val p2 = TradeAbi.words(
                rpc.ethCall(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, TradeAbi.PERMIT2,
                    TradeAbi.permit2Allowance(wallet, inCur, TradeAbi.UNIVERSAL_ROUTER)).getOrThrow()
            )
            val now = System.currentTimeMillis() / 1000
            val p2Amount = p2.getOrNull(0) ?: BigInteger.ZERO
            val p2Exp = p2.getOrNull(1)?.toLong() ?: 0L
            if (p2Amount < amountIn || p2Exp < now + 120) {
                val h = send(ctx, privateKeyHex, wallet, TradeAbi.PERMIT2,
                    TradeAbi.permit2Approve(inCur, TradeAbi.UNIVERSAL_ROUTER, amountIn, now + 30 * 60))
                onStep("permit2", TradeStepStatus.RUNNING, "Waiting for ${h.take(10)}…")
                waitReceipt(ctx, h)
                onStep("permit2", TradeStepStatus.DONE, "Router allowed")
            } else onStep("permit2", TradeStepStatus.DONE, "Already allowed")
        }

        // 3) simulate, then send
        onStep("swap", TradeStepStatus.RUNNING, "Simulating")
        val deadline = System.currentTimeMillis() / 1000 + 5 * 60
        val data = TradeAbi.buildSwapCalldata(pk, zfo, amountIn, quote.minOutWei, deadline)
        val value = if (nativeIn) amountIn else BigInteger.ZERO
        rpc.simulateCall(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, wallet, TradeAbi.UNIVERSAL_ROUTER, data, value).getOrThrow()
        onStep("swap", TradeStepStatus.RUNNING, "Sending")
        return send(ctx, privateKeyHex, wallet, TradeAbi.UNIVERSAL_ROUTER, data, value)
    }

    suspend fun waitForReceipt(ctx: RpcCtx, hash: String) = waitReceipt(ctx, hash)

    // ---------- Send ----------
    suspend fun loadSendAssets(ctx: RpcCtx, wallet: String, candidates: List<Pair<String, String>>): List<SendAsset> {
        val eth = SendAsset("ETH", PairAssetsCatalog.ZERO_ADDRESS, 18, ethBalance(ctx, wallet))
        val tokens = candidates.distinctBy { it.second.lowercase() }
            .filter { PonsContractsConfig.isValidAddress(it.second) }
        if (tokens.isEmpty()) return listOf(eth)
        val calls = tokens.flatMap { (_, addr) -> listOf(addr to TradeAbi.erc20BalanceOf(wallet), addr to TradeAbi.erc20Decimals()) }
        val r = batch(ctx, calls)
        val held = tokens.mapIndexedNotNull { i, (sym, addr) ->
            val bal = uint(r[i * 2]) ?: return@mapIndexedNotNull null
            val dec = uint(r[i * 2 + 1])?.toInt() ?: return@mapIndexedNotNull null
            if (bal.signum() > 0) SendAsset(sym, addr, dec, bal) else null
        }
        return listOf(eth) + held
    }

    suspend fun loadCustomAsset(ctx: RpcCtx, wallet: String, token: String): SendAsset {
        val r = batch(ctx, listOf(token to TradeAbi.erc20Symbol(), token to TradeAbi.erc20Decimals(), token to TradeAbi.erc20BalanceOf(wallet)))
        val sym = TradeAbi.decodeString(r[0]) ?: throw IllegalStateException("Not an ERC-20 token")
        val dec = uint(r[1])?.toInt() ?: throw IllegalStateException("Not an ERC-20 token")
        return SendAsset(sym, token, dec, uint(r[2]) ?: BigInteger.ZERO)
    }

    /** ETH Max = balance minus worst-case gas for a 21k transfer (+20% margin, as the signer uses). */
    suspend fun maxEthSendable(ctx: RpcCtx, balance: BigInteger): BigInteger {
        val maxFee = rpc.maxFeePerGasWei(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback).getOrThrow()
        val reserve = maxFee.multiply(BigInteger.valueOf(25_200L)).multiply(BigInteger.valueOf(11)).divide(BigInteger.TEN)
        return (balance - reserve).max(BigInteger.ZERO)
    }

    suspend fun sendAsset(ctx: RpcCtx, privateKeyHex: String, wallet: String, asset: SendAsset, to: String, amount: BigInteger): String {
        return if (asset.isNative) {
            send(ctx, privateKeyHex, wallet, to, "0x", amount)
        } else {
            val data = TradeAbi.erc20Transfer(to, amount)
            rpc.simulateCall(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, wallet, asset.address, data).getOrThrow()
            send(ctx, privateKeyHex, wallet, asset.address, data)
        }
    }

    companion object {
        /** Parses a decimal amount into base units; null if invalid or not positive. */
        fun parseUnits(text: String, decimals: Int): BigInteger? = runCatching {
            val bd = BigDecimal(text.trim().replace(',', '.'))
            if (bd.signum() <= 0 || bd.scale() > decimals) return null
            bd.movePointRight(decimals).toBigIntegerExact()
        }.getOrNull()

        fun formatUnits(wei: BigInteger, decimals: Int, maxFrac: Int = 6): String {
            val bd = BigDecimal(wei).movePointLeft(decimals)
            val scaled = bd.setScale(maxFrac.coerceAtMost(decimals), java.math.RoundingMode.DOWN).stripTrailingZeros()
            return if (scaled.signum() == 0) "0" else scaled.toPlainString()
        }

        /** EIP-55: all-lower/all-upper accepted; mixed case must match the checksum. */
        fun isValidRecipient(address: String): Boolean {
            val a = address.trim()
            if (!a.matches(Regex("^0x[0-9a-fA-F]{40}$"))) return false
            val body = a.substring(2)
            if (body == body.lowercase() || body == body.uppercase()) return true
            return EvmCrypto.toChecksumAddress(a) == a
        }
    }
}
