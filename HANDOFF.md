# Flash — Handoff (Round 8, v1.4.0)

## What this release is

Flash v1.4.0 (`app.flash`, versionName `1.4.0`, versionCode `21`) removes the 10 bps second-leg
haircut with full-balance executor steps, adds multi-asset loans, best DEX per leg, more loops,
faster block-driven sending, executor v2 discovery (with old-executor recognition and upgrade),
a scanner that stays smooth under the 12 s cycle deadline, and a full CI proof.

Branch: `pons-flash` only. Never merged to `main`; Pons Launcher untouched. A commit message
containing `[release]` triggers the release job, which publishes `flash-v1.4.0` as a prerelease
(never Latest).

## What changed in Round 8

### Contract (FlashExecutor v2)
- `Step` adds `bool useFullBalance` and `uint256 amountOffset`. With `useFullBalance`, the executor
  reads `balanceOf(address(this))` for `approveToken`, reverts `ZeroBalance()` on zero and
  `InvalidAmountOffset()` when the word does not fit, and writes that amount into the calldata word
  at `amountOffset` (Uniswap SwapRouter02 `exactInputSingle` **132**, `exactInput` **100**).
- Approvals are set to `type(uint256).max` once and reused (B6). `executorVersion()` returns 2.
- New run selector `0xe5f40d89`; old v1 run selector `0xba58b4a0`. Constructor, lender callbacks,
  allowlist, sweep and `minProfit` are unchanged.

### App
- `crypto/UniswapV3.kt`: fee tiers [100, 500, 3000, 10000], amountIn offsets 132/100,
  `exactInputData`, batched fee-tier quotes in the scanner (`EvmRpcClient.ethCallBatch`).
- `crypto/FlashAbi.kt`: new Step encoding/signature, version selector `executorVersion()`,
  `run` selector `0xe5f40d89`, new errors.
- `crypto/ExecutorDiscovery.kt`: v2 runtime hash `0xd90c8cf8…9a34`, PRIOR hash `0x3c674924…561b`
  (v1.3.0/v1.2.0), selector fallback, `version`/`isLegacy`/`versionLabel`. Settings shows the
  version per chain and offers **Upgrade executor** (sweep old balance, deploy v2 at the next
  nonce; never touches another wallet's executor).
- `execution/ExecutionMath.kt`, `FlashExecutionEngine.kt`: fresh per-leg quotes, full-balance
  Uniswap legs (no haircut, no dust), real dust for aggregator legs valued in the intermediate
  token's USD price, verified `minProfit`, stage timings (`quote_build`, `simulate`, `sign`,
  `send`, `receipt`, `quote_to_sent`), quote age ≤ 3 s at send, one re-quote retry on simulation
  failure.
- `scanner/FlashScanner.kt`: liquid token set (wrapped native + up to two stables), all ordered
  pairs and all ordered 3-token loops in a fair per-chain rotation (interleaved, one job per chain
  per cycle), best DEX per leg (buy best across sources, then sell best at that output; Uniswap V3
  sells full balance), batched fee-tier quotes, every row passes the sanity gates.
- Version 1.4.0 / 21 everywhere (build.gradle, Models, strings, tests, CI names/tag).
- Release job pins `--target "$GITHUB_SHA"` and publishes a prerelease.

## CI proof (GitHub Actions)

- `contracts`: `forge build`, pinned fork blocks, `forge test -vvv --gas-report` (2-leg/3-leg
  full-balance forks on ETH/Base/Arb, mixed DEX, each loan asset, leg-1-less, `exactInput` offset,
  validation, minProfit revert, old-executor compat), gas-report artifact.
- `e2e-fork`: Base anvil fork — `E2ESigningForkTest`, `ExecutorDiscoveryForkTest`,
  `E2EProfitableTradeForkTest` (skew pool → real scanner green → real pipeline profit + pinned-fork
  execution of the same green).
- `build`: all unit tests (JVM + Robolectric), `lintDebug`, debug APK, signed R8 release APK,
  signature verify, APK sizes.
- `live-scan`: up to 60 min live scan on eth/base/arb, stops after 10 unique greens; every green
  gets a live-state `eth_call` simulation with state override and an anvil-fork pinned-block
  execution with receipt + wallet profit; top-10 near-miss table in $ and bps; cycle and quote
  p50/p95.
- `soak`: 30-minute nonstop scan; asserts no crash, max gap ≤ 15 s, memory growth ≤ 64 MB.
- `emulator`: signed release APK on API 30 emulator, `ci/emulator_check.sh`, connected Compose UI
  tests.
- `release`: runs only after every job above is green on the `[release]` commit; publishes
  `flash-v1.4.0` as a prerelease with `Flash-v1.4.0.apk`, never Latest.

## Known limits (honest)

- Live-scan greens are usually mixed routes (ParaSwap → Uniswap v3). Executing a mixed route on a
  pinned fork can revert because the aggregator calldata is built from a live off-chain quote, not
  from the pinned block's pools; the proof records each attempt, its receipt/error and the wallet
  profit when it lands. Pure on-chain (Uniswap v3) greens are proven end-to-end by
  `E2EProfitableTradeForkTest` (scanner restricted to Uniswap v3 quotes with
  `ScanRequest.allowAggregators = false`, 1500 WETH pool skew, pipeline + pinned fork both land
  profit).
- Scanner jobs rotate per chain per cycle (pairs and 3-token loops over the liquid token set) so
  every cycle stays inside the 12 s deadline and the per-source rate limits; each cycle's deals are
  freshly quoted.
- 0x/1inch routes remain off (need key, endpoints not live-verified); Robinhood Chain disabled; no
  Solana/Sui; liquidations removed earlier.
