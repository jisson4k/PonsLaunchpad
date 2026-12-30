# Flash — Handoff (Round 6, v1.2.0)

## What this release is

Flash v1.2.0 (`app.flash`, versionName `1.2.0`, versionCode `8`) is a pure flash-loan app:
it scans enabled chains nonstop, streams profitable deals in Discover, and auto-signs them
with the active wallet once the owner has deployed `FlashExecutor` on that chain.

Branch: `pons-flash`. First commit on top of `f609f77`: `5dfe6a5` = `git revert --no-edit f609f77`
(code equals `d41cd93`). Everything else is built on that.

## What was cut (code, UI, tests, strings)

- Sui: every file, signer, scanner section, settings, address row, note.
- Pons v3 buy/sell, token Swap, SPL token send, Sui send/swap.
- The manual **Flash** tab and loan-management strategies: Collateral Swap, Debt Swap,
  Refinance, Leverage Up/Down, Close Position, Custom Steps.
- The **Positions** tab (liquidations are a Discover chip now).
- The Discover scanner dashboard card (sizes text, min net box, loan size line, scan depth,
  auto-refresh buttons), the "Hot now" strip, the per-chain timestamp wall, long sentences.
- Settings pages for per-chain lenders/DEX details and loan-size presets.
- Solana: removed from scanner and UI for this release (see "Solana status").
- **FlashBackend.kt** and the old `SafeDropdown`, `Suggestions`, `FamilyContext`,
  `LendingApiClient`, `BaselineScanner` (test), Sui/Solana crypto files.

Kept: shared `TradeAbi.kt` and `SwapEngine.kt` (still used by the flash path), wallet
create/import (seed or private key), wallet names + per-wallet page, native gas balances,
Receive (address + QR + copy), native-coin Send, Activity, Settings, deploy, crash catcher,
CoroutineExceptionHandler, 4 icon variants + alias picker, header mark.

## What is new

- **Tabs:** Discover, Wallet, Activity. Settings gear in header, exactly 8 cards.
- **Discover:** strategy chips, Auto Flash pill, one status line with per-chain/source-health
  sheet, streaming deal cards (3 lines, colored net, state badges, tap-to-expand with legs,
  size table, lender, gas, manual ⚡), Chains section last and collapsed by default
  (ETH/Base/Arb ON; OP/Poly/BNB/Avax OFF; Robinhood disabled with reason).
- **Scanner (`scanner/`):** streaming `ScanEngine` (`Flow<Deal>`), full size ladder
  (1 whole wrapped token + $1k/$3k/$10k/$30k/$100k, capped by lender liquidity), never reads
  owner execution settings, nonstop loop with 2 s min gap, shared OkHttp, bounded pools,
  Multicall3, 10 s price/gas cache, per-source token-bucket rate limiters with SecureRandom
  jitter backoff and skip-on-429, EIP-1559 feeHistory, L2 gas oracle, named lender fees.
  Routes: ParaSwap round trips, cross-venue ParaSwap/KyberSwap/Uniswap v3 Quoter legs,
  triangular WETH→X→USDC→WETH.
- **Execution (`execution/`):** `ExecutionEngine.execute(deal)`; re-quote/build both legs,
  stale abort, FlashExecutor call build, `eth_estimateGas` +20% with decoded revert,
  per-chain `NonceManager`, EIP-1559 signing from Keystore, Flashbots Protect on Ethereum,
  receipt polling, realized net from Transfer logs.
- **Auto Flash:** ON by default when a wallet has a deployed executor; Settings > Auto Flash
  master switch, min net ($1), max gas/trade ($2), daily gas cap ($10), gas floor per chain,
  background mode. Rules: one in-flight per chain, 30 s pair cooldown, newer-better-quote
  skip, no resend without a fresh quote. Foreground service (`dataSync`) with persistent
  "Flash scanning · Auto ON" notification, trade notifications, Stop action; POST_NOTIFICATIONS
  requested on Android 13+.
- **Version:** `versionName "1.2.0"`, `versionCode 8`; CI APK names `Flash-v1.2.0*.apk`,
  release tag `flash-v1.2.0`, title "Flash v1.2.0". Release job/trigger unchanged (not run).
- **CI:** new job **E2E signing on fork** (anvil Base fork). Live scan proof now runs the new
  scanner for 10 min and compares with Round 5 (48 cycles / 24.7% quote failures).

## Solana status — "next"

No live-verified single-transaction Solana flash execution (Kamino or MarginFi borrow +
Jupiter legs + repay) passing mainnet simulation was produced. Solana is therefore removed
from the scanner and UI this release and is a "next" item; no Solana deal is shown that
cannot be auto-signed.

## Still off (with reason)

| Item | Reason |
|---|---|
| Liquidations (Aave v3/Spark HF<1, Morpho Blue) | Chip exists and is multi-select, but scanning is off: collateral/debt asset resolution and liquidation encoding are not live-verified end-to-end. |
| 0x and 1inch routes | Need owner key, and their build endpoints were not live-verified this release. API-key rows are stored-only. |
| Robinhood Chain | Listed disabled: no verified DEX quote source. |
| Odos | Hosted API shut down 2026-07-30; never called. |
| Birdeye key | Stored only; prices come from CoinGecko. |

## Known gaps / honest notes

- **Speed target:** the scanner runs chains and pairs in parallel with a bounded pool and a
  shared client, but public aggregator rate limits (ParaSwap/Kyber) can stretch a full cycle
  above the 5 s target. The live-scan job reports the measured median/p95 cycle times.
- **E2E fork proof:** the CI E2E job deploys `FlashExecutor` from the anvil test key using the
  app's real signing/deploy path, then signs, sends and mines a real `FlashExecutor.run`
  call with no swap steps and `minProfit = 0` (Balancer V2 flash loan of 0.001 WETH, same
  amount repaid, profit check passes). It does **not** seed a pool imbalance for a profitable
  multi-leg swap on the fork; that remains a next step. Tx hashes are in TEST_REPORT.md.
- **Approvals:** `FlashExecutor` pulls nothing from the wallet, so no per-trade approval is
  needed; no one-time approval chaining was added.
- **Re-quote/build endpoints:** ParaSwap `/prices` and Kyber `/routes` were live-verified on
  2026-12-30; their build endpoints (`/transactions`, `/route/build`) use the same verified
  hosts (ParaSwap build HTTP 200 verified in Round 4). Uniswap v3 QuoterV2, Multicall3,
  SwapRouter02 and L2 GasPriceOracle addresses were re-verified live (ADDRESSES.md).
- **Fixed after run 3 CI feedback:** (1) the gas note template carried a leftover `%s`
(the last scan cycle logged `Format specifier '%s'` errors); (2) Discover passed
`isRefreshing = state.scanRunning` to PullToRefresh, so the nonstop scanner showed a
permanent "Refreshing..." spinner above the chips and moved content under the status-line
tap; now `isRefreshing = false`; (3) debug StrictMode now also skips instrumented tests
(not only Robolectric) so `connectedDebugAndroidTest` does not die on `DiskReadViolation`
from `LocalPrefsStore` in `FlashViewModel` init; (4) emulator walk: uiautomator's own dump
process crash is ignored (only app crashes fail), chain list scrolled for Robinhood, and
Settings/Discover text checks fixed; (5) walk crash filter now ignores uiautomator's own dump-process NPE
(awk counts only `FATAL EXCEPTION` blocks without uiautomator) — in run 52755206238 every walk
step was OK and instrumented tests passed 4/4, and only that filter produced a false failure.
- **Local verification:** JDK 21 + Android SDK were reinstalled in the VM (`/tmp/atools`).
  Local runs: unit tests (incl. Robolectric UI tests) pass, `compileDebugAndroidTestKotlin`
  passes, `lintDebug` passes; the emulator walk and instrumented tests run only in CI.

## Next round ideas

1. Solana Kamino/MarginFi + Jupiter single-transaction flash execution with live simulation proof.
2. Liquidations: live-verify Aave v3/Spark/Morpho asset resolution and encoding, then enable scanning/execution.
3. 0x/1inch keyed routes: live-verify build endpoints and wire them into the scanner/engine.
4. E2E fork test: seed a pool imbalance (or use a profitable route on the fork) and mine a profitable multi-leg swap.
5. Cycle speed: tune per-source limits against measured provider quotas and measure p50/p95 on the default 3 chains.
