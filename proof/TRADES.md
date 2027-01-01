<!-- Flash v1.5.0 · CI run 53160229368 · job live scan -->
# Live verified greens and fork trades (Flash v1.5.0, run 53160229368)

Generated: 2027-01-01T16:57:06Z · window 3600.3 s · verified greens: 0 · fork landed: 0

| Chain | Block | Pair | Size | Route | DEXes | Ladder nets ($) | Expected net $ (bps) | eth_call | Fork tx | Receipt | Real profit $ | Gas used | Expected vs real |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
# Live scan proof (Flash v1.5.0 scanner, live endpoints)

- Window requested: 3600 s; actual: 3600.3 s
- Cycles: 341 · avg 10.56 s · median 10.85 s · p95 13.70 s
- Quote time per route row: p50 1923 ms · p95 10336 ms
- Quotes requested: 17453 · failed: 601 (3.4%)
- Source health issues by cycle: kyber: 316 cycles, paraswap: 210 cycles, uni: 50 cycles
- Green pairs found (net > \$0.00): 0
- Best deal ever: base USDC/WETH $1 net $-0.0545 (-545.11 bps) via Uniswap v3 round trip (Uniswap v3)

## Green deals found (net > \$0), scanner + simulations + fork execution

No green deal (net > \$0) was found in this window. Nothing is fabricated; the near-miss table below lists the closest live deals.

## Near-miss deals (top 10 by net, not green)

| Chain | Pair | Size | Route | DEXes | Net (\$) | Net (bps) | Gross | Gas | Dust |
|---|---|---|---|---|---|---|---|---|---|
| eth | USDT/USDC | $100,000 | Kyber → Uniswap v3 | kyber → uni | -1.092369 | -0.11 | -0.956696 | 0.135673 | 0.000000 |
| eth | USDT/USDC | $100,000 | ParaSwap → Uniswap v3 | paraswap → uni | -1.098489 | -0.11 | -0.900026 | 0.198463 | 0.000000 |
| eth | USDT/USDC | $30,000 | Kyber → Uniswap v3 | kyber → uni | -0.419941 | -0.14 | -0.284268 | 0.135673 | 0.000000 |
| eth | USDT/USDC | $30,000 | ParaSwap → Uniswap v3 | paraswap → uni | -0.481796 | -0.16 | -0.283333 | 0.198463 | 0.000000 |
| eth | USDT/USDC | $10,000 | ParaSwap → Uniswap v3 | paraswap → uni | -0.330542 | -0.33 | -0.132079 | 0.198463 | 0.000000 |
| eth | WETH/USDC | $1,615.01 | Kyber → Uniswap v3 | kyber → uni | -0.064898 | -0.40 | 0.053768 | 0.118666 | 0.000000 |
| eth | USDT/USDC | $10,000 | Kyber → Uniswap v3 | kyber → uni | -0.433835 | -0.43 | -0.188501 | 0.245334 | 0.000000 |
| eth | WETH/USDC | $3,000 | Kyber → Uniswap v3 | kyber → uni | -0.143661 | -0.48 | -0.024995 | 0.118666 | 0.000000 |
| arb | USDC/USDT | $10,000 | Kyber → Uniswap v3 | kyber → uni | -0.497163 | -0.50 | -0.423606 | 0.073557 | 0.000000 |
| arb | USDC/USDT | $10,000 | ParaSwap → Uniswap v3 | paraswap → uni | -0.525808 | -0.53 | -0.452165 | 0.073643 | 0.000000 |

## Closest-to-green deals at the end of the window

| Chain | Pair | Size | Route | Net |
|---|---|---|---|---|
| arb | USDC/WETH | $1 | Uniswap v3 round trip | $-0.0583 |
| eth | USDC/WETH | $1 | Uniswap v3 round trip | $-0.1569 |
| base | WETH/USDC | $1,000 | Uniswap v3 round trip | $-0.8805 |

## Notes and errors (last cycle)
