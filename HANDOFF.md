# Pons Launcher — Handoff

Owner: Nabil. Personal Android app (Kotlin, Jetpack Compose, Material 3) to launch and manage tokens on **Pons** (ponsfamily.com), the token launchpad on **Robinhood Chain** (chain ID 4663, gas in ETH).

The UI and logic in this zip were produced in Google AI Studio over 7 prompts and reviewed. Your job: put it on GitHub, add a GitHub Actions workflow that builds a signed release APK, fix anything that fails CI, and release.

---

## 1. Build rules (strict, from the owner)

- You are the **only** coder. No subagents, no browser agents. Keep quota use minimal.
- **Never run builds, tests, lint or emulators on Hark machines.** GitHub Actions only.
- You may: edit code, push, read CI results, and create a release once CI is green.
- Package / applicationId: `com.nabil.ponslauncher`.

## 2. Signing (GitHub Actions secrets)

The owner generates the keystore offline in Termux and adds these repo secrets:

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | base64 of `ponslauncher-release.jks` |
| `KEYSTORE_PASSWORD` | random 32-char password |
| `KEY_ALIAS` | `ponslauncher` |
| `KEY_PASSWORD` | same as `KEYSTORE_PASSWORD` (PKCS12) |

Workflow needs: JDK 17, decode the keystore from `KEYSTORE_BASE64` into the runner, a `release` signingConfig in `app/build.gradle.kts` that reads the 4 values from env vars, `./gradlew assembleRelease`, upload the APK as an artifact, and attach it to a GitHub Release on tags. Never commit the keystore or passwords.

## 3. What the app is

Four bottom tabs:

1. **Home**: tokens launched by the **active wallet** (from the Pons Launch API), with status, logo, price and 24h change.
2. **Launchpad**: full manual launch form. No defaults anywhere. Starts at pair ETH, creator tax 0%, buyback off. Name, ticker, logo, pair (about 98 assets from the API), creator tax 0–10%, buyback, socials. Preview + Launch, live status sheet, and an "Auto-relaunch on expired / gas-too-high" switch.
3. **Creator**: the active wallet's ETH balance, "Claimable now" (per asset), each token's "Pending sweep", buyback vault stats, Release, Claim / Claim all, change fee recipient, and claim history.
4. **Settings** (settings only, never Creator functions): Wallets, Network & API keys, Appearance, Notifications, Data, About.

### Wallets
- Unlimited wallets. Import a 12/24-word BIP-39 seed (first account only, `m/44'/60'/0'/0/0`) or a private key. Keys are encrypted with the Android Keystore.
- Each wallet links its **own Pons API key** (Pons allows one key per wallet, created on ponsfamily.com). Each wallet card shows its live quota, e.g. `19/20`.
- **Scope rule:** switching the active wallet changes **everything** (Home, Launchpad, Creator, balances, Pons key, quota, history). Only General settings are global (network/RPC, price providers, other keys, appearance, notifications, data). No "All wallets" views. Nothing signs for a non-active wallet.

### Security choices (the owner's explicit decision)
No app lock, no PIN or biometrics, and no confirmation prompts for launching or claiming. Do not add them.

## 4. Truth rules (keep enforcing)

- No mock data, no `SampleData`, no `kotlin.random`, no fake `delay()`.
- Every number comes from the Pons API, the chain, or a price API. Otherwise show "Unavailable" or "No price yet".
- Never invent contract addresses, function names or ABIs. If something is unverified, keep it disabled with "Not available yet".

## 5. External integrations

**Pons Launch API**: `https://launchapi.ponsfamily.com/v1/`, `Authorization: Bearer pons_live_…`, always send a `User-Agent`.
- `GET /status`, `GET /quote-assets` (no key)
- `GET /account/limits` (quota: 20 launches/day per wallet, 1/10 of the shared daily gas budget, reset 00:00 UTC)
- `POST /launches/preview`, `POST /launches` (with `Idempotency-Key`), `GET /launches/{id}`, `GET /launches`
- Docs: https://docs.ponsfamily.com/launch-api/overview

**Chain**
- RPC default: `https://rpc.mainnet.chain.robinhood.com` (free, rate-limited). Optional Alchemy: `https://robinhood-mainnet.g.alchemy.com/v2/{KEY}`. Must return chain ID `0x1237`.
- Explorer: `https://robinhoodchain.blockscout.com`
- Signing: web3j, EIP-1559, local only.

**Pons contracts** (only the factory is hardcoded)
- Factory proxy: `0x134216dE473810945cD63d6c874e7a5c42E64ced`
- Read from the factory: `memeHook()`, `feeEscrow()`, `buybackVault()`, `locker()`. For each token: `hookOf(token)`.
- Fee escrow (one balance **per wallet per asset**, not per token): `balanceOf`, `balanceOfToken`, `claim()`, `claimToken(token)` (+ amount/To variants). Claim all = one tx per non-zero asset.
- Hook per token: `pendingFees(poolId, currency)`, `pendingCreatorTax(poolId, currency)`; ETH currency = zero address.
- Buyback vault: `totalLocked`, `totalReleased`, `vestedAmount`, `releasable`, `vestingStart`, `release(token)`.
- Fee recipient: `transferCreatorFeeRecipient(token, newRecipient)` on the factory, enabled only if a runtime `eth_call` simulation succeeds.
- Buyback on/off after launch: **function not published by Pons**, so it stays disabled.

**Prices**: GeckoTerminal keyless (`https://api.geckoterminal.com/api/v2`, network `robinhood`, about 30 req/min, batch 30 tokens), then CoinGecko (optional demo key), then DexScreener (`robinhood`) as fallbacks. Token icons come from the Pons launch logo.

## 6. Status / known gaps

- The AI Studio export reported a successful build, but **it has never run on chain**.
- Unverified on chain: claim flows, hook pending reads (ETH = zero address), and `transferCreatorFeeRecipient` availability.
- App icon: lime feather on #0B0B0B (adaptive + legacy + `app/src/main/ic_launcher-playstore.png`). It is Robinhood's logo, so it's fine for a personal sideload but not for a Play Store listing.
- No `.github/workflows` yet. You add it.

## 7. First test plan (owner, on device)

1. Import a spare wallet holding a few dollars of ETH and link its Pons key.
2. Launch one test token, then confirm it appears on Home with its status.
3. Wait for a sweep, then do one claim. Check the tx on Blockscout.
4. Only then use the main wallet.

## Fix 2026-12-24: pair asset addresses
- Bug seen on first real launch: picked NVDA, token launched on ETH.
- Cause: GET /v1/quote-assets returns each asset's address as `pair_token` ("ETH" for native, else the ERC-20 address). The parser read `address`/`token`, so every address was blank and the launch sent `pair_token: ""`, which Pons treats as ETH.
- Fixed in PonsApiClient.getQuoteAssets (reads `pair_token`, ETH -> zero address internally), PonsViewModel (sends "ETH" or a valid 0x address only; preview/launch refuse a non-ETH pair with no address), quote-assets cache key bumped to drop the old blank cache.
- Example: NVDA = 0xd0601ce157db5bdc3162bbac2a2c8af5320d9eec.
- Not built or tested on Hark: CI must compile and run tests.

## v1.1.0 (2026-12-24): Buy / Sell / Send + faster refresh
- Trade: Home "Trade" button on confirmed tokens, and the search icon in the Home top bar (paste a token address). Supported = factory.getLaunchedToken(token).exists && hookOf(token) != 0 && factory.poolManager() == 0x8366…0951, plus hook.launches(poolId).token == token and StateView slot0 != 0. Else "Trading not supported for this token yet".
- Verified on chain 2026-12-24 (no guessing): router execute(bytes,bytes[],uint256); this router's ExactInputSingleParams has an extra uint256 minHopPriceX36 (sent as 0); Quoter quoteExactInputSingle(((address,address,uint24,int24,address),bool,uint128,bytes)); getLaunchedToken = 15 static words ([4] pairToken, [6] fee, [7] tickSpacing, [14] exists); hook launches = 13 words ([6] creatorTaxBps, [9] hookFeeBps). A real ETH buy encoded this way simulated OK. Golden-value unit tests in TradeAbiTest.
- Flow: quote (Quoter + currentSnipeTaxBps, debounced) -> ERC-20 approve(Permit2, amount) if low -> Permit2.approve(token, router, amount, now+30m) if low -> eth_call simulate -> send. Buy blocked while snipe tax > 0. Receipt awaited, balances refreshed, wallet activity recorded.
- Send: Creator wallet card "Send". ETH (Max leaves worst-case gas) or ERC-20 transfer (simulated first). EIP-55 checked.
- Speed: escrow / hook / vault reads now go out as JSON-RPC batches (2 round trips instead of ~8 per token), Home shows tokens as soon as the list loads and fills the rest in parallel, duplicate Home refreshes are coalesced, wallet quotas load 4 at a time.
- Not yet tested on chain with a real wallet: try small amounts from a spare wallet first.

## v1.2.0 (2026-12-25): any-token Swap + Holdings
- Swap (Creator wallet card "Swap", tap a holding, or "Swap … instead" on a non-Pons token): from/to any asset in ETH + the Pons API quote-asset list + pasted ERC-20 address.
- Routing (crypto/SwapEngine.kt), all read on chain: hookless v4 pools on tiers (100,1) (500,10) (3000,60) (10000,200) (2500,50) (50,1) kept only if StateView.getLiquidity > 0, plus Pons v3 pools (getLaunchedToken + hookOf). Direct or 2-hop via ETH / USDG (USDG address from the Pons quote-asset list). Up to 40 candidates priced in one batch with Quoter.quoteExactInput; best output wins. Snipe tax checked on any Pons hop.
- Execution: SWAP_EXACT_IN (0x07) + SETTLE_ALL + TAKE_ALL, ExactInputParams(currencyIn, PathKey[], minHopPriceX36 = [], amountIn, amountOutMinimum). Verified 2026-12-25: quoteExactInput selector in Quoter bytecode; ETH -> USDG -> TSLA and ETH -> NVDA -> Pons token quoted live; ETH -> USDG -> TSLA swap simulated OK on the router. Golden test in TradeAbiTest.
- Holdings: ETH + every quote asset + my tokens, non-zero only, batched balanceOf; USD from ETH price, stables = 1, others from the existing price service.
