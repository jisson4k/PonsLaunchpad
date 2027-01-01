# Flash — Project Manifest (Round 9, v1.5.0)

Generated: `2027-01-01` · branch `pons-flash` · package/namespace `app.flash` · app name **Flash**
Version: `versionName "1.5.0"`, `versionCode 22` (release tag `flash-v1.5.0`, APK names `Flash-v1.5.0*.apk`).

## What ships

- **3 tabs:** Discover, Wallet, Activity. Settings gear in the header (8 cards: Wallets, Contracts & Deploy, Auto Flash, API keys, App icon, Appearance, Diagnostics, About).
- **Discover:** single-select strategy chips (All, Arbitrage, Triangular), Auto/Manual menu next to Deals header, star per card, Auto Flash pill, one status line + status sheet (per-chain times, source health), streaming deal cards (stable ids, `animateItem`, colored net, state badges, tap-to-expand with legs/size table/lender/gas/manual ⚡), Chains section last and collapsed by default (ETH/Base/Arb on; OP/Poly/BNB/Avax off; Robinhood disabled with reason). 2 dp progress line while scanning; no spinner overlay.
- **Wallet:** wallet switcher, native gas balances per enabled chain with Low gas badge, Receive (QR + copy), native-coin Send (the only address input), realized profit today/total. Create/import seed or private key, names, per-wallet page, remove.
- **Activity:** every auto/manual trade with time, chain, pair, net, status, tx link.
- **Scanner (`app.flash.scanner`):** streaming `ScanEngine.scan(Flow<Deal>)`, full size ladder (1 whole wrapped token + $1k/$3k/$10k/$30k/$100k, capped by lender liquidity), nonstop loop (2 s min gap), ParaSwap/KyberSwap/Uniswap v3 Quoter routes (fee tiers 100/500/3000/10000, batched), multi-asset loans over wrapped native + up to two stables, every ordered pair and 3-token loop in a fair per-chain rotation (one job per chain per cycle), best DEX per leg (Uniswap V3 full balance), cross-venue + triangular, shared OkHttp, bounded pools, Multicall3, caches, token-bucket rate limiters with SecureRandom jitter backoff, EIP-1559 feeHistory, L2 oracle, named lender fees.
- **Execution (`app.flash.execution`):** `FlashExecutionEngine.execute(deal)` single pipeline (fresh parallel re-quote, A2 min-guaranteed leg sizing, A3 native-USD gas + L1 fee, exact `eth_call` simulation with decoded revert and one retry, `minProfit`, Flashbots Protect on Ethereum, receipt tracking, Activity expected/actual/gas); `ExecutionMath` (full-balance legs, verified minProfit, stage timings); `NonceManager`; `AutoFlashController`; `AutoFlashService`. A1 `ExecutorDiscovery` (CREATE address scan + runtime hashes v2 and v1.3.0/v1.2.0 + selector fallback + allowedTargets, "Allow routers (1 tx)", version label + "Upgrade executor" in Settings).
- **Deploy:** Settings › Contracts & Deploy only (per chain + "Deploy on all enabled chains", estimate first, persisted address + explorer link). `FlashExecutor` v2 bytecode + sha256 embedded from `contracts/out` in CI; allowlist = verified lenders/routers per chain; constructor owner = deploying wallet.
- **Kept:** `FlashExecutor.sol` protections (constructor allowlist, reentrancy guard, profit check + minProfit), crash catcher (`last_crash.txt` + handled log), `CoroutineExceptionHandler` on every launch, `collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)`, 4 icon variants with activity-alias picker, header mark `ic_flash_mark`, Debug StrictMode (network/disk on main crash, skipped under Robolectric).

## What is cut (gone from code, UI, tests, strings)

Sui (all), Solana (all; "next" in HANDOFF), Pons v3 buy/sell, token Swap, SPL/Sui send, manual **Flash** tab + Collateral Swap/Debt Swap/Refinance/Leverage/Close Position/Custom, **Positions** tab, scanner dashboard card, "Hot now", per-chain timestamp wall, long sentences, Settings pages for per-chain lenders/DEX details and loan-size presets. Dead files removed: Sui*/Solana*, Base58, Slip10Ed25519, FlashScreen.kt, PositionsScreen.kt, SafeDropdown.kt, Suggestions.kt, FlashBackend.kt, FamilyContext.kt, LendingApiClient.kt, test BaselineScanner.kt.

## Source layout (app/src/main/java/app/flash)

- `data/` Models, ChainConfig (ScanSizes ladder), LocalPrefsStore, ChainRegistry (EVM chains, lenders, QuoterV2/Multicall3), MultiChainKeys, FlashStrategyBuilder, DexAggregatorClient, ApiKeyStore, PriceService, TokenSpec/ChainSpec.
- `crypto/` EvmCrypto, EvmRpcClient, FlashAbi, TradeAbi, SwapEngine, UniswapV3, ApiKeyStore, ChainRegistry, KeyVault.
- `net/` Http (shared OkHttp), RateLimiter (TokenBucket, SourceRateLimiter).
- `scanner/` ScanModels (Deal, ScanOpportunity, ScanRequest, CycleStats, RouteKind), ScanEngine, FlashScanner.
- `execution/` ExecutionModels, ExecutionEngine, FlashExecutionEngine, NonceManager, AutoFlashController, AutoFlashService.
- `ui/` state/FlashViewModel, navigation/PonsFlashApp, screens/{Discover,Wallet,Activity,Settings}Screen, components/FlashHeader (+ QR, formatting, EmptyState), theme.
- `util/` AppIconManager, CrashReporter.

## Tests and CI

- `app/src/test`: `Round4LogicTest` (crash catcher, settings defaults, ladder, chains, API key catalog, EVM address/ABI encoding), `FlashAbiTest`, `FlashStrategyBuilderTest`, `MultiChainSignerTest` (EIP-1559 signing vectors), `ScannerLogicTest` (token bucket backoff/skip, scan request), `ExecutionLogicTest` (NonceManager concurrency, Auto Flash rules), `PonsFlashRobolectricUiTest` (3 tabs, Discover sections, chains collapsed/expanded, status sheet, wallet create/import/receive/send validation, all Settings pages, cut-string guard, Deploy only in Settings), `DealCardUiTest` (3-line card, badges, expand, list stays populated during refresh), `LiveScanProofTest` (10-min live scan, opt-in `LIVE_SCAN=1`), `E2ESigningForkTest` (anvil Base fork, opt-in `E2E_RPC_URL`).
- `app/src/androidTest`: `PonsFlashUiTest` (3 tabs, Discover sections, collapsed Chains with ETH/Base/Arb on, status sheet, no cut UI, Settings cards, Deploy only in Contracts).
- `contracts/`: `FlashExecutor.sol` unchanged; `FlashExecutor.t.sol` 16 tests (7 local + 9 fork) run in CI job `contracts`.
- `.github/workflows/ci.yml`: `contracts` → `e2e-fork` (E2E signing on fork), `build` (unit tests + lint + debug + R8 release APKs), `live-scan` (10 min live proof, `continue-on-error`), `emulator` (API 30 AVD, release APK walk via `ci/emulator_check.sh` + `connectedDebugAndroidTest`), `release` (only on `[release]` commit/workflow_dispatch; never run this round).
- `ci/emulator_check.sh` walks: Discover (chips, Auto Flash pill, status line, status sheet, no Deploy, Chains collapsed→expanded→collapsed), Wallet (empty state → create → Receive/Send/Gas balance), Activity, every Settings card (Contracts deploy button, Auto Flash master switch), fails on FATAL EXCEPTION/ANR/missing nodes.

## Build & verify locally

```bash
export JAVA_HOME=/path/to/jdk21 PATH=$JAVA_HOME/bin:$PATH
./gradlew --no-daemon :app:testDebugUnitTest
./gradlew --no-daemon :app:compileDebugAndroidTestKotlin
./gradlew --no-daemon :app:lintDebug
# live scanner proof:
LIVE_SCAN=1 LIVE_SCAN_SECONDS=600 ./gradlew --no-daemon :app:testDebugUnitTest --tests 'app.flash.LiveScanProofTest'
cd contracts && forge test -vvv
```

## Docs in repo

`TEST_REPORT.md` (run URL, counts, APK sizes, E2E tx hashes, live-proof summary vs Round 5), `ADDRESSES.md` (live checks + off reasons), `CHANGELOG.md` (1.2.0), `HANDOFF.md` (cuts, new, Solana status, gaps, next), `MANIFEST.md`, `BUILD_STAMP.txt` ("Round 6"). `app/src/main/assets/ADDRESSES.md` is a copy shown in Settings › About.

## Still off

Liquidations scanning (asset resolution/encoding not live-verified), 0x/1inch routes (need key; build endpoints not live-verified), Robinhood Chain (no verified quote source), Odos (shut down), Birdeye (stored only), Solana (next). See HANDOFF.md and ADDRESSES.md.
