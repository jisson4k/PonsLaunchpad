# Flash v1.5.0 — Progress

State: IN PROGRESS (code written locally; local tests + CI proof runs ongoing).

## Done (local code + local tests)
- Contract v3: per-call exact approvals reset to 0 after each call; executorVersion() = 3. Local Forge unit tests pass (7 local tests incl. testPerCallApprovalsResetToZeroAfterRun).
- Rebuilt assets: app/src/main/assets/flash_executor.bin (sha256 6be5c450…), flash_executor_runtime.bin/.keccak (0x59042d29…).
- ExecutorDiscovery recognises v1.2/1.3, v1.4.0 shipped (0xd90c8cf8…), v1.4.0 rebuilds (b71ed77 0x76c5f3a0…, d26da40 0x3c21a241…); old executors show "Older executor found, upgrade".
- W1: scanner verifies positive-net candidates with exact executor calldata + latest-block eth_call (verifyBest/verifyGreen); candidates never green; cards show block + age + one-line skip reason; stale greens downgraded after 1 block (eth) / 2 blocks (base, arb).
- W1.4: execute re-quotes the full size ladder + midpoints and picks best net.
- W3: Auto Flash default ON fixed (autoFlashUserStopped migration); plain-word pre-skip reasons + rate-limited toasts; sent/landed/paused tracked; no-gas reason.
- W4: throttled list updates, stable card order, unified status summary, real measured Slow network reason, card text per leg.
- W5/W6: CI proof jobs fail properly, live-scan verifies greens and fails if any verified green does not land, speed job + SpeedProofTest, release proof assembly (ci/assemble_release.py), proof commit scripts.
- Version bumped to 1.5.0 / 22 everywhere.

## Next
1. Run local tests (gradle testDebugUnitTest) to confirm green.
2. Run local Base anvil fork E2E to confirm verified-green + re-picked size pipeline lands.
3. Push [proof] commit; check CI jobs; fix in one batch.
4. Live-scan proof (60 min) for real greens; if <10, improve scanner from near-miss data and rerun (up to 3h).
5. Update DONE.md with proof references, TEST_REPORT.md, CHANGELOG 1.5.0, HANDOFF.md, ADDRESSES.md, DIAGNOSTICS.md, proof/.
6. Push [release] commit; confirm flash-v1.5.0 prerelease.
