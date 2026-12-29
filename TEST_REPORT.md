# Pons Flash — Test & Verification Report (Round 4, v2.0.0 / versionCode 5)

Date: 2026-12-29

## GitHub Actions

- Workflow: `.github/workflows/ci.yml` on branch `pons-flash`.
- Verified run (commit `a50172b194c9bf9cc1fde66abc842c58c537a985`, the last code change): https://github.com/jisson4k/PonsLaunchpad/actions/runs/52470152001
- Jobs:

| Job | Result | What it did |
|---|---|---|
| `Foundry build + fork tests` | **PASS** | Forge build, fork blocks pinned at `latest - 10`, 16/16 tests (7 local + 9 fork on Ethereum/Base/Arbitrum/Robinhood) |
| `Unit tests + lint + debug & signed release APKs` | **PASS** | Secret check + keystore decode, `testDebugUnitTest` 55/55 (Robolectric runs offline), `lintDebug`, `assembleDebug`, R8-off baseline (`-PpreR8 assembleRelease`), signed R8 release, `apksigner verify`, `apk-sizes.txt`, artifacts `debug-apk`, `release-apk`, `test-reports`, `lint-report` |
| `Emulator check (signed release APK) + Compose UI tests (API 30)` | **PASS** | `ci/emulator_boot.sh` boots an API 30 x86_64 AVD; `ci/emulator_check.sh` installs `PonsFlash-v2.0.0.apk` (signed release, R8), launches it via the resolved launcher component, walks Discover/Flash/Positions/Wallet/Activity + Settings before and after wallet creation (create, reveal, close seed), opens every Flash dropdown (Chain: 8 items, then back to Ethereum; Strategy: every listed item; Flash Lender: every lender on Ethereum) and taps every listed row (rows are read from the screenshot because MIUIX popups are separate windows that uiautomator does not dump; a dropdown that is honestly disabled for the selected chain, e.g. no verified lender on Robinhood Chain, is recognised from its summary text and does not fail the walk), pull-to-refresh on Discover/Positions/Flash, checks for FATAL EXCEPTION/ANR; then uninstalls and runs `connectedDebugAndroidTest` on the debug APK: 14/14 passed. Logs, UI dumps and screenshots are in the `emulator-out` artifact |
| `GitHub Release (manual on main only)` | **SKIPPED** | Only runs on `main` + `workflow_dispatch`; never triggered |

## Local verification (authoring sandbox, 2026-12-28/29)

| Check | Command | Result |
|---|---|---|
| JVM unit tests | `./gradlew --no-daemon :app:testDebugUnitTest` | **PASS** — 55/55 (FlashAbiTest 7, FlashStrategyBuilderTest 8, MultiChainSignerTest 7, Round4LogicTest 15, PonsFlashRobolectricUiTest 18) |
| Foundry build & tests | `cd contracts && forge test -vvv` | **PASS** — 16/16 (7 local security/callback tests, 9 fork tests on Ethereum/Base/Arbitrum/Robinhood at latest block) |
| Android lint | `./gradlew --no-daemon :app:lintDebug` | **PASS** — BUILD SUCCESSFUL, no UnusedResources (also green on CI, `lintDebug` job step)
| Debug APK | `./gradlew --no-daemon :app:assembleDebug` | _see below_ |
| Signed release APK (R8) | CI only (needs repo secrets) | _see Actions run_ |

### Unit test breakdown (Round 4)

- `FlashAbiTest` (7): selectors, `executorRun`, allowlist encoders, constructor calldata, revert decoding.
- `FlashStrategyBuilderTest` (8): all 9 strategy encoders, approveDelegation, Morpho liquidation golden bytes, Solana transfer + Jupiter v0 signer, Kamino/MarginFi discriminators, Sui BCS headers, Morpho LIF bonus.
- `MultiChainSignerTest` (7): BIP-39 seed → EVM/Solana/Sui vectors, private-key import, Keystore encryption round trip.
- `Round4LogicTest` (15): crash catcher write/read/clear and bad input, loan-size presets, USD→token conversion, liquidity cap, API key AES-GCM round trip + tamper/wrong-key rejection, catalog mask + RPC resolution priority, approval planning (dedupe/covered/zero), approval calldata for ERC-20 / approveDelegation / Permit2, approval-then-main sequencing and stop-on-failure, stale simulation rule, signer-is-beneficiary proofs for EVM calldata / Solana ATA plan / Sui PTB plan, executor bytecode asset SHA-256.
- `PonsFlashRobolectricUiTest` (18, offline): fresh install tabs + gear; every tab + Settings without wallet; create/reveal/close seed and EVM/Solana/Sui addresses; every tab with wallet; import seed; import private key; Flash loan size + buttons; Flash dropdown chain loop + strategy; Flash simulate shows honest revert reason; loan-size presets + custom; invalid custom loan; API key add/edit/delete with masked last 4; invalid settings input; invalid send address; Discover last refresh + scan; Positions/Activity refresh; Settings About + crash card; rotation on every tab.

### Foundry tests (Round 4)

- Local: `testConstructorOwnerAndAllowlist`, `testNonOwnerRunAndCallbacksRejected`, `testWrongLenderAndInitiatorRejected`, `testNonAllowlistedTargetRejected`, `testSweepAndWithdrawOwnerOnly`, `testLocalAaveCallbackSweepsAllToOwner`, `testLocalUniswapV4UnlockCallbackPath`.
- Fork (blocks pinned at `latest - 10` by CI): `testForkEthBalancerFlashZeroFeeAndMinProfitRevert`, `testForkEthDeployAllowlistWithBalancerAndSwapRouter02` (real Balancer V2 loan through the real Uniswap SwapRouter02 round trip; leftover WETH and USDC swept to the owner/signer), `testForkEthMorphoFlashZeroFeeAndStepAllowlist`, `testForkEthSparkFlashZeroFee`, `testForkEthAaveV3FlashWithFundedFee`, `testForkBaseBalancerAndMorphoFlash`, `testForkBaseAaveV3FlashWithFundedFee`, `testForkArbBalancerAndAaveV3FlashWithFundedFee`, `testForkRobinhoodPoolManagerUnlockCallback` (real PoolManager bytecode present, constructor allowlist, wrong caller and non-owner rejected; the full unlock/take/settle callback flow is proven by `testLocalUniswapV4UnlockCallbackPath`).

## APK size before and after R8

| APK | Size |
|---|---|
| Release APK before R8 (same Round 4 code, `-PpreR8`: `isMinifyEnabled = false`, `isShrinkResources = false`) | 15,224,264 bytes (14.52 MiB) |
| Release APK after R8 (Round 4: `isMinifyEnabled = true`, `isShrinkResources = true`) | 5,756,531 bytes (5.49 MiB) |
| Debug APK (Round 4) | 23,255,405 bytes (22.18 MiB) |

Measured on GitHub Actions (`build` job, `apk-sizes.txt` in the `release-apk` artifact). R8 + resource shrinking cuts the release APK by about 62 %. The env-var release signing block in `app/build.gradle.kts` is unchanged; `-PpreR8` only exists to measure the baseline.

## Stripped junk (Round 4)

Secrets Gradle Plugin + `secrets {}` block, `.env.example` handling, `metadata.json`, `debugConfig` signing config (normal debug key), Coil, commented-out dependencies, `logging-interceptor`, unused `jetbrains_mono.ttf` and `plus_jakarta_sans.ttf`, unused colors (`purple_*`, `teal_*`, `black`, `white`) and 15 unused string resources, `ExampleUnitTest`, `src/main/ic_launcher-playstore.png`. `buildConfig = true` is kept because `CrashReporter` reads `BuildConfig.VERSION_NAME` / `VERSION_CODE`. The env-var release signing block in `app/build.gradle.kts` is unchanged.

## Anti-demo search (app/src/main)

`mock|fake|sample|dummy|placeholder|lorem|TODO|FIXME|Random|delay(` with word boundaries:
- `Bip39Words.kt` line 163: the BIP-39 English word list contains the real word `sample` (not data).
- `kMaxSubtitle...` / `toDouble` etc. are not matches once `TODO` is matched case-sensitively.
- No `kotlin.random`, no `java.util.Random`, no `delay(`, no hard-coded balances or prices in `app/src/main`.

## Duplication table (one owner tab per action)

| Action | Owner tab | Shared code |
|---|---|---|
| Discover deal Flash (One-Tap) | Discover | shares `FlashViewModel.simulateFlashLoan(dealId=…)` / `executeSimulatedFlash` / `FlashBackend` with Flash tab |
| Discover Edit | Discover → deep-link to Flash | `openFlashWithPrefill` |
| Flash simulate / execute | Flash | `FlashBackend`, `FlashStrategyBuilder` |
| Send / Swap / Add Token / Deploy / Allowlist | Wallet | `EvmRpcClient`, `SwapEngine`, `DexAggregatorClient`, `FlashAbi` |
| Positions / Lending actions | Positions | `LendingApiClient`, `EvmRpcClient` |
| Activity receipt polling | Activity | `EvmRpcClient.getTransactionReceipt`, `SolanaRpcClient` |
| Settings (API keys, loan size, RPCs, crash card) | Settings | `ApiKeyStore`, `LoanSizing`, `CrashReporter` |
