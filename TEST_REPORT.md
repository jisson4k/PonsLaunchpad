# Flash — Test Report (Round 7, v1.3.0)

Date: 2026-12-31 · branch `pons-flash` · package `app.flash` · versionName `1.3.0` · versionCode `20`.
Code commit under test: `9ecf8f7854d4eb68fb7cc3088c740690e876abbd`
(CI run: https://github.com/jisson4k/PonsLaunchpad/actions/runs/52941101518).
The final `[release]` commit on top changes only docs, `BUILD_STAMP.txt`/`MANIFEST.md` and the
release commit message; CI re-runs every job on that commit.

## CI jobs (run 52941101518)

| Job | Result | Notes |
|---|---|---|
| Foundry build + fork tests | success | `forge build` + 20 tests (`FlashExecutor.t.sol`): deploy/allowlist/lender fork tests on Ethereum, Base, Arbitrum and Robinhood, 2-leg and 3-leg route fork tests on Ethereum and Base (A2 sizing, no `StepFailed`, `minProfit` → `InsufficientProfit` revert, dust bounds). `FlashExecutor.sol` unchanged. |
| E2E signing on fork (Base anvil) | success | `E2ESigningForkTest` (deploy + `run` receipt) and `ExecutorDiscoveryForkTest` (A1: fresh key, nonce 0→3, deploy at nonce 3, wipe prefs, import, rediscover on chain). Proofs below. |
| Unit tests + lint + debug & signed release APKs | success | 61 unit tests run (3 env-gated skipped), `lintDebug`, debug APK, unminified release baseline, signed R8 release APK, signature verify, APK sizes. |
| Live scan proof (10 min, live endpoints, vs round-5 baseline) | success | Real scanner, live endpoints, nonstop loop, 605.7 s. |
| Emulator check (signed release APK) + instrumented UI tests (API 30) | success | Walk: all steps OK (no app FATAL EXCEPTION, no ANR); `connectedDebugAndroidTest` 4/4 passed (`BUILD SUCCESSFUL in 4m 53s`). |
| GitHub Release flash-v1.3.0 | triggered by `[release]` commit | Prerelease (`make_latest=false`), never Latest. |

## Test counts

- **Unit tests (JVM + Robolectric), 64 total / 61 run, 3 skipped (env-gated):**
  Round4LogicTest 8, FlashAbiTest 7, FlashStrategyBuilderTest 5, MultiChainSignerTest 5,
  ScannerLogicTest 5, ExecutionLogicTest 6, PonsFlashRobolectricUiTest 12, DealCardUiTest 3,
  **Round7LogicTest 10** (A1 CREATE vectors, A2 min-out/dust/net, A3 gas USD same for USDC-in and
  WETH-in, A4 sanity gates incl. $1,447-on-$1,575 regression, B2 green rule).
  Skipped: LiveScanProofTest (live-scan job), E2ESigningForkTest and ExecutorDiscoveryForkTest
  (e2e-fork job).
- **Contract tests (Foundry):** 20 tests in the contracts job (fork tests on Ethereum/Base/Arbitrum;
  includes 4 new route tests: ETH and Base 2-leg and 3-leg with no `StepFailed`).
- **E2E fork tests:** 2/2 (`E2ESigningForkTest`, `ExecutorDiscoveryForkTest`) in the e2e-fork job.
- **Live scan proof:** 1/1 (`LiveScanProofTest`).
- **Instrumented UI tests (API 30 emulator):** `PonsFlashUiTest` 4/4 passed in run 52941101518
  (incl. All/Arbitrage/Triangular chips, no Liquidations chip, Auto/Manual menu open/close).
- **Emulator walk (`ci/emulator_check.sh`):** all 32 checks OK in run 52941101518.

## APK sizes

| APK | Bytes | MiB |
|---|---|---|
| `Flash-v1.3.0.apk` (signed release, R8 on) | 6,379,176 | 6.08 |
| `Flash-v1.3.0-nor8.apk` (signed release, R8 off baseline) | 15,879,565 | 15.14 |

Debug APK zip artifact (`debug-apk`): 23,306,378 B. Release artifact zip: 21,714,943 B.

## E2E signing on fork — Base anvil fork (run 52941101518, `e2e-proof` artifact)

A1 executor rediscovery (`ExecutorDiscoveryForkTest`):
- Owner (fresh deterministic key): `0x67EFA16e8B2a8b65209739fc2c5aA9C93fe8B5C7`
- Nonce before deploy: **3** (started at 0, +3 dummy txs); deployed by CREATE at nonce 3:
  `0xf79d0bacba9674ac9e485f3bdd6e38dc6b5a14f0` = `keccak(rlp(sender, 3))[12:]`
- Prefs wiped, wallet imported through `FlashViewModel`, rediscovered from chain only:
  `0xf79d0bacba9674ac9e485f3bdd6e38dc6b5a14f0`, discovery note **"Executor found on-chain"**
- Runtime code hash: `0x3c674924e35a1af987b9656fa969dec216db106a0be7386daa084db64289561b`
- Missing routers after discovery: **0**

E2E deploy + run (`E2ESigningForkTest`):
- RPC: `http://127.0.0.1:8545` (chainId 8453)
- From / owner: `0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266`
- FlashExecutor deployed at: `0xc11049b5146c3a4e92cdb6c0a5f69faf3cb3887f`
- Deploy tx: `0x4e36cb7047997db58f46db9740e811605dcff924aaf2d8e1e3782e1a82edb87b` (statusOk=true)
- FlashExecutor.run tx: `0x1406ca07462ccceae1c1bfed37360a2f35b148ecf50deb2579e948d965bd8400`
  (statusOk=true, gasUsed=92256)
- Note: run mined success (Balancer V2 flash loan of 0.001 WETH, same amount repaid, no swap
  steps, `minProfit = 0`). The 2-leg/3-leg executor routes are proven by the Foundry fork tests;
  see "Still off / not covered".

## Live scan proof — 10 minutes, live endpoints (run 52941101518, `scan-proof` artifact)

| Metric | Round 7 (v1.3.0) | Round 6 (v1.2.0) | Round 5 baseline |
|---|---|---|---|
| Window | 609.2 s (requested 600 s) | 600.7 s | 600 s |
| Cycles | **65** | 132 | 48 |
| Average cycle | **9.37 s** | 4.55 s | — |
| Median cycle | **8.98 s** | 3.29 s | — |
| p95 cycle | **12.01 s** | 14.50 s | — |
| Quotes requested | 6,360 | 5,897 | — |
| Quote failures | **578 (9.1%)** | 559 (9.5%) | 24.7% |
| Source health issues (cycles) | kyber 58, paraswap 53, uni 10 | kyber 121, paraswap 120, uni 9 | — |
| Green pairs found (net > $0) | **0** | 1 (net ≥ $1 rule) | — |
| Best deal ever in window | eth WETH/USDT $1,000 net **−$2.0616** via ParaSwap round trip | eth WETH/USDT/USDC $30,000 net $11.5247 | — |

Cycle time is slower than Round 6 because Round 7 adds the A4 sanity gates, A3 L1 gas cost reads
and a ~12 s cycle deadline with partial results; p95 stays at 12.01 s and the quote failure rate
is 9.1%.

Green deal `eth_call` simulation table: **no green row appeared in this live 10-minute window**
(net > $0 after loan fee and gas with the B2 rule), so there are 0 greens to simulate; the target
"100% of greens pass simulation" is vacuous for this window. Nothing was fabricated; closest
live deals at the end of the window were Uniswap v3 round trips on Base/Arbitrum/Ethereum
WETH/USDC and WETH/USDT at net −$3.10 to −$3.48, and eth WETH/DAI at −$7.05. `LiveScanProofTest`
builds the exact B1 executor call (fresh quotes, A2 sizing, minProfit) and runs `eth_call` with a
JSON-RPC state override placing the deployed executor runtime at `0x…c0de` with the router
allow-list mapping for every green it finds; CI deployed that runtime on a local anvil node
before the scan, so the simulation harness was active and ready.

## Local checks (same code, this VM)

- `./gradlew :app:testDebugUnitTest` — 61 run, 0 failed, 3 env-gated skipped (1m 27s).
- Local Base anvil fork: `ExecutorDiscoveryForkTest` passed (real key flow, prefs wipe, import,
  rediscovery found the executor at the nonce-3 CREATE address, "Executor found on-chain").
- Local Foundry fork tests: 2-leg and 3-leg routes on Ethereum and Base passed earlier in this
  round; CI contracts job is the authoritative run.
- Local `lintDebug`, debug and signed release builds run in CI build job (passed).

## Emulator (run 52941101518, `emulator-out` artifact)

- Signed release APK installed and launched on API 30 emulator: first frame rendered; walk
  `ci/emulator_check.sh` all checks OK — 3 tabs; Discover has Arbitrage/Triangular chips and
  **no Liquidations chip**; Auto Flash pill; status line; Deals header; **Auto/Manual menu**;
  Chains collapsed by default and expand/collapse works (Ethereum/Base/Arbitrum One ON,
  Robinhood disabled with reason); **no chain selector in the header**; no Deploy on Discover;
  Wallet empty state → Create New/Import; Receive/Gas balance; Activity empty; Settings all 8
  cards, Contracts & Deploy, Auto Flash master switch; **no app FATAL EXCEPTION, no ANR**.
- Instrumented Compose tests: `PonsFlashUiTest` 4/4 passed (`BUILD SUCCESSFUL in 4m 53s`),
  including single-select strategy chips (All/Arbitrage/Triangular, no Liquidations) and the
  Auto/Manual menu open/close.
- Stars: the star button is rendered on each deal card (`deal_star_<id>`), pinned/persisted; it
  is covered by Robolectric Compose UI tests (`PonsFlashRobolectricUiTest`, `DealCardUiTest`).
  The offline emulator walk has no live deal cards, so the star button was not visible there.

## Still off / not covered

- **E2E full B1 quote→receipt on Base fork:** the E2E job proves A1 rediscovery and deploy+`run`
  signing/receipt; it does not seed a profitable multi-leg swap on the fork, so the full B1
  `execute` quote→send→receipt path is covered by unit tests and the Foundry route fork tests,
  not by an end-to-end profitable fork transaction.
- **Green simulation in live scan:** no green appeared in the 10-minute window (quiet market), so
  the per-green `eth_call` simulation did not run in this CI run; the harness is implemented and
  armed.
- Liquidations scanning removed (dust losers); 0x/1inch routes off (need key, build endpoints not
  live-verified); Robinhood Chain disabled (no verified quote source); Odos shut down; Birdeye key
  stored only; Solana removed ("next").
- Release job: triggered by the final `[release]` commit; publishes prerelease `flash-v1.3.0`
  (never Latest).
