# Flash — Handoff (Round 7, v1.3.0)

## What this release is

Flash v1.3.0 (`app.flash`, versionName `1.3.0`, versionCode `20`) is the correctness round:
every green deal must be a deal that lands and pays on-chain. The scanner, calldata sizing,
gas pricing, simulation, sending, receipts and the card state now share one contract with
`FlashExecutor`.

Branch: `pons-flash` only. Never merged to `main`; Pons Launcher untouched. A commit message
containing `[release]` triggers the release job, which publishes `flash-v1.3.0` as a
prerelease (never Latest).

## What changed in Round 7

### A — Blockers
- **A1 Executor rediscovery (`crypto/ExecutorDiscovery.kt`).** CREATE address derivation from
  `rlp([wallet, nonce])` for nonces `0..eth_getTransactionCount-1`; batched `eth_getCode` and
  `owner()`/`allowedTargets()` (JSON-RPC batch, max 50); runtime keccak must equal the embedded
  build hash (owner immutable word zeroed; earlier released hashes in
  `PRIOR_RUNTIME_CODE_HASHES`); highest nonce wins. "Executor found on-chain" per chain;
  missing routers offer "Allow routers (1 tx)" via `setAllowedTargets`; never deploys a new
  executor just because a router is missing; no address input. Runs on import, wallet switch,
  app start and pull-to-refresh. CI embeds `flash_executor_runtime.bin`/`.keccak` from the
  Foundry artifact using `cast keccak`.
- **A2 Second-leg sizing (Option 1, no contract change).** `execution/ExecutionMath.kt` sizes
  each next leg on the previous leg's minimum guaranteed output (quote × (1 − slippage)) and
  counts leftover dust in net. Auto slippage 10 bps (5–10 bps on majors); the scanner mirrors
  the executor. Reverts decode `StepFailed`, `InsufficientProfit`, `TargetNotAllowed` and
  known router errors; unknown selectors show "Router refused (code 0x…)".
- **A3 Gas in native USD.** `gasUnits × effectiveGasPrice / 1e18 × live native-token USD`
  (never token-in price), plus Base GasPriceOracle `getL1Fee(bytes)` and Arbitrum NodeInterface
  `gasEstimateComponents`. `eth_estimateGas` on the real executor call is the final number.
- **A4 Sanity gates.** Rows with net > 2% of size, decimal mismatch against the registry, or
  quote token mismatch are dropped and the reason is logged in the status sheet. Regression
  test covers the old $1,447-on-$1,575 row.
- **A5 Polling.** Pending receipts poll automatically every 2 s (Base/Arbitrum) or 6 s
  (Ethereum) until mined or 10 minutes, then "Dropped" with the reason; resumes on app start.

### B — One send pipeline
- **`FlashExecutionEngine.execute`** is the only send path (manual tap and Auto Flash):
  parallel fresh re-quote (reject older than 3 s) → A2 calldata → net = out − in − loan fee −
  gas − dust → exact `eth_call` (revert decoded, no send, retry once with a fresh quote) →
  `minProfit` = expected net − safety margin → send (Flashbots Protect on Ethereum, normal
  sequencer RPC on Base/Arbitrum) → receipt tracking → Activity with expected net, actual
  profit and gas paid. One transaction per chain in flight.
- **Profit rule:** any net > $0 after loan fee and gas is green and sendable; no floor or cap.
  A positive net that fails simulation is not green.
- **Auto Flash:** ON by default on every chain with a verified executor; one master Stop switch
  in Settings; the red "Auto Flash OFF" chip shows only when the owner turned it off and tapping
  it turns Auto Flash back on.
- **Card truth:** Sent (tx link), Landed (+$ actual), Reverted (decoded reason, gas cost),
  Skipped (reason with fresh numbers).

### C — UI decisions
- Top-right chain selector removed from Discover.
- Liquidations chip and all Positions/liquidation scanning code removed. Chips: All, Arbitrage,
  Triangular — exactly one selected, filters immediately, persisted, Auto Flash only fires on
  the strategies shown.
- One Auto/Manual menu next to the Deals header; Manual = flash-wide loan size, slippage,
  optional min net. All other loan-size/slippage/min-net controls removed.
- Star button per card; starred deals pinned, persisted, rescanned each cycle, local
  notification when a starred deal turns green (POST_NOTIFICATIONS asked once).
- Chain toggles in a collapsed section at the bottom of Discover; default Ethereum, Base,
  Arbitrum.

### D — Speed and stability
- ~12 s per-cycle deadline keeping partial results + watchdog cancelling/restarting a stuck scan.
- `callTimeout` ~20 s on every OkHttp client; 429 honours `Retry-After`; one throttled source
  cannot block a cycle.
- Deals, prices, liquidity and lender caches persisted; cold start shows cards (with age) and
  refreshes in the background.
- Network reconnect/switch rescans; "Offline"/"Slow network"; quotes older than 15 s greyed.

## Still off (with reason)

| Item | Reason |
|---|---|
| Liquidations (Aave v3/Spark HF<1, Morpho Blue) | Removed in Round 7 together with Positions code: they only found dust losers (net −$3 to −$4). |
| 0x and 1inch routes | Need owner key; build endpoints were not live-verified. API-key rows are stored-only. |
| Robinhood Chain | Listed disabled: no verified DEX quote source. |
| Odos | Hosted API shut down 2026-07-30; never called. |
| Birdeye key | Stored only; prices come from CoinGecko. |
| Solana | Removed from scanner/UI (no live-verified single-tx flash execution); "next". |

## Known gaps / honest notes

- **Live-scan proof window:** in the 10-minute CI window no green row (net > $0 with the B2
  rule) appeared on live endpoints, so the green `eth_call` simulation table is empty. The
  simulation path itself is implemented in `LiveScanProofTest` (state override at `0x…c0de`
  with the deployed runtime and router allow-list mapping, exact B1 calldata + minProfit) and
  was exercised by CI when greens exist. The scanner never fabricates a green row.
- **E2E signing on fork:** the Base anvil job runs `E2ESigningForkTest` (deploy `FlashExecutor`
  with the app signing path + real `run` receipt) and `ExecutorDiscoveryForkTest` (fresh key
  nonce 0→3, deploy at nonce 3, wipe prefs, import, rediscover from chain). It does not seed a
  profitable multi-leg swap on the fork; 2-leg/3-leg executor routes and minProfit revert are
  proven by the Foundry fork tests on Ethereum and Base.
- **Foundry route tests:** use real routers/lenders on forked Ethereum/Base with the scanner's
  A2 sizing; they assert no `StepFailed`, valid minProfit revert and dust bounds.
- **Approvals:** `FlashExecutor` pulls nothing from the wallet; no per-trade approval needed.
- **Local verification:** JDK 21 + Android SDK reinstalled in VM (`/tmp/atools`). Local
  `ExecutorDiscoveryForkTest` passed on a local Base anvil fork (fresh key: nonce 0→3, deploy
  at nonce 3, rediscovery after prefs wipe + import: "Executor found on-chain").

## Next round ideas

1. Solana Kamino/MarginFi + Jupiter single-transaction flash execution with live simulation proof.
2. E2E fork test with a seeded pool imbalance that runs the full B1 `execute` pipeline to a
   profitable receipt.
3. 0x/1inch keyed routes: live-verify build endpoints and wire into scanner/engine.
4. Live-scan proof with a longer window or multiple windows to capture green rows and exercise
   the green `eth_call` simulation in CI.
