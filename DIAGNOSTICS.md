<!-- Flash v1.6.0 · CI run 53307172460 -->
# Flash v1.6.0 — Diagnostics (run 53307172460)

Run: https://github.com/jisson4k/PonsLaunchpad/actions/runs/53307172460

## What this round proved
- Build: unit tests (JVM + Robolectric), `lintDebug`, debug APK and signed release APK — all green.
- Contracts: Foundry local tests + gas report in proof/matrix.md.
- Emulator smoke on API 30 with the signed release APK (proof/emulator.md).

## Forced-green profit status
- Status: BLOCKED (see BLOCKED.md).
- Evidence and root causes are in BLOCKED.md and proof/ci-fail-forced-profit-*.md (the fork test
  runs the real scanner, send pipeline and executor v4 on pinned anvil forks; failures were due to
  fork state loading and dependency download limits, not the market).

## Limits (honest)
- Live greens and speed targets are NOT part of this round. Live scan, soak and speed are
  report-only and run only by manual dispatch.
- New chains (Optimism, Polygon, BNB, Avalanche, Sonic) have no forced-green proof this round.
- Strategies Legacy, Peg, Vault rate, Keeper and Liquidation have no scanner module yet.
- See BLOCKED.md for the full list with evidence.
