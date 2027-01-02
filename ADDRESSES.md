# Flash — Live-Verified Addresses (Round 9, 2027-01-01)

Round 9 (Flash v1.5.0) adds no new external contract address. Changes:
- **FlashExecutor v3** (same constructor and lender/router allowlist; per-call exact approvals reset to 0
  after each router call; `executorVersion()` = 3; runtime hash
  `0x59042d29877e9f716164731b081aa42f658f8e387598e629d82da06c231fec99`, creation sha256
  `6be5c4501f1d4982e6f7b13cc9b2e3c1b7ac85dbd4a1824fdb7249b169863ddc`).
  Every released runtime is recognised in `ExecutorDiscovery.PRIOR_RUNTIME_CODE_HASHES`: v1.2/1.3
  `0x3c674924…561b`, v1.4.0 shipped `0xd90c8cf8…9a34`, v1.4.0 rebuilds `0x76c5f3a0…c5be` (b71ed77)
  and `0x3c21a241…2a91` (d26da40).

Round 8 (Flash v1.4.0) changes (kept):
- **FlashExecutor v2** (same constructor and lender/router allowlist; new runtime hash
  `0xd90c8cf80adf2721b55aab375235efecbb8da1086252b92be6a3378298619a34`, creation bytecode 8,215 B).
  Old v1.3.0/v1.2.0 runtime hash `0x3c674924e35a1af987b9656fa969dec216db106a0be7386daa084db64289561b`
  is still recognised by `ExecutorDiscovery`; Settings offers "Upgrade executor".
- **Uniswap SwapRouter02 calldata offsets** verified against live bytecode: `exactInputSingle`
  amountIn word at byte **132** (selector `0x04e45aaf`), `exactInput` (selector `0xb858183f`)
  amountIn word at byte **100**. Routers: Ethereum/Arbitrum
  `0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45`, Base `0x2626664c2603336E57B271c5C0b26F421741e481`.
- **Scanner** re-uses the existing verified quote endpoints and fee tiers from the sections below
  (USDC/USDT/DAI/GHO token addresses from the chain registry).

Round 7 (Flash v1.3.0) keeps only the flash-loan path and adds executor rediscovery (CREATE address scan, runtime code hash) and Base/Arbitrum L1 gas oracles already listed below. Every enabled address/endpoint below was re-queried live on 2026-12-30 (curl against the live RPC/API) or was verified in Round 4/5 and is still used unchanged.

## Round 6 live checks (2026-12-30)

| Item | Value | Live check |
|---|---|---|
| ParaSwap prices API (quotes) | `GET https://api.paraswap.io/prices/?srcToken=…&destToken=…&amount=…&srcDecimals=…&destDecimals=…&side=SELL&network=<chainId>` | HTTP 200 (no key) |
| ParaSwap transaction build | `GET https://api.paraswap.io/transactions/<chainId>?srcToken=…&destToken=…&amount=…&srcDecimals=…&destDecimals=…&side=SELL&userAddress=…&slippage=…` | Same host as live-verified /prices; used for re-quote/build in ExecutionEngine |
| KyberSwap Aggregator API | `GET https://aggregator-api.kyberswap.com/<chain>/api/v1/routes?tokenIn=…&tokenOut=…&amountIn=…` and `/api/v1/route/build` | HTTP 200 (no key) |
| Uniswap v3 QuoterV2 (Ethereum) | `0x61fFE014bA17989E743c5F6cB21bF9697530B21e` | `eth_getCode` 8,273 B; `quoteExactInputSingle` selector `0xc6a5026a` returned ~1,533 USDC for 1 WETH |
| Uniswap v3 QuoterV2 (Arbitrum One) | `0x61fFE014bA17989E743c5F6cB21bF9697530B21e` | `eth_getCode` 8,273 B; live quote OK |
| Uniswap v3 QuoterV2 (Base) | `0x3d4e44Eb1374240CE5F1B871ab261CD16335B76a` | `eth_getCode` 8,273 B; live quote OK |
| Multicall3 (Ethereum, Base, Arbitrum One) | `0xcA11bde05977b3631167028862bE2a173976CA11` | `eth_getCode` 3,808 B on all three |
| SwapRouter02 (Ethereum) | `0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45` | Bytecode contains `exactInputSingle` selector `0x04e45aaf` |
| SwapRouter02 (Base) | `0x2626664c2603336E57B271c5C0b26F421741e481` | Bytecode contains `exactInputSingle` selector `0x04e45aaf` |
| L2 GasPriceOracle (Base, Optimism) | `0x420000000000000000000000000000000000000F` | `l1BaseFee()` selector `0x519b4bd3` returned live values |
| Flashbots Protect RPC (Ethereum send path) | `https://rpc.flashbots.net` | JSON-RPC POST `eth_blockNumber` returned a live block (`0x19803ff`); GET returns 302 |
| Flash lenders (Balancer V2 Vault, Morpho Blue, Aave V3 Pool, SparkLend Pool) | See the Round 4 table below | Unchanged; `FlashExecutor` allowlist per chain is built from this table |
| Odos hosted API | `https://api.odos.xyz` | HTTP 530 (shut down 2026-07-30) — NOT used |

## Still off in Round 6 (with one-line reason)

| Feature | State | Reason |
|---|---|---|
| Solana (Kamino/MarginFi + Jupiter flash execution) | Removed from scanner/UI; listed as "next" in HANDOFF.md | No live-verified single-transaction borrow+swap+repay flash execution passing simulation |
| Sui (all files, signer, scanner, settings, rows) | Cut | Not part of the flash-loan profit path |
| Aave v3 / Spark / Morpho liquidations | Chip present, off this release | Collateral/debt asset resolution and liquidation encoding not live-verified end-to-end |
| 0x and 1inch routes | Off; API-key rows are stored-only | Need owner key and their build endpoints were not live-verified this release |
| Robinhood Chain | Listed disabled ("no verified quote source") | No verified DEX quote source |
| Pons v3 buy/sell, token Swap, SPL token send, Sui send/swap | Cut | Not flash-loan profit |
| Manual Flash tab, Positions tab, scan settings pages | Cut | Replaced by streaming Discover / Auto Flash |
| Odos, Birdeye keys | Stored only, never called | Odos API shut down; Birdeye unused (prices come from CoinGecko) |

# Flash — Live-Verified Addresses (Round 5, 2026-12-29)

Every enabled address below was queried directly against the live RPC or GraphQL endpoint. Unverified or unavailable items remain disabled with the exact reason.

## Fork Blocks (Round 4)

Foundry fork tests no longer use hard-coded block numbers (the old pins were in the future and failed on real RPCs).
The CI `contracts` job reads `cast block-number` from each RPC (Ethereum `https://ethereum-rpc.publicnode.com`, Base
`https://base-rpc.publicnode.com`, Arbitrum `https://arb1.arbitrum.io/rpc`, Robinhood `https://rpc.mainnet.chain.robinhood.com`)
and pins each fork to `latest - 10` blocks via `ETH_FORK_BLOCK`, `BASE_FORK_BLOCK`, `ARB_FORK_BLOCK`, `RH_FORK_BLOCK`.
Locally, with no env set, the tests fork at the latest block. All 16 Foundry tests (7 local security/callback tests +
9 fork tests) passed locally on 2026-12-28 against the public RPCs and `contracts/out` was regenerated for
`app/src/main/assets/flash_executor.bin` (sha256 `69b256a56a6c2dc3…`, 7,710 bytes).

## EVM — Flash Lenders & Routers (Live `eth_getCode` verified 2026-12-28)

| Chain | Contract | Address | Code Size | Status |
|---|---|---|---|---|
| Ethereum (1) | Balancer V2 Vault | `0xBA12222222228d8Ba445958a75a0704d566BF2C8` | 24,512 B | Verified live (0 bps) |
| Ethereum (1) | Morpho Blue | `0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb` | 15,623 B | Verified live (0 bps) |
| Ethereum (1) | SparkLend Pool | `0xC13e21B648A5Ee794902342038FF3aDAB66BE987` | 2,400 B | Verified live (0 bps) |
| Ethereum (1) | Aave V3 Pool | `0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2` | 2,400 B | Verified live (5 bps) |
| Ethereum (1) | SwapRouter02 | `0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45` | 24,497 B | Verified live |
| Ethereum (1) | ParaSwap Augustus V6 | `0x6A000F20005980200259B80c5102003040001068` | 24,562 B | Verified live (TX build HTTP 200) |
| Ethereum (1) | Kyber MetaRouter V2 | `0x6131B5fae19EA4f9D964eAc0408E4408b66337b5` | 18,652 B | Verified live |
| Base (8453) | Balancer V2 Vault | `0xBA12222222228d8Ba445958a75a0704d566BF2C8` | 24,512 B | Verified live (0 bps) |
| Base (8453) | Morpho Blue | `0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb` | 15,623 B | Verified live (0 bps) |
| Base (8453) | Aave V3 Pool | `0xA238Dd80C259a72e81d7e4664a9801593F98d1c5` | 1,933 B | Verified live (5 bps) |
| Base (8453) | SwapRouter02 | `0x2626664c2603336E57B271c5C0b26F421741e481` | 24,497 B | Verified live |
| Base (8453) | ParaSwap Augustus V6 | `0x6A000F20005980200259B80c5102003040001068` | 24,562 B | Verified live (TX build HTTP 200) |
| Base (8453) | Kyber MetaRouter V2 | `0x6131B5fae19EA4f9D964eAc0408E4408b66337b5` | 18,312 B | Verified live |
| Arbitrum (42161) | Balancer V2 Vault | `0xBA12222222228d8Ba445958a75a0704d566BF2C8` | 24,512 B | Verified live (0 bps) |
| Arbitrum (42161) | Aave V3 Pool | `0x794a61358D6845594F94dc1DB02A252b5b4814aD` | 2,400 B | Verified live (5 bps) |
| Arbitrum (42161) | SwapRouter02 | `0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45` | 24,497 B | Verified live |
| Arbitrum (42161) | ParaSwap Augustus V6 | `0x6A000F20005980200259B80c5102003040001068` | 24,562 B | Verified live |
| Arbitrum (42161) | Kyber MetaRouter V2 | `0x6131B5fae19EA4f9D964eAc0408E4408b66337b5` | 18,652 B | Verified live |
| Robinhood (4663) | PoolManager | `0x8366a39CC670B4001A1121B8F6A443A643e40951` | 24,009 B | Verified live (`eth_chainId` = 4663) |
| Robinhood (4663) | UniversalRouter | `0x8876789976dEcBfCbBbe364623C63652db8C0904` | 24,546 B | Verified live |
| Robinhood (4663) | Quoter | `0xe202BB8dd524eE9C5E679e5B5809f7A373a982Ef` | 6,159 B | Verified live |
| Robinhood (4663) | StateView | `0xF3334192D15450CdD385c8B70e03f9A6bD9E673b` | 3,531 B | Verified live |
| Robinhood (4663) | Permit2 | `0x000000000022D473030F116dDEE9F6B43aC78BA3` | 9,152 B | Verified live |

## Round 5 — Live Scanner Endpoints (queried live on 2026-12-29)

No new on-chain contract address was added in Round 5; the contract set is the Round 4 set above (re-verified by the 16 Foundry tests in this round's CI run). The scanner calls only these quote and fee endpoints, and the live-scan proof (`LiveScanProofTest`, CI job "Live scan proof") exercises them against the live hosts for 10 minutes:

| Purpose | Endpoint | Auth | Verified live 2026-12-29 |
|---|---|---|---|
| EVM round-trip quotes | `GET https://api.paraswap.io/prices/?srcToken=…&destToken=…&amount=…&srcDecimals=…&destDecimals=…&side=SELL&network=<chainId>` | none | Yes — net-positive WETH/USDC round trips on Ethereum and Base (see TEST_REPORT.md); HTTP 429 only under burst load, retried and paced in the baseline |
| EVM cross-venue quotes | `GET https://aggregator-api.kyberswap.com/<chain>/api/v1/routes?tokenIn=…&tokenOut=…&amountIn=…` | none | Yes — quotes returned; after two consecutive HTTP 429 the scanner opens a 90 s circuit breaker and marks the venue "KyberSwap circuit open (HTTP 429 backoff)" |
| 1inch quotes | `GET https://api.1inch.com/swap/v6.1/<chainId>/quote?src=…&dst=…&amount=…` | `Authorization: Bearer <1inch key>` | Only with a user key; without a key the venue is skipped (not called anonymously) |
| 0x quotes | `GET https://api.0x.org/swap/allowance-holder/price?chainId=…&sellToken=…&buyToken=…&sellAmount=…` | `0x-api-key` + `0x-version: v2` | Only with a user key; skipped without a key |
| Solana round-trip quotes | `GET https://lite-api.jup.ag/swap/v1/quote?inputMint=…&outputMint=…&amount=…&slippageBps=…` (with a Jupiter key: `https://api.jup.ag/swap/v1/quote` + `x-api-key`) | none / Jupiter key | Yes — SOL/USDC quoted in the proof window |
| EVM gas | `eth_gasPrice` on each enabled chain's RPC | none | Yes |
| Solana priority fee | `getRecentPrioritizationFees` on `https://api.mainnet-beta.solana.com` | none | Yes |
| Lending liquidity cap | `balanceOf(aToken)` / `balanceOf(pool)` via `eth_call` | none | Yes — Aave V3 and Spark use the aToken balance (the pool contract itself holds no tokens) |

Round-4 baseline for the benchmark is the round-4 scanner logic ported verbatim into `app/src/test/java/app/flash/scanner/BaselineScanner.kt` (test-only; it never ships in the APK).

## Round 3 Live APIs, Event Topics & Instruction Encoders (2026-12-28)

### Lending & Liquidation Discovery
- **Morpho Blue GraphQL API** (`https://blue-api.morpho.org/graphql`): HTTP 200 live. Uses `marketPositions(first: N, where: { chainId_in: [1, 8453], healthFactor_lte: 1.0, healthFactor_gte: 0.01 })` with `state.collateralUsd` and `market.marketId`. Returned live liquidatable positions on Ethereum (HF 0.863, 0.310, etc.). Official LIF formula: `min(1.15, 1 / (1 - 0.3 * (1 - lltv)))`. Note: API emits a deprecation warning on `Query.marketPositions` in `extensions.warnings` while returning HTTP 200 data.
- **Aave V3 / Spark `Borrow` Event `topic0`**: `0xb3d084820fb1a9decffb176436bd02558d15fac9b0ddfed8c465bc7359d7dce0`.
  - Ethereum Aave V3 (`ethereum-rpc.publicnode.com`, 10k blocks around `26731374`): HTTP 200, **839 logs**.
  - Ethereum Spark (`ethereum-rpc.publicnode.com`, 10k blocks): HTTP 200, **40 logs**.
  - Base Aave V3 (`base-rpc.publicnode.com`, 2k blocks around `76506794`): HTTP 200.
  - Arbitrum Aave V3: `arbitrum-one-rpc.publicnode.com` returns HTTP 403 (`archive token required`); `LendingApiClient` automatically falls back to `https://arb1.arbitrum.io/rpc` (**HTTP 200, 9 logs** over 5k blocks).

### Solana Mainnet (`getAccountInfo` & RPC verified)
- Kamino Lending (`KLend2g3cP87fffoy8q1mQqGKjrxjC8boSyAYavgmjD`): `executable = true`.
  - Anchor discriminator `flash_borrow_reserve_liquidity`: `87e734a70734d4c1` (`SHA-256("global:flash_borrow_reserve_liquidity")[:8]`).
  - Anchor discriminator `flash_repay_reserve_liquidity`: `b97500cb60f5b4ba` (`SHA-256("global:flash_repay_reserve_liquidity")[:8]`).
  - Kamino markets API (`https://api.kamino.finance/v2/kamino-market`): HTTP 200 live.
- MarginFi v2 (`MFv2hWf31Z9kbCa1snEPYctwafyhdvnV7FZnsebVacA`): `executable = true`.
  - Anchor discriminator `lending_account_start_flashloan`: `0e8321dc51bab46b`.
  - Anchor discriminator `lending_account_end_flashloan`: `697cc96a9902089c`.
- Save / Solend (`So1endDq2YkqhipRh3WViPa8hdiSpxWy6z3Z6tMCpAo`): `executable = true`.
- Jupiter v6 (`JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4`): `executable = true`.
  - Swap API (`POST https://lite-api.jup.ag/swap/v1/swap`): wired with `SolanaTxBuilder.signJupiterSwapBase64`, `simulateTransaction`, and `sendTransaction`.
- Solana RPC (`https://api.mainnet-beta.solana.com`): `getLatestBlockhash`, `getRecentPrioritizationFees`, `getTokenAccountsByOwner` verified HTTP 200.

### Sui Mainnet (GraphQL `https://graphql.mainnet.sui.io/graphql`)
- **DeepBook v3** (`0x2c8d603bc51326b8c13cef9dd07031a408a48dddb541963357661df5d3204809`): verified Move functions `pool::borrow_flashloan_base<Base, Quote>(&mut Pool<Base, Quote>, u64, &mut TxContext): (Coin<Base>, FlashLoan)` and `pool::return_flashloan_base<Base, Quote>(&mut Pool<Base, Quote>, Coin<Base>, FlashLoan, &mut TxContext)`. Indexer `https://deepbook-indexer.mainnet.mystenlabs.com/get_pools`: HTTP 200 live.
- **Cetus CLMM** (`0x1eabed72c53feb3805120a081dc15963c204dc8d091542592abaf7a35689b2fb`): verified Move package.
- **Scallop Core** (`0xefe8b36d5b2e43728cc323298626b83177803521d195cfb11e15b910e892fddf`): verified Move functions `flash_loan::borrow_flash_loan<T>(&Version, &mut Market, u64, &mut TxContext): (Coin<T>, FlashLoan<T>)` and `flash_loan::repay_flash_loan<T>(&Version, &mut Market, Coin<T>, FlashLoan<T>, &mut TxContext)`.
  - Official shared objects: Version `0xefe8b36d5b2e43728cc323298626b83177803521d195cfb11e15b910e892fddf`, Market `0xa757975255146dc9686aa823b7838b507f315d704f428cbadad2f4ea061939d9`.

## Round 4 — FlashExecutor & Test Evidence

- `FlashExecutor.sol` constructor takes `address[] initialAllowedTargets` and allowlists them in the deploy transaction (one tap, one tx). `run()` sweeps the whole asset balance (profit and leftovers) to `owner`, which is the deployer/signer; `InsufficientProfit` reverts when profit is below `minProfit`.
- Foundry tests in `contracts/test/FlashExecutor.t.sol`: `testConstructorOwnerAndAllowlist`, `testNonOwnerRunAndCallbacksRejected`, `testWrongLenderAndInitiatorRejected`, `testNonAllowlistedTargetRejected`, `testSweepAndWithdrawOwnerOnly`, `testLocalAaveCallbackSweepsAllToOwner`, `testLocalUniswapV4UnlockCallbackPath`, `testForkEthBalancerFlashZeroFeeAndMinProfitRevert`, `testForkEthDeployAllowlistWithBalancerAndSwapRouter02` (real Balancer V2 loan + real Uniswap SwapRouter02 `exactInputSingle` / `exactOutputSingle` round trip, leftover swept to owner), `testForkEthMorphoFlashZeroFeeAndStepAllowlist`, `testForkEthSparkFlashZeroFee`, `testForkEthAaveV3FlashWithFundedFee`, `testForkBaseBalancerAndMorphoFlash`, `testForkBaseAaveV3FlashWithFundedFee`, `testForkArbBalancerAndAaveV3FlashWithFundedFee`, `testForkRobinhoodPoolManagerUnlockCallback`.

## Not Verified Yet / Disabled and Why

| Item | Reason |
|---|---|
| Euler V2 (Ethereum) | Dynamic per-vault factory; no single canonical pool address verified. |
| Navi Lending (Sui) | Sui GraphQL returned `null` for `0xd899cf7d2b5db716bd2cf55599fb0d5ee38a3061e7b6bb6eebf73fa5bc4c815`. |
| Pons v3 buy/sell on Robinhood Chain (getLaunchedToken / hook quote) | Port of `crypto/TradeEngine.kt` and the Trade screen from `main` was not completed in the round-5 time budget. The Holdings `Trade` action stays visible and reports `Trading not supported for <SYM> yet (Pons v3 buy/sell is not enabled in this build).` |
| SPL token send with ATA creation | Token-account creation + transfer transaction is not verified end-to-end on mainnet. The Send dialog states this and only enables native SOL and EVM assets. |
| Sui send (SUI / any coin), Sui swap PTBs and the Sui scan | Not verified end-to-end in the round-5 time budget; no verified public Sui DEX quote endpoint is wired. The Send dialog states this; the swap engine returns `Sui swap PTB execution is not enabled yet`; Discover shows "Sui scan is off" with the reason. |
| Solana Kamino/MarginFi & Sui DeepBook/Scallop live flash tx broadcast | Verified Anchor discriminators, Move specs, BCS encoders and signer-beneficiary plans are implemented and unit-tested, but full live transaction assembly (reserve accounts, address lookup tables, Sui gas coin objects) is not wired yet (round-5 time budget). |
| Odos aggregator | Hosted API shut down on 30 July 2026 (HTTP 530 in earlier verification); the key entry is stored only and is never called. |
| API key "wired" flags | Wired: Jupiter and 1inch and 0x (quote clients send the key when set), Helius (Solana RPC), Alchemy (EVM RPC), QuickNode URL and Custom RPC (RPC resolver). Stored only, never called: Odos (hosted API shut down 30 July 2026), Birdeye (no quote endpoint wired). Each row shows its mode (keyed / public endpoint / stored only). |
| Solana direct Jupiter execution | Implemented (quote → swap tx → sign → simulate → send) through the public Jupiter lite API, gated on a seed-phrase wallet; not exercised in the offline emulator run. |

# Round 10 — Verified Uniswap v3 factories (live checks 2027-01-02)

Checked with cast against public RPCs: `eth_getCode` and `getPool(WETH, USDC, fee)` returned the pool below.

| Chain | Factory | getPool(WETH, USDC, fee) | Source / check |
|---|---|---|---|
| Ethereum (1) | `0x1F98431c8aD98523631AE4a59f267346ea31F984` | 3000 -> `0x8ad599c3A0ff1De082011EFDDc58f1908eb6e6D8` | Uniswap v3 factory (docs.uniswap.org deployments) + live getPool |
| Base (8453) | `0x33128a8fC17869897dcE68Ed026d694621f6FDfD` | 3000 -> `0x6c561B446416E1A00E8E93E221854d6eA4171372` | Uniswap v3 factory (docs.uniswap.org deployments) + live getPool |
| Arbitrum One (42161) | `0x1F98431c8aD98523631AE4a59f267346ea31F984` | 500 -> `0xC6962004f452bE9203591991D15f6b388e09E8D0` | Canonical deployment + live getPool |
| Optimism (10) | `0x1F98431c8aD98523631AE4a59f267346ea31F984` | 500 -> `0x1fb3cf6e48F1E7B10213E7b6d87D4c073C7Fdb7b` | Canonical deployment + live getPool |
| Polygon (137) | `0x1F98431c8aD98523631AE4a59f267346ea31F984` | 500 -> `0xA4D8c89f0c20efbe54cBa9e7e7a7E509056228D9` | Canonical deployment + live getPool |
| BNB Chain (56) | `0xdB1d10011AD0Ff90774D0C6Bb92e5C5c8b4461F7` | 500 -> `0x5289A8Dbf7029eE0b0498a84777ed3941D9acfEc` | Uniswap v3 BNB deployment + live getPool |
| Avalanche (43114) | NOT verified | factory candidate `0x740b1c1de25031C31FF4fC9A95f55469275DbF70` has no code on live RPC | Disabled for local v3 discovery until a verified factory is found |
| Sonic (146) | NOT verified yet | chain id 146 confirmed on `https://rpc.soniclabs.com` | Disabled for local v3 discovery |

## Round 10 — Verified Uniswap v2-style venues (live checks 2027-01-02)

Checked with `cast` against public RPCs: factory and router `eth_getCode` returned bytecode, `factory.getPair(WETH/stable)` returned a non-zero pair, and `router.factory()` returned the same factory address. Fee: 30 bps (Uniswap v2 / SushiSwap / BaseSwap), 25 bps (PancakeSwap v2).

| Chain | Venue | Factory | Router | Verified pair |
|---|---|---|---|---|
| Ethereum (1) | Uniswap v2 | `0x5C69bEe701ef814a2B6a3EDD4B1652CB9cc5aA6f` | `0x7a250d5630B4cF539739dF2C5dAcb4c659F2488D` | WETH/USDC `0xB4e16d0168e52d35CaCD2c6185b44281Ec28C9Dc` |
| Ethereum (1) | SushiSwap v2 | `0xC0AEe478e3658e2610c5F7A4A2E1777cE9e4f2Ac` | `0xd9e1cE17f2641f24aE83637ab66a2cca9C378B9F` | WETH/USDC `0x397FF1542f962076d0BFE58eA045FfA2d347ACa0` |
| Base (8453) | BaseSwap | `0xFDa619b6d20975be80A10332cD39b9a4b0FAa8BB` | `0x327Df1E6de05895d2ab08513aaDD9313Fe505d86` | WETH/USDC `0xab067c01C7F5734da168C699Ae9d23a4512c9FdB` |
| Arbitrum One (42161) | SushiSwap v2 | `0xc35DADB65012eC5796536bD9864eD8773aBc74C4` | `0x1b02dA8Cb0d097eB8D57A175b88c7D8b47997506` | WETH/USDC `0x57b85FEf094e10b5eeCDF350Af688299E9553378` |
| BNB Chain (56) | PancakeSwap v2 | `0xcA143Ce32Fe78f1f7019d7d551a6402fC5350c73` | `0x10ED43C718714eb63d5aA57B78B54704E256024E` | WBNB/USDT `0x16b9a82891338f9bA80E2D6970FddA79D1eb0daE` |
