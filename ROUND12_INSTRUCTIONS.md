PONS FLASH ROUND 12 – MORE VENUES, REAL GREENS, FULL CI PROOF (target flash-v1.7.0, versionCode 24)
Start from the zip of branch pons-flash at 0f702a0 ("Round 11 WIP"). Repo jisson4k/PonsLaunchpad. Read PROGRESS.md (section "Round 11"), ROUND11_INSTRUCTIONS.md, BLOCKED.md, then this file. Commit this file as ROUND12_INSTRUCTIONS.md first. This round finishes Round 11 and releases v1.7.0.

WHY THERE ARE NO GREENS YET (owner's phone + code review of 0f702a0)
• Too few venues. Local engine only knows Uniswap v3 + a few v2 clones: eth = Uni v3, Uni v2, Sushi v2; base = Uni v3, BaseSwap; arb = Uni v3, Sushi v2; bnb = Uni v3, Pancake v2; opt/poly/avax/sonic = Uni v3 only. Base has no Aerodrome (its biggest DEX), Arbitrum no Camelot/Pancake v3, Optimism no Velodrome. Greens come from price gaps BETWEEN venues, so with 1-2 venues per chain there is almost nothing to catch.
• localBestOut() takes only the best Uni v3 fee tier; if that tier is the excluded buy pool it skips Uniswap entirely instead of trying the next tier.
• Strategies Peg / Vault rate / Keeper / Liquidation / Legacy: enum + chips only, no scanner module anywhere in FlashScanner.
• Nothing from Round 11 is proven in CI yet (0f702a0 was [skip ci]).
Kept from 0f702a0 (do not redo): sticky WSS + backfill + HTTP fallback (PoolStateStream/FeedPolicy), RouteValidator (no same-pool), per-route size search, multiple jobs per chain per cycle, blk never 0, "$0k" fix, card badges clear after 5/15/60 s, chips on by default with "needs executor v4 to flash" gate, Settings > Network, version 1.7.0/24, executor contract executorVersion() = 4 with Aave/Balancer/Morpho/UniV2/UniV3/ERC3156/Uni v4 lenders.

0. HOW YOU WORK (you are on a smaller model with a small context now)
• Small steps. One step = one focused change + its unit test + commit + push + PROGRESS.md line. Never hold more than one step of unpushed work.
• Keep context small: read only the files the step touches (grep first, then sed -n ranges). Don't paste whole files. Don't re-read this file fully each step; read the step you're on.
• Local: compile + the one test class you changed (timeout 15m ./gradlew --no-daemon -Dorg.gradle.jvmargs=-Xmx2g :app:testDebugUnitTest --tests "<class>"; ./gradlew --stop). Everything else (forks, emulator, live scan) runs on GitHub Actions. Push, move on, read CI results between steps via the GitHub API.
• Never stop to ask the owner. Never wait for "continue". If the turn is killed, PROGRESS.md NEXT says the exact next step.
• Time-box 45 min per item with no progress: BLOCKED with evidence, grey it in the app with the reason, next step.

1. STEPS (in this order)

STEP A – CI green on 0f702a0 (first, before new code)
Push a commit without [skip ci]. Fix until build, unit (sharded), lint, APKs, contracts (forge test, fuzz, invariant) are green. Fix Base forced-green lender read (balanceOf(vault) of the loan token at the fork block from the real token contract; if no lender holds WETH, borrow USDC and route from USDC). Keep the Google Maven mirror + Robolectric jar cache for the Maven 429.

STEP B – Venue registry (the main green multiplier)
Make one VenueRegistry: per chain, list of venues with kind (UNI_V3_FORK, UNI_V2_FORK, SOLIDLY, SOLIDLY_CL, ALGEBRA, CURVE, BALANCER_V2), factory, router/quoter, fee model, init code hash where needed. Every address from official docs or a verified explorer contract, with the source URL in a comment. If you can't verify one, leave it out and list it in BLOCKED.md. Never guess.
Add first the ones that reuse math you already have (cheapest, biggest gain):
• Uniswap v3 forks (same tick math, different factory): PancakeSwap v3 (eth, base, arb, bnb), SushiSwap v3 (eth, base, arb, opt, poly, avax), Uniswap v3 on every chain.
• Uniswap v2 forks (same xy=k): Uniswap v2 (eth, base, arb, opt, poly, bnb, avax), Sushi v2, Pancake v2, QuickSwap v2 (poly), Trader Joe v1 (avax), Biswap (bnb).
Then new math:
• Solidly volatile + stable: Aerodrome (base), Velodrome v2 (opt), Thena (bnb), Ramses/Pharaoh (arb/avax), Shadow/SwapX (sonic) where verified. Stable curve x3y+y3x=k.
• Concentrated Solidly (Aerodrome Slipstream, Velodrome Slipstream): v3-style ticks with tickSpacing pools.
• Algebra (Camelot v3 arb, QuickSwap v3 poly): v3-style ticks, dynamic fee read per block from globalState.
• Curve stableswap (eth, arb, opt, poly, base): get_dy from the contract per block (exact), local math optional.
• Balancer v2 weighted + stable (eth, arb, base, poly, opt): queryBatchSwap per block.
For each venue: pool discovery from factory (events or getPool/getPair for the token set), state per block in the multicall, swap leg builder for the executor, unit test comparing local quote to the on-chain quoter on a pinned fork block (must match to 1 wei for v2/v3 forks, within 1 bps for others).
Status line shows venues and pools per chain ("Base · 7 venues · 64 pools").

STEP C – Route search across venues
• For each token pair, gather every pool on every venue. Fix localBestOut: rank all pools, skip only the excluded pool, take the next best (different fee tier of Uni v3 counts as a different pool).
• Pre-filter each block: spot price per pool, fee-adjusted gap between every pool pair; only pairs with a positive gap after both fees go to exact sizing.
• Triangles: 3 different pools, any venues.
• Token set per chain: WETH/native, USDC, USDC.e/USDbC, USDT, DAI, WBTC/cbBTC, LSTs (wstETH, rETH, cbETH, weETH where present), plus top 15 tokens by pool TVL found on the venues (floor $20k per side). Drop fee-on-transfer/rebasing tokens (simulated transfer test).
• Optimal size by search on the exact math, capped by pool depth and lender liquidity. Lender = cheapest that holds the loan token (Balancer/Morpho 0%, then Uni v3/v2 flash, then Aave).
• Green = net > $0 after loan fee + gas (live fee data) + L1 data fee on L2s, confirmed by eth_call at the latest block. Near-misses (top 20) logged.

STEP D – Strategies for real (scan and show on any executor; only Flash is gated)
• Peg: stable/stable and LST/ETH pools across Curve/Balancer/Solidly-stable/Uni vs each other and vs redeem rate; route through the deepest pool on the other side.
• Vault rate: ERC-4626 and LST wrappers where DEX price differs from convertToAssets()/exchange rate beyond fees; instant public mint/redeem legs only.
• Liquidation: Aave v3, Compound v3, Morpho Blue, Spark positions with HF < 1 (events + multicall, protocol oracle prices); flash the debt, liquidate, sell collateral on the best pool, repay.
• Keeper: public caller rewards by design (documented harvest/compound/auction bonuses); show reward vs gas with the doc link.
• Legacy: still-live old pools (Uni v1, old v2/Sushi long tail, Balancer v1, early Curve, Bancor) as legs vs modern pools.
Each: scanner module, cards with strategy pill, Auto Flash, one forced green on a fork (Foundry, pinned block) + safety cases; N/A with source where it can't exist on a chain.
Ethical line (hard): public prices and designed public incentives only. No sandwich/front-run, no bug exploits, no draining stranded LP/stake funds, no borrowing against a broken oracle.

STEP E – Executor v4 adapters + deployment
Executor steps are generic (target + calldata + full-balance offset). Add and verify a step builder per venue kind (Uni v3 fork router, v2 pair direct swap, Solidly router/pair, Slipstream router, Algebra router, Curve exchange/exchange_underlying, Balancer batchSwap). Full-balance offsets only from verified ABIs. Foundry test per venue kind on a fork: swap lands, zero dust, approvals reset. v4 runtime hash in the accepted list (keep all old). Settings > Deployment: version + code hash per chain, Outdated/Upgrade, one-tap deploy.

STEP F – Execution flow
Tap Flash / Auto Flash: fresh quote at latest block, re-pick size, eth_call, send (Base/Arb/Opt sequencer RPC with priority fee; Ethereum via Flashbots Protect, verified endpoint). Card: Sent -> Landed (+$x, tx link) / Reverted (reason) / Skipped (reason, fresh net). Cached nonce + fee data. Measure quote->sent and sent->receipt p50/p95 per chain.

2. CI – FULL PROOF ON GITHUB (parallel jobs)
• build: unit (3 shards), lint, APKs, Robolectric Compose tests (chips toggle on v1 executor, card states never stuck, back button, Network/Deployment pages).
• contracts: forge build/test, fuzz, invariant, gas report.
• venue-parity (matrix per chain): local quote vs on-chain quoter for every venue at the pinned block (ci/fork-blocks.json).
• forced-green (matrix per chain, fail-fast false): per chain, one forced green per venue kind and per strategy, engine-made calldata (golden vectors from Kotlin tests), anvil or Foundry fork at the pinned block, RPC cache. Assert loan repaid, profit to owner, zero dust. Writes proof/forced.md from output only.
• live-greens (matrix per chain, runs on [proof], [release] and every 6 hours via schedule): 20-minute live read-only scan on real RPCs. Every green found is executed on an anvil fork at that exact block and must land with profit. Writes proof/live.md: greens (pair, venues, size, net, block, landed yes/no), near-misses top 20, pools/venues scanned, block age, cycle p50/p95.
• emulator (reactivecircus/android-emulator-runner, API 30, KVM, AVD cache) on [release]: install signed APK, launch, toggle every chip, open Network and Deployment, scroll deals, tap a card, back on 3 screens, screenshots as artifact, no crash/ANR.
• Each job writes failing test, decoded revert and last 50 log lines to the step summary.

3. RELEASE GATE (all required)
• Build/unit/lint/APKs, contracts incl. fuzz/invariant, venue-parity on every chain, emulator.
• Forced green landing per chain, per venue kind and per strategy (or BLOCKED/N/A with evidence).
• LIVE GREENS MANDATORY: at least one real green found in the live scan AND landed with profit on the fork at its block (proof/live.md). If a live window finds none, do not release: read the near-misses, add the venues/pools/tokens that come closest, fix pricing losses (fees, gas model, size), run the window again. The scheduled 6-hour live job keeps looking while you work. Never fake, seed or hand-write a live green.
• Docs: BLOCKED.md current (note forced-green eth landed in run 53304163992), DONE.md with run ids, DIAGNOSTICS.md (which venues/strategies give greens or near-misses), TEST_REPORT.md from the final run, CHANGELOG 1.7.0.
• Commit with [release]: CI creates prerelease flash-v1.7.0.

4. HARD RULES (unchanged)
pons-flash only, never main, never touch Pons Launcher, no manual tags/releases; [release] = CI prerelease, never Latest. No mock data, SampleData, kotlin.random, fake delays, placeholder or hand-written numbers. No invented addresses/ABIs/selectors/offsets (cite verified source). Never commit keys; env-var signingConfig. No app lock/PIN/confirm prompts. No address inputs except Send recipient. Net > $0 after fee and gas = green. Auto Flash ON by default, one master Stop. Robinhood stays disabled. Keep the current UI look and the nonstop blue scan line.
