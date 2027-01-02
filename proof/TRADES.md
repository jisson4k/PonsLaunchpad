<!-- Flash v1.5.0 · CI run 53222959993 · job live scan -->
# Live verified greens and fork trades (Flash v1.5.0, run 53222959993)

Generated: 2027-01-02T01:53:26Z · window 3601.3 s · verified greens: 0 · fork landed: 0

| Chain | Block | Pair | Size | Route | DEXes | Ladder nets ($) | Expected net $ (bps) | eth_call | Fork tx | Receipt | Real profit $ | Gas used | Expected vs real |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
# Live scan proof (Flash v1.5.0 scanner, live endpoints)

- Window requested: 3600 s; actual: 3601.3 s
- Cycles: 343 · avg 10.50 s · median 10.84 s · p95 13.55 s
- Quote time per route row: p50 1786 ms · p95 10201 ms
- Quotes requested: 17432 · failed: 651 (3.7%)
- Source health issues by cycle: kyber: 315 cycles, paraswap: 216 cycles, uni: 67 cycles
- Green pairs found (net > \$0.00): 0
- Best deal ever: eth WETH/USDC $1,545.82 net $0.192 (1.24 bps) via ParaSwap → Uniswap v3 (ParaSwap + Uniswap v3)

## Green deals found (net > \$0), scanner + simulations + fork execution

No green deal (net > \$0) was found in this window. Nothing is fabricated; the near-miss table below lists the closest live deals.

## Near-miss deals (top 10 by net, not green)

| Chain | Pair | Size | Route | DEXes | Net (\$) | Net (bps) | Gross | Gas | Dust |
|---|---|---|---|---|---|---|---|---|---|
| eth | WETH/USDC | $1,545.82 | ParaSwap → Uniswap v3 | paraswap → uni | 0.191997 | 1.24 | 0.387126 | 0.195128 | 0.000000 |
| arb | USDC/USDT | $10,000 | ParaSwap → Uniswap v3 | paraswap → uni | -0.255102 | -0.26 | -0.184580 | 0.070522 | 0.000000 |
| eth | USDC/USDT | $30,000 | ParaSwap → Uniswap v3 | paraswap → uni | -0.988012 | -0.33 | -0.772833 | 0.215179 | 0.000000 |
| eth | USDC/USDT | $100,000 | ParaSwap → Uniswap v3 | paraswap → uni | -3.401106 | -0.34 | -3.185927 | 0.215179 | 0.000000 |
| eth | USDC/USDT | $10,000 | ParaSwap → Uniswap v3 | paraswap → uni | -0.340205 | -0.34 | -0.125026 | 0.215179 | 0.000000 |
| arb | USDC/USDT | $3,000 | ParaSwap → Uniswap v3 | paraswap → uni | -0.126505 | -0.42 | -0.055983 | 0.070522 | 0.000000 |
| eth | USDC/USDT | $3,000 | ParaSwap → Uniswap v3 | paraswap → uni | -0.168270 | -0.56 | 0.046909 | 0.215179 | 0.000000 |
| eth | WETH/USDC | $3,000 | Kyber → Uniswap v3 | kyber → uni | -0.257095 | -0.86 | -0.046854 | 0.210241 | 0.000000 |
| arb | USDC/USDT | $1,000 | ParaSwap → Uniswap v3 | paraswap → uni | -0.086183 | -0.86 | -0.015661 | 0.070522 | 0.000000 |
| eth | WETH/USDT | $1,535.69 | ParaSwap → Uniswap v3 | paraswap → uni | -0.171906 | -1.12 | 0.030024 | 0.201930 | 0.000000 |

## Closest-to-green deals at the end of the window

| Chain | Pair | Size | Route | Net |
|---|---|---|---|---|
| arb | USDC/USDT | $1 | Uniswap v3 round trip | $-0.0559 |
| eth | USDC/USDT | $1 | Uniswap v3 round trip | $-0.1713 |
| base | WETH/USDC | $1,000 | Uniswap v3 round trip | $-1.1781 |

## Notes and errors (last cycle)
