#!/usr/bin/env bash
# Emulator walk-through for Pons Flash (release APK first, to catch R8 problems).
# Fresh install -> every tab + Settings before and after creating a wallet -> every dropdown opened and
# every item picked -> pull to refresh -> screenshots + UI dumps -> fail on FATAL EXCEPTION, ANR or a missing tab.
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
  # A slow CI emulator can show a "Pixel Launcher isn't responding" system dialog on top of the app.
  # It hides every app node from the UI dump, so tap "Wait" and dump again.
  local n waitxy
  for n in 1 2; do
    grep -q "isn't responding" "$OUT/ui_$1.xml" 2>/dev/null || break
    waitxy=$($UI find "$OUT/ui_$1.xml" "Wait" exact 2>/dev/null)
    if [ -z "${waitxy:-}" ]; then
      waitxy=$($UI find "$OUT/ui_$1.xml" "Close app" exact 2>/dev/null)
    fi
    if [ -z "${waitxy:-}" ]; then
      break
    fi
    echo "Dismissed system ANR dialog before $1 (tap=$waitxy)" | tee -a "$OUT/launch.log"
    adb shell input tap $waitxy </dev/null
    sleep 2
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
    adb pull /sdcard/ui.xml "$OUT/ui_$1.xml" >/dev/null 2>&1 || true
  done
}

# Prefer the signed release APK (R8 build); the baseline *-nor8.apk and the debug APK are fallbacks only.
APK=$(find release-apk -name '*.apk' ! -name '*-nor8.apk' ! -name '*unsigned*' 2>/dev/null | head -1)
if [ -z "$APK" ]; then
  APK=$(find debug-apk -name '*.apk' 2>/dev/null | head -1)
fi
if [ -z "$APK" ]; then
  APK=$(ls app/build/outputs/apk/release/*.apk 2>/dev/null | grep -v unsigned | grep -v nor8 | head -1)
fi
if [ -z "$APK" ]; then
  APK=$(ls app/build/outputs/apk/debug/*.apk 2>/dev/null | head -1)
fi
if [ -z "$APK" ]; then
  echo "NO APK FOUND (release-apk/, debug-apk/, app/build/outputs)"
  exit 1
fi
echo "Installing $APK"

adb logcat -c
adb shell svc power stayon true >/dev/null 2>&1 || true
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r "$APK" || { echo "INSTALL FAILED: $APK"; exit 1; }
# The activity class lives in the namespace package (app.flash.MainActivity),
# while the app id is app.flash, so ask the package manager for the real launcher component.
COMPONENT=""
for i in $(seq 1 20); do
  COMPONENT=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PKG" 2>/dev/null | tr -d '\r' | grep "$PKG/" | tail -1)
  [ -n "$COMPONENT" ] && break
  sleep 2
done
if [ -z "$COMPONENT" ]; then
  COMPONENT="$PKG/app.flash.IconNavy"
fi
echo "Launcher component: $COMPONENT" | tee -a "$OUT/launch.log"
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb shell input keyevent 224 >/dev/null 2>&1 || true
launched=0
for i in $(seq 1 15); do
  adb shell am start -W -n "$COMPONENT" >> "$OUT/launch.log" 2>&1 || true
  sleep 3
  if adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | grep -q "$PKG"; then
    launched=1
    break
  fi
  sleep 2
done
echo "launch loop: launched=$launched after $i attempt(s)" | tee -a "$OUT/launch.log"
if [ "$launched" != "1" ]; then
  echo "APP DID NOT START: $COMPONENT"
  adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | tee -a "$OUT/launch.log"
  fail=1
fi
# Wait until the first Compose frame is on screen (a tab label shows up in a UI dump).
rendered=0
for i in $(seq 1 15); do
  dump_ui "00_first_frame"
  if grep -qE 'text="(Discover|Flash|Positions|Wallet|Activity)"' "$OUT/ui_00_first_frame.xml" 2>/dev/null; then
    rendered=1
    break
  fi
  sleep 2
done
echo "first frame rendered=$rendered after $i check(s)" | tee -a "$OUT/launch.log"
sleep 3
adb exec-out screencap -p > "$OUT/00_fresh_launch.png"

check_alive() {
  if ! adb shell pidof "$PKG" >/dev/null 2>&1; then
    echo "APP NOT RUNNING after $1"
    fail=1
    return 1
  fi
  return 0
}

shot() {
  adb exec-out screencap -p > "$OUT/$1.png"
}

# tap_label <label> <shot-name> <mode exact|contains> : dumps UI, taps bottom-most matching node, screenshots.
# Retries the dump a few times because the first uiautomator dump after a screen change can be empty.
tap_label() {
  local label="$1" name="$2" mode="${3:-exact}"
  local coords="" try
  for try in 1 2 3 4; do
    dump_ui "$name"
    coords=$($UI find "$OUT/ui_$name.xml" "$label" "$mode" 2>/dev/null)
    if [ -z "${coords:-}" ] && [ "$mode" = "exact" ]; then
      coords=$($UI find "$OUT/ui_$name.xml" "$label" contains 2>/dev/null)
    fi
    [ -n "${coords:-}" ] && break
    sleep 2
  done
  if [ -z "${coords:-}" ]; then
    echo "NODE NOT FOUND: $label (shot=$name)"
    fail=1
    return 1
  fi
  adb shell input tap $coords </dev/null
  sleep 3
  shot "$name"
  check_alive "$name" || true
  echo "Tapped '$label' -> $name.png"
  return 0
}

pull_refresh() {
  local name="$1"
  adb shell input swipe 540 500 540 1500 300 </dev/null
  sleep 3
  shot "$name"
  check_alive "$name" || true
}

# walk_dropdown <title> <shot-prefix>: opens the dropdown, reads the popup rows from the screenshot
# (MIUIX popups are separate windows that uiautomator does not dump), then re-opens the popup and picks every row.
walk_dropdown() {
  local title="$1" prefix="$2"
  tap_label "$title" "${prefix}_open" || return 0
  local rows
  rows=$($UI rows "$OUT/${prefix}_open.png" 2>/dev/null)
  if [ -z "$rows" ]; then
    # A disabled dropdown (e.g. no verified lender on the selected chain) shows its honest summary and does not open.
    if grep -qiE 'No verified lender|Unavailable' "$OUT/ui_${prefix}_open.xml" 2>/dev/null; then
      echo "Dropdown '$title' is disabled on this state (summary text shown), skipped"
      return 0
    fi
    echo "DROPDOWN DID NOT OPEN: $title"
    fail=1
    adb shell input keyevent KEYCODE_BACK
    sleep 1
    return 0
  fi
  local count=0 x y
  # Read the row list from fd 3: adb reads stdin, so the loop must not get its input from there.
  while read -r x y <&3; do
    [ -z "${x:-}" ] && continue
    count=$((count + 1))
    if [ "$count" -gt 1 ]; then
      # The popup closes after each pick; open it again (same anchor row, so the same row positions).
      tap_label "$title" "${prefix}_reopen_$count" || break
    fi
    adb shell input tap "$x" "$y" </dev/null
    sleep 3
    shot "${prefix}_pick_$count"
    check_alive "${prefix}_pick_$count" || true
    echo "Picked row $count of '$title' at $x,$y"
  done 3<<< "$rows"
  echo "Dropdown '$title': picked $count item(s)"
}

# pick_dropdown_first_row <title> <shot-prefix>: re-selects the first item of a dropdown (e.g. Ethereum in the chain
# list after walking the chains) so the next dropdown has selectable items.
pick_dropdown_first_row() {
  local title="$1" prefix="$2"
  tap_label "$title" "${prefix}_reset_open" || return 0
  local rows
  rows=$($UI rows "$OUT/${prefix}_reset_open.png" 2>/dev/null)
  local x first
  x=$(echo "$rows" | sed -n '1p' | cut -d' ' -f1)
  first=$(echo "$rows" | sed -n '1p' | cut -d' ' -f2)
  if [ -z "${x:-}" ] || [ -z "${first:-}" ]; then
    echo "RESET DROPDOWN: no rows for '$title'"
    fail=1
    return 0
  fi
  adb shell input tap "$x" "$first" </dev/null
  sleep 3
  shot "${prefix}_reset_first"
  check_alive "${prefix}_reset_first" || true
  echo "Selected first row of '$title' at $x,$first"
}

# --- Phase 1: fresh install, no wallet ---
for tab in Discover Flash Positions Wallet Activity; do
  lower=$(echo "$tab" | tr 'A-Z' 'a-z')
  tap_label "$tab" "01_nowallet_${lower}" || true
done
tap_label "Settings" "06_nowallet_settings" || true
adb shell input keyevent KEYCODE_BACK
sleep 2

# --- Phase 2: create a wallet ---
tap_label "Wallet" "07_wallet_before_create" || true
tap_label "Create Wallet" "08_wallet_after_create" || true
dump_ui "08_check"
if grep -qiE "Seed phrase backup|Back Up Seed Phrase" "$OUT/ui_08_check.xml"; then
  tap_label "Close" "09_wallet_seed_closed" || true
fi
shot "09_wallet_with_addresses"

# --- Phase 3: all tabs with a wallet ---
tap_label "Discover" "10_wallet_discover" || true
pull_refresh "10b_wallet_discover_refreshed"
tap_label "Flash" "11_wallet_flash" || true
tap_label "Positions" "12_wallet_positions" || true
pull_refresh "12b_wallet_positions_refreshed"
tap_label "Wallet" "13_wallet_tab" || true
tap_label "Activity" "14_wallet_activity" || true

# --- Phase 4: every dropdown on the Flash tab, every item ---
tap_label "Flash" "15_wallet_flash_for_dropdowns" || true
walk_dropdown "Chain" "20_dropdown_chain"
pick_dropdown_first_row "Chain" "20_dropdown_chain"
walk_dropdown "Strategy" "21_dropdown_strategy"
walk_dropdown "Flash Lender" "22_dropdown_lender"
pull_refresh "23_flash_pull_refresh"

# --- Phase 5: Settings with wallet: every category card, wallet detail, icon switch ---
back_to_tabs() {
  local i
  for i in 1 2 3 4 5; do
    dump_ui "back_probe"
    if grep -qE 'text="Activity"' "$OUT/ui_back_probe.xml" 2>/dev/null; then
      return 0
    fi
    adb shell input keyevent KEYCODE_BACK
    sleep 2
  done
  check_alive "back_to_tabs" || true
}

tap_label "Settings" "30_wallet_settings" || true
tap_label "Chains" "30a_settings_chains" || true
back_to_tabs
tap_label "Settings" "30b_settings_reopen" || true
tap_label "Lenders and DEX sources" "30c_settings_lenders" || true
back_to_tabs
tap_label "Settings" "30d_settings_reopen" || true
tap_label "API keys" "30e_settings_api_keys" || true
back_to_tabs
tap_label "Settings" "30f_settings_reopen" || true
tap_label "Contracts and Deploy" "30g_settings_contracts" || true
back_to_tabs
tap_label "Settings" "30h_settings_reopen" || true
tap_label "App icon" "30i_settings_app_icon" || true
tap_label "Silver" "30j_app_icon_silver" || true
# Switching the launcher icon disables the old launcher alias; Android then closes the task and shows the
# home screen. Re-resolve the launcher (it must now be the Silver alias), relaunch Flash and keep walking.
sleep 3
NEWCOMPONENT=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PKG" 2>/dev/null | tr -d '\r' | grep "$PKG/" | tail -1)
echo "Launcher component after icon switch: $NEWCOMPONENT" | tee -a "$OUT/launch.log"
if ! echo "$NEWCOMPONENT" | grep -qi "IconSilver"; then
  echo "ICON SWITCH FAILED: launcher component is not the Silver alias ($NEWCOMPONENT)"
  fail=1
fi
relaunched=0
for i in $(seq 1 10); do
  adb shell am start -W -n "${NEWCOMPONENT:-$COMPONENT}" >> "$OUT/launch.log" 2>&1 || true
  sleep 3
  if adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | grep -q "$PKG"; then
    relaunched=1
    break
  fi
done
if [ "$relaunched" != "1" ]; then echo "APP DID NOT RELAUNCH AFTER ICON SWITCH"; fail=1; fi
sleep 3
shot "30j_after_icon_switch_relaunch"
back_to_tabs
tap_label "Settings" "30k_settings_reopen" || true
tap_label "Appearance" "30l_settings_appearance" || true
back_to_tabs
tap_label "Settings" "30m_settings_reopen" || true
tap_label "Diagnostics" "30n_settings_diagnostics" || true
back_to_tabs
tap_label "Settings" "30o_settings_reopen" || true
tap_label "Wallets" "30p_settings_wallets" || true
tap_label "Open" "30q_wallet_detail" || true
back_to_tabs
tap_label "Settings" "30r_settings_reopen" || true
tap_label "About" "30s_settings_about" || true
back_to_tabs

# --- Result checks ---
adb logcat -d > "$OUT/logcat.txt"
check_alive "final" || true
if grep -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" | grep -q .; then
  echo "CRASH/ANR DETECTED:"
  grep -A35 -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" | head -80
  fail=1
fi
echo "emulator_check result: fail=$fail"
exit $fail
