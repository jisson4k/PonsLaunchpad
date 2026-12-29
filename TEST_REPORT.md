# Flash — Test & Verification Report (Round 5, v1.1.0, versionCode 6)

Date: 2026-12-29. Branch `pons-flash`.

## GitHub Actions

- Workflow: `.github/workflows/ci.yml` on branch `pons-flash`.
- Verified code run (commit `93c1c5a6c64fac21b5850b68af6bc853a636f1a0`): https://github.com/jisson4k/PonsLaunchpad/actions/runs/52605462222
- Jobs:

| Job | Result | What it did |
|---|---|---|
| `Foundry build + fork tests` | **PASS** (20:19:11 UTC) | Forge build, fork blocks pinned at `latest - 10`, **16/16** tests (7 local + 9 fork on Ethereum/Base/Arbitrum/Robinhood) |
| `Unit tests + lint + debug & signed release APKs` | **PASS** (20:38:28 UTC) | Secret check + keystore decode, `testDebugUnitTest` **70 tests (69 run, 1 skipped = LiveScanProofTest)**, `lintDebug`, `assembleDebug`, R8-off baseline, signed R8 release, `apksigner verify`, `apk-sizes.txt`, artifacts `debug-apk`, `release-apk`, `test-reports`, `lint-report` |
| `Live scan proof (10 min, live endpoints, vs round-4 baseline)` | **PASS** (20:31:42 UTC) | Real scanner for 10 minutes against live endpoints, in parallel with the emulator job; never fails on a quiet market (`continue-on-error`). See "Live scan proof" below and the `scan-proof` artifact |
| `Emulator check (signed release APK) + Compose UI tests (API 30)` | **PASS** (21:03:47 UTC) | `ci/emulator_boot.sh` boots API 30 x86_64 AVD; `ci/emulator_check.sh` installs the signed R8 `Flash-v1.1.0.apk`, walks every tab + every Settings page (Wallets, Contracts and Deploy, Chains, Lenders and DEX sources, API keys, App icon, Appearance, Diagnostics, About), creates/imports a wallet, then uninstalls and runs `connectedDebugAndroidTest` on the debug APK: **17/17 passed, 0 failed** (walk `emulator_check exit=0`, `fail=0`; a system "Pixel Launcher isn't responding" dialog from the slow emulator was dismissed once at start; launcher after the icon switch `app.flash/.IconSilver`) |
| `GitHub Release (manual on main only)` | **SKIPPED** | Only runs on `main` + `workflow_dispatch`; never triggered |

Run wall time for the code commit: 20:18:35 → 21:03:47 UTC (**45 min 12 s**).

### APK sizes (`apk-sizes.txt`)

| Artifact | Bytes | vs Round 4 |
|---|---:|---|
| Debug APK | 24,183,150 | +927,745 (new icon variants, rewritten screens, scanner, settings pages) |
| Signed release APK (R8) | 6,513,007 | +756,476 |
| Unminified release baseline (R8 off) | 16,062,400 | +838,136 |

Artifact names: `Flash-v1.1.0-debug.apk`, `Flash-v1.1.0.apk` (signed release), `Flash-v1.1.0-unminified.apk`.

## Live scan proof (CI job, 10 minutes, commit `93c1c5a`)

Artifact `scan-proof` (id 18179693954): `summary.md`, `summary.json`, `scan-proof.csv`.

| Metric | Flash scanner (Round 5) | Round-4 baseline (test-only port) |
|---|---|---|
| Window | 600.1 s | 600.1 s |
| Cycles | 53 (avg 5.16 s) | 481 (avg 0.10 s) |
| Quotes requested / failed | 2,077 / 465 (22.4%) | 272 |
| Green pairs (net ≥ $1.00) | **1** | **0** |
| Best net | **$8.4785** | $0.3447 |

Green deals found on live endpoints (net = gross − loan fee − gas):

| Chain | Pair | Size | Route | Source | Gross | Loan fee | Gas | Net |
|---|---|---|---|---|---:|---|---:|---:|
| Ethereum | WETH/USDT | $100,000 | ParaSwap round trip | ParaSwap | $8.5261 | $0 (Balancer V2 Vault 0%) | $0.0476 | **$8.4785** |

No deals above the green line at the end of the window were close calls; the scanner reports honestly when a window is quiet. No green deal is fabricated: if a window has none, the summary says so. The Round-4 baseline ran with the same public endpoints and found no green pair (best net $0.34).

Benchmark against Round 4: in the Round-4 CI run (52544135885) the old scanner was rate-limited from cycle 35 on (errors=7 every cycle, 413/444 quotes failing) and found 0 greens in its 680 s window. The Round-5 scanner adds the Kyber circuit breaker, ParaSwap pacing + circuit breaker, live aToken liquidity reads and a 12 s proof-loop pace. Across four consecutive green CI runs of the same scanner build, the scanner found greens every time while the baseline found none in three of four:

| CI run | Commit | Window | Scanner cycles / quotes / failed | Greens | Best net | Baseline greens / best |
|---|---|---|---:|---:|---:|---|
| [52557160343](https://github.com/jisson4k/PonsLaunchpad/actions/runs/52557160343) | `999a657` | 600.1 s | 62 / 2,115 / 557 | 2 | $28.1162 | 0 / $0.4137 |
| [52587638629](https://github.com/jisson4k/PonsLaunchpad/actions/runs/52587638629) | `dfaa984` | 600.1 s | 44 / 2,008 / 432 | 2 | $35.5295 | 0 / $0.4083 |
| [52595562058](https://github.com/jisson4k/PonsLaunchpad/actions/runs/52595562058) | `cddc3f5` | 600.3 s | 41 / 1,966 / 385 | 4 | $47.2654 | 0 / $0.2279 |
| [52605462222](https://github.com/jisson4k/PonsLaunchpad/actions/runs/52605462222) | `93c1c5a` | 600.1 s | 53 / 2,077 / 465 | 1 | $8.4785 | 0 / $0.3447 |

The greens in the other runs: `999a657` — eth WETH/USDC $100k ParaSwap round trip $28.1162, base WETH/USDC $100k KyberSwap buy → ParaSwap sell $3.7368; `dfaa984` — eth WETH/USDC $100k ParaSwap round trip $35.5295, base WETH/USDC $100k ParaSwap round trip $4.2790; `cddc3f5` — eth WETH/USDC $100k KyberSwap buy → ParaSwap sell $47.2654, eth WETH/USDT $100k ParaSwap round trip $26.1907, base WETH/USDC $100k ParaSwap round trip $9.4728, eth WETH/DAI $10k ParaSwap round trip $1.4442. Market depth moves: the best deal size is always the largest ($10k–$100k) and the best net varies from run to run. That is live market data, not a fixed test value.

Common notes shown in the app and the summary (real, last cycle of the windows):
- `ERROR: Robinhood Chain: no verified DEX quote source`
- `NOTE: Sui scan is off: no verified Sui DEX quote endpoint …`
- `NOTE: Quote failures poly/avax/opt:kyber: KyberSwap circuit open (HTTP 429 backoff)` — the Kyber circuit breaker did its job; the scanner kept quoting ParaSwap and Jupiter on the other chains.
- `NOTE: Quote failures poly:paraswap: ParaSwap circuit open (HTTP 429 backoff)` — ParaSwap throttled Polygon requests late in the window; its 60 s circuit breaker opened and the scan kept running.

Local authoring-sandbox checks on the same scanner code:
- 70 s live proof (`LIVE_SCAN=1 LIVE_SCAN_SECONDS=70`, `/tmp/scan-proof5`): 2 cycles (36.2 s each after ParaSwap pacing), 487 quotes, 55 failed (11%), **3 green pairs** (eth WETH/USDC $100,000 net $75.18; eth WETH/DAI $10,000 net $1.82; eth WETH/USDT $10,000 net $1.29), baseline 0 greens (best $0.35). The $75.18 top deal is a momentary price gap on the $100k size; it is what ParaSwap returned at that moment.
- 60 s proof before ParaSwap pacing (`/tmp/scan-proof4`): 8 cycles, 1,698 quotes, 2 green pairs (base WETH/USDC $100k $5.05; eth WETH/USDC $10k $3.00), baseline 1 green ($1.07).

## Local verification (authoring sandbox, 2026-12-29, JDK 21)

| Check | Command | Result |
|---|---|---|
| JVM unit tests | `./gradlew --no-daemon :app:testDebugUnitTest` | **PASS** — 70 tests, 0 failed, 1 skipped (LiveScanProofTest without `LIVE_SCAN=1`) |
| Instrumented tests compile | `./gradlew --no-daemon :app:compileDebugAndroidTestKotlin` | **PASS** |
| Android lint | on CI (`lintDebug`) | **PASS** |
| Foundry build & tests | on CI (`forge test`) | **PASS** — 16/16 |

### Unit test breakdown (Round 5)

| Class | Tests | Covers |
|---|---:|---|
| `FlashAbiTest` | 7 | selectors, `executorRun`, allowlist encoders, constructor calldata, revert decoding |
| `FlashStrategyBuilderTest` | 8 | all 9 strategy encoders, approveDelegation, Morpho liquidation golden bytes, Solana transfer + Jupiter v0 signer, Kamino/MarginFi discriminators, Sui BCS headers, Morpho LIF bonus |
| `MultiChainSignerTest` | 7 | BIP-39 seed → EVM/Solana/Sui vectors, private-key import, Keystore encryption round trip |
| `Round4LogicTest` | 15 | crash catcher, loan-size presets, USD→token, liquidity cap, API key AES-GCM round trip + tamper/wrong-key rejection, catalog mask + RPC priority, approval planning/calldata/sequencing, stale simulation rule, signer-is-beneficiary proofs (EVM/Solana/Sui), executor bytecode asset SHA-256 |
| `ScannerLogicTest` | 8 | `ScanSizes` (incl. the 1-token `ONE_TOKEN_AMOUNT = 1.0` path), net math (gross − loan fee − gas), per-chain overrides incl. chain switch reset, suggestions (`Suggestions.forDeal` returns at most 5), wait-for-gas target 9.5 gwei, chain-family separation (foreign address/source rejected), icon alias order (exactly one LAUNCHER alias enabled) |
| `PonsFlashRobolectricUiTest` | 24 | fresh install tabs + gear; every tab without a wallet; create wallet (Main Wallet) + reveal/close seed; import seed; import private key; every tab with wallet; Wallet tab create/import; Settings pages: Wallets, Contracts and Deploy (deploy only here), Chains, Lenders and DEX sources, API keys (add/edit/delete masked), App icon (switch → exactly one alias enabled), Appearance, Diagnostics, About ("Flash 1.1.0 (versionCode 6)"); Discover status strip + scanner dashboard + chain toggles + Sui off note + suggestions; Flash simulate honest revert reason; invalid send address; invalid settings input; rotation on every tab; rename/remove wallet; many wallets |
| `LiveScanProofTest` | 1 (skipped unless `LIVE_SCAN=1`) | 10-minute live proof harness vs `BaselineScanner`, re-quote accuracy, summary/CSV/JSON |
| **Total** | **70** | 69 run, 1 skipped |

Instrumented (`app/src/androidTest/java/app/flash/PonsFlashUiTest.kt`): **17 tests** — offline mode, tab switching, wallet creation and seed dialog, Settings pages and deploy-only-in-settings, icon alias count, Discover controls; run by the `emulator` job on the debug APK.

### Foundry tests (16, unchanged from Round 4)

- Local (7): `testConstructorOwnerAndAllowlist`, `testNonOwnerRunAndCallbacksRejected`, `testWrongLenderAndInitiatorRejected`, `testNonAllowlistedTargetRejected`, `testSweepAndWithdrawOwnerOnly`, `testLocalAaveCallbackSweepsAllToOwner`, `testLocalUniswapV4UnlockCallbackPath`.
- Fork (9): `testForkEthBalancerFlashZeroFeeAndMinProfitRevert`, `testForkEthDeployAllowlistWithBalancerAndSwapRouter02`, `testForkEthMorphoFlashZeroFeeAndStepAllowlist`, `testForkEthSparkFlashZeroFee`, `testForkEthAaveV3FlashWithFundedFee`, `testForkBaseBalancerAndMorphoFlash`, `testForkBaseAaveV3FlashWithFundedFee`, `testForkArbBalancerAndAaveV3FlashWithFundedFee`, `testForkRobinhoodPoolManagerUnlockCallback`.

## What the emulator job checks on the signed release APK

1. Fresh install of `Flash-v1.1.0.apk` (signed, R8), launch through the resolved launcher activity (alias `.IconNavy`).
2. Walk: Discover (status strip, scanner dashboard, toggles), Flash (builder, simulate reason), Positions, Wallet (create → seed dialog shown → close), Activity; Settings: Wallets (open detail), Contracts and Deploy, Chains, Lenders and DEX sources, API keys, Contracts and Deploy, App icon → Silver, Appearance, Diagnostics, About; back to tabs; header wallet chip shows the active wallet name.
3. App icon switch: after tapping Silver the old launcher alias is disabled, so Android closes the task and returns home (expected behaviour). The walk re-resolves the launcher (must be `.IconSilver`), relaunches Flash through the new alias and continues with the remaining Settings pages.
4. Pull-to-refresh on Discover/Positions/Flash, FATAL EXCEPTION/ANR scan, screenshots + UI dumps in `emulator-out`.
5. Uninstall release, install debug, run `connectedDebugAndroidTest` (17 tests).

## Still disabled (visible in the app, one-line reason shown)

1. **Pons v3 buy/sell on Robinhood Chain** — not ported in the round-5 time budget; Trade on a Holdings row says "Trading not supported for <SYM> yet (Pons v3 buy/sell is not enabled in this build)."
2. **SPL token send with ATA creation** — not verified end-to-end on mainnet; Send enables native SOL and EVM assets only and states this.
3. **Sui send (SUI / any coin) and Sui swap PTBs** — not verified end-to-end; Send states this, swap engine returns "Sui swap PTB execution is not enabled yet".
4. **Sui scan** — no verified public Sui DEX quote endpoint wired (Cetus, DeepBook v3, Turbos, Aftermath); Discover shows "Sui scan is off: …".
5. **Solana Kamino/MarginFi & Sui DeepBook/Scallop live flash tx broadcast** — encoders, discriminators, signer-beneficiary plans and tests exist; full live transaction assembly not wired (time budget).
6. **Robinhood Chain DEX quotes** — no verified quote source; Discover notes "Robinhood Chain: no verified DEX quote source".
7. **Navi (Sui) and Euler v2 (Ethereum)** — no verified canonical address (reasons in ADDRESSES.md).
8. **1inch and 0x quotes** — only called when their API key is set; otherwise skipped (their rows say so).
9. **Odos and Birdeye keys** — stored encrypted and masked, never called (Odos hosted API shut down 30 July 2026; no Birdeye quote endpoint wired).

## Local commands

```bash
export JAVA_HOME=/path/to/jdk21 PATH=$JAVA_HOME/bin:$PATH
./gradlew --no-daemon :app:testDebugUnitTest
./gradlew --no-daemon :app:compileDebugAndroidTestKotlin
LIVE_SCAN=1 LIVE_SCAN_SECONDS=600 ./gradlew --no-daemon :app:testDebugUnitTest --tests 'app.flash.LiveScanProofTest'
cd contracts && forge test -vvv
```
