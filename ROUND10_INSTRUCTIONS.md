PONS FLASH ROUND 10 – FULL INSTRUCTIONS, RUN UNTIL RELEASED (Flash v1.6.0, versionCode 23)
You take over Flash. Read this whole message, then on branch pons-flash read PROGRESS.md, DONE.md, DIAGNOSTICS.md, CHANGELOG.md, HANDOFF.md, ADDRESSES.md, .github/workflows/ci.yml, ci/ and proof/ before changing anything.

0. GOAL – DO NOT STOP BEFORE THIS
Flash v1.6.0 released as GitHub prerelease flash-v1.6.0 from one commit where:
• the release gate in section 8 passes (fully green CI run, proof jobs that can really fail),
• DONE.md is ticked with test/file + CI run id, and anything not done is honestly marked BLOCKED or N/A with evidence,
• everything in sections 3–6 works in the app.
Round 9 (v1.5.0) was never released; its work is included in v1.6.0. Do not release v1.5.0.
Do not stop to ask questions: decide with these rules and write the decision in PROGRESS.md. Only if a hard model/usage limit stops you: everything must already be committed (section 9), and your last words are "NOT FINISHED" plus the exact next step. Never describe unfinished work as done.

1. YOUR WORKSPACE (first thing)
• Install and use: JDK 21, Android SDK (platform + build-tools the project uses), Gradle wrapper, Foundry (forge, anvil, cast), Python 3, jq. Prove it: ./gradlew testDebugUnitTest assembleDebug and forge build && forge test run locally. Write the result in PROGRESS.md.
• Never send real mainnet transactions from your workspace or CI. Forks only, anvil test keys only. Real trades and executor deployments happen only from the owner's phone.

2. CONTEXT AND STATE
• Repo github.com/jisson4k/PonsLaunchpad (public). Work ONLY on branch pons-flash. Main = Pons Launcher: never touch, never merge.
• App Flash (app.flash): Kotlin, Jetpack Compose, Miuix. Flash-loan arbitrage scanner + executor through the owner's FlashExecutor (contracts/src/FlashExecutor.sol).
• Releases: flash-v1.4.0 prerelease (fd579ec) stays as is.
• Round 9 state (head fdaa915 or newer): contract v3 (per-call approvals reset to 0, force-approve for USDT), executor recognition for all old versions, greens only after latest-block eth_call, block/age on cards, Execute re-picks size, Auto Flash ON default, reason toasts, sent vs landed, Flashbots/sequencer send, nonce manager, UI polish, proof jobs that can fail, DAI full-balance fork test.
• Run 53222959993 (39a4d58): every job green EXCEPT Forced-green profit (arb) and Speed proof (arb). Run 53232754112 (fdaa915, "arb receipt recovery") was the third Arbitrum attempt: read its result first.
• Live scan (53222959993): 343 cycles, avg 10.50 s, 17,432 quotes, 651 failed, Kyber failing in 315 cycles and ParaSwap in 216, 0 greens. Best candidate eth WETH/USDC $1,545.82 net +$0.192 (ParaSwap → Uniswap v3) never became green. Conclusion: discovery through aggregator HTTP quotes every 10 s is too slow and too fragile. Section 3 replaces it.

3. NEW ENGINE: LIVE POOL STATE, EVERY BLOCK (top priority)
3.1 Stop using aggregator HTTP quotes for discovery. Per chain: WebSocket subscription to newHeads and to Sync/Swap/Mint/Burn logs of indexed pools (HTTP polling fallback per block). Keep reserves, sqrtPrice, ticks and liquidity in memory and update them from logs.
3.2 Compute routes locally every block with exact on-chain math: Uniswap v2 and forks, Uniswap v3 and forks (tick crossing), Uniswap v4 pools (PoolManager, hooks-free pools only unless the hook is verified harmless), Solidly/Aerodrome stable + volatile, Curve (get_dy via Multicall3, cached per block), Balancer v2/v3 weighted and stable. Size search by optimisation (ternary/golden search), not a fixed ladder.
3.3 Only the best candidates per block go to the final check: exact executor calldata + eth_call at the latest block. Aggregators (ParaSwap, Kyber) stay only as an optional extra leg, never required, with circuit breakers when they fail.
3.4 Pattern: collector → strategy → executor (read Paradigm Artemis and Flashbots simple-arbitrage as references; write it in Kotlin in the app, don't copy code).
3.5 Target: candidate to sent inside the same block on Base/Arbitrum/Optimism (<1 s), next block on Ethereum. Measure it (proof/speed.md).
3.6 Keep the safety: green only after eth_call success with minProfit = expected net; auto downgrade of stale greens; decoded skip reasons.
3.7 The Arbitrum forced-green and speed jobs must pass with the new engine. If the old scanner path still fails, drop it; don't spend more than 2 hours debugging the old path.

4. MARKETS: CHAINS AND VENUES
4.1 Chains: Ethereum, Base, Arbitrum (existing) + Optimism, Polygon, BNB Chain, Avalanche, Sonic (Fantom successor). Each needs verified flash lenders (Balancer v2/v3 0% where deployed, Aave v3, Morpho where deployed, Uniswap v2/v3 flash swaps, Maker DssFlash on Ethereum), verified routers/pools, RPC + backup RPC (public endpoints; never commit keyed URLs), native gas pricing, block time. Robinhood chain stays disabled.
4.2 Modern venues (verify every address from verified source and cite in a code comment): Uniswap v2/v3/v4, SushiSwap v2/v3, PancakeSwap v2/v3, Curve, Balancer v2/v3, Aerodrome v2 + Slipstream (Base), Velodrome (Optimism), Camelot v2/v3 + Ramses (Arbitrum), QuickSwap (Polygon), Trader Joe / LFJ + Pangolin (Avalanche), Shadow/SwapX or the main Sonic DEXes, Maverick where deployed, BaseSwap/Alienbase (Base).
4.3 Legacy venues (still live, arbitrage legs only): Uniswap v1 (Ethereum, ETH not WETH), Bancor v2.1 (Ethereum), old Uniswap v2/Sushi long-tail pairs, PancakeSwap v1 router (BNB), QuickSwap old pools + JetSwap (Polygon), SpookySwap/SpiritSwap/Beets (Fantom/Sonic), old Trader Joe v1/Pangolin pairs (Avalanche). Balancer v1: DO NOT swap through it (known rounding drain bug).
4.4 Pool indexer: factory events per venue → pools with tokens, fee, reserves, last swap block. Keep pools above a liquidity floor whose tokens have a real exit market. Save the index so relaunch is fast.

5. STRATEGIES (each one a toggle)
A. Arbitrage (2-leg, cross-DEX and cross-version on the same pair).
B. Triangle (3-leg, with spot-gap pruning).
C. Legacy (legacy pool vs deepest modern venue).
D. Peg: Maker/Sky PSM 1:1 vs DEX price; Liquity v1 redemption when LUSD < $1 (buy LUSD, redeem for ETH).
E. Vault rates: ERC-4626 and wrappers with instant deposit/redeem (sDAI, wstETH wrap/unwrap) vs their DEX pool price.
F. Keeper rewards: Maker Dog.bark (tip + chip) and Clipper.take with a flash loan; Liquity v1 liquidation gas compensation; other live public caller incentives only if verified live and paid.
G. Liquidations: genuinely underwater positions on live lending markets (Aave v2/v3, Compound v2/v3, Morpho, live forks) via flash loan, using the protocol's own liquidation function and oracle.
Each strategy: scanner module, executor support, forced-green fork test, safety cases, per-trade report, near-miss data.

ETHICAL LINE (hard): only trades at a pool's public price and designed, public incentives (PSM, redemptions, auctions, liquidations, caller rewards). Never: sandwiching or front-running users, borrowing against broken oracles, withdrawing or claiming other users' stranded LP/stakes, exploiting any bug. If a real bug is found, write it in DIAGNOSTICS.md for a bug bounty and don't touch it.

6. APP AND UI
6.1 Strategy row: every strategy is a chip in the same style as Arbitrage/Triangle, same height as the Auto Flash chip. Each toggle persists across restarts and updates. The scanner runs only enabled strategies. Default ON for every strategy whose executor support is deployed on that chain.
6.2 Home (Discover): deals from all enabled strategies in one list, same cards as now: collapsed card shows only the flash icon; expanded card shows the flash icon + Execute. Each card has a pill inside it with the strategy name (Arbitrage, Triangle, Legacy, Peg, Vault rate, Keeper, Liquidation). Turning a toggle OFF removes its cards right away; ON makes them pop in.
6.3 Auto Flash (master ON/OFF + one Stop) controls every strategy the same way; a strategy's toggle decides what Auto Flash may send. Reason toasts for every skip, as now.
6.4 Executor v4 (executorVersion() = 4): one contract with every new function (all DEX adapters incl. v4/Curve/Solidly/Balancer/Bancor/Uni v1, DssFlash and Uni v2/v3 flash-swap callbacks, PSM, Liquity redeem/liquidate, Maker bark/take, lending liquidations, 4626 deposit/redeem). Keep: owner-only, allowed targets only, per-call approvals reset to 0, end check (loan + fee + minProfit or revert), no funds left in the executor.
6.5 Settings → Deployment page: for each chain, read online the deployed executor (code hash, executorVersion(), supported functions). Show per chain: Not deployed / Outdated (missing: Legacy, Peg, …) / Up to date, with one-tap Deploy/Upgrade from the owner's wallet and the gas needed. Strategies the chain's executor can't run show greyed with the reason on their chip and cards, and Auto Flash skips them with that reason. Recognise every executor version ever released.
6.6 Bug: Android system back (gesture or button) exits the app. Fix: all screens in one NavHost; system back pops the stack like the top-bar arrow (BackHandler / predictive back). Back on Discover root exits.
6.7 Keep: blue scan line, wallet pill + copy, block/age on cards, status line, Activity trade log with Share export (finish it if missing), no app lock/PIN/confirm prompts.

7. PROOF (what must be real)
7.1 Forced-green fork test: for every strategy on every chain where it exists, skew or set up a real pool/position on a pinned fork, let the real engine find it, let the real app pipeline execute it, check profit landed in the owner wallet (within 1%) with zero dust.
7.2 Matrix proof/matrix.md generated by CI: strategy × chain × lender × asset × venues, result, profit, gas, run id. Safety cases per strategy (unprofitable/minProfit, non-owner, target not allowed, stale state, zero balance) fail cleanly with a decoded reason and no loss. Golden-vector test for calldata.
7.3 Live scan: run on all chains by workflow_dispatch (60 min, up to 3 h if useful). Every verified green is executed on a fork pinned to its block and must land. Report per chain and per strategy: greens, landed, near-miss top 10, reasons. Live greens are measured and reported; they are NOT a release requirement (section 8).
7.4 Speed (proof/speed.md): p50/p95 per stage per chain (state update, route calc, eth_call, sign, send).
7.5 Soak 30 min, emulator on the signed release APK with screenshots: chips + toggles, strategy pills on cards, cards popping in/out on toggle, Deployment page states, Auto Flash reason toast, system back on every sub-screen, no crash/ANR.
7.6 Reports committed: proof/trades.jsonl, proof/TRADES.md, proof/near-miss.md, proof/matrix.md, proof/speed.md, proof/soak.md, proof/emulator.md, DIAGNOSTICS.md (green rate per chain/strategy, landed rate, why greens vanished, top reverts, next improvements), TEST_REPORT.md from the final run. No hand-written numbers.

8. RELEASE GATE (lighter, so you don't get stuck)
Required for [release]:
• Build, unit tests, lint, signed APKs, Foundry tests, golden vector: green.
• Forced-green profit landed on the forks of Ethereum, Base and Arbitrum with the new engine (Arbitrum included).
• For each new chain: at least one forced-green profit landed.
• For each strategy: at least one forced-green profit landed on at least one chain, plus its safety cases.
• Soak, emulator (incl. back button, chips, pills, Deployment page), speed report, live scan report: jobs green and files committed.
NOT required: a number of live greens, speed targets, every matrix cell. Time-box: if a matrix cell (strategy × chain) is still failing after 2 hours of focused work, mark it BLOCKED in matrix.md and DIAGNOSTICS.md with the exact reason and evidence, hide/disable that strategy on that chain in the app (greyed with reason), and move on. A strategy that doesn't exist on a chain is N/A with a source. Unmet speed targets are reported with the measured number and reason.
Never fake a pass: BLOCKED is fine, fake green is not.

9. HOW TO WORK (so nothing is lost)
• Order: (1) read run 53232754112 result; (2) engine core + indexer on Ethereum/Base/Arbitrum, forced greens green there; (3) executor v4 + Deployment page + toggles/cards/back button; (4) new chains; (5) strategies C–G; (6) live scan, matrix, docs; (7) release. Use sub-agents in parallel, one per area, each on its own files.
• Push your first compiled change within the first hour. Commit WIP with [skip ci] and update PROGRESS.md at least every 45 minutes.
• Test locally first. Never push while a CI run is in progress. Batch fixes, one push. Use workflow_dispatch to rerun single proof jobs. While CI runs, keep working locally. No sleep loops.
• Make CI jobs cheaper: matrix per chain only on [proof]/[release]/dispatch; a normal push runs build + unit tests + Foundry.
• Job logs need admin (403): every job writes its failure details (failing test, assertion, decoded revert, last 100 log lines) to $GITHUB_STEP_SUMMARY, to a GitHub ::error:: annotation, and to a proof/ file committed with if: always().

10. HARD RULES
• pons-flash only. Never merge to main, never tag or create releases by hand. "[release]" in the commit message triggers the CI release job: prerelease flash-v1.6.0, never Latest, tag on that commit.
• No mock data, SampleData, kotlin.random, fake delays, placeholder numbers, fake greens or hand-written proof numbers.
• Never invent addresses, ABIs, selectors or byte offsets: verify from verified source (block explorers or official docs) and cite in a code comment. ADDRESSES.md lists every address per chain with its source.
• Public repo: never commit or print keys, seeds, keyed RPC URLs or signing config. Keep the env-var signingConfig. No pull_request_target.
• No app lock, PIN, biometrics or confirm prompts. No address input boxes except the Send recipient.
• Profit rule: net > $0 after loan fee and gas is green. Auto Flash ON by default, one master Stop.
• versionName 1.6.0, versionCode 23 everywhere. CHANGELOG 1.6.0 includes the Round 9 work.

11. REPORTS
At each push write in PROGRESS.md: commit SHA, run id, every job's result, causes and fixes, DONE.md count, BLOCKED/N/A list. Final report in the chat: release link, run id, forced-green profit per strategy per chain, live scan results per chain and strategy (greens, landed, near misses), matrix, speed p50/p95, soak, emulator screenshots, the Deployment steps the owner must do on the phone (which chains, which version, gas needed), and a plain list of anything BLOCKED, N/A or not verified.
