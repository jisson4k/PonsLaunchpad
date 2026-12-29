# Pons Flash — Handoff (Round 4, v2.0.0 / versionCode 5)

## State

- Branch `pons-flash` (from `main` at `236367d`). `main` is untouched.
- 55 JVM unit tests pass locally: `FlashAbiTest` 7, `FlashStrategyBuilderTest` 8, `MultiChainSignerTest` 7, `Round4LogicTest` 15, `PonsFlashRobolectricUiTest` 18 (Robolectric Compose UI, offline).
- 16 Foundry tests pass locally against the public RPCs and `contracts/out` generated `app/src/main/assets/flash_executor.bin` (7,710 bytes, sha256 `69b256a56a6c2dc3…`); CI rebuilds and re-embeds the bytecode.
- Emulator tests only run on GitHub Actions (no KVM emulator in the authoring sandbox). See `TEST_REPORT.md` for the Actions run URL, job results and APK sizes.

## How CI works

- `.github/workflows/ci.yml`: triggers `push` to `pons-flash`, `pull_request` to `main`, `workflow_dispatch`.
  - `contracts`: Foundry build, pins fork blocks with `cast block-number` (`latest - 10`) for Ethereum/Base/Arbitrum/Robinhood, runs `forge test -vvv`, uploads `flash-executor`.
  - `build`: embeds bytecode + sha256, checks and decodes the release keystore exactly as on `main`, runs `testDebugUnitTest` (incl. Robolectric), `lintDebug`, `assembleDebug`, signed `assembleRelease` (R8), `apksigner verify`, uploads both APKs, reports and lint report.
  - Unit tests run Robolectric offline: `app/build.gradle.kts` downloads `android-all-instrumented:14-robolectric-10818077-i7` through Gradle into `app/build/robolectric-jars` and sets `robolectric.offline=true` + `robolectric.dependency.dir`, so Robolectric never calls Maven Central during the test run.
  - `build` also measures the R8-off baseline (`-PpreR8 assembleRelease`) before the signed R8 build and writes `apk-sizes.txt` (debug, release, unminified release).
  - `emulator`: API 30 x86_64 KVM. `ci/emulator_boot.sh` creates the AVD, boots the emulator, installs the **signed release APK** and runs `ci/emulator_check.sh` (fresh install, launch with retries until the first Compose frame, every tab + Settings before and after wallet creation, every dropdown opened and every item tapped — popup rows are read from the screenshot by `ci/ui.py rows` because MIUIX popups are separate windows that uiautomator does not dump — pull-to-refresh, screenshots, UI dumps, FATAL/ANR check), then uninstalls and runs `connectedDebugAndroidTest` on the debug APK. All logs, screenshots and UI dumps are in the `emulator-out` artifact.
  - `release`: only `refs/heads/main` + `workflow_dispatch`. Not triggered by `pons-flash`.

## Disabled items (honest reasons, shown in the app)

1. **Pons v3 buy/sell on Robinhood Chain** — not ported in this round; Trade on a Holdings row reports `Trading not supported for <SYM> yet (Pons v3 buy/sell is not enabled in this build).`
2. **SPL token send with ATA creation** and **Sui send (SUI / any coin)** — not verified end-to-end on mainnet; the Send dialog states this and enables native SOL and EVM assets only. Sui swap PTBs return `Sui swap PTB execution is not enabled yet`.
3. **Solana Kamino/MarginFi & Sui DeepBook/Scallop live flash tx broadcast** — encoders, discriminators, signer-beneficiary plans and tests exist; full live transaction assembly is still pending. Navi and Euler v2 stay disabled for the reasons in `ADDRESSES.md`.
4. **API keys for Jupiter, 1inch, 0x, Odos, Birdeye** — stored encrypted and masked, but clients still call public endpoints until authenticated quote endpoints are verified; each row shows which features use it.

## Local commands

- Unit tests: `./gradlew :app:testDebugUnitTest`
- Lint: `./gradlew :app:lintDebug`
- APKs: `./gradlew :app:assembleDebug :app:assembleRelease` (release needs `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`; CI sets them from repo secrets).
- Contracts: `cd contracts && forge build && forge test -vvv`
