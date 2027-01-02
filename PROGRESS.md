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

## Round 9 continuation (this chat, 2027-01-01)
- Workspace: installed JDK 21 (Temurin 21.0.7), Android cmdline-tools + platform 37.0 + build-tools 35.0.0, Foundry 1.6.0-nightly. No sudo.
- Verified local: `cd contracts && forge build && forge test --no-match-test Fork` PASS (9 passed). `./gradlew testDebugUnitTest` PASS after compile fix. `compileDebugUnitTestKotlin` PASS.
- P0 fix: 59c74ea did not compile. Fixed `FlashExecutionEngine.verifyGreen()` (`getCode()` returns Result<String>; code used `runCatching{...}.getOrNull().orEmpty()` causing type error). Compiled and unit tests pass locally.
- P1 diagnostics: E2E/Speed proof tests now print verified/candidate/skipReason/block for each top deal so CI shows the real arb revert cause.
- P1 CI reliability: pinned anvil forks to `cast block-number` (`--fork-block-number`) and added `--auto-impersonate --compute-units-per-second 0` for forced-profit and speed jobs; e2e base fork also pinned.
- P1 skew: arb forced-profit skew 800 -> 350 WETH; SpeedProofTest skew now env-configurable (default arb 350, eth 600, base 1200) to target 0.3-1% net/size.
- Next: push [proof], read CI run, fix the real arb revert from diagnostics, then P3/P4/P5/P6, then [release].

## Update (local, not pushed; CI 53207878139 still in progress)
- CI 53207878139: PASS contracts/build/e2e/forced-profit(eth,base)/speed(base)/soak. FAIL forced-profit(arb)=receipt not mined in ForkGreenExecutor; FAIL speed(arb)=send timeout but anvil mined tx (HTTP timeout flake). IN PROGRESS: live-scan, emulator.
- Local fixes ready: DAI full-balance fork test added (`testForkEthFullBalanceDaiTwoLeg`); E2E diagnostics null-safe; SpeedProofTest sendAndWait recovers timeout by nonce+receipt lookup; ForkGreenExecutor keeps anvil tail/alive in error and waits 90s.
- Local checks: `forge build` PASS; `./gradlew :app:compileDebugUnitTestKotlin` PASS.
- Next: wait for run 53207878139 to finish, read live-scan/emulator results, then push one batched `[proof]` commit.

## Update (run 86, 2027-01-02)
- CI 53222959993 (head 39a4d588) finished: PASS foundry/soak/speed(base)/e2e/forced-profit(eth,base)/unit-lint-apk/emulator/live-scan. FAIL forced-profit(arb)=receipt not mined after send (tx mined in anvil log but hash receipt lookup missed) and speed(arb)=send timeout + nonce recovery miss.
- Live-scan (run 86) PASSED but found 0 verified greens (greenPairsEverFound=0, greenOpportunityRows=0, greenForkExecutionsTotal=0). Best near-miss: eth WETH/USDC $1545.82 net +$0.192 (not green/verified). W6.2 not proven.
- Local fix (this chat): ForkGreenExecutor now recovers by nonce when receipt poll misses after a Sent tx (scans 80 blocks, 90s window). SpeedProofTest sendAndWait now recovers by nonce on both timeout and receipt-miss. E2EProfitableTradeForkTest send/deploy/poll hardened with same nonce recovery. `./gradlew :app:compileDebugUnitTestKotlin` PASS (JAVA_HOME=tools/jdk-21).
- Next: merge remote proof commits, push batched [proof] fix, watch new CI run, then handle remaining DONE/W6.2 honestly and release when CI is fully green.
