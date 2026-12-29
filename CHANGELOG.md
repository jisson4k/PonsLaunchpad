# Flash — CHANGELOG

## 1.1.0 (Round 5) — 2026-12-29

Package `app.flash` · versionName `1.1.0` · versionCode `6` · app name **Flash** everywhere.

### Identity, icons, header
- App renamed to **Flash** (launcher label, header, About, notifications, docs). Kotlin packages moved from `com.nabil.ponslauncher` to `app.flash`; `applicationId` and `namespace` are `app.flash`.
- Launcher icon variants from the owner's `Flash-icon-variants.zip`: **Navy** (default), **Silver**, **Midnight**, **Ice** — adaptive + round + monochrome (themed icons) for every density, plus the white mascot mark `ic_flash_mark` used in the header (24 dp, tinted with the theme color). Old launcher icons deleted.
- Icon choice: Settings › **App icon** (four tiles, current one marked). One `<activity-alias>` per variant (`.IconNavy`, `.IconSilver`, `.IconMidnight`, `.IconIce`); `MainActivity` has no LAUNCHER filter. Switching enables the new alias first, then disables the old ones with `DONT_KILL_APP`, and persists the choice. Unit test: exactly one alias is enabled after every switch.
- New header on every tab: mascot mark + "Flash", active wallet name + short address + chain chip, Settings gear.

### Discover: the green scanner (top priority)
- New `scanner/` package: `FlashScanner` scans every enabled chain, pair and size in parallel: sizes `$10, $50, $100, $500, $1,000, $3,000, $10,000, $100,000` plus the configured size, each capped at the lender's live on-chain liquidity (Aave/Spark read the aToken balance, other lenders the pool contract balance).
- Routes: ParaSwap round trips on EVM, Jupiter round trips on Solana, and cross-venue legs combining ParaSwap and KyberSwap (1inch and 0x are wired behind their API keys). The round-4 1-token sizing path (`ScanSizes.ONE_TOKEN_AMOUNT = 1.0`, $3,000 preset) is kept and unit-tested.
- Costs: gross from live quotes, lender fee named on every card (`Balancer V2 Vault 0%` for zero-fee lenders), gas from `eth_gasPrice` × FlashExecutor gas plus a modeled L2 L1-data fee on L2s; Solana priority fee from `getRecentPrioritizationFees`. Net = gross − loan fee − gas.
- `DiscoverScreen` rewritten: status strip (wallet, last refresh, per-chain refresh, scans/min, greens, quotes ok/total), **Hot now**, scanner dashboard (sizes, global min net, scan depth, auto-refresh, EVM chain toggles with effective values and sources, Solana section, Sui section with honest off note, liquidations scan control), streaming results with full size tables on tap, live **suggestions** for red deals (better size, better route, cheaper lender, gas price to wait for, other chain) with one-tap Apply, and **Flash (One-Tap)** / **Edit in Flash** on each deal. Concurrent refresh is a real auto-refresh timer (default 12 s, adjustable) plus pull-to-refresh.
- Before Execute the deal is re-quoted; if net is below the min net, the execution is blocked with the new numbers.
- KyberSwap public endpoint rate-limits bursts: calls are paced and a 90 s circuit breaker opens after two HTTP 429s, so one throttled venue never stalls a scan.

### Settings architecture, wallets, one-tap deploy, separate chain families
- Settings (gear) is a dashboard of category cards: **Wallets**, **Contracts and Deploy**, **Chains**, **Lenders and DEX sources**, **API keys**, **App icon**, **Appearance**, **Diagnostics**, **About**. Each opens its own page.
- **Contracts and Deploy** is the only place to deploy: per wallet, per EVM chain a row with Not deployed / Deploying / Deployed (address + explorer link) / Not supported, one-tap deploy with gas estimate shown first, and **Deploy on all supported chains**. Solana and Sui show "No contract needed". Every deploy button was removed from Wallet and Flash.
- **Wallets**: named at create/import (default `Wallet N`), renamable, per-wallet detail page with EVM/Solana/Sui addresses (copy + explorer, never editable), deploy status, export seed phrase, remove; **Make active** switches the active wallet and updates every tab and the header.
- **Chains**: global defaults (loan size, min net, slippage) plus per-chain overrides with a "Use global default" toggle per field and the effective value shown per chain.
- **API keys**: Jupiter, 1inch, 0x, Helius, Alchemy, QuickNode, Birdeye, Odos, Custom RPC — Keystore-encrypted, masked, each row shows its mode (keyed / public endpoint / stored only). Jupiter switches to `api.jup.ag` with `x-api-key` when a key is set (else `lite-api.jup.ag`); 1inch uses `Authorization: Bearer`; 0x uses `0x-api-key` + `0x-version: v2`; Odos is stored only because its hosted API shut down on 30 July 2026.
- **Chain family separation enforced by types**: sealed `FamilyContext` (`Evm` with `EvmAddress`/`EvmToken`, `Solana` with `SolanaAddress`/`SplToken`, `Sui` with `SuiAddress`/`SuiCoinType`); `FamilyContextFactory` and `ScanSourceRegistry` give each family only its own tokens, sources, RPC and fee model. Unit tests prove foreign addresses/sources are rejected.
- **Crash catcher**: uncaught exceptions are saved to a file; Settings › Diagnostics shows the last crash with Copy and Clear; no auto-upload.

### Moved / removed
- Removed from Wallet: deploy buttons, create/import dialog duplicate (create is one tap on the Wallet tab, import lives in Settings › Wallets and on the Wallet tab).
- Flash tab: manual builder only (chain, strategy, lender, amount, simulate, execute); no scan button, no min-net filter, no deploy button. If the wallet has not deployed on that chain the simulate reason says "Deploy FlashExecutor in Settings › Contracts and Deploy first for …".
- Positions: pull-to-refresh + liquidation list; Activity: pull-to-refresh + empty state; every list has an empty state.

### Tests
- JVM: 70 tests (69 executed + `LiveScanProofTest` skipped unless `LIVE_SCAN=1`): FlashAbiTest 7, FlashStrategyBuilderTest 8, MultiChainSignerTest 7, Round4LogicTest 15, ScannerLogicTest 8 (net math, size capping/1-token path, family separation, suggestions, chain config resolver, icon alias order), PonsFlashRobolectricUiTest 24 (every tab, every Settings page, wallet create/import/rename/remove, deploy-only-in-Settings, icon switch with exactly one alias enabled, scanner controls, API keys, send validation, rotation).
- Instrumented: `PonsFlashUiTest` 17 tests on the API 30 emulator.

## Round 4 — Finish, clean and prove on GitHub (v2.0.0 / versionCode 5) — 2026-12-28

- **Crashes fixed**: every coroutine goes through `launchSafe` (one `CoroutineExceptionHandler` on `Dispatchers.IO`); `refreshBalances` uses `supervisorScope` + per-chain `runCatching` and shows per-chain balance errors instead of crashing. `PonsFlashApplication` installs `CrashReporter`: saves time, version, screen and stack trace to a file; Settings shows the last crash with Copy and Clear (no auto-upload).
- **One-tap deploy**: `FlashExecutor` bytecode + SHA-256 embedded from the Foundry build; per wallet and chain, owner = the wallet, constructor allowlist = verified lenders/routers.
- **Tests and CI**: 55 JVM tests, 16 Foundry tests (7 local + 9 fork), 14 instrumented Compose UI tests, emulator walk on the signed R8 release APK, Robolectric offline jars downloaded through Gradle (no Maven Central calls at test time), R8-off size baseline, `apk-sizes.txt`.
- **Docs**: TEST_REPORT.md, ADDRESSES.md, HANDOFF.md, MANIFEST.md, BUILD_STAMP.txt.
