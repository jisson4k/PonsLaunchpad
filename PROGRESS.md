# Flash v1.5.0 — Progress

State: IN PROGRESS (WIP commit from continuation chat; code fixes applied, CI proof pending).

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

## This continuation (WIP)
- P1.a: 2%-of-size cap no longer deletes a deal. Rows above the cap stay as candidates needing proof; if exact executor calldata passes eth_call at the latest block they become real greens. Hard sanity gates (decimals, token mismatch, net>gross, non-finite) still drop. Scanner scanSize + scanOneLoop updated; Round9LogicTest extended for both sides.
- P1.b: verifyGreen now checks executor code exists on the chain and reports minProfit + block in the revert reason for diagnostics.
- P2: FlashExecutor._safeApprove now implements force-approve (reset to 0 first when allowance differs) for USDT-style tokens.
- P6: created DIAGNOSTICS.md, proof/matrix.md, proof/speed.md (honest placeholders where artifacts are not in workspace).

## Next
1. Push WIP; trigger CI proof run; read proof files committed back.
2. Fix Arbitrum eth_call rejection root cause using the new diagnostics (block, minProfit, executor code).
3. Size forced-green skew so arb net lands 0.3-1% (currently 1500 WETH -> 4.5%).
4. P4 full matrix, P5 speed targets, P6 docs finalize, DONE.md ticking, [release] commit.

## Exact next command
git add -A && git commit -m "WIP: P1 cap->candidate, P2 force-approve, P1.b diagnostics [skip ci]" && git push origin HEAD:pons-flash
