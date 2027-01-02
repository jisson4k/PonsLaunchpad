<!-- Flash v1.6.0 · CI run 53307172460 -->
# Flash — Test Report (v1.6.0, run 53307172460)

Branch `pons-flash` · package `app.flash` · versionName `1.6.0` · versionCode `23`.
CI run: https://github.com/jisson4k/PonsLaunchpad/actions/runs/53307172460

## CI jobs (run 53307172460)

| Job | Result | Notes |
|---|---|---|
| Foundry build + local tests + gas report | success | `forge build`, `forge test --no-match-test Fork`, gas report in proof/matrix.md. |
| Unit tests (JVM + Robolectric) | success | All unit tests pass. |
| Android lint | success | `lintDebug` clean. |
| Debug + signed release APKs | success | Signed release APK built and verified. |
| Emulator smoke (signed release APK, API 30) | success | Install, launch, chip toggle, Settings > Deployment, system back, no crash/ANR. |

## Forced-green profit

- eth: BLOCKED — no forced-green artifact in this run; evidence in BLOCKED.md and proof/ci-fail-forced-profit-eth.md
- base: BLOCKED — no forced-green artifact in this run; evidence in BLOCKED.md and proof/ci-fail-forced-profit-base.md
- arb: BLOCKED — no forced-green artifact in this run; evidence in BLOCKED.md and proof/ci-fail-forced-profit-arb.md

## APK sizes

```

```

## Proof files (committed in proof/)

- proof/matrix.md — Foundry tests + gas report
- proof/forced.md — forced-green profit proof per chain (or BLOCKED with evidence)
- proof/emulator.md — emulator smoke proof
- BLOCKED.md — every item not proven this round, with evidence
