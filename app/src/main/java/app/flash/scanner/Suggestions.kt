package app.flash.scanner

import app.flash.crypto.ChainRegistry
import app.flash.data.FlashLenderSpec
import app.flash.data.ScanSizes

/** Pure suggestion logic: for a red deal, what would make it green, computed from live data only. */
object Suggestions {
    fun forDeal(
        deal: PairDeal,
        allDeals: List<PairDeal>,
        minNetUsd: Double,
        verifiedLenders: List<FlashLenderSpec>
    ): List<ScanSuggestion> {
        val out = mutableListOf<ScanSuggestion>()
        val best = deal.best
        if (best.netProfitUsd >= minNetUsd) return emptyList()

        // 1. A better size on the same route.
        deal.bySize.filter { it.netProfitUsd >= minNetUsd && it.sizeUsd != best.sizeUsd }
            .maxByOrNull { it.netProfitUsd }
            ?.let { out += ScanSuggestion.BetterSize(it.sizeUsd, it.netProfitUsd) }

        // 2. A different route (same size) that is already green.
        val alternatives = deal.bySize.groupBy { it.sizeUsd }.values.flatten()
            .filter { it.routeLabel != best.routeLabel && it.netProfitUsd >= minNetUsd }
        alternatives.maxByOrNull { it.netProfitUsd }?.let {
            out += ScanSuggestion.BetterRoute(it.routeLabel, it.sizeUsd, it.netProfitUsd)
        }

        // 3. A cheaper verified lender (zero-fee lenders beat a 5 bps lender).
        val cheaper = verifiedLenders
            .filter { it.feeBps != null && it.feeBps < (best.loanFeeBps ?: Int.MAX_VALUE) }
            .minByOrNull { it.feeBps ?: Int.MAX_VALUE }
        if (cheaper != null && cheaper.feeBps != null && best.loanFeeBps != null && best.loanFeeBps > 0) {
            val saved = best.loanFeeUsd * ((best.loanFeeBps - cheaper.feeBps).toDouble() / best.loanFeeBps)
            val netWithCheaper = best.netProfitUsd + saved
            if (netWithCheaper >= minNetUsd && netWithCheaper > best.netProfitUsd + 1e-9) {
                out += ScanSuggestion.CheaperLender(cheaper.name, cheaper.feeBps, netWithCheaper)
            }
        }

        // 4. Wait for a lower gas price.
        val currentGwei = gweiFromGasNote(best.gasNote)
        if (currentGwei != null && currentGwei > 0.0 && best.gasUsd > 0.0) {
            val withoutGas = best.netProfitUsd + best.gasUsd
            if (withoutGas >= minNetUsd) {
                // net(g) = withoutGas - gasUsd * (g / currentGwei) >= minNet
                val target = currentGwei * (withoutGas - minNetUsd) / best.gasUsd
                if (target > 0.0 && target < currentGwei) {
                    out += ScanSuggestion.WaitForGas(target, minNetUsd)
                }
            }
        }

        // 5. The same pair on another chain that is already green.
        val other = allDeals
            .filter { it.chainId != deal.chainId && it.pairLabel == deal.pairLabel && it.best.netProfitUsd >= minNetUsd }
            .maxByOrNull { it.best.netProfitUsd }
        if (other != null) {
            out += ScanSuggestion.OtherChain(other.chainId, ChainRegistry.chainById(other.chainId).name, other.best.netProfitUsd)
        }

        // 6. A route on another chain with a similar pair (stables compose across chains only by symbol match).
        if (other == null) {
            val similar = allDeals
                .filter { it.chainId != deal.chainId && it.isGreen && it.tokenInSymbol == deal.tokenInSymbol }
                .maxByOrNull { it.best.netProfitUsd }
            if (similar != null) {
                out += ScanSuggestion.OtherChain(similar.chainId, ChainRegistry.chainById(similar.chainId).name, similar.best.netProfitUsd)
            }
        }
        return out.take(5)
    }

    private fun gweiFromGasNote(note: String): Double? {
        val m = Regex("eth_gasPrice ([0-9.]+) gwei").find(note) ?: return null
        return m.groupValues.getOrNull(1)?.toDoubleOrNull()
    }
}
