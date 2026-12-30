# Flash — Test Report (Round 6, v1.2.0)

Date: 2026-12-30 · branch `pons-flash` · package `app.flash` · versionName `1.2.0` · versionCode `8`.
Code commit under test: `33b2bc1468c14b446e6a4ea0df034d52ac4a7885`
(CI run: https://github.com/jisson4k/PonsLaunchpad/actions/runs/52755206238).
The final docs commit on top of it changes only `*.md` docs, `BUILD_STAMP.txt` and the CI walk's
crash-filter line; CI re-runs every job on that commit (results in the final report).

## CI jobs (run 52755206238)

| Job | Result | Notes |
|---|---|---|
| Foundry build + fork tests | success | `forge build` + 16 fork tests (`FlashExecutor.t.sol`: 7 local + 9 fork, recent fork blocks pinned). `FlashExecutor.sol` protections unchanged. |
| E2E signing on fork (Base anvil) | success | anvil fork of Base; deploy + `FlashExecutor.run` signed by the app's real signing path; tx hashes below. |
| Unit tests + lint + debug & signed release APKs | success | unit tests incl. Robolectric Compose UI tests, `lintDebug`, debug APK, unminified release baseline, signed R8 release APK, signature verify + APK sizes. |
| Live scan proof (10 min, live endpoints, vs round-5 baseline) | success | real scanner, live endpoints, nonstop loop, 600 s. |
| Emulator check (signed release APK) + Compose UI tests (API 30) | failed in run 52755206238 → fixed in CI script only | Walk steps all OK (see below) and `connectedDebugAndroidTest` 4/4 passed; the only failure was the walk's crash filter counting uiautomator's own API-30 dump-process NPE as an app crash. Filter rewritten in `ci/emulator_check.sh` with awk (only `FATAL EXCEPTION` blocks that do not mention uiautomator count). No app code changed. |
| GitHub Release flash-v1.2.0 | skipped (expected) | Release job only runs on `[release]` commit or manual dispatch; not run this round. |

## Test counts

- **Unit tests (JVM + Robolectric), 52 total / 50 run, 2 skipped (opt-in env):**
  Round4LogicTest 8, FlashAbiTest 7, FlashStrategyBuilderTest 5, MultiChainSignerTest 5,
  ScannerLogicTest 5, ExecutionLogicTest 6, PonsFlashRobolectricUiTest 12, DealCardUiTest 2;
  skipped: LiveScanProofTest 1 (runs in live-scan job), E2ESigningForkTest 1 (runs in e2e-fork job).
- **Instrumented UI tests (API 30 emulator):** `PonsFlashUiTest` 4/4 passed in run 52755206238
  (`BUILD SUCCESSFUL in 4m 42s`).
- **Contract tests (Foundry):** 16 tests in the contracts job (fork tests on Ethereum/Base/Arbitrum).
- **E2E fork test:** 1/1 (`E2ESigningForkTest`) in the e2e-fork job.
- **Live scan proof:** 1/1 (`LiveScanProofTest`).
- **Emulator walk (`ci/emulator_check.sh`):** every step OK in run 52755206238 — launch, 3 tabs,
  chips, Auto Flash pill, status line → "Scan status" sheet → Close, Chains collapsed by default →
  expanded (Ethereum/Base/Arbitrum One on, Robinhood Chain disabled "no verified quote source") →
  collapsed, Wallet empty state → Import or create → Create New → seed dialog Close → Receive +
  Gas balance + no cut features, Activity "No activity yet", Settings: all 8 cards, Contracts &
  Deploy shows "Deploy on all enabled chains", Auto Flash master switch, Back from every card,
  no app FATAL EXCEPTION, no ANR. Screenshots + UI dumps were uploaded as artifact `emulator-out`.

## APK sizes

| APK | Bytes | MiB |
|---|---|---|
| `Flash-v1.2.0.apk` (signed release, R8 on) | 6,342,115 | 6.05 |
| `Flash-v1.2.0-nor8.apk` (signed release, R8 off baseline) | 15,842,504 | 15.11 |

Debug APK (`debug-apk` artifact zip): 23,232,750 B zipped. Release artifact zip: 21,638,978 B.

## E2E signing on fork — tx hashes (run 52755206238, `e2e-proof` artifact)

- RPC: `http://127.0.0.1:8545` (chainId 8453, anvil fork of Base)
- From / owner: `0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266`
- FlashExecutor deployed at: `0xa28f15f9770eaa4f3cb31c415b7de6cfa5dab776`
- Deploy tx: `0x1838bda7e77adfeeea2040a0781d8b3d309c3d0055ca735322c4a98a037f8ae1` (block 77226812, statusOk=true)
- FlashExecutor.run tx: `0x0f365a6fdff4185eb08205b27f050ec1a5cbe78f3bb44e10c7c443962f1f0415` (block 77226813, statusOk=true, gasUsed=92256)
- Note: run mined success (Balancer V2 flash loan of 0.001 WETH, same amount repaid, `minProfit = 0`, no swap steps — see HANDOFF gaps).

## Live scan proof — 10 minutes, live endpoints (run 52755206238, `scan-proof` artifact)

| Metric | Round 6 (v1.2.0) | Round 5 baseline |
|---|---|---|
| Window | 600.7 s (requested 600 s) | 600 s |
| Cycles | **132** | 48 |
| Average cycle | 4.55 s | — |
| Median cycle | **3.29 s** | — |
| p95 cycle | **14.50 s** | — |
| Quotes requested | 5,897 | — |
| Quote failures | **559 (9.5%)** | 24.7% |
| Source health issues (cycles) | kyber 121, paraswap 120, uni 9 | — |
| Green pairs found (net ≥ $1.00) | **1** | — |
| Best deal ever in window | eth WETH/USDT/USDC $30,000 net **$11.5247** via ParaSwap triangle | — |
| Errors in last cycle | none | — |

Green deal row streamed (scanner, live): eth WETH/USDT/USDC $1,575.31, ParaSwap triangle, gross
$1.8152, loan fee $0 (Balancer V2 Vault 0%), gas $0.3682, net $1.447.
Closest-to-green at end of window: Base/Arb/eth $1 WETH/USDC and WETH/USDT Uniswap v3 round trips,
net −$0.06 to −$0.27. Nothing was fabricated; the window was a quiet market for most sizes and
the scanner reports the closest live deals.

## Local checks (same code, this VM)

- `./gradlew :app:testDebugUnitTest` — 50 run, 0 failed, 2 skipped (env-gated live/E2E).
- `./gradlew :app:compileDebugAndroidTestKotlin` — success.
- `./gradlew :app:lintDebug` — success (0 errors).
- Earlier local `:app:assembleDebug` / R8 release verified in CI build job.

## Still off / not covered

- Liquidations scanning off (chip visible, multi-select, note on card/ADDRESSES): asset resolution/encoding not live-verified.
- 0x/1inch routes off (need key; build endpoints not live-verified). Robinhood Chain disabled (no verified quote source). Odos shut down, Birdeye unused.
- Solana removed for this release (no verified auto-sign flash execution); listed as "next".
- E2E fork proof does not seed a profitable multi-leg swap; it proves deploy + signing + `FlashExecutor.run` success on a Base fork.
- Release job not run (no `[release]`, no workflow_dispatch).
