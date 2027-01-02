<!-- Flash v1.6.0 · CI run 53305891733 · failed job: emulator -->
# CI failure: emulator (run 53305891733)

- Workflow: Flash CI (lean)
- Job: emulator-smoke
- Commit: 235a13b54d9b5d534dead09d11e82f2b1c456899

## Failing tests
No failing test XML found.

## Lint
No lint text report found.

## Last 100 log lines
```
yes: standard output: Broken pipe
* daemon not running; starting now at tcp:5037
* daemon started successfully
boot_completed='1' after loop 6
Installing release-apk/out/Flash-v1.6.0.apk
OK Discover visible
OK Arbitrage strategy chip
OK Triangle strategy chip
OK Liquidation strategy chip
OK Auto Flash pill
Tapped 'Triangle' -> 02_chip_off
Tapped 'Triangle' -> 03_chip_on
Tapped 'Settings' -> 04_settings
FAIL Settings home (Wallets)
FAIL Contracts & Deploy entry on Settings
Tapped 'Contracts' -> 05_deploy
FAIL Settings > Deployment page
OK System back: Deployment -> Settings home
Tapped 'Auto Flash' -> 07_autoflash
OK Auto Flash sub-screen
OK System back: Auto Flash -> Settings home
Tapped 'Wallets' -> 09_wallets
OK System back: Wallets -> Settings home
OK System back: Settings -> Discover
OK no app FATAL EXCEPTION
OK no ANR
EMULATOR SMOKE RESULT: fail=1
```
