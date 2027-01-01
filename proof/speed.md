<!-- Flash v1.5.0 · CI run 53160229368 -->
# Speed proof (p50/p95 per stage, Base + Arbitrum forks, run 53160229368)

Speed proof files (speed-base.md, speed-arb.md) are produced by the `speed` CI job (SpeedProofTest) and committed via ci/commit_proof.sh / assemble_release.py on the release run. Local workspace does not hold them.

Live-scan quote-row timings from run 53160229368 (proof/live-scan-summary.md):
- Quote time per route row: p50 1923 ms · p95 10336 ms
- Cycle duration: avg 10.56 s · median 10.85 s · p95 13.70 s
- Soak (proof/soak.md): cycle avg 10304 ms · p50 10775 ms · p95 12954 ms · max gap 13834 ms (<= 15 s)

Targets (W1.3/W1.5/W5.3): Base/Arb cycle < 2 s; candidate to verified green < 1 s; fresh quote to send < 500 ms. The live-scan cycle is ~10 s, so the < 2 s target is NOT met on the current mainnet-endpoint scan; see DIAGNOSTICS.md next improvements. Fork-pinned pipeline timings (quote_build/simulate/sign/send) are in the speed job output and will replace this file on the next release run.
