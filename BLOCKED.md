# Flash v1.6.0 — BLOCKED / N/A list (Round 10 lean finish)

Each item below is NOT proven in this round. Evidence is given. No item is marked done and no
proof number is written by hand.

## Forced-green profit (eth / base / arb): BLOCKED
The forced-green fork test (`app.flash.E2EProfitableTradeForkTest`) runs the real scanner, the real
send pipeline and executor v4 on an anvil fork (skewed Uniswap v3 WETH/USDC pool, then pinned-fork
execution). It did NOT land a green on Ethereum, Base or Arbitrum this round. Run evidence:

- CI run 53300516345 (commit d3146dd):
  - `proof/ci-fail-forced-profit-base.md`: test time 500.06 s. 4 cycles of 120 s each, every cycle
    `cycle deadline hit, partial results kept` (0 deals). The local Uniswap v3 index read a wide
    tickBitmap window through the lazily loading fork, so a cycle did not finish.
  - eth and arb jobs hit the 10-minute job timeout during the test step.
- CI run 53302224119 (commit 819ac35): base failed the same way (4 x 120 s deadline hits).
- CI run 53304163992 (commit c91d2b0: WORD_WINDOW 16 -> 4, shared pool caches, 240 s deadline,
  2 cycles, 18-minute job timeout):
  - `proof/ci-fail-forced-profit-base.md`: test time 374.56 s. Cycle 1 finished inside the deadline
    with `deals=0 greens=0 dropped=[]`; cycle 2 returned `no verified lender holds WETH`.
    -> With the new local engine on a public-RPC anvil fork, the Base scan still produces no green.
  - `proof/ci-fail-forced-profit-arb.md`: Gradle failed in 11 s before the test. Cause: Maven Central
    HTTP 429 on `android-all-instrumented-14-robolectric-10818077-i7.jar` (the retry wrapper ran,
    all 3 attempts were 429). Fixed for future runs by a Google Maven Central mirror in
    `settings.gradle.kts` plus a cached Robolectric jar in `ci.yml`.
  - `proof/ci-fail-forced-profit-eth.md`: failed; see the committed file for the cycle log.
- Consequence: the `[release]` workflow does not wait for `forced-profit-run` results; the
  `forced-profit` job stays available for `[proof]` pushes and `workflow_dispatch` (job + chain
  inputs). It is not part of the release gate evidence for this round.

## New chains (Optimism, Polygon, BNB, Avalanche, Sonic): BLOCKED
- `E2EProfitableTradeForkTest` only supports Ethereum, Base and Arbitrum
  (`chainId in setOf(1L, 8453L, 42161L)`). No forced-green fixture exists for the new chains.
- Avalanche local Uniswap v3 discovery: candidate factory
  `0x740b1c1de25031C31FF4fC9A95f55469275DbF70` has no code on the live RPC (checked 2027-01-02).
- Sonic local venue discovery: no DEX factory/router addresses verified yet
  (chain id 146 confirmed on `https://rpc.soniclabs.com`).

## Strategies Legacy, Peg, Vault rate, Keeper, Liquidation: BLOCKED
- The strategy enum, persisted toggles, chips, card pills and executor-capability gating exist.
- There is no separate scanner/executor module for these five strategies yet, and no forced green
  or safety cases for them. Only Arbitrage and Triangle have scanner support in this build.

## Engine math and proof items not done this round
- Curve, Solidly/Aerodrome, Balancer, Uniswap v4 local math: BLOCKED. Local math exists for
  Uniswap v3 (eth/base/arb/opt/poly/bnb) and five live-verified Uniswap v2 venues
  (eth/base/arb/bnb). WebSocket log updates cover `Swap`/`Sync`; `Mint`/`Burn` are not applied.
- Aggregator circuit breakers beyond the rate limiter: NOT DONE.
- Foundry fork tests with engine-made golden calldata (golden-vector JSON from a Kotlin unit test):
  NOT DONE. No pinned fork block file (`ci/fork-blocks.json`) yet; the Kotlin fork test pins the
  current block via `cast block-number`.
- Executor v4 full adapter set (ROUND10 section 6.4: Curve/Solidly/Balancer/Bancor/Uni v1/PSM/
  Liquity/Maker bark-take/lending liquidations/4626): NOT DONE. Executor v4 has the Uniswap v2,
  Uniswap v3 and ERC-3156 flash callbacks plus the existing lender callbacks.

## Report-only / N/A items
- Live greens, speed targets, soak: N/A for the release gate. Live scan (120 s), soak (150 s) run
  only by manual `workflow_dispatch` with `job: reports` and do not block the release.
- `connectedDebugAndroidTest` on the emulator: N/A this round. The emulator job runs the signed
  release APK smoke walk only; Compose UI tests run as Robolectric unit tests.
- Local emulator / anvil forks / long scans: N/A in the Cloud VM (no `/dev/kvm`; CI only).
