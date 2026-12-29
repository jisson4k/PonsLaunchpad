#!/usr/bin/env bash
# Emulator walk-through for Pons Flash (release APK first, to catch R8 problems).
# Fresh install -> every tab + Settings before and after creating a wallet -> every dropdown opened and
# every item picked -> pull to refresh -> screenshots + UI dumps -> fail on FATAL EXCEPTION, ANR or a missing tab.
set -u
PKG=com.nabil.ponsflash
OUT=device-out
mkdir -p "$OUT"
HERE="$(cd "$(dirname "$0")" && pwd)"
UI="python3 $HERE/ui.py"
fail=0

APK=""
for dir in release-apk debug-apk; do
  if [ -z "$APK" ]; then
    APK=$(ls "$dir"/*.apk 2>/dev/null | head -1)
  fi
done
if [ -z "$APK" ]; then
  APK=$(ls app/build/outputs/apk/release/*.apk 2>/dev/null | grep -v unsigned | head -1)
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
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r "$APK" || { echo "INSTALL FAILED: $APK"; exit 1; }
adb shell am start -W -n "$PKG/.MainActivity" >/dev/null
sleep 8
adb exec-out screencap -p > "$OUT/00_fresh_launch.png"

dump_ui() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb pull /sdcard/ui.xml "$OUT/ui_$1.xml" >/dev/null 2>&1 || true
}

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
tap_label() {
  local label="$1" name="$2" mode="${3:-exact}"
  dump_ui "$name"
  local coords
  coords=$($UI find "$OUT/ui_$name.xml" "$label" "$mode" 2>/dev/null)
  if [ -z "${coords:-}" ] && [ "$mode" = "exact" ]; then
    coords=$($UI find "$OUT/ui_$name.xml" "$label" contains 2>/dev/null)
  fi
  if [ -z "${coords:-}" ]; then
    echo "NODE NOT FOUND: $label (shot=$name)"
    fail=1
    return 1
  fi
  adb shell input tap $coords
  sleep 3
  shot "$name"
  check_alive "$name" || true
  echo "Tapped '$label' -> $name.png"
  return 0
}

pull_refresh() {
  local name="$1"
  adb shell input swipe 540 500 540 1500 300
  sleep 3
  shot "$name"
  check_alive "$name" || true
}

# walk_dropdown <title> <shot-prefix>: opens the dropdown, captures the popup, then re-opens it and picks every item.
walk_dropdown() {
  local title="$1" prefix="$2"
  dump_ui "${prefix}_before"
  tap_label "$title" "${prefix}_open" || return 0
  local items
  items=$($UI newtexts "$OUT/ui_${prefix}_before.xml" "$OUT/ui_${prefix}_open.xml" 2>/dev/null)
  if [ -z "$items" ]; then
    echo "DROPDOWN EMPTY OR DID NOT OPEN: $title"
    fail=1
    adb shell input keyevent KEYCODE_BACK
    sleep 1
    return 0
  fi
  local count=0
  while IFS= read -r line; do
    [ -z "$line" ] && continue
    local item="${line#*|}"
    local case_item=$(echo "$item" | tr ' /' '__' | tr -cd 'A-Za-z0-9_')
    [ -z "$case_item" ] && case_item="item$count"
    count=$((count + 1))
    # Re-open the popup (it closes after each selection) and pick this item.
    dump_ui "${prefix}_reopen"
    local coords
    coords=$($UI find "$OUT/ui_${prefix}_reopen.xml" "$title" exact 2>/dev/null)
    if [ -n "${coords:-}" ]; then
      adb shell input tap $coords
      sleep 2
    fi
    dump_ui "${prefix}_pick"
    local icoords
    icoords=$($UI find "$OUT/ui_${prefix}_pick.xml" "$item" exact 2>/dev/null)
    if [ -z "${icoords:-}" ]; then
      echo "DROPDOWN ITEM NOT FOUND: $title -> $item"
      adb shell input keyevent KEYCODE_BACK
      sleep 1
      fail=1
      continue
    fi
    adb shell input tap $icoords
    sleep 3
    shot "${prefix}_${count}_${case_item}"
    check_alive "${prefix}_${item}" || true
    echo "Picked '$item' in $title"
  done <<< "$items"
  echo "Dropdown '$title': picked $count item(s)"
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
if grep -qi "Back Up Seed Phrase" "$OUT/ui_08_check.xml"; then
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
walk_dropdown "Strategy" "21_dropdown_strategy"
walk_dropdown "Flash Lender" "22_dropdown_lender"
pull_refresh "23_flash_pull_refresh"

# --- Phase 5: Settings with wallet ---
tap_label "Settings" "30_wallet_settings" || true
adb shell input keyevent KEYCODE_BACK
sleep 2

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
