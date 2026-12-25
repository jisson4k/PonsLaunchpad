package com.nabil.ponslauncher.crypto

import com.nabil.ponslauncher.data.SwapRoute
import com.nabil.ponslauncher.data.TradeStepStatus
import java.math.BigInteger
import java.util.Locale

/**
 * Any-token swaps through the Uniswap v4 UniversalRouter on Robinhood Chain.
 * Pools are discovered on chain at runtime: hookless v4 pools on the standard fee tiers
 * (kept only when StateView.getLiquidity > 0) plus Pons v3 pools (factory.getLaunchedToken + hookOf).
 * Routes are direct or two hops through ETH or USDG; every candidate is priced with
 * Quoter.quoteExactInput and the best output wins. No aggregator, no other DEX.
 */
class SwapEngine(private val rpc: RobinhoodRpcClient) {

    private data class Leg(
        val a: String,
        val b: String,
        val fee: Int,
        val tickSpacing: Int,
        val hook: String,
        val isPons: Boolean,
        val poolId: String,
        val liquidity: BigInteger
    ) {
        fun connects(x: String, y: String) = (a == x && b == y) || (a == y && b == x)
    }

    private fun norm(a: String) = a.trim().lowercase(Locale.US)

    private suspend fun batch(ctx: RpcCtx, calls: List<Pair<String, String>>): List<String?> =
        rpc.ethCallBatch(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, calls).getOrThrow()

    private suspend fun ponsLegs(ctx: RpcCtx, tokens: List<String>): List<Leg> {
        val list = tokens.filter { it != TradeAbi.ZERO }.distinct()
        if (list.isEmpty()) return emptyList()
        val f = PonsContractsConfig.FACTORY_PROXY
        val r = batch(ctx, list.flatMap { listOf(f to TradeAbi.factoryGetLaunchedToken(it), f to TradeAbi.factoryHookOf(it)) })
        return list.mapIndexedNotNull { i, token ->
            val lt = TradeAbi.words(r[i * 2])
            val hook = TradeAbi.words(r[i * 2 + 1]).firstOrNull()?.let { TradeAbi.wordToAddress(it) } ?: return@mapIndexedNotNull null
            if (lt.size < 15 || lt[14] != BigInteger.ONE || hook == TradeAbi.ZERO) return@mapIndexedNotNull null
            val pair = norm(TradeAbi.wordToAddress(lt[4]))
            val fee = lt[6].toInt()
            val ts = lt[7].let { if (it.testBit(255)) it.subtract(BigInteger.ONE.shiftLeft(256)) else it }.toInt()
            val pk = TradeAbi.sortedPoolKey(token, pair, fee, ts, hook)
            Leg(token, pair, fee, ts, hook, true, pk.poolIdHex(), BigInteger.ZERO)
        }
    }

    suspend fun findRoute(
        ctx: RpcCtx,
        tokenIn: String,
        tokenOut: String,
        amountIn: BigInteger,
        slippageBps: Int,
        intermediates: List<String>,
        symbolOf: (String) -> String
    ): SwapRoute {
        val tin = norm(tokenIn)
        val tout = norm(tokenOut)
        require(tin != tout) { "Pick two different assets" }
        val mids = intermediates.map { norm(it) }.filter { it != tin && it != tout }.distinct()
        val pairs = (listOf(tin to tout) + mids.flatMap { m -> listOf(tin to m, m to tout) })

        // Pons pools touching any asset involved (verified pons pool must be pair <-> token)
        val pons = ponsLegs(ctx, (listOf(tin, tout) + mids))

        // Hookless candidates: check in-range liquidity in one batch
        val candidates = pairs.flatMap { (x, y) ->
            HOOKLESS_TIERS.map { (fee, ts) ->
                val pk = TradeAbi.sortedPoolKey(x, y, fee, ts, TradeAbi.ZERO)
                Leg(norm(pk.currency0), norm(pk.currency1), fee, ts, TradeAbi.ZERO, false, pk.poolIdHex(), BigInteger.ZERO)
            }
        }.distinctBy { it.poolId }
        val liq = batch(ctx, candidates.map { TradeAbi.STATE_VIEW to TradeAbi.stateViewLiquidity(it.poolId) })
        val liveHookless = candidates.mapIndexedNotNull { i, leg ->
            val l = TradeAbi.words(liq[i]).firstOrNull() ?: return@mapIndexedNotNull null
            if (l.signum() > 0) leg.copy(liquidity = l) else null
        }

        fun legsFor(x: String, y: String): List<Leg> =
            pons.filter { it.connects(x, y) } +
                liveHookless.filter { it.connects(x, y) }.sortedByDescending { it.liquidity }.take(3)

        val routes = mutableListOf<List<Pair<String, Leg>>>() // (currency after hop, leg)
        legsFor(tin, tout).forEach { routes.add(listOf(tout to it)) }
        for (m in mids) {
            val l1 = legsFor(tin, m)
            val l2 = legsFor(m, tout)
            for (a in l1) for (b in l2) routes.add(listOf(m to a, tout to b))
        }
        if (routes.isEmpty()) throw IllegalStateException("No Uniswap v4 pool route found for this pair")
        val capped = routes.take(40)

        val hopsList = capped.map { r -> r.map { (cur, leg) -> TradeAbi.PathHop(cur, leg.fee, leg.tickSpacing, leg.hook) } }
        val quotes = batch(ctx, hopsList.map { TradeAbi.QUOTER to TradeAbi.quoteExactInput(tin, it, amountIn) })
        var bestIdx = -1
        var bestOut = BigInteger.ZERO
        quotes.forEachIndexed { i, q ->
            val out = TradeAbi.words(q).firstOrNull() ?: return@forEachIndexed
            if (out > bestOut) { bestOut = out; bestIdx = i }
        }
        if (bestIdx < 0) throw IllegalStateException("No pool could fill this amount. Try a smaller amount.")

        // Snipe tax on any Pons hop of the chosen route
        val chosen = capped[bestIdx]
        var curIn = tin
        val snipeCalls = mutableListOf<Pair<String, String>>()
        chosen.forEach { (cur, leg) ->
            if (leg.isPons) {
                val pk = TradeAbi.sortedPoolKey(leg.a, leg.b, leg.fee, leg.tickSpacing, leg.hook)
                val zfo = norm(pk.currency0) == curIn
                snipeCalls += leg.hook to TradeAbi.hookSnipeTax(leg.poolId, zfo)
            }
            curIn = cur
        }
        val snipe = if (snipeCalls.isEmpty()) 0
        else batch(ctx, snipeCalls).maxOf { TradeAbi.words(it).firstOrNull()?.toInt() ?: 0 }

        val label = buildString {
            append(symbolOf(tin))
            chosen.forEach { (cur, leg) ->
                append(" → ")
                append(symbolOf(cur))
                append(if (leg.isPons) " (Pons pool)" else " (${leg.fee / 10_000.0}%)")
            }
        }
        val minOut = bestOut.multiply(BigInteger.valueOf((10_000 - slippageBps).toLong())).divide(BigInteger.valueOf(10_000))
        return SwapRoute(tin, hopsList[bestIdx], amountIn, bestOut, minOut, label, snipe)
    }

    private suspend fun waitReceipt(ctx: RpcCtx, hash: String) {
        repeat(60) {
            kotlinx.coroutines.delay(2000)
            val rc = rpc.getTransactionReceipt(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, hash)
            if (rc != null) {
                if (rc.failed) throw IllegalStateException("Transaction reverted on-chain ($hash)")
                return
            }
        }
        throw IllegalStateException("No receipt after 2 minutes for $hash")
    }

    private suspend fun send(ctx: RpcCtx, pk: String, from: String, to: String, data: String, value: BigInteger = BigInteger.ZERO): String =
        when (val res = rpc.sendSignedTransaction(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, pk, from, to, data, value)) {
            is TxBroadcastResult.Success -> res.txHash
            is TxBroadcastResult.Error -> throw IllegalStateException(res.message)
        }

    /** Approvals if needed (ERC-20 -> Permit2 -> router), simulate, send. Returns the swap tx hash. */
    suspend fun execute(
        ctx: RpcCtx,
        privateKeyHex: String,
        wallet: String,
        route: SwapRoute,
        onStep: (String, TradeStepStatus, String) -> Unit
    ): String {
        val inCur = route.currencyIn
        val nativeIn = inCur == TradeAbi.ZERO
        val amountIn = route.amountInWei
        require(amountIn <= TradeAbi.MAX_UINT128) { "Amount too large" }
        if (nativeIn) {
            onStep("erc20", TradeStepStatus.SKIPPED, "Not needed for ETH")
            onStep("permit2", TradeStepStatus.SKIPPED, "Not needed for ETH")
        } else {
            onStep("erc20", TradeStepStatus.RUNNING, "Checking allowance")
            val allowance = TradeAbi.words(
                rpc.ethCall(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, inCur, TradeAbi.erc20Allowance(wallet, TradeAbi.PERMIT2)).getOrThrow()
            ).firstOrNull() ?: BigInteger.ZERO
            if (allowance < amountIn) {
                val h = send(ctx, privateKeyHex, wallet, inCur, TradeAbi.erc20Approve(TradeAbi.PERMIT2, amountIn))
                onStep("erc20", TradeStepStatus.RUNNING, "Waiting for ${h.take(10)}…")
                waitReceipt(ctx, h)
                onStep("erc20", TradeStepStatus.DONE, "Approved")
            } else onStep("erc20", TradeStepStatus.DONE, "Already approved")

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
        onStep("swap", TradeStepStatus.RUNNING, "Simulating")
        val deadline = System.currentTimeMillis() / 1000 + 5 * 60
        val data = TradeAbi.buildPathSwapCalldata(inCur, route.hops, amountIn, route.minOutWei, deadline)
        val value = if (nativeIn) amountIn else BigInteger.ZERO
        rpc.simulateCall(ctx.endpoints, ctx.activeRpcId, ctx.autoFallback, wallet, TradeAbi.UNIVERSAL_ROUTER, data, value).getOrThrow()
        onStep("swap", TradeStepStatus.RUNNING, "Sending")
        return send(ctx, privateKeyHex, wallet, TradeAbi.UNIVERSAL_ROUTER, data, value)
    }

    suspend fun waitForReceipt(ctx: RpcCtx, hash: String) = waitReceipt(ctx, hash)

    companion object {
        /** Standard Uniswap v4 fee / tick-spacing pairs; only pools with live liquidity are used. */
        val HOOKLESS_TIERS = listOf(100 to 1, 500 to 10, 3000 to 60, 10_000 to 200, 2500 to 50, 50 to 1)
    }
}
