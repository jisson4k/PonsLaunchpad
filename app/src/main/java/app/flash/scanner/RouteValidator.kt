package app.flash.scanner

/**
 * Round 11 route rule (owner: "Never build same-pool round trips").
 *
 * A pool is identified by a pool id string that names the venue and the exact pool:
 *  - Uniswap v3: "uni:<feeTier>" (different fee tiers of the same pair are different pools)
 *  - Uniswap v2 / Sushi / Pancake v2 / BaseSwap: "v2:<venueId>:<tokenA>|<tokenB>" (sorted pair)
 *  - Curve / Solidly / Balancer: their pool id when added by the venue graph
 *  - off-chain aggregators: the source id (an aggregator quote may route itself, so a
 *    same-aggregator round trip is never trusted as two different pools)
 *
 * Two-leg routes must use two different pools. Triangles must use three different pools
 * (which automatically gives at least two distinct pools).
 */
object RouteValidator {
    fun twoLegValid(buyPoolId: String, sellPoolId: String): Boolean =
        buyPoolId.isNotBlank() && sellPoolId.isNotBlank() && buyPoolId != sellPoolId

    fun triangularValid(legPoolIds: List<String>): Boolean {
        if (legPoolIds.size != 3) return false
        if (legPoolIds.any { it.isBlank() }) return false
        // No leg may hit a pool another leg already used.
        return legPoolIds.distinct().size == 3
    }

    /** Stable pair-based id for a constant-product venue pair. */
    fun v2PoolId(venueId: String, tokenA: String, tokenB: String): String {
        val a = tokenA.lowercase()
        val b = tokenB.lowercase()
        return "v2:$venueId:" + if (a <= b) "$a|$b" else "$b|$a"
    }

    fun uniPoolId(feeTier: Int, tokenA: String, tokenB: String): String {
        val a = tokenA.lowercase()
        val b = tokenB.lowercase()
        return "uni:$feeTier:" + if (a <= b) "$a|$b" else "$b|$a"
    }
}
