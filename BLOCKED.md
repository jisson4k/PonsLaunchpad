# Flash v1.6.0 — BLOCKED / N/A list (Round 10 lean finish)

Each item below is NOT proven in this round. Evidence is given. No item is marked done.

## Forced-green proof
- **New chains (Optimism, Polygon, BNB, Avalanche, Sonic): BLOCKED.**
  `E2EProfitableTradeForkTest` only supports Ethereum, Base and Arbitrum (`chainId in setOf(1L, 8453L, 42161L)`).
  There is no forced-green skew/pool fixture for the new chains yet. The proof matrix in CI runs eth/base/arb only.
- **Avalanche local Uniswap v3 discovery: BLOCKED.** Candidate factory
  `0x740b1c1de25031C31FF4fC9A95f55469275DbF70` has no code on the live RPC (checked 2027-01-02).
  Scanner falls back to QuoterV2/aggregators there.
- **Sonic local venue discovery: BLOCKED.** No DEX factory/router addresses verified yet
  (chain id 146 confirmed on `https://rpc.soniclabs.com`).
- **Foundry fork tests with engine-made golden calldata: NOT DONE.** Forced-green profit still runs as a
  Kotlin Robolectric test against an anvil fork (real scanner + real send pipeline + executor v4).
  A committed golden-vector JSON consumed by a Foundry fork test was not built this round.

## Strategies (scanner modules)
- **Legacy, Peg, Vault rate, Keeper, Liquidation: BLOCKED.** The strategy enum, persisted toggles,
  chips, card pills and executor-capability gating exist. There is no separate scanner/executor module
  for these five strategies yet, and no forced green or safety cases for them.
- Only Arbitrage and Triangle have scanner support in this build (default enabled set).

## Engine math
- **Curve, Solidly/Aerodrome, Balancer, Uniswap v4 local math: BLOCKED.** Local math exists for
  Uniswap v3 (eth/base/arb/opt/poly/bnb) and Uniswap v2 venues (eth/base/arb/bnb only).
  WebSocket log updates cover `Swap`/`Sync`; `Mint`/`Burn` events are not applied.
- **Aggregator circuit breakers beyond the rate limiter: NOT DONE.**

## Reports (report-only this round)
- **Live greens, speed targets, soak: N/A for the release gate.** Live scan (120 s), soak (150 s) and
  speed run only by manual `workflow_dispatch` (`job: reports`) and do not block the release.
- **Emulator instrumented tests (`connectedDebugAndroidTest`): N/A this round.** The emulator job runs
  the signed release APK smoke walk only; Compose UI tests run as Robolectric unit tests.
- **Local emulator / anvil forks / long scans: N/A in the Cloud VM** (no `/dev/kvm`; CI only).
