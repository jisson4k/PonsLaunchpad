package com.nabil.ponslauncher.crypto

import com.nabil.ponslauncher.data.ChainSpec
import java.math.BigInteger
import java.util.Locale

/**
 * Uniswap v4 hookless routing & UniversalRouter execution engine for Robinhood Chain (4663).
 * Supports direct and 2-hop routing (via native ETH or configured intermediates like USDG),
 * picking the best output from the live on-chain Quoter.
 */
class SwapEngine(private val rpc: EvmRpcClient) {

    data class V4Route(
        val currencyIn: String,
        val hops: List<TradeAbi.PathHop>,
        val amountInWei: BigInteger,
        val quotedOutWei: BigInteger,
        val minOutWei: BigInteger,
        val routeLabel: String
    )

    private data class Leg(
        val a: String,
        val b: String,
        val fee: Int,
        val tickSpacing: Int,
        val poolId: String,
        val liquidity: BigInteger
    )

    private fun norm(a: String) = a.trim().lowercase(Locale.US)

    suspend fun findHooklessV4Route(
        rpcUrl: String,
        tokenIn: String,
        tokenOut: String,
        amountIn: BigInteger,
        slippageBps: Int = 100,
        intermediates: List<String> = listOf(TradeAbi.ZERO),
        symbolOf: (String) -> String
    ): V4Route {
        val tin = norm(tokenIn)
        val tout = norm(tokenOut)
        require(tin != tout) { "Pick two different assets" }

        val mids = intermediates.map(::norm).filter { it != tin && it != tout }.distinct()
        val pairList = mutableListOf(tin to tout)
        mids.forEach { m ->
            pairList.add(tin to m)
            pairList.add(m to tout)
        }

        val candidates = pairList.flatMap { (x, y) ->
            HOOKLESS_TIERS.map { (fee, ts) ->
                val pk = TradeAbi.sortedPoolKey(x, y, fee, ts, TradeAbi.ZERO)
                Leg(norm(pk.currency0), norm(pk.currency1), fee, ts, pk.poolIdHex(), BigInteger.ZERO)
            }
        }.distinctBy { it.poolId }

        val liq = rpc.ethCallBatch(rpcUrl, candidates.map { TradeAbi.STATE_VIEW to TradeAbi.stateViewLiquidity(it.poolId) })
            .getOrThrow()
        val liveLegs = candidates.mapIndexedNotNull { i, leg ->
            val l = TradeAbi.words(liq.getOrNull(i)).firstOrNull() ?: return@mapIndexedNotNull null
            if (l.signum() > 0) leg.copy(liquidity = l) else null
        }
        if (liveLegs.isEmpty()) throw IllegalStateException("No live hookless Uniswap v4 pool found for this pair")

        fun bestLegs(x: String, y: String): List<Leg> =
            liveLegs.filter { (it.a == x && it.b == y) || (it.a == y && it.b == x) }
                .sortedByDescending { it.liquidity }
                .take(2)

        val candidatePaths = mutableListOf<List<TradeAbi.PathHop>>()
        // Direct paths
        bestLegs(tin, tout).forEach { leg ->
            candidatePaths += listOf(TradeAbi.PathHop(tout, leg.fee, leg.tickSpacing, TradeAbi.ZERO))
        }
        // 2-hop paths via intermediates
        mids.forEach { mid ->
            val l1s = bestLegs(tin, mid)
            val l2s = bestLegs(mid, tout)
            for (l1 in l1s) {
                for (l2 in l2s) {
                    candidatePaths += listOf(
                        TradeAbi.PathHop(mid, l1.fee, l1.tickSpacing, TradeAbi.ZERO),
                        TradeAbi.PathHop(tout, l2.fee, l2.tickSpacing, TradeAbi.ZERO)
                    )
                }
            }
        }
        if (candidatePaths.isEmpty()) throw IllegalStateException("No direct or 2-hop Uniswap v4 route found")

        val quotes = rpc.ethCallBatch(rpcUrl, candidatePaths.map { TradeAbi.QUOTER to TradeAbi.quoteExactInput(tin, it, amountIn) })
            .getOrThrow()
        var bestIdx = -1
        var bestOut = BigInteger.ZERO
        quotes.forEachIndexed { i, q ->
            val out = TradeAbi.words(q).firstOrNull() ?: return@forEachIndexed
            if (out > bestOut) {
                bestOut = out
                bestIdx = i
            }
        }
        if (bestIdx < 0) throw IllegalStateException("No Uniswap v4 pool could fill this amount")

        val chosen = candidatePaths[bestIdx]
        val minOut = bestOut.multiply(BigInteger.valueOf((10_000 - slippageBps).coerceAtLeast(1).toLong()))
            .divide(BigInteger.valueOf(10_000))
        val pathSymbols = buildList {
            add(symbolOf(tin))
            chosen.forEach { add(symbolOf(it.intermediateCurrency)) }
        }.joinToString(" → ")
        val feeLabel = chosen.joinToString("+") { "${it.fee / 10_000.0}%" }
        return V4Route(tin, chosen, amountIn, bestOut, minOut, "$pathSymbols (Uni v4 $feeLabel)")
    }

    suspend fun executeV4Swap(
        chain: ChainSpec,
        rpcUrl: String,
        privateKeyHex: String,
        wallet: String,
        route: V4Route
    ): EvmTxResult {
        val nativeIn = route.currencyIn == TradeAbi.ZERO
        if (!nativeIn) {
            val allowance = TradeAbi.words(
                rpc.ethCall(rpcUrl, route.currencyIn, TradeAbi.erc20Allowance(wallet, TradeAbi.PERMIT2)).getOrThrow()
            ).firstOrNull() ?: BigInteger.ZERO
            if (allowance < route.amountInWei) {
                val res = rpc.sendSignedTransaction(
                    chain, rpcUrl, privateKeyHex, wallet,
                    route.currencyIn, TradeAbi.erc20Approve(TradeAbi.PERMIT2, route.amountInWei)
                )
                if (res is EvmTxResult.Error) return res
            }
            val p2 = TradeAbi.words(
                rpc.ethCall(rpcUrl, TradeAbi.PERMIT2, TradeAbi.permit2Allowance(wallet, route.currencyIn, TradeAbi.UNIVERSAL_ROUTER)).getOrThrow()
            )
            val now = System.currentTimeMillis() / 1000
            if ((p2.getOrNull(0) ?: BigInteger.ZERO) < route.amountInWei || (p2.getOrNull(1)?.toLong() ?: 0L) < now + 120) {
                val res = rpc.sendSignedTransaction(
                    chain, rpcUrl, privateKeyHex, wallet,
                    TradeAbi.PERMIT2, TradeAbi.permit2Approve(route.currencyIn, TradeAbi.UNIVERSAL_ROUTER, route.amountInWei, now + 1800)
                )
                if (res is EvmTxResult.Error) return res
            }
        }
        val deadline = System.currentTimeMillis() / 1000 + 300
        val data = TradeAbi.buildPathSwapCalldata(route.currencyIn, route.hops, route.amountInWei, route.minOutWei, deadline)
        val value = if (nativeIn) route.amountInWei else BigInteger.ZERO
        rpc.ethCall(rpcUrl, TradeAbi.UNIVERSAL_ROUTER, data, wallet, value).getOrThrow()
        return rpc.sendSignedTransaction(chain, rpcUrl, privateKeyHex, wallet, TradeAbi.UNIVERSAL_ROUTER, data, value)
    }

    companion object {
        val HOOKLESS_TIERS = listOf(100 to 1, 500 to 10, 3000 to 60, 10_000 to 200, 2500 to 50, 50 to 1)
    }
}
