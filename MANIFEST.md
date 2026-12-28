# Pons Flash — Project Manifest (Round 3)

Generated: `2026-12-28T21:09:30Z`  
Excludes build outputs (`build/`), `.gradle/`, `.aistudio/`, binary images/jars/keystores, `MANIFEST.md`, and `BUILD_STAMP.txt`.

**Files:** 74 | **Total lines:** 10297

| File | Lines |
|---|---:|
| `.env.example` | 3 |
| `.github/workflows/ci.yml` | 198 |
| `.gitignore` | 19 |
| `ADDRESSES.md` | 83 |
| `CHANGELOG.md` | 18 |
| `HANDOFF.md` | 29 |
| `README.md` | 22 |
| `TEST_REPORT.md` | 63 |
| `app/.gitignore` | 1 |
| `app/build.gradle.kts` | 149 |
| `app/proguard-rules.pro` | 21 |
| `app/src/androidTest/java/com/nabil/ponslauncher/PonsFlashUiTest.kt` | 93 |
| `app/src/main/AndroidManifest.xml` | 29 |
| `app/src/main/assets/ADDRESSES.md` | 83 |
| `app/src/main/java/com/nabil/ponslauncher/MainActivity.kt` | 20 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/Base58.kt` | 47 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/ChainRegistry.kt` | 541 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/DexAggregatorClient.kt` | 254 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/EvmCrypto.kt` | 160 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/EvmRpcClient.kt` | 293 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/FlashAbi.kt` | 310 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/FlashStrategyBuilder.kt` | 462 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/KeyVault.kt` | 105 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/LendingApiClient.kt` | 228 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/MultiChainKeys.kt` | 59 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/Slip10Ed25519.kt` | 60 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/SolanaFlashBuilder.kt` | 63 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/SolanaRpcClient.kt` | 133 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/SolanaSigner.kt` | 36 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/SolanaTxBuilder.kt` | 170 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/SuiFlashBuilder.kt` | 95 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/SuiGraphQlClient.kt` | 79 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/SuiSigner.kt` | 61 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/SwapEngine.kt` | 159 |
| `app/src/main/java/com/nabil/ponslauncher/crypto/TradeAbi.kt` | 257 |
| `app/src/main/java/com/nabil/ponslauncher/data/Bip39Words.kt` | 343 |
| `app/src/main/java/com/nabil/ponslauncher/data/LocalPrefsStore.kt` | 217 |
| `app/src/main/java/com/nabil/ponslauncher/data/Models.kt` | 298 |
| `app/src/main/java/com/nabil/ponslauncher/data/PriceService.kt` | 73 |
| `app/src/main/java/com/nabil/ponslauncher/ui/components/Formatters.kt` | 46 |
| `app/src/main/java/com/nabil/ponslauncher/ui/components/QrCode.kt` | 58 |
| `app/src/main/java/com/nabil/ponslauncher/ui/navigation/PonsFlashApp.kt` | 121 |
| `app/src/main/java/com/nabil/ponslauncher/ui/screens/ActivityScreen.kt` | 161 |
| `app/src/main/java/com/nabil/ponslauncher/ui/screens/DiscoverScreen.kt` | 284 |
| `app/src/main/java/com/nabil/ponslauncher/ui/screens/FlashScreen.kt` | 290 |
| `app/src/main/java/com/nabil/ponslauncher/ui/screens/PositionsScreen.kt` | 233 |
| `app/src/main/java/com/nabil/ponslauncher/ui/screens/SettingsScreen.kt` | 267 |
| `app/src/main/java/com/nabil/ponslauncher/ui/screens/WalletScreen.kt` | 493 |
| `app/src/main/java/com/nabil/ponslauncher/ui/state/FlashViewModel.kt` | 1455 |
| `app/src/main/java/com/nabil/ponslauncher/ui/theme/Theme.kt` | 33 |
| `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` | 6 |
| `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml` | 6 |
| `app/src/main/res/values/colors.xml` | 11 |
| `app/src/main/res/values/strings.xml` | 67 |
| `app/src/main/res/values/themes.xml` | 5 |
| `app/src/main/res/xml/backup_rules.xml` | 13 |
| `app/src/main/res/xml/data_extraction_rules.xml` | 19 |
| `app/src/test/java/com/nabil/ponslauncher/ExampleUnitTest.kt` | 16 |
| `app/src/test/java/com/nabil/ponslauncher/FlashAbiTest.kt` | 113 |
| `app/src/test/java/com/nabil/ponslauncher/FlashStrategyBuilderTest.kt` | 151 |
| `app/src/test/java/com/nabil/ponslauncher/MultiChainSignerTest.kt` | 77 |
| `app/src/test/resources/robolectric.properties` | 2 |
| `build.gradle.kts` | 7 |
| `ci/emulator_check.sh` | 112 |
| `contracts/foundry.toml` | 8 |
| `contracts/src/FlashExecutor.sol` | 258 |
| `contracts/test/FlashExecutor.t.sol` | 218 |
| `debug.keystore.base64` | 1 |
| `gradle.properties` | 28 |
| `gradle/libs.versions.toml` | 116 |
| `gradle/wrapper/gradle-wrapper.properties` | 7 |
| `gradlew` | 248 |
| `metadata.json` | 6 |
| `settings.gradle.kts` | 27 |
| **TOTAL** | **10297** |
