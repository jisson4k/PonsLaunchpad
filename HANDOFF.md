# Flash — Handoff (Round 9, v1.5.0)

## What this release is

Flash v1.5.0 (`app.flash`, versionName `1.5.0`, versionCode `22`) makes greens real, fixes execution
sizing, turns Auto Flash ON and proves sends, smooths the deal list, and makes CI prove profitable
trades with a committed per-trade report.

Branch: `pons-flash` only. Never merged to `main`; Pons Launcher untouched. A commit message with
`[release]` triggers the release job, which publishes `flash-v1.5.0` as a prerelease (never Latest)
with the APK attached, tag on that same commit.

## What changed in Round 9

### Contract (FlashExecutor v3)
- `contracts/src/FlashExecutor.sol`: approvals are per call — exact `approve(spender, amount)` before
  each router call, then reset to 0 right after it (no permanent max approval). `executorVersion()`
  returns **3**. End check (holds loan + fee + minProfit or reverts), owner-only, allowed routers only,
  sweep to owner, empty executor after run kept.
- Rebuilt assets: `app/src/main/assets/flash_executor.bin` (creation, sha256 `6be5c450…3ddc`),
  `flash_executor.sha256`, `flash_executor_runtime.bin`, `flash_executor_runtime.keccak`
  (`0x59042d29877e9f716164731b081aa42f658f8e387598e629d82da06c231fec99`). CI regenerates them from
  `contracts/out` with `ci/embed_executor.sh`.

### W1 — Real greens only
- `scanner/FlashScanner.kt` `verifyBest()`: a positive-net candidate is green only after fresh quotes
  for every leg at the latest block, exact `FlashExecutor.run` calldata, and `eth_call` from the owner
  wallet at the latest block succeeds (`FlashExecutionEngine.verifyGreen()`). Otherwise it stays a
  grey/amber candidate with a one-line reason.
- `ScanModels.ScanOpportunity`: `verified`, `verifiedBlock`, `verifiedAtMs`, `candidate`, `skipReason`,
  `verifyMs`; `isGreen = verified && !candidate && net > 0`.
- Cards show `blk <n> · <age>`; `FlashViewModel.downgradeOldGreens()` downgrades greens older than 1
  block (eth) or 2 blocks (base/arb).
- `FlashExecutionEngine.pickBestSize()` re-quotes the full ladder in parallel plus midpoints, picks the
  best net, `eth_call`s it, then signs and sends. Never reuses the card's old size.
- Short skip line on the card ("Gone: now -$X at $Yk"), full reason only in the expanded view.

### W2 — Execution every leg and chain
- Full balance on verified Uniswap v3 legs; ParaSwap/Kyber unverifiable offsets keep minOut sizing with
  real dust priced at the intermediate token's USD price; Discover card text describes what is used.
- `ExecutorDiscovery.PRIOR_RUNTIME_CODE_HASHES`: v1.2/1.3 `0x3c674924…561b`, v1.4.0 shipped
  `0xd90c8cf8…9a34`, v1.4.0 rebuilds b71ed77 `0x76c5f3a0…c5be`, d26da40 `0x3c21a241…2a91`.
  `CURRENT_EXECUTOR_VERSION = 3`; older executors show "Older executor found, upgrade" (one tap).

### W3 — Auto Flash and sending
- Root cause of Auto Flash OFF on the phone: an old saved `autoFlashEnabled = false` was trusted with
  no record of a user Stop. Fixed in `LocalPrefsStore` + `Models` (`autoFlashUserStopped`): OFF is only
  kept when the owner pressed the Stop switch; any older saved OFF resets to ON.
- Skips show plain-word reason toasts (rate limited) and the same reason on the card: no executor,
  older executor, chain disabled, router not allowed, paused, not enough native gas (amount needed),
  green gone (new net), simulation reverted, RPC down. Sent vs landed and paused chains tracked per
  chain. Native gas pre-check happens before signing.

### W4 — UI
- Deal list updates in place (stable ids), UI flush throttled to 4 per second in `FlashViewModel`,
  greens go to the top once, rest of the order stays.
- One status summary source `FlashUiState.chainsSummary` = "Chains · N on · M armed". "Slow network"
  only from a measured `CycleStats.slowReason` (RPC latency, timeout, cycle deadline).
- Wallet pill, collapsed flash icon / expanded ⚡ Execute, Auto Flash chip in the strategy row.
- Activity Share button exports the on-phone trade log as JSONL (FileProvider, cache `trade_logs/`).

### W5/W6 — CI proofs and reports
- `.github/workflows/ci.yml`: `contracts` (forge build + fork tests + gas report), `e2e-fork`,
  `forced-profit` matrix (eth/base/arb anvil forks, `E2EProfitableTradeForkTest`), `build` (unit tests,
  lint, signed release APK), `live-scan` (no `|| echo`; fails if a verified green does not land or the
  summary is missing; `live_scan_seconds` workflow_dispatch input up to 3 h), `speed` matrix
  (Base/Arbitrum `SpeedProofTest`), `soak` (30 min `SoakScanTest`), `emulator` (signed APK, screenshots,
  `device-out/emulator-proof.md`), `release`.
- `ci/assemble_release.py` builds `proof/{trades.jsonl,TRADES.md,near-miss.md,matrix.md,speed.md,soak.md,emulator.md,forced-profit.md,live-scan-summary.md}`, `DIAGNOSTICS.md`, `TEST_REPORT.md`
  from real artifacts with the run id.
- `ci/commit_proof.sh` commits proof files back with `[skip ci]`.

## Known limits (honest)

- Live greens depend on the market. The live-scan job reports the real count; if fewer than 10, the
  near-miss table and `DIAGNOSTICS.md` explain what is missing.
- Aggregator (ParaSwap/Kyber) legs are built from live off-chain quotes, so on a pinned fork only
  pure on-chain (Uniswap v3) greens are guaranteed to be fork-reproducible.
- Real mainnet trades run only from the app on the owner's phone (Auto Flash or manual ⚡); CI and the
  workspace never send mainnet transactions.
- 0x/1inch routes remain off; Robinhood Chain disabled; liquidations/positions removed earlier.
