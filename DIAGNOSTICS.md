<!-- Flash v1.5.0 · CI run 53160229368 -->
# Flash v1.5.0 — Diagnostics (run 53160229368)

Run: https://github.com/jisson4k/PonsLaunchpad/actions/runs/53160229368

## Green rate and landed rate
- Verified greens found in the live-scan window: 0
- Verified greens executed on pinned anvil forks and landed with real profit: 0 / 0
- Contract matrix / forced-profit proof: proof/matrix.md and proof/forced-profit.md (Ethereum, Base, Arbitrum)
- Scan cycles measured: 341

## Speed (live scanner quote rows)
- Quote time p50 1923 ms · p95 10336 ms (per chain pipeline timings in proof/speed.md)

## Top reasons greens disappeared
- Candidate rows are re-verified with the exact executor tx at the latest block before they turn green (W1.1). Failed re-quotes/simulations keep their one-line reason on the card (W1.6).
- Reported reasons are in proof/trades.jsonl (revert_reason) and proof/live-scan-summary.md (fork errors).
- Live scan best deal: base USDC/WETH $1 net -$0.0545 (-545.11 bps) via Uniswap v3 round trip.

## Top revert reasons
- See proof/trades.jsonl `revert_reason` and `eth_call_reason` fields for every green.
- Safety cases (minProfit, non-owner, bad offset, zero balance, router not allowed) are covered by contracts/test/FlashExecutor.t.sol in proof/matrix.md.

## Best near-misses and what would make them green
- See proof/near-miss.md (top 10 by net bps with the $ gap needed and gas).
- eth USDT/USDC $100k via Kyber→Uniswap v3 net -$1.0924 (-0.11 bps); needs $1.10 more or lower gas.
- arb USDC/USDT $10k via Kyber→Uniswap v3 net -$0.4972 (-0.50 bps); needs $0.51 more or lower gas.

## Next concrete improvements
1. Keep widening verified Uniswap v3 fee tiers/pools per chain and prefer fork-reproducible pure on-chain routes.
2. Add more liquid token pairs to the rotation so every cycle covers more venues inside the L2 deadline.
3. Tune scanner gas model to the measured estimateGas values from proof/speed.md.
4. Watch the near-miss list each run and add any missing verified pools or lower-gas swap paths.
5. Fix Arbitrum forced-green: cap must not delete deals (done in this WIP); decode eth_call revert reason and confirm executor deployed on fork (diagnostics added).
