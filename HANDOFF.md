# Pons Flash — Handoff (Round 3, v2.0.0 / versionCode 5)

## Status

All Round 3 edits are saved directly in this AI Studio workspace (no Git pushes were made and `.github` was kept valid). `compile_applet` succeeds, all **23/23** JVM unit tests pass, and `compileDebugAndroidTestKotlin` compiles cleanly.

Foundry (`contracts/test/FlashExecutor.t.sol`) and the Android emulator (`PonsFlashUiTest.kt`, `ci/emulator_check.sh`) are **not available in AI Studio** and are explicitly marked `"Not run in AI Studio"` in `TEST_REPORT.md`.

## Running Contracts, Signed Builds & Emulator Tests Externally

Export this workspace as a ZIP, copy it into a local clone of `jisson4k/PonsLaunchpad` on branch `pons-flash`, and run CI (or run locally with Foundry + Android SDK emulator):

- **Foundry**: `cd contracts && forge build && forge test -vvv` (runs pinned fork tests including `testForkEthDeployAllowlistWithBalancerAndSwapRouter02` and `testForkRobinhoodPoolManagerUnlockCallback` at block `148604275`).
- **Gradle**: `./gradlew :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:assembleDebug`
- **CI Workflow**: `.github/workflows/ci.yml` embeds `flash_executor.bin` + `flash_executor.sha256` into `app/src/main/assets/` before APK builds so Deploy works on-chain.

## Honest Disabled Items / Remaining Follow-Ups

1. **Pons v3 buy/sell on Robinhood Chain**: Private repo `jisson4k/PonsLaunchpad` commit `236367d` returned HTTP 404 without GitHub auth, so `getLaunchedToken` / Pons hook quoting cannot be verified here. Non-native RH tokens show `"Trading not supported for <SYM> yet"`.
2. **Solana Kamino/MarginFi & Sui DeepBook/Scallop full flash tx execution**: Verified Anchor discriminators and Move/BCS encoders are implemented and unit-tested, but full live tx assembly (reserve accounts, address lookup tables, Sui gas coin selection & PTB BCS signing) is still pending before enabling mainnet broadcast.
3. **SPL ATA token send & Sui plain send/swap PTB signing**: Native SOL transfer and Jupiter v0 swap signing are wired; SPL ATA transfers and Sui PTB signing remain disabled.
4. **Morpho Blue GraphQL deprecation notice**: `Query.marketPositions` currently returns HTTP 200 live data with a deprecation warning in `extensions.warnings`; consider migrating to the replacement Morpho API field when announced.

## Architecture Notes

- **Identity**: `applicationId = "com.nabil.ponsflash"`, `namespace = "com.nabil.ponslauncher"`, `versionName = "2.0.0"`, `versionCode = 5`, `signingConfigs` untouched.
- **UI**: 100% MIUIX `0.9.5-rc06` (`minSdk = 24`), zero Material 3 or Material Icons.
- **One-Tap Signing**: No PIN, lock, biometrics, or confirmation dialogs.
- **Single-Owner Tabs**: Swap/Send/Deploy/Allowlist in Wallet; Flash simulation & execution in Flash; Discover is read-only (with auto-scanning Morpho Blue + Aave/Spark liquidations); Positions manages owner positions + aToken/debt delegation approvals; Activity is read-only history & receipt polling.
