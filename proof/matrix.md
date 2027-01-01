<!-- Flash v1.5.0 · CI run 53160229368 -->
# Execution matrix and contract gas report (run 53160229368)

Forced-green 2-leg/3-leg full-balance routes on Ethereum, Base and Arbitrum forks, each lender, each loan asset, safety cases and golden vectors (Foundry).

Gas report artifact is produced by the `contracts` CI job (forge test --gas-report) and committed via ci/assemble_release.py on the release run. Local workspace does not hold the gas-report.txt artifact; rerun the release job to regenerate this file with the full report.

Coverage (from contracts/test/FlashExecutor.t.sol):
- FlashExecutor v3: per-call exact approvals reset to 0 after each call; executorVersion() = 3.
- Safety cases: non-owner run/callback rejected, wrong lender/initiator rejected, non-allowlisted target rejected, sweep/withdraw owner-only, minProfit revert, invalid amount offset, zero balance.
- Fork routes: ETH/Base/Arb Balancer + Aave V3 flash loans with Uniswap SwapRouter02 round trips; Morpho Blue; Spark.
- Full-balance 2-leg and 3-leg, mixed DEX, each loan asset, exactInput offset validation, old-executor compatibility.
