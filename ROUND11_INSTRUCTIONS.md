PONS FLASH ROUND 11 – FULL APP, REAL GREENS (target flash-v1.7.0, versionCode 24)
You are starting from the zip of branch pons-flash (head 8a9e80f, flash-v1.6.0 released from run 53307172460). Repo jisson4k/PonsLaunchpad. Read PROGRESS.md, BLOCKED.md, ROUND10_LEAN_FINISH.md and ROUND10_INSTRUCTIONS.md first, then this file. Save this file in the repo as ROUND11_INSTRUCTIONS.md in your first commit.
GOAL: no more shells. Every strategy and every chain in the app really scans, shows real cards and can flash. Routes are built so greens are actually possible (different venues, optimal size, fresh block state). Proven in CI on forks and measured live.
0. HOW YOU WORK (unchanged, because your Cloud hits resource limits)
• One run, no messages to or from the owner, never wait for "continue". After every step: commit, push, update PROGRESS.md (DONE / BLOCKED / NEXT), start the next step.
• Your machine only edits and compiles: timeout 15m ./gradlew --no-daemon -Dorg.gradle.jvmargs=-Xmx2g :app:testDebugUnitTest --tests "<class>", then ./gradlew --stop. No local emulator, anvil, long scans or background processes. Never keep unpushed work longer than 20 minutes.
• GitHub Actions is the heavy machine: parallel jobs, each under 5 minutes, caches for Gradle/Foundry RPC/AVD, pinned fork blocks in ci/fork-blocks.json, workflow_dispatch inputs job + chain to rerun one piece. Push and keep coding; read results via the GitHub API between steps.
• Time-box 45 min per item with no progress: BLOCKED with evidence, grey it out with the reason in the app, move on.
1. WHAT THE OWNER SAW ON v1.6.0 (fix all of these)
Screenshot: "Slow network · 3 on · 3 armed · 2 pairs · 0 green · 14.5s cycle".
a) Every card says "Uniswap v3 round trip" or "Uniswap v3 loop": both legs on the same venue/pool, so it always loses two fees. Never build same-pool round trips.
b) Every card says "blk 0": the block number never reaches the quote. The WebSocket feed is not feeding on device.
c) WSS turnover: endpoints keep reconnecting/rotating -> "Slow network", 14.5 s cycle.
d) Tapping Flash on a card leaves it stuck on "Gone: now $-0.06 at $0k". "$0k" is a format bug and the card never resolves.
e) Fixed sizes on every card (1 USDC, 0.661498 WETH): not sized per route.
f) Only 3 chains and 2 pairs scanned.
g) Legacy/Peg/Vault rate/Keeper/Liquidation chips are empty shells. Tapping Legacy shows a toast "Legacy needs executor v4 on Ethereum (found v1). Open Settings…" and does not toggle.
h) BLOCKED.md wrongly says forced-green eth failed. It landed in run 53304163992. Base failed with "no verified lender holds WETH" (lender balance read on the fork). Arb failed on Maven Central 429 (infra).
The UI is smooth: keep the look, the nonstop blue scan line, spacing and flow. No redesign.
2. STEPS (in order, no stopping)
STEP 1 – Block feed and WSS (fixes b, c)
• One sticky WSS per chain, kept alive with ping; on reconnect resubscribe newHeads + Swap/Sync logs and backfill missed blocks with eth_getLogs. Health score per endpoint; switch only after 3 failures in a row, with backoff. Never rotate healthy sockets.
• HTTP fallback: if no head for 2 blocks, poll eth_blockNumber + multicall pool state per block until the socket is back. blk is never 0; a card with no block is not shown.
• Settings > Network: per-chain feed status (WSS / polling, last block, age, endpoint).
• Cycle = per chain, driven by that chain's new block, not one global loop. Status line shows the slowest chain age, not a global 14.5 s.
• Tests: unit test for reconnect + backfill; CI job kills the socket mid-run, feed recovers < 5 s, no lost head.
STEP 2 – Route builder that can be green (fixes a, e, f)
• Venue graph per chain: every pool we support (Uniswap v3 all fee tiers, Uniswap v2 and Sushi v2, Aerodrome/Velodrome volatile + stable, Curve, Balancer v2 weighted + stable, PancakeSwap v3 on BNB, Trader Joe / Pharaoh on Avalanche where verified, Shadow / SwapX on Sonic where verified). Addresses and ABIs from verified source, cited in code.
• Routes: 2-leg = buy on pool A, sell on pool B where A != B (different venue OR different fee tier of the same pair). 3-leg triangles over the token set with at least two distinct pools. Reject any route whose legs hit the same pool.
• Token set per chain: WETH/WNATIVE, USDC, USDC.e, USDT, DAI, WBTC/cbBTC, plus the 10–20 most liquid tokens on that chain from factory events (TVL floor $20k per side). Pairs scanned per chain shown in the status line.
• Pre-filter every block from local pool state: spot gap between pools minus both fees. Only routes with a positive fee-adjusted gap get exact pricing.
• Exact pricing with local math (v3 ticks, v2 xy=k, Solidly stable curve, Curve StableSwap, Balancer weighted/stable) and the optimal size found by search on that math (golden section / closed form for v2), capped by pool depth and lender liquidity. Card shows that size, never a constant.
• Lender per route: cheapest that holds the loan token on that chain (Balancer 0%, Morpho 0%, Aave v3 fee, Uniswap v2/v3 flash). Fix the Base lender read: read balanceOf(vault) for the loan token at the fork block from the real token contract; if none holds WETH, borrow USDC and route from USDC.
• Green = net > $0 after loan fee, gas (real fee data for that chain now) and L1 data fee on L2s. Confirm every green with eth_call at the latest block before it is shown. Cards older than 2 blocks drop.
• Report near-misses (top 20 by net) so a 0-green window still says how close we are.
STEP 3 – Executor v4 complete
• All adapters: Uni v3 (SwapRouter02 + direct pool swap with callback), Uni v2/Sushi direct pair swap, Solidly/Aerodrome, Curve exchange/exchange_underlying, Balancer v2 batchSwap, PancakeSwap v3. Lenders: Balancer v2, Morpho Blue, Aave v3, Uni v2 flash swap, Uni v3 flash (pool check in callback), Maker DssFlash on Ethereum.
• Full balance on every leg (verified offsets only), end check balance >= loan + fee + minProfit, zero dust, approvals reset, owner-only, allowlist.
• Foundry: unit + fuzz + invariant per adapter, gas report. Add the v4 runtime hash to PRIOR/accepted hashes; keep all old ones.
STEP 4 – Strategies for real (fixes g)
Rule from the owner: every strategy chip toggles ON out of the box, even with an old executor (found v1). The scanner runs and shows real cards so the owner gets ideas. Only the card's Flash button and Auto Flash are gated, with a small pill "needs executor v4 to flash" that opens Settings > Deployment. Remove the blocking toast.
• Arbitrage / Triangle: from step 2.
• Peg: stablecoin and LST/LRT pools (USDC/USDT/DAI, stETH/wstETH/ETH, cbETH, rETH, weETH) where the pool price is off the redeem/oracle price beyond fees; route through the deepest pool on the other side.
• Vault rate: ERC-4626 vaults and LST wrappers where the DEX price differs from convertToAssets()/exchange rate beyond fees; mint/redeem leg only if instant and public.
• Keeper: public keeper incentives that pay the caller by design (e.g. liquidation auctions, harvest/compound functions with a published caller reward). Show the reward vs gas; list source docs.
• Liquidation: Aave v3, Compound v3, Morpho Blue, Spark positions with health factor < 1, flash-loan the debt, liquidate, sell collateral on the best pool, repay. Read positions from events + multicall, real oracle prices.
• Legacy: old still-live pools (Uniswap v1, old v2/Sushi long-tail, Balancer v1, early Curve, Bancor) as route legs against modern pools, per the legacy plan in ROUND10_INSTRUCTIONS.md.
Each strategy: scanner module, card pill, Auto Flash, one forced green on a fork (Foundry, pinned block) + safety cases. If a strategy can't exist on a chain, mark N/A with a source.
Ethical line (hard): public prices and designed public incentives only. No sandwich/front-run, no bug exploits, no draining stranded LP/stake funds, no borrowing against a broken oracle.
STEP 5 – All chains live
Ethereum, Base, Arbitrum, Optimism, Polygon, BNB, Avalanche, Sonic. Avalanche factory 0x740b1c1de25031C31FF4fC9A95f55469275DbF70 had no code on the RPC: find the verified one or mark BLOCKED. Extend E2EProfitableTradeForkTest beyond chain ids 1, 8453, 42161. One forced green per chain. Settings > Deployment: executor version and code hash per chain, Outdated/Upgrade, one-tap deploy per chain, greyed strategies with the reason.
STEP 6 – Execution and card flow (fixes d)
• Tap Flash: fresh quote at latest block, re-pick the optimal size, eth_call, send. Card then shows one final state within a few seconds: Sent -> Landed (+$x, tx link) / Reverted (reason) / Skipped (reason, fresh net). Never stuck. Fix "$0k" formatting ($0.06, $1.2k).
• Send path: Base/Arb/Opt straight to the sequencer RPC with a sensible priority fee; Ethereum through Flashbots Protect (verified endpoint) so reverts are not mined. Cached nonce and fee data. Measure quote->sent and sent->receipt p50/p95 per chain.
• Auto Flash ON by default executes every confirmed green on chains with v4; toast the reason when it can't.
STEP 7 – Proof in CI (parallel, each job < 5 min)
• build: unit (sharded), lint, APKs, Robolectric Compose tests for chips/toggles/card states/back button.
• contracts: forge build/test, fuzz, invariant, gas report.
• proof matrix (one job per chain, fail-fast false): forced green per chain per strategy with engine-made calldata (golden vectors from Kotlin tests), pinned blocks, RPC cache. Writes proof/matrix.md and proof/forced.md from output only.
• live (report + gate): 10-minute live scan per chain on real RPCs, read-only. Every green found is fork-executed at its block and must land. Report greens, near-misses, pairs/routes scanned, block age, cycle p50/p95 per chain in proof/live.md.
• emulator smoke on [release]: install, launch, toggle every chip, open Settings > Deployment and Network, back on 3 screens, no crash.
• Fix Maven 429: Google Maven mirror + Robolectric jar cache (already in 235a13b), retry once.
STEP 8 – Docs and release
BLOCKED.md corrected (eth landed in run 53304163992) and current; DONE.md with run ids; DIAGNOSTICS.md (which venues/strategies produce greens or near-misses); TEST_REPORT.md from the final run; CHANGELOG 1.7.0. versionName 1.7.0, versionCode 24. Commit with [release]: CI creates prerelease flash-v1.7.0.
3. RELEASE GATE
Required: build/unit/lint/APKs; Foundry incl. fuzz/invariant; forced green landing per chain AND per strategy (or BLOCKED/N/A with evidence); no same-pool routes anywhere (unit test); blk never 0 (test); WSS recovery test; card never stuck (test); strategy chips toggle on v1 executors (test); emulator smoke; docs.
Live: the 10-min live scan must run on all chains and report. Every live green it finds must land on the fork. Live greens are the target: if the market shows none in the window, release anyway with the near-miss report (do not fake or force live numbers).
4. HARD RULES (unchanged)
pons-flash only, never main, never touch Pons Launcher, no manual tags/releases; [release] = CI prerelease, never Latest. No mock data, SampleData, kotlin.random, fake delays, placeholder or hand-written numbers. No invented addresses/ABIs/selectors/offsets (cite verified source). Never commit keys; env-var signingConfig. No app lock/PIN/confirm prompts. No address inputs except Send recipient. Net > $0 after fee and gas = green. Auto Flash ON by default, one master Stop. Robinhood stays disabled.
