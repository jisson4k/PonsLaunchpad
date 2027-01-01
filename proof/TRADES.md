<!-- Flash v1.5.0 · CI run 53207878139 · job live scan -->
# Live verified greens and fork trades (Flash v1.5.0, run 53207878139)

Generated: 2027-01-01T23:33:51Z · window 3609.2 s · verified greens: 0 · fork landed: 0

| Chain | Block | Pair | Size | Route | DEXes | Ladder nets ($) | Expected net $ (bps) | eth_call | Fork tx | Receipt | Real profit $ | Gas used | Expected vs real |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
# Live scan proof (Flash v1.5.0 scanner, live endpoints)

- Window requested: 3600 s; actual: 3609.2 s
- Cycles: 348 · avg 10.37 s · median 10.59 s · p95 12.72 s
- Quote time per route row: p50 1815 ms · p95 9901 ms
- Quotes requested: 17621 · failed: 652 (3.7%)
- Source health issues by cycle: kyber: 323 cycles, paraswap: 222 cycles, uni: 63 cycles
- Green pairs found (net > \$0.00): 0
- Best deal ever: eth WETH/USDC/USDT $3,000 net $6.8433 (22.81 bps) via ParaSwap loop (ParaSwap)

## Green deals found (net > \$0), scanner + simulations + fork execution

No green deal (net > \$0) was found in this window. Nothing is fabricated; the near-miss table below lists the closest live deals.

## Near-miss deals (top 10 by net, not green)

| Chain | Pair | Size | Route | DEXes | Net (\$) | Net (bps) | Gross | Gas | Dust |
|---|---|---|---|---|---|---|---|---|---|
| eth | WETH/USDC/USDT | $1,000 | ParaSwap loop | paraswap → paraswap → paraswap | 2.474756 | 24.75 | 4.820497 | 0.346335 | 1.999406 |
| eth | WETH/USDC/USDT | $3,000 | ParaSwap loop | paraswap → paraswap → paraswap | 6.843338 | 22.81 | 13.184744 | 0.346335 | 5.995070 |
| eth | USDT/WETH | $1,000 | Kyber → Uniswap v3 | kyber → uni | 1.822531 | 18.23 | 2.023758 | 0.201227 | 0.000000 |
| eth | WETH/USDT | $1,551.95 | ParaSwap → Uniswap v3 | paraswap → uni | 2.579583 | 16.62 | 2.811644 | 0.232062 | 0.000000 |
| eth | WETH/USDC/USDT | $1,551.95 | ParaSwap loop | paraswap → paraswap → paraswap | 1.078563 | 6.95 | 4.524261 | 0.346335 | 3.099363 |
| eth | USDT/USDC | $3,000 | ParaSwap → Uniswap v3 | paraswap → uni | 1.564720 | 5.22 | 1.782878 | 0.218158 | 0.000000 |
| eth | USDT/USDC | $1,000 | ParaSwap → Uniswap v3 | paraswap → uni | 0.426447 | 4.26 | 0.644605 | 0.218158 | 0.000000 |
| eth | WETH/USDC | $1,561.03 | ParaSwap → Uniswap v3 | paraswap → uni | 0.497143 | 3.18 | 0.724164 | 0.227021 | 0.000000 |
| eth | USDT/WETH | $30,000 | Kyber → Uniswap v3 | kyber → uni | 3.025934 | 1.01 | 3.227161 | 0.201227 | 0.000000 |
| eth | USDC/WETH | $3,000 | ParaSwap → Uniswap v3 | paraswap → uni | 0.003733 | 0.01 | 0.201582 | 0.197849 | 0.000000 |

## Closest-to-green deals at the end of the window

| Chain | Pair | Size | Route | Net |
|---|---|---|---|---|
| base | USDC/WETH | $1 | Uniswap v3 round trip | $-0.053 |
| arb | USDT/USDC/WETH | $1 | Uniswap v3 loop | $-0.0889 |
| eth | USDT/USDC/WETH | $1 | Uniswap v3 loop | $-0.2685 |

## Notes and errors (last cycle)
