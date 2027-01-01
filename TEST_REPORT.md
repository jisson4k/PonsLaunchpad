# Flash — Test Report (Round 8, v1.4.0)

Date: 2027-01-01 · branch `pons-flash` · package `app.flash` · versionName `1.4.0` · versionCode `21`.
Code commit under test: `e0850da` (CI run: https://github.com/jisson4k/PonsLaunchpad/actions/runs/53082044144).
All jobs green on this commit. The final `[release]` commit on top changes only docs and the
release commit message; CI re-runs every job on that commit.

## CI jobs (run 53082044144)

| Job | Result | Notes |
|---|---|---|
| Foundry build + fork tests + gas report | success | `forge build` + fork tests on Ethereum, Base, Arbitrum; gas-report artifact. Full-balance 2-leg/3-leg forks, mixed DEX, each loan asset, `exactInput` offset, validation, `minProfit` revert, old-executor compat. |
| E2E signing + profitable trade on fork (Base anvil) | success | `E2ESigningForkTest`, `ExecutorDiscoveryForkTest`, `E2EProfitableTradeForkTest` (skew pool → real scanner green → real pipeline profit + pinned-fork execution of the same green). |
| Unit tests + lint + debug & signed release APKs | success | All unit tests (JVM + Robolectric) pass, `lintDebug` clean, debug APK, unminified release baseline, signed R8 release APK, signature verify, APK sizes. |
| Live scan + green execution proof (up to 60 min, live endpoints) | success | Real scanner on eth/base/arb, stops after 10 unique greens; every green gets a live-state `eth_call` simulation with state override and an anvil-fork pinned-block execution with receipt + wallet profit; top-10 near-miss table in $ and bps; cycle and quote p50/p95. scan-proof artifact. |
| Soak test (30 min nonstop scan, no gap > 15 s, memory flat) | success | 30-minute nonstop scan; no crash, max gap ≤ 15 s, memory growth ≤ 64 MB. soak-proof artifact. |
| Emulator check (signed release APK) + Compose UI tests (API 30) | success | Signed release APK on API 30 emulator, `ci/emulator_check.sh`, connected Compose UI tests. emulator-out artifact. |

## Test counts

- **Unit tests (JVM + Robolectric):** all pass (0 failed). Includes Round4LogicTest, Round7LogicTest,
  Round8LogicTest, Phase2LogicTest, Phase4LogicTest, ExecutionLogicTest, ScannerLogicTest,
  FlashAbiTest, FlashStrategyBuilderTest, MultiChainSignerTest, PonsFlashRobolectricUiTest,
  DealCardUiTest. Env-gated: LiveScanProofTest (live-scan job), E2ESigningForkTest,
  ExecutorDiscoveryForkTest, E2EProfitableTradeForkTest, ExecutionMatrixForkTest, AutoFlashForkTest
  (e2e-fork / live-scan jobs).
- **Contract tests (Foundry):** fork tests on Ethereum/Base/Arbitrum + gas report (foundry-gas-report artifact).
- **E2E fork tests:** 3/3 on Base anvil fork (e2e-proof artifact).
- **Live scan proof:** 1/1 (scan-proof artifact).
- **Soak test:** 1/1 (soak-proof artifact).
- **Instrumented UI tests (API 30 emulator):** pass (emulator-out artifact).

## APK sizes

See release-apk artifact (`Flash-v1.4.0.apk`, `Flash-v1.4.0-nor8.apk`, `apk-sizes.txt`) and
debug-apk artifact (`Flash-v1.4.0-debug.apk`) from run 53082044144.

## E2E signing on fork — Base anvil fork (run 53082044144, `e2e-proof` artifact)

A1 executor rediscovery + deploy + `run` signing/receipt proven on a Base anvil fork, plus the
E2EProfitableTradeForkTest seeds a profitable multi-leg swap (skew pool → real scanner green →
real pipeline profit + pinned-fork execution of the same green). See e2e-proof artifact for tx hashes.

## Live scan proof — up to 60 min, live endpoints (run 53082044144, `scan-proof` artifact)

Real scanner on eth/base/arb, stops after 10 unique greens. Every green gets a live-state
`eth_call` simulation with state override and an anvil-fork pinned-block execution with receipt
and wallet profit measurement. Top-10 near-misses by net bps. Cycle and quote p50/p95.
See scan-proof/summary.md in the scan-proof artifact.

## Soak (run 53082044144, `soak-proof` artifact)

30-minute nonstop scan; no crash, max gap ≤ 15 s, memory growth ≤ 64 MB. See soak-proof/soak-proof.md.

## Emulator (run 53082044144, `emulator-out` artifact)

Signed release APK installed and launched on API 30 emulator; `ci/emulator_check.sh` all checks OK;
connected Compose UI tests pass. No app FATAL EXCEPTION, no ANR.

## Still off / not covered

- 0x/1inch routes remain off (need key, endpoints not live-verified); Robinhood Chain disabled;
  no Solana/Sui; liquidations removed earlier.
- Mixed-route greens on pinned forks may revert because aggregator calldata is built from a live
  off-chain quote; pure Uniswap v3 greens are proven end-to-end by E2EProfitableTradeForkTest.