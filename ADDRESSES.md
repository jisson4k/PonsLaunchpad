# Pons Flash — Live-Verified Addresses (Round 4, 2026-12-28)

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
| Pons v3 buy/sell on Robinhood Chain (getLaunchedToken / hook quote) | Port of `crypto/TradeEngine.kt` and the Trade screen from `main` was not completed in this round. The Holdings `Trade` action stays visible and reports `Trading not supported for <SYM> yet (Pons v3 buy/sell is not enabled in this build).` |
| SPL token send with ATA creation | Token-account creation + transfer transaction is not verified end-to-end on mainnet. The Send dialog states this and only enables native SOL and EVM assets. |
| Sui send (SUI / any coin) and Sui swap PTBs | Sui PTB BCS signing is not verified end-to-end. The Send dialog states this; the swap engine returns `Sui swap PTB execution is not enabled yet`. |
| Solana Kamino/MarginFi & Sui DeepBook/Scallop live flash tx broadcast | Verified Anchor discriminators, Move specs, BCS encoders and signer-beneficiary plans are implemented and unit-tested, but full live transaction assembly (reserve accounts, address lookup tables, Sui gas coin objects) is not wired yet. |
| Odos aggregator | Returned HTTP 530 during earlier live endpoint verification; omitted from active calls. |
| API key "wired" flags | Helius (Solana RPC), Alchemy (EVM RPC), QuickNode URL and Custom RPC are used by the RPC resolver. Jupiter, 1inch, 0x, Odos and Birdeye keys are stored encrypted (masked, backup-excluded) but the quote clients still call public endpoints until those providers' authenticated endpoints are verified. |
| Solana direct Jupiter execution | Implemented (quote → swap tx → sign → simulate → send) through the public Jupiter lite API, gated on a seed-phrase wallet; not exercised in the offline emulator run. |
