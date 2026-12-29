# Flash — Handoff (Round 5, v1.1.0, versionCode 6)

Branch `pons-flash` only. Never merged into `main`, no tag or GitHub Release was created by this round.

## What the app is now

- **Flash** (`app.flash`): one Android app that scans for, explains and (where enabled) executes flash-loan arbitrage. Tabs: Discover, Flash, Positions, Wallet, Activity. Settings lives behind the header gear.
- **Scanner** (`app/src/main/java/app/flash/scanner/`): `FlashScanner` + `ScanModels` + `FamilyContext` + `Suggestions`. Live quotes from ParaSwap (EVM, no key; paced 120 ms, 60 s circuit breaker after 3× HTTP 429), KyberSwap cross-venue (paced 250 ms, 90 s circuit breaker after 2× HTTP 429), Jupiter (Solana; keyed host when a Jupiter key is saved), 1inch and 0x only when their key is set. Sizes $10 → $100,000 (plus the configured size) capped at live lender liquidity; net = gross − loan fee − gas; every row re-quoted before Execute.
- **Settings pages**: Wallets (create/import/rename/Make active/Open detail/remove), Contracts and Deploy (one-tap, per wallet & chain, only place to deploy), Chains (global + per-chain overrides with effective values), Lenders and DEX sources, API keys, App icon (Navy / Silver / Midnight / Ice), Appearance, Diagnostics (crash catcher), About.
- **Identity**: package `app.flash`, applicationId/namespace `app.flash`, versionName `1.1.0`, versionCode `6`, four launcher aliases `app.flash.IconNavy` (default), `.IconSilver`, `.IconMidnight`, `.IconIce`; `MainActivity` has no LAUNCHER filter.

## Build & verify locally

```bash
export JAVA_HOME=/path/to/jdk21 PATH=$JAVA_HOME/bin:$PATH   # MIUIX needs Java 21 class files (65)
./gradlew --no-daemon :app:testDebugUnitTest                 # 70 tests: 69 run, 1 skipped (LiveScanProofTest)
./gradlew --no-daemon :app:compileDebugAndroidTestKotlin     # instrumented UI tests compile
./gradlew --no-daemon :app:assembleDebug
# live scanner proof (writes to <repo>/scan-proof by default, or LIVE_SCAN_OUT):
LIVE_SCAN=1 LIVE_SCAN_SECONDS=600 ./gradlew --no-daemon :app:testDebugUnitTest --tests 'app.flash.LiveScanProofTest'
cd contracts && forge test -vvv                              # 16 tests (7 local + 9 fork)
```

CI (`.github/workflows/ci.yml`, push to `pons-flash`): `contracts` → `build` (unit tests, lint, APKs, sizes) and a parallel `live-scan` job (10 min, `continue-on-error` — a quiet market never fails the run; summary in the job summary and `scan-proof` artifact) → `emulator` (API 30 AVD, signed R8 release APK walk via `ci/emulator_check.sh` + `connectedDebugAndroidTest`). `release` runs only on `main` + `workflow_dispatch` and was not triggered.

Notes for the next round:
- Instrumented UI tests (`PonsFlashUiTest`) clear stored wallets, keys and API keys in a `RuleChain` rule that runs BEFORE the activity starts. `@Before` runs after the activity is launched, so clearing there left the previous test's wallets in memory (for example an EVM-only imported key as the active wallet) and made later tests depend on test order.
- `ci/emulator_check.sh` taps "Wait" on a system "Pixel Launcher isn't responding" dialog if the slow CI emulator shows one; such a dialog hides every app node from the UI dump and made the walk fail even though the app was on screen.
- Wallet detail is a plain scrollable `Column`, not a `LazyColumn`, so every address row is always composed for accessibility and UI tests.

## Known limitations / still disabled (visible in the app with the reason)

- Pons v3 buy/sell on Robinhood Chain — not ported (time budget).
- SPL token send with ATA creation; Sui send and Sui swap PTBs; Sui scan — not verified end-to-end.
- Solana Kamino/MarginFi and Sui DeepBook/Scallop live flash tx broadcast — encoders/tests only.
- Navi (Sui), Euler v2 (Ethereum), Robinhood Chain DEX quotes — no verified address/endpoint.
- Odos (hosted API shut down 30 July 2026) and Birdeye keys — stored only, never called.
- Live scans on local network throttle KyberSwap and occasionally ParaSwap; the scanner degrades gracefully (circuit breaker, error notes) instead of failing.

## Environment notes

- The authoring sandbox lost `/tmp/atools` (JDK 21 + Android SDK) on restart; re-install JDK 21 and the SDK and point `local.properties` at the SDK before building.
- `git push` via the Freebuff GitHub connection worked without extra credentials; commit as any local identity.
- Docs (TEST_REPORT.md, ADDRESSES.md, CHANGELOG.md, HANDOFF.md, MANIFEST.md, BUILD_STAMP.txt) were written in one final commit on `pons-flash`; `app/src/main/assets/ADDRESSES.md` is a copy of `ADDRESSES.md` and is shown in Settings › About.
