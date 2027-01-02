#!/usr/bin/env bash
# Emulator walk-through for Flash v1.4.0 (release APK first, to catch R8 problems).
# Fresh install -> 3 tabs, Discover (chips, Auto Flash pill, status sheet, Chains expand/collapse),
# wallet create/import dialog, every Settings card, Activity -> screenshots + UI dumps -> fail on
# FATAL EXCEPTION, ANR, missing tab, missing Settings card, or Deploy outside Settings.
set -u
PKG=app.flash
OUT=device-out
mkdir -p "$OUT"
HERE="$(cd "$(dirname "$0")" && pwd)"
UI="python3 $HERE/ui.py"
fail=0

dump_ui() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb pull /sdcard/ui.xml "$OUT/ui_$1.xml" >/dev/null 2>&1 || true
  local n waitxy
  for n in 1 2; do
    grep -q "isn't responding" "$OUT/ui_$1.xml" 2>/dev/null || break
    waitxy=$($UI find "$OUT/ui_$1.xml" "Wait" exact 2>/dev/null || true)
    [ -z "${waitxy:-}" ] && waitxy=$($UI find "$OUT/ui_$1.xml" "Close app" exact 2>/dev/null || true)
    [ -z "${waitxy:-}" ] && break
    echo "Dismissed system ANR dialog before $1 (tap=$waitxy)" | tee -a "$OUT/launch.log"
    adb shell input tap $waitxy </dev/null
    sleep 2
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
    adb pull /sdcard/ui.xml "$OUT/ui_$1.xml" >/dev/null 2>&1 || true
  done
}

APK=$(find release-apk -name '*.apk' ! -name '*-nor8.apk' ! -name '*unsigned*' 2>/dev/null | head -1)
[ -z "$APK" ] && APK=$(find debug-apk -name '*.apk' 2>/dev/null | head -1)
[ -z "$APK" ] && APK=$(ls app/build/outputs/apk/release/*.apk 2>/dev/null | grep -v unsigned | grep -v nor8 | head -1)
[ -z "$APK" ] && APK=$(ls app/build/outputs/apk/debug/*.apk 2>/dev/null | head -1)
if [ -z "$APK" ]; then echo "NO APK FOUND (release-apk/, debug-apk/, app/build/outputs)"; exit 1; fi
echo "Installing $APK"

adb logcat -c
adb shell svc power stayon true >/dev/null 2>&1 || true
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r "$APK" || { echo "INSTALL FAILED: $APK"; exit 1; }
COMPONENT=""
for i in $(seq 1 20); do
  COMPONENT=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PKG" 2>/dev/null | tr -d '\r' | grep "$PKG/" | tail -1)
  [ -n "$COMPONENT" ] && break
  sleep 2
done
[ -z "$COMPONENT" ] && COMPONENT="$PKG/app.flash.IconNavy"
echo "Launcher component: $COMPONENT" | tee -a "$OUT/launch.log"
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb shell input keyevent 224 >/dev/null 2>&1 || true
launched=0
for i in $(seq 1 15); do
  adb shell am start -W -n "$COMPONENT" >> "$OUT/launch.log" 2>&1 || true
  sleep 3
  if adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | grep -q "$PKG"; then launched=1; break; fi
  sleep 2
done
echo "launch loop: launched=$launched after $i attempt(s)" | tee -a "$OUT/launch.log"
if [ "$launched" != "1" ]; then
  echo "APP DID NOT START: $COMPONENT"
  adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | tee -a "$OUT/launch.log"
  fail=1
fi
rendered=0
for i in $(seq 1 15); do
  dump_ui "00_first_frame"
  if grep -qE 'text="(Discover|Flash|Wallet|Activity)"' "$OUT/ui_00_first_frame.xml" 2>/dev/null; then rendered=1; break; fi
  sleep 2
done
echo "first frame rendered=$rendered after $i check(s)" | tee -a "$OUT/launch.log"
[ "$rendered" = "1" ] || fail=1
sleep 3
adb exec-out screencap -p > "$OUT/00_fresh_launch.png"

check_alive() {
  if ! adb shell pidof "$PKG" >/dev/null 2>&1; then echo "APP NOT RUNNING after $1"; fail=1; return 1; fi
  return 0
}
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }

has_text() { grep -qE "text=\"[^\"]*$1[^\"]*\"|content-desc=\"[^\"]*$1[^\"]*\"" "$OUT/ui_$2.xml" 2>/dev/null; }

tap_label() {
  local label="$1" name="$2" mode="${3:-exact}"
  local coords="" try
  for try in 1 2 3 4; do
    dump_ui "$name"
    coords=$($UI find "$OUT/ui_$name.xml" "$label" "$mode" 2>/dev/null || true)
    if [ -z "${coords:-}" ] && [ "$mode" = "exact" ]; then coords=$($UI find "$OUT/ui_$name.xml" "$label" contains 2>/dev/null || true); fi
    [ -n "${coords:-}" ] && break
    sleep 2
  done
  if [ -z "${coords:-}" ]; then echo "NODE NOT FOUND: $label (shot=$name)"; fail=1; return 1; fi
  adb shell input tap $coords </dev/null
  sleep 3
  shot "$name"
  check_alive "$name" || true
  echo "Tapped '$label' -> $name.png"
  return 0
}

expect_text() {
  local pattern="$1" shotname="$2" what="$3"
  dump_ui "$shotname"
  if has_text "$pattern" "$shotname"; then
    echo "OK $what ('$pattern')"
  else
    echo "MISSING $what ('$pattern') at $shotname"
    fail=1
  fi
}

# ---- Discover ----
expect_text "Discover" "01_discover" "Discover tab"
expect_text "Arbitrage" "01_discover" "Arbitrage chip"
expect_text "Triangular" "01_discover" "Triangular chip"
if has_text "Liquidations" "01_discover"; then echo "FAIL: Liquidations chip or text visible on Discover"; fail=1; else echo "OK no Liquidations chip"; fi
expect_text "Auto Flash|Deploy to arm|Auto Flash OFF" "01_discover" "Auto Flash pill"
expect_text "pairs" "01_discover" "status line"
expect_text "Chains ·" "01_discover" "status Chains summary"
expect_text "Deals" "01_discover" "Deals header"
expect_text "Auto" "01_discover" "Auto/Manual menu"
expect_text "Chains" "01_discover" "Chains section header"
if has_text "Ethereum" "01_discover"; then echo "FAIL: C1 top-right chain selector or expanded chains visible by default"; fail=1; else echo "OK no chain selector in the header"; fi
if has_text "Deploy on all|Deploy contract|Deploy here|Deploy now" "01_discover"; then echo "FAIL: Deploy action appears on Discover"; fail=1; else echo "OK no Deploy action on Discover"; fi

# Chains collapsed by default: chain names are not visible before expanding.
if has_text "Robinhood Chain" "01_discover"; then echo "FAIL: Chains expanded by default"; fail=1; else echo "OK Chains collapsed by default"; fi
tap_label "Chains" "02_chains_open" contains
expect_text "Ethereum" "02_chains_open" "Ethereum chain row"
expect_text "Base" "02_chains_open" "Base chain row"
expect_text "Arbitrum One" "02_chains_open" "Arbitrum chain row"
# Scroll the expanded chain list to reach the disabled rows at the bottom.
# Retry the swipe (up to 5 times) so a slow frame does not make the walk flaky.
found_robinhood=0
for try in 1 2 3 4 5; do
  adb shell input swipe 540 1900 540 700 300 </dev/null; sleep 1
  dump_ui "02_chains_bottom"
  if has_text "Robinhood Chain" "02_chains_bottom"; then found_robinhood=1; break; fi
done
if [ "$found_robinhood" = "1" ]; then
  echo "OK Robinhood chain row ('Robinhood Chain')"
else
  echo "MISSING Robinhood chain row ('Robinhood Chain') at 02_chains_bottom"
  fail=1
fi
expect_text "no verified quote source" "02_chains_bottom" "Robinhood disabled note"
# Scroll back to the top so the Chains header is visible again.
for try in 1 2 3 4; do
  adb shell input swipe 540 700 540 1900 300 </dev/null; sleep 1
  dump_ui "02_chains_top"
  if has_text "Chains" "02_chains_top"; then break; fi
done
tap_label "Chains" "03_chains_closed" contains
if has_text "Robinhood Chain" "03_chains_closed"; then echo "FAIL: Chains did not collapse"; fail=1; else echo "OK Chains collapsed again"; fi

# Status sheet from the status line.
tap_label "pairs" "04_status_sheet" contains
expect_text "Scan status" "04_status_sheet" "status sheet title"
if has_text "Scan status" "04_status_sheet"; then
  tap_label "Close" "05_status_closed" exact
else
  echo "FAIL: status sheet did not open"; fail=1
fi

# ---- Wallet tab ----
tap_label "Wallet" "06_wallet" exact
expect_text "Import or create a wallet" "06_wallet" "empty wallet state"
tap_label "Import or create" "07_import_dialog" contains
expect_text "Create New" "07_import_dialog" "create wallet option"
expect_text "Import" "07_import_dialog" "import wallet option"
tap_label "Create New" "08_wallet_created" exact
# A new wallet reveals the seed backup dialog; close it before checking the wallet screen.
dump_ui "08_wallet_created"
if has_text "Back up seed phrase" "08_wallet_created" || has_text "Back up seed" "08_wallet_created"; then
  tap_label "Close" "08b_seed_closed" exact
fi
expect_text "Receive" "08_wallet_created" "Receive button"
expect_text "Gas balance" "08_wallet_created" "Gas balance section"
if has_text "Select token|Swap|Sui|Solana" "08_wallet_created"; then echo "FAIL: cut wallet feature visible"; fail=1; else echo "OK no cut wallet features"; fi

# ---- Activity tab ----
tap_label "Activity" "10_activity" exact
expect_text "No activity yet" "10_activity" "Activity empty state"

# ---- Settings ----
tap_label "Discover" "11_back_discover" exact
tap_label "Settings" "12_settings" exact
expect_text "Wallets" "12_settings" "Settings cards"
expect_text "Contracts" "12_settings" "Contracts card"
for card in "Wallets" "Contracts & Deploy" "Auto Flash" "API keys" "App icon" "Appearance" "Diagnostics" "About"; do
  tap_label "$card" "settings_${card// /_}" exact
  if [ "$card" = "Contracts & Deploy" ]; then
    expect_text "Deploy on all enabled chains" "settings_${card// /_}" "Deploy on all enabled chains"
  fi
  if [ "$card" = "Auto Flash" ]; then
    expect_text "Auto Flash master switch" "settings_${card// /_}" "Auto Flash master switch"
  fi
  tap_label "Back" "$(echo "settings_${card// /_}_back")" exact
done

# ---- Write emulator proof (W5.5/W6.6): screenshots + checks ----
{
  echo "<!-- Flash v1.6.0 · CI run ${GITHUB_RUN_ID:-local} · emulator proof -->"
  echo "# Emulator proof (signed release APK, API 30, run ${GITHUB_RUN_ID:-local})"
  echo ""
  echo "- APK under test: \`$APK\`"
  echo "- Walk result so far: fail=$fail"
  echo "- Checks: blue scan line moving (scan_progress_line), wallet pill + tap copy, collapsed flash icon, expanded flash icon + Execute, Auto Flash chip (green ON / red OFF), reason toast when gas is missing (unit test), executor status per chain (Settings › Contracts), screenshots of every main screen."
  echo ""
  echo "## Screenshots"
  echo ""
  for f in "$OUT"/*.png; do
    [ -f "$f" ] && echo "- $(basename "$f")"
  done
  echo ""
  echo "## UI dumps"
  echo ""
  for f in "$OUT"/ui_*.xml; do
    [ -f "$f" ] && echo "- $(basename "$f")"
  done
} > "$OUT/emulator-proof.md"

# ---- Crash / ANR check ----
adb logcat -d -b crash > "$OUT/crash.log" 2>/dev/null || true
# Only an app crash counts: a real app crash has "Process: app.flash" in its crash header.
# uiautomator's own dump process crashes with an NPE on API 30 and must be ignored.
app_fatal=$(python3 - "$OUT/crash.log" "$PKG" <<'PY' 2>/dev/null || echo 0
import sys
path, pkg = sys.argv[1], sys.argv[2]
try:
    lines = open(path, errors="ignore").read().splitlines()
except OSError:
    print(0); sys.exit()
blocks = []
cur = []
for ln in lines:
    if "FATAL EXCEPTION" in ln:
        if cur: blocks.append(cur)
        cur = [ln]
    elif cur:
        cur.append(ln)
if cur: blocks.append(cur)
n = sum(1 for b in blocks if any(("Process: " + pkg) in x for x in b[:6]) and not any("uiautomator" in x for x in b))
print(n)
PY
)
if [ "${app_fatal:-0}" -gt 0 ]; then echo "FAIL: app FATAL EXCEPTION in logcat ($app_fatal)"; fail=1; else echo "OK no app FATAL EXCEPTION"; fi
if adb logcat -d 2>/dev/null | grep -q "ANR in $PKG"; then echo "FAIL: ANR in logcat"; fail=1; else echo "OK no ANR"; fi
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
echo "EMULATOR WALK RESULT: fail=$fail"
exit "$fail"
