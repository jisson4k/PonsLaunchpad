# Flash v1.5.0 — DONE checklist (Round 9)

Legend: [x] = done and proven (file/test/run reference after the line). [ ] = not yet proven.

## W1 — Real greens only
- [ ] W1.1 greens only after latest-block eth_call — code: FlashScanner.verifyBest + FlashExecutionEngine.verifyGreen; tests pending CI run
- [ ] W1.2 block + age, auto downgrade — FlashViewModel.downgradeOldGreens + DiscoverScreen blk/age line; Round9LogicTest.blockAgeLimitsPerChain
- [ ] W1.3 fast lane < 1 s — verification runs inline in scanner (no next cycle); latency numbers pending proof/speed.md
- [ ] W1.4 execute re-picks size — FlashExecutionEngine.pickBestSize (ladder + midpoints)
- [ ] W1.5 Base/Arb cycle < 2 s — pending measured numbers (soak/live-scan summaries)
- [ ] W1.6 short skip reason — FlashExecutionEngine shortMessage + DiscoverScreen one-line deal_skip

## W2 — Execution correct on every leg and chain
- [ ] W2.1 full balance all legs — Uniswap v3 legs full balance; ParaSwap/Kyber unverifiable offsets keep real dust pricing; card text updated (DiscoverScreen)
- [ ] W2.2 real dust — dust valued at token USD price; 0 on full-balance legs
- [ ] W2.3 contract checks + per-call approvals — contracts/src/FlashExecutor.sol v3; testPerCallApprovalsResetToZeroAfterRun passes locally
- [ ] W2.4 all executor hashes — ExecutorDiscovery.PRIOR_RUNTIME_CODE_HASHES has v1.2/1.3, v1.4.0 shipped, b71ed77, d26da40, v1.5.0 asset hash; Round9LogicTest
- [ ] W2.5 matrix table — foundry fork tests + proof/matrix.md (CI)
- [ ] W2.6 safety cases — contracts/test/FlashExecutor.t.sol
- [ ] W2.7 golden vector — FlashAbiTest / Round8LogicTest

## W3 — Auto Flash and sending
- [ ] W3.1 Auto Flash ON default + persists — LocalPrefsStore migration (autoFlashUserStopped); Round9LogicTest
- [ ] W3.2 auto send — FlashViewModel.considerAuto -> runTrade -> FlashExecutionEngine.execute
- [ ] W3.3 reason toasts — FlashViewModel preSkip reasons + toastRateLimited + engine gas check
- [ ] W3.4 sent vs landed + pause — AutoFlashController counters + pausedChains shown in status sheet
- [ ] W3.5 sequencer/Flashbots + nonce — send RPC routing (Flashbots Protect eth) + NonceManager
- [ ] W3.6 Auto Flash fork tests — AutoFlashForkTest (pending CI e2e-fork)

## W4 — Scanner smoothness and UI
- [ ] W4.1 no glitch list — throttled flush (250 ms), stable order, greens to top once
- [ ] W4.2 blue line — scan_progress_line preserved
- [ ] W4.3 background + fast relaunch — AutoFlashService + ScanDiskCache
- [ ] W4.4 status line + real Slow network — FlashUiState.chainsSummary + CycleStats.slowReason (RPC latency/timeout/deadline)
- [ ] W4.5 wallet pill — FlashHeader wallet_pill (name + short address, tap copies with Copied toast)
- [ ] W4.6 flash icons — collapsed flash icon, expanded ⚡ Execute
- [ ] W4.7 Auto Flash chip — strategy row pill green ON / red OFF
- [ ] W4.8 spacing — padding scale kept consistent across cards
- [ ] W4.9 logic pass — pending

## W5 — CI that proves things
- [ ] W5.1 proof jobs can fail — ci.yml live-scan/soak/emulator fail when test or report missing
- [ ] W5.2 live scan + fork landing — LiveScanProofTest fails when any verified green does not land
- [ ] W5.3 speed — SpeedProofTest + speed job (Base, Arbitrum)
- [ ] W5.4 soak — SoakScanTest numbers in summary + proof/soak.md
- [ ] W5.5 emulator + screenshots — emulator_check.sh + emulator-proof.md
- [ ] W5.6 numbers in summary and TEST_REPORT — ci/assemble_release.py

## W6 — Profitable trades proof and report
- [ ] W6.1 forced-green profit on 3 chains — E2EProfitableTradeForkTest matrix (eth/base/arb)
- [ ] W6.2 10 live greens landed with profit — pending live-scan run
- [ ] W6.3 scanner improved from near-miss data — pending live-scan near-miss data
- [ ] W6.4 phone trade log + export — Activity export pending
- [ ] W6.5 per-trade report — proof/trades.jsonl + proof/TRADES.md from LiveScanProofTest
- [ ] W6.6 proof/ files committed — ci/commit_proof.sh + ci/assemble_release.py
- [ ] W6.7 DIAGNOSTICS.md — ci/assemble_release.py
