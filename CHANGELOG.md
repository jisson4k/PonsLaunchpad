# Flash — CHANGELOG

## 1.6.0 (Round 10) — 2027-01-02

Package `app.flash` · versionName `1.6.0` · versionCode `23` · app name **Flash**.

This round includes the Round 9 (v1.5.0) work and continues toward the Round 10 release gate.

### Round 10 changes
- Lean CI: parallel jobs (contracts, unit-tests, lint, apk, forced-profit on [proof], emulator smoke on [release], report-only reports). Release gate = build + contracts + emulator smoke. Forced-green profit on fork is BLOCKED this round with run evidence (see BLOCKED.md); it is not claimed as done.
- Local pool-state engine: Uniswap v3 exact math + pool index (eth/base/arb/opt/poly/bnb) and Uniswap v2 pair index + math (verified eth/base/arb/bnb venues), discrete ternary size optimisation, WebSocket newHeads + pool Swap/Sync updates.
- Executor v4: Uniswap v2 flash swap, Uniswap v3 flash, ERC-3156 callbacks + local Foundry tests; executor capabilities read on-chain (version + runtime selectors) gate strategy chips; Deployment page lists missing features.
- Discover strategy chips + Auto Flash pill wrap in a FlowRow so all strategies stay visible.
- Known limits are listed in BLOCKED.md (new-chain forced greens, five strategy modules, extra DEX math, engine golden-vector Foundry tests).
- Version bumped to 1.6.0 / versionCode 23.
- FlashExecutor contract bumped to `executorVersion() = 4` (same safe v3 behavior: owner-only, per-call approvals reset to 0, end balance check, no funds left). New runtime embedded; v1.5.0 runtime hash kept in executor recognition.
- Strategy model expanded (Arbitrage, Triangle, Legacy, Peg, Vault rate, Keeper, Liquidation) with per-strategy toggles persisted across restarts. Discover shows one chip per strategy (same row/height as Auto Flash) and a strategy pill on each card.
- Android system back now pops settings/sub-screens like the top bar (BackHandler); back on Discover root exits.
- Settings → Contracts & Deploy shows Up to date / Outdated (missing strategies) per chain and one-tap Upgrade.
- Chain registry: Sonic added (chain 146, RPC/explorer/wS/canonical Multicall3; lenders/routers pending verification). Robinhood remains disabled (no verified quote source).
- CI proof jobs already gated to [proof]/[release]/workflow_dispatch; normal push runs build + unit tests + Foundry.

### Round 9 work included (v1.5.0, not released separately)
- Real greens only (latest-block eth_call verification), block/age on cards, auto downgrade of stale greens.
- Execute re-picks best size from the ladder + midpoints.
- Auto Flash ON by default with persisted explicit-stop flag, reason toasts, sent vs landed tracking.
- Executor v3: per-call approvals reset to 0, force-approve for USDT-style tokens.
- UI polish: strategy row, wallet pill, flash icons, status line, deal list stability.
- Proof/CI jobs hardened; forced-green fork tests and speed/soak/live-scan reports.



## 1.5.0 (Round 9) — 2027-01-01

Package `app.flash` · versionName `1.5.0` · versionCode `22` · app name **Flash**.

Real greens only, execute re-picks the best size, Auto Flash ON by default and proven, smooth UI,
CI proofs that can fail, and a full per-trade profit report.

### W1 — Real greens only
- **W1.1 Verified greens.** A deal is green only after fresh quotes for every leg at the latest block,
  exact `FlashExecutor.run` calldata built, and `eth_call` from the owner wallet at the latest block
  succeeds (`FlashScanner.verifyBest` → `FlashExecutionEngine.verifyGreen`). Otherwise it is a grey/amber
  candidate with a one-line reason, never green.
- **W1.2 Block + age.** Each card shows the verified block and age; a green older than 1 block
  (Ethereum) or 2 blocks (Base, Arbitrum) is re-verified or downgraded automatically.
- **W1.3 Fast lane.** Candidates are verified inline as soon as they appear (no waiting for the next cycle).
- **W1.4 Execute re-picks size.** The engine re-quotes the whole ladder ($1k/$3k/$10k/$30k/$100k and one
  whole token, in parallel) plus midpoint sizes, picks the best net, `eth_call`s it, then signs and sends.
- **W1.5 Faster scanning.** Per-chain loops, batched Uniswap fee-tier quotes, RPC latency measured per cycle.
- **W1.6 Short skip reason.** Cards show one line ("Gone: now -$42.97 at $30k") with the full text only in
  the expanded card; headers never overflow.

### W2 — Execution every leg and chain
- **W2.1** Full balance on verified Uniswap v3 legs; ParaSwap/Kyber legs keep minOut sizing with their
  real dust loss priced at the intermediate token's USD price; card text says what is used.
- **W2.3 Contract v3 (FlashExecutor.sol).** Per-call exact approvals are approved before the router call and
  reset to 0 right after it (no permanent max approval). `executorVersion()` = 3. End check, owner-only,
  allowed routers only, empty executor after run remain.
- **W2.4 Executor recognition.** `PRIOR_RUNTIME_CODE_HASHES` holds every released runtime: v1.2/1.3
  `0x3c674924…561b`, v1.4.0 shipped `0xd90c8cf8…9a34`, v1.4.0 rebuilds b71ed77 `0x76c5f3a0…c5be` and
  d26da40 `0x3c21a241…2a91`, plus v1.5.0 asset `0x59042d29…ec99`. Older executors show
  "Older executor found, upgrade" (one tap deploys v3).

### W3 — Auto Flash and sending
- **W3.1** Auto Flash is ON by default and the setting persists; an OFF saved by an older version is
  reset to ON unless it was an explicit Stop (`autoFlashUserStopped`).
- **W3.2–W3.4** Verified greens send through the same pipeline as a manual tap. Skips show a plain-word
  reason toast (rate limited) and the same reason on the card: not enough native gas (amount needed),
  no executor, older executor, router not allowed, chain disabled, green gone (new net), simulation
  reverted (decoded), chain paused after repeated reverts. Sent vs landed tracked per chain.
- **W3.6** Fork test: Auto Flash ON + forced green sends and lands with no tap; no-gas wallet gets the
  reason and sends nothing.

### W4 — Scanner smoothness and UI
- **W4.1** Deal list updates in place with stable keys, throttled to ~4 per second; greens go to the top
  once; no jumping or blank cards.
- **W4.4** One status summary source: "Chains · N on · M armed". Red "Slow network" only for a measured
  reason (RPC latency, timeout, cycle deadline) with the reason in the details.
- **W4.5–W4.7** Colored wallet pill (name + short address, tap copies with a Copied toast), collapsed
  card flash icon / expanded ⚡ Execute, Auto Flash chip in the strategy row (green ON, red OFF).
- **W6.4** Activity Share button exports the on-phone trade log as a JSONL file (FileProvider).

### W5/W6 — CI proofs that can fail and profitable trade report
- Removed every `|| echo` / `continue-on-error` from proof jobs; proof jobs fail when a test fails or its
  report is missing.
- Live scan: up to 60 minutes and up to 3 hours (workflow_dispatch), stops after 10 verified greens; every
  verified green is executed with the app's own signed tx on an anvil fork pinned to that block. The job
  fails if any verified green does not land with profit, or if the summary is missing. Zero greens passes
  with near-miss top 10 and stage timings.
- Forced-green profit matrix on Ethereum, Base and Arbitrum forks (real scanner + real pipeline per chain).
- Speed proof (Base, Arbitrum): p50/p95 per stage. Soak: 30 minutes, gap ≤ 15 s, memory flat.
- Emulator on the signed release APK with screenshots and proof/emulator.md.
- Reports: proof/trades.jsonl, proof/TRADES.md, proof/near-miss.md, proof/matrix.md, proof/speed.md,
  proof/soak.md, proof/emulator.md, proof/forced-profit.md, proof/live-scan-summary.md, DIAGNOSTICS.md,
  TEST_REPORT.md — each with the CI run id; assembled by `ci/assemble_release.py`.

## 1.4.0 (Round 8) — 2026-12-31

Package `app.flash` · versionName `1.4.0` · versionCode `21` · app name **Flash**.

Remove the 10 bps haircut with full-balance executor steps, multi-asset loans, best DEX per leg, more
loops, faster/block-driven sending, recognise all old executors, scanner always smooth, full CI proof.

### A — Blockers
- **A1 Full-balance executor steps (contract v2, no haircut, no dust).** `FlashExecutor.Step` adds
  `bool useFullBalance` and `uint256 amountOffset`. When set, `_executeSteps` reads
  `IERC20(approveToken).balanceOf(address(this))` and patches that amount into the calldata word at
  `amountOffset` (Uniswap SwapRouter02 `exactInputSingle` offset **132**; `exactInput` selector
  `0xb858183f` offset **100**, both verified against the live SwapRouter02 bytecode). Non-standard
  routers (ParaSwap/Kyber) keep Option 1 (minOut sizing with real dust). New errors
  `InvalidAmountOffset()`, `ZeroBalance()`. `executorVersion()` returns **2**.
- **A2 Multi-asset loans.** The scanner builds a small liquid token set per chain (wrapped native +
  up to two stables: USDC, USDT, DAI, GHO), loans every token the verified lender really holds, and
  values each token at its own USD price (stables $1, wrapped native = live ETH price).
- **A3 Best DEX per leg.** Every ordered pair and every ordered 3-token loop compares all sources
  (ParaSwap, KyberSwap, Uniswap v3) per leg, mixes sources in one route, and records
  `legSourceIds`/`fullBalanceLegs`; the engine builds each leg from the fresh best quote (full
  balance for Uniswap V3 legs, minOut + dust otherwise).
- **A4 More loops + fixed scanner scheduling.** All ordered pairs and all ordered 3-token loops over
  the token set are scanned in a fair per-chain rotation (pairs and loops interleaved), one job per
  chain per cycle, so every cycle finishes inside the 12 s deadline and the per-source rate limits
  (live local run: avg 7.2 s, p95 11.6 s, quote failure 2.7% in 108 s). Uniswap fee-tier quotes
  use one JSON-RPC batch instead of four round trips. Nothing stale is re-emitted.
- **A5 Fast / block-driven sending.** The engine records stage timings (`quote_build`, `simulate`,
  `sign`, `send`, `receipt`, `quote_to_sent`) on every trade (E2E fork: quote_to_sent 664 ms, simulate 624 ms, sign
  13 ms, send 2 ms), re-quotes once on simulation failure, enforces quote age ≤ 3 s at send, and
  rejects fresh net below the threshold before signing.
- **B6 Approvals max once.** `_executeSteps` approves `type(uint256).max` once per token/spender
  and reuses the allowance on later runs.
- **B2/B3 Executor discovery v2.** `ExecutorDiscovery` recognises the v2 runtime hash and the prior
  released runtime hash (`0x3c674924…561b`, v1.3.0/v1.2.0), falls back to selector probing
  (`executorVersion()` / old `run` selector `0xba58b4a0` / new `0xe5f40d89`), shows the version per
  chain in Settings, and offers **"Upgrade executor"** (sweep old balances, then deploy v2 at the
  fresh nonce) while still recognising old executors on all supported EVM chains.
- **D1 Release target.** The release job checks out the release commit (`--target "$GITHUB_SHA"`)
  and publishes a prerelease (`make_latest=false`), never Latest.

### E — Proof
- Foundry: full-balance 2-leg and 3-leg fork tests on Ethereum/Base/Arbitrum, mixed DEX, each loan
  asset (WETH/USDC/USDT), leg-1-delivers-less than quoted, `exactInput` offset, offset/balance
  validation, `minProfit` revert, old-executor compatibility, and a `forge test --gas-report`
  artifact.
- E2E profitable trade on a Base anvil fork: skews the Uniswap V3 0.30% WETH/USDC pool, the real
  scanner (Uniswap v3 quotes only, so the route is fork-reproducible) finds the green WETH/USDC
  round trip, the real pipeline lands profit in the owner wallet (local run: scanner net $51.78,
  expected $51.75, realized $51.77, tx statusOk, gasUsed 419,089, quote_to_sent 664 ms), and the
  same green is also executed on a fresh anvil fork pinned at the scan block (statusOk, profit
  $51.84).
- Live scan (up to 60 min, stops early after 10 unique greens): every green gets a live-state
  `eth_call` simulation and an anvil-fork pinned-block execution with receipt and wallet profit
  measurement; top-10 near-misses by net bps; cycle and quote-time p50/p95.
- 30-minute nonstop soak (no gap > 15 s between completed cycles, no crash, flat memory).
- Emulator check + instrumented UI tests on the signed release APK.


## 1.3.0 (Round 7) — 2026-12-31

Package `app.flash` · versionName `1.3.0` · versionCode `20` · app name **Flash**.

Every green deal must land and pay on-chain; if it cannot land, it is not green.

### A — Blockers
- **A1 Executor rediscovery.** New `crypto/ExecutorDiscovery.kt`: reads `eth_getTransactionCount(wallet)`,
  derives CREATE addresses for nonces 0..count-1 (`keccak256(rlp([wallet, nonce]))[12:]`), batches
  `eth_getCode` (JSON-RPC batch, max 50), accepts an address only when it has code, `owner()` returns
  the wallet, and keccak256 of the runtime code (owner immutable word zeroed) equals the build-time
  runtime hash embedded from the compiled artifact (earlier released hashes listed in
  `PRIOR_RUNTIME_CODE_HASHES`). Highest nonce wins. Shows "Executor found on-chain" per chain. Reads
  `allowedTargets(router)` for every router; missing routers offer one "Allow routers (1 tx)"
  `setAllowedTargets` transaction (never deploys a new executor). No address input. Runs on import,
  wallet switch, app start and pull-to-refresh. Assets `flash_executor_runtime.bin`/`.keccak` are
  embedded in CI from `contracts/out` (`cast keccak`).
- **A2 Second-leg sizing (Option 1, no contract change).** New `execution/ExecutionMath.kt`; every
  next leg is sized on the previous leg's minimum guaranteed output (quote × (1 − slippage)), not the
  quoted output. Dust loss is counted in net, slippage is 10 bps in Auto (5–10 bps on majors), and
  the scanner prices deals exactly as the executor runs them (same sizing, slippage, routers).
  Decoded reverts: `StepFailed`, `InsufficientProfit`, `TargetNotAllowed`, router errors; unknown
  selectors show "Router refused (code 0x…)".
- **A3 Gas priced in native USD.** Gas USD = gasUnits × effectiveGasPrice / 1e18 × live native-token
  USD price (never token-in price). Base adds GasPriceOracle `getL1Fee(bytes)`; Arbitrum adds
  NodeInterface `gasEstimateComponents` L1 cost. `eth_estimateGas` on the real executor call is the
  final number; the fixed model is only the scanner pre-filter.
- **A4 Sanity gates.** Drops and logs any row where net > 2% of size, decimals differ from the token
  registry, or quote srcToken/destToken differ from the request; reasons appear in the status sheet.
  Regression test covers the old $1,447-on-$1,575 case.
- **A5 Pending receipt polling.** Automatic `eth_getTransactionReceipt` polling every 2 s on
  Base/Arbitrum and 6 s on Ethereum until mined or 10 minutes; after 10 minutes marks "Dropped" with
  the reason (usually low gas balance). Resumes all pending txs on app start.

### B — One send pipeline
- **B1 `FlashExecutionEngine.execute`** (manual tap and Auto Flash): parallel fresh re-quote of all legs
  (rejects quotes older than 3 s), A2 calldata, net = out − in − loan fee − gas − dust, exact
  `eth_call` simulation (revert decoded, nothing sent, one retry with a fresh quote), `minProfit` =
  expected net − small safety margin, send via Flashbots Protect on Ethereum and sequencer RPC on
  Base/Arbitrum, receipt tracking, Activity with real expected net, actual profit and gas paid. One
  transaction per chain in flight.
- **B2 Profit rule:** any net > $0 after loan fee and gas is green and sendable; no floor, no caps. A
  positive net that fails simulation is not green.
- **B3 Auto Flash** is ON by default on chains with a verified executor; one master Stop switch in
  Settings; the red "Auto Flash OFF" chip only appears when the owner turned it off, and tapping it
  turns Auto Flash back on.
- **B4 Card truth** after every attempt: Sent (tx link), Landed (+$ actual), Reverted (decoded reason,
  gas cost), Skipped (reason with fresh numbers); stale green refreshed with the fresh re-quote.

### C — UI decisions
- **C1** Top-right chain selector removed from Discover (wallet screens pick the chain inline).
- **C2** Liquidations chip and all Positions/liquidation scanning code removed. Chips are All,
  Arbitrage, Triangular: exactly one selected, filters immediately, persists across restarts, and
  Auto Flash only fires on the strategies currently shown.
- **C3** One Auto/Manual menu next to the Deals header. Manual sets flash-wide loan size, slippage and
  optional min net; all other loan-size/slippage/min-net controls removed.
- **C4** Star button on each card; starred deals pinned at the top, persisted, rescanned every cycle,
  and a local notification fires when a starred deal turns green (POST_NOTIFICATIONS asked once).
- **C5** Chain toggles moved to a collapsed section at the bottom of Discover; default Ethereum, Base,
  Arbitrum.

### D — Speed and stability
- **D1** ~12 s per-cycle deadline with partial results kept; watchdog cancels and restarts a stuck
  scan job.
- **D2** `callTimeout` ~20 s on every OkHttp client (RPC, aggregators, lending, prices).
- **D3** Last deals, prices, liquidity and lender caches persisted to disk; cold start shows cards
  immediately (with age) and refreshes in the background.
- **D4** Rescan on network reconnect/switch via ConnectivityManager; "Offline"/"Slow network" states;
  quotes older than 15 s greyed out.
- **D5** 429 backoff honours `Retry-After`; one throttled source never blocks a cycle.

### Tests and proof (CI)
- New `Round7LogicTest` (A1 CREATE vectors, A2 min-out/dust/net, A3 gas USD, A4 gates, B2 rule),
  `ExecutorDiscoveryForkTest` (Base anvil fork: fresh key, deploy at nonce 3, prefs wipe, import,
  rediscovered from chain), 4 Foundry fork route tests (ETH/Base 2-leg and 3-leg through the executor
  with no StepFailed, minProfit revert), E2E Base-fork sign→send→receipt pipeline, 10-minute live scan
  with `eth_call` simulation of every green deal, emulator walk updated for the Round 7 UI.

## 1.2.0 (Round 6) — 2026-12-30

Package `app.flash` · versionName `1.2.0` · versionCode `8` · app name **Flash**.

### Pure flash-loan app (cuts)
- Cut completely (code, UI, tests, strings): Sui (all files/signer/scanner/settings/rows), Pons v3 buy/sell, token Swap, SPL token send, Sui send/swap, the manual **Flash** tab and its loan-management strategies (Collateral Swap, Debt Swap, Refinance, Leverage Up/Down, Close Position, Custom Steps), the **Positions** tab, the Discover scanner dashboard card (sizes text, min net box, loan size line, scan depth, auto-refresh buttons), the "Hot now" strip, the per-chain timestamp wall, long explanatory sentences, and the Settings pages for per-chain lenders/DEX details and loan-size presets.
- Solana removed from the scanner and UI for this release (no live-verified single-transaction borrow+swap+repay flash execution passing simulation); listed as "next" in HANDOFF.md.
- Tabs are now **Discover**, **Wallet**, **Activity**. Settings has exactly 8 cards: Wallets, Contracts & Deploy, Auto Flash, API keys, App icon, Appearance, Diagnostics, About.

### Discover (streaming, auto-signing list)
- Header unchanged (mark + "Flash", wallet name + short address, chain chip, gear) with a 2 dp progress line that moves while a cycle runs; never a spinner overlay or refreshing block.
- Strategy chips (Arbitrage, Triangular, Liquidations; multi-select, all on), Auto Flash pill ("Auto Flash ON · N chains armed" / "Auto Flash OFF" / "Deploy to arm"), one status line ("N pairs · N green · 4.1s cycle · updated 2s ago") that opens a sheet with per-chain times and source health.
- Streaming deal cards (3 lines: chain·pair + net colored green/grey/red; size · route · lender fee; Gross · Gas · age) with stable keys and `animateItem`, state badges (Signing… → Sent → +$2.81 ✓ or Skipped with one-word reason) and tap-to-expand (legs, size table, lender, gas detail, manual ⚡).
- Chains section is last and collapsed by default. Defaults ON: Ethereum, Base, Arbitrum One. Listed OFF: Optimism, Polygon, BNB Chain, Avalanche. Robinhood Chain listed disabled ("no verified quote source").

### Scanner (Lane B)
- Scans every enabled chain and strategy at the full ladder: 1 whole wrapped token + $1,000 / $3,000 / $10,000 / $30,000 / $100,000 (capped by lender liquidity). Never reads owner execution settings.
- Nonstop loop with 2 s minimum gap; pull-to-refresh forces a cycle; background foreground service keeps it running when the app is closed.
- Routes: ParaSwap ↔ ParaSwap round trips, cross-venue ParaSwap/KyberSwap/Uniswap v3 Quoter legs, triangular WETH→X→USDC→WETH, liquidations chip present but off (reason on card/ADDRESSES). 0x/1inch only with a stored key and still off (build endpoints not live-verified).
- Shared OkHttp (HTTP/2, gzip, 4 s call timeout), bounded parallel pools, Multicall3 batching, 10 s price/gas cache, per-source token-bucket rate limiters with SecureRandom jitter backoff and skip-on-429, EIP-1559 fees from `eth_feeHistory`, L2 gas oracle, named lender fees.

### Execution and Auto Flash (Lanes C and E)
- One `ExecutionEngine.execute(deal)` for Auto Flash and manual ⚡: parallel re-quote/build of both legs (ParaSwap /transactions, Kyber route/build), stale abort when fresh net < min or old quote cannot re-quote, FlashExecutor call build, `eth_estimateGas` +20% with decoded revert, per-chain `NonceManager`, EIP-1559 fees, Flashbots Protect on Ethereum, receipt polling with realized net from Transfer logs.
- `AutoFlashController` rules: one in-flight trade per chain, 30 s pair cooldown after a send, skip when a newer better quote exists, never resend a failed quote without a fresh one, min net / max gas / daily gas cap / gas floor enforcement.
- `AutoFlashService` foreground service (`dataSync`) with persistent "Flash scanning · Auto ON" notification, trade notifications ("+$2.81 on Base"), Stop action, POST_NOTIFICATIONS request on Android 13+.

### Tests and CI (Lane D and F)
- Foundry build + 16 fork tests unchanged (`FlashExecutor.sol` protections untouched: constructor allowlist, reentrancy guard, profit check + minProfit).
- New CI job **E2E signing on fork**: anvil fork of Base, deploys FlashExecutor from the anvil test key, signs/sends/mines a real FlashExecutor.run transaction; tx hashes in TEST_REPORT.md.
- Unit tests rewritten for the new scanner/execution/auto-flash rules and EVM signing vectors; Robolectric + instrumented UI tests cover 3 tabs, collapsed Chains, status sheet, card expand, cut-string/cut-screen guards, and Deploy only in Settings. Emulator walk updated for the new UI and fails on crash/ANR.
- Live scan proof job now runs the new scanner for 10 minutes and compares with Round-5 numbers (48 cycles, 24.7% quote failures).


## 1.1.0 (Round 5) — 2026-12-29

Package `app.flash` · versionName `1.1.0` · versionCode `6` · app name **Flash** everywhere.

### Identity, icons, header
- App renamed to **Flash** (launcher label, header, About, notifications, docs). Kotlin packages moved from `com.nabil.ponslauncher` to `app.flash`; `applicationId` and `namespace` are `app.flash`.
- Launcher icon variants from the owner's `Flash-icon-variants.zip`: **Navy** (default), **Silver**, **Midnight**, **Ice** — adaptive + round + monochrome (themed icons) for every density, plus the white mascot mark `ic_flash_mark` used in the header (24 dp, tinted with the theme color). Old launcher icons deleted.
- Icon choice: Settings › **App icon** (four tiles, current one marked). One `<activity-alias>` per variant (`.IconNavy`, `.IconSilver`, `.IconMidnight`, `.IconIce`); `MainActivity` has no LAUNCHER filter. Switching enables the new alias first, then disables the old ones with `DONT_KILL_APP`, and persists the choice. Unit test: exactly one alias is enabled after every switch.
- New header on every tab: mascot mark + "Flash", active wallet name + short address + chain chip, Settings gear.

### Discover: the green scanner (top priority)
- New `scanner/` package: `FlashScanner` scans every enabled chain, pair and size in parallel: sizes `$10, $50, $100, $500, $1,000, $3,000, $10,000, $100,000` plus the configured size, each capped at the lender's live on-chain liquidity (Aave/Spark read the aToken balance, other lenders the pool contract balance).
- Routes: ParaSwap round trips on EVM, Jupiter round trips on Solana, and cross-venue legs combining ParaSwap and KyberSwap (1inch and 0x are wired behind their API keys). The round-4 1-token sizing path (`ScanSizes.ONE_TOKEN_AMOUNT = 1.0`, $3,000 preset) is kept and unit-tested.
- Costs: gross from live quotes, lender fee named on every card (`Balancer V2 Vault 0%` for zero-fee lenders), gas from `eth_gasPrice` × FlashExecutor gas plus a modeled L2 L1-data fee on L2s; Solana priority fee from `getRecentPrioritizationFees`. Net = gross − loan fee − gas.
- `DiscoverScreen` rewritten: status strip (wallet, last refresh, per-chain refresh, scans/min, greens, quotes ok/total), **Hot now**, scanner dashboard (sizes, global min net, scan depth, auto-refresh, EVM chain toggles with effective values and sources, Solana section, Sui section with honest off note, liquidations scan control), streaming results with full size tables on tap, live **suggestions** for red deals (better size, better route, cheaper lender, gas price to wait for, other chain) with one-tap Apply, and **Flash (One-Tap)** / **Edit in Flash** on each deal. Concurrent refresh is a real auto-refresh timer (default 12 s, adjustable) plus pull-to-refresh.
- Before Execute the deal is re-quoted; if net is below the min net, the execution is blocked with the new numbers.
- KyberSwap public endpoint rate-limits bursts: calls are paced and a 90 s circuit breaker opens after two HTTP 429s, so one throttled venue never stalls a scan.

### Settings architecture, wallets, one-tap deploy, separate chain families
- Settings (gear) is a dashboard of category cards: **Wallets**, **Contracts and Deploy**, **Chains**, **Lenders and DEX sources**, **API keys**, **App icon**, **Appearance**, **Diagnostics**, **About**. Each opens its own page.
- **Contracts and Deploy** is the only place to deploy: per wallet, per EVM chain a row with Not deployed / Deploying / Deployed (address + explorer link) / Not supported, one-tap deploy with gas estimate shown first, and **Deploy on all supported chains**. Solana and Sui show "No contract needed". Every deploy button was removed from Wallet and Flash.
- **Wallets**: named at create/import (default `Wallet N`), renamable, per-wallet detail page with EVM/Solana/Sui addresses (copy + explorer, never editable), deploy status, export seed phrase, remove; **Make active** switches the active wallet and updates every tab and the header.
- **Chains**: global defaults (loan size, min net, slippage) plus per-chain overrides with a "Use global default" toggle per field and the effective value shown per chain.
- **API keys**: Jupiter, 1inch, 0x, Helius, Alchemy, QuickNode, Birdeye, Odos, Custom RPC — Keystore-encrypted, masked, each row shows its mode (keyed / public endpoint / stored only). Jupiter switches to `api.jup.ag` with `x-api-key` when a key is set (else `lite-api.jup.ag`); 1inch uses `Authorization: Bearer`; 0x uses `0x-api-key` + `0x-version: v2`; Odos is stored only because its hosted API shut down on 30 July 2026.
- **Chain family separation enforced by types**: sealed `FamilyContext` (`Evm` with `EvmAddress`/`EvmToken`, `Solana` with `SolanaAddress`/`SplToken`, `Sui` with `SuiAddress`/`SuiCoinType`); `FamilyContextFactory` and `ScanSourceRegistry` give each family only its own tokens, sources, RPC and fee model. Unit tests prove foreign addresses/sources are rejected.
- **Crash catcher**: uncaught exceptions are saved to a file; Settings › Diagnostics shows the last crash with Copy and Clear; no auto-upload.

### Moved / removed
- Removed from Wallet: deploy buttons, create/import dialog duplicate (create is one tap on the Wallet tab, import lives in Settings › Wallets and on the Wallet tab).
- Flash tab: manual builder only (chain, strategy, lender, amount, simulate, execute); no scan button, no min-net filter, no deploy button. If the wallet has not deployed on that chain the simulate reason says "Deploy FlashExecutor in Settings › Contracts and Deploy first for …".
- Positions: pull-to-refresh + liquidation list; Activity: pull-to-refresh + empty state; every list has an empty state.

### Tests
- JVM: 70 tests (69 executed + `LiveScanProofTest` skipped unless `LIVE_SCAN=1`): FlashAbiTest 7, FlashStrategyBuilderTest 8, MultiChainSignerTest 7, Round4LogicTest 15, ScannerLogicTest 8 (net math, size capping/1-token path, family separation, suggestions, chain config resolver, icon alias order), PonsFlashRobolectricUiTest 24 (every tab, every Settings page, wallet create/import/rename/remove, deploy-only-in-Settings, icon switch with exactly one alias enabled, scanner controls, API keys, send validation, rotation).
- Instrumented: `PonsFlashUiTest` 17 tests on the API 30 emulator.

## Round 4 — Finish, clean and prove on GitHub (v2.0.0 / versionCode 5) — 2026-12-28

- **Crashes fixed**: every coroutine goes through `launchSafe` (one `CoroutineExceptionHandler` on `Dispatchers.IO`); `refreshBalances` uses `supervisorScope` + per-chain `runCatching` and shows per-chain balance errors instead of crashing. `PonsFlashApplication` installs `CrashReporter`: saves time, version, screen and stack trace to a file; Settings shows the last crash with Copy and Clear (no auto-upload).
- **One-tap deploy**: `FlashExecutor` bytecode + SHA-256 embedded from the Foundry build; per wallet and chain, owner = the wallet, constructor allowlist = verified lenders/routers.
- **Tests and CI**: 55 JVM tests, 16 Foundry tests (7 local + 9 fork), 14 instrumented Compose UI tests, emulator walk on the signed R8 release APK, Robolectric offline jars downloaded through Gradle (no Maven Central calls at test time), R8-off size baseline, `apk-sizes.txt`.
- **Docs**: TEST_REPORT.md, ADDRESSES.md, HANDOFF.md, MANIFEST.md, BUILD_STAMP.txt.
