#!/usr/bin/env bash
# Installs the debug APK, tests all 5 tabs + Settings before and after creating a wallet,
# takes screenshots & UI dumps of every screen, and fails on FATAL EXCEPTION, ANR, missing tab, or crash.
set -u
PKG=com.nabil.ponsflash
OUT=device-out
mkdir -p "$OUT"

APK=$(ls debug-apk/*.apk 2>/dev/null | head -1)
if [ -z "$APK" ]; then
  APK=$(ls app/build/outputs/apk/debug/*.apk 2>/dev/null | head -1)
fi
if [ -z "$APK" ]; then
  echo "DEBUG APK NOT FOUND"
  exit 1
fi

adb logcat -c
adb install -r "$APK" || { echo "INSTALL FAILED"; exit 1; }
adb shell am start -W -n "$PKG/.MainActivity"
sleep 8
adb exec-out screencap -p > "$OUT/00_fresh_launch.png"

fail=0

dump_ui() {
  local name="$1"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb pull /sdcard/ui.xml "$OUT/ui_${name}.xml" >/dev/null 2>&1 || true
}

tap_node() {
  local label="$1"
  local shot="$2"
  dump_ui "$shot"
  local coords
  coords=$(python3 - "$OUT/ui_${shot}.xml" "$label" <<'PY'
import re, sys
xml = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
target = sys.argv[2]
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    if re.search(r'(text|content-desc)="%s"' % re.escape(target), n, re.IGNORECASE):
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if b:
            x1, y1, x2, y2 = map(int, b.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            break
PY
)
  if [ -z "$coords" ]; then
    echo "NODE NOT FOUND: $label (shot=$shot)"
    fail=1
    return 1
  fi
  adb shell input tap $coords
  sleep 4
  adb exec-out screencap -p > "$OUT/${shot}.png"
  echo "Tapped '$label' -> ${shot}.png"
  return 0
}

pull_refresh() {
  adb shell input swipe 540 500 540 1500 300
  sleep 3
}

# --- Phase 1: Fresh install (no wallet) ---
tap_node "Discover" "01_nowallet_discover"
tap_node "Flash" "02_nowallet_flash"
tap_node "Positions" "03_nowallet_positions"
tap_node "Wallet" "04_nowallet_wallet"
tap_node "Activity" "05_nowallet_activity"
tap_node "Settings" "06_nowallet_settings"
adb shell input keyevent KEYCODE_BACK
sleep 2

# --- Phase 2: Create wallet using real Create Wallet button ---
tap_node "Wallet" "07_wallet_before_create"
tap_node "Create Wallet" "08_wallet_created_dialog"
# Close seed backup dialog if present
dump_ui "08_after_create_check"
if grep -qi "Back Up Seed Phrase" "$OUT/ui_08_after_create_check.xml"; then
  tap_node "Close" "09_wallet_after_close_seed"
fi
adb exec-out screencap -p > "$OUT/09_wallet_with_addresses.png"

# --- Phase 3: Tap through all tabs with active wallet ---
tap_node "Discover" "10_wallet_discover"
pull_refresh
adb exec-out screencap -p > "$OUT/10b_wallet_discover_refreshed.png"
tap_node "Flash" "11_wallet_flash"
tap_node "Positions" "12_wallet_positions"
pull_refresh
adb exec-out screencap -p > "$OUT/12b_wallet_positions_refreshed.png"
tap_node "Wallet" "13_wallet_tab"
tap_node "Activity" "14_wallet_activity"
tap_node "Settings" "15_wallet_settings"

adb logcat -d > "$OUT/logcat.txt"
if ! adb shell pidof "$PKG" >/dev/null; then
  echo "APP NOT RUNNING"
  fail=1
fi
if grep -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" | grep -q .; then
  echo "CRASH/ANR DETECTED:"
  grep -A35 -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" | head -80
  fail=1
fi

echo "emulator_check result: fail=$fail"
exit $fail
