#!/usr/bin/env bash
# Lean emulator smoke (API 30): boot, install signed release APK, launch, toggle a strategy chip,
# open Settings > Contracts & Deploy, use system back on sub-screens, check no crash/ANR.
# Writes device-out/emulator-proof.md. Exit 0 only when every check passes.
set -u
mkdir -p device-out
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"
export PATH="$SDK/platform-tools:$SDK/emulator:$SDK/cmdline-tools/latest/bin:$PATH"
export ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
mkdir -p "$ANDROID_AVD_HOME"
OUT=device-out

(yes | sdkmanager --licenses >/dev/null 2>&1) || true
if [ ! -d "$SDK/system-images/android-30/google_apis/x86_64" ] || [ ! -x "$SDK/emulator/emulator" ]; then
  sdkmanager "platform-tools" "emulator" "system-images;android-30;google_apis;x86_64" > "$OUT/sdkmanager.log" 2>&1 || true
fi
(echo no | avdmanager create avd -n ci30 -k "system-images;android-30;google_apis;x86_64" -d pixel_6 --force) > "$OUT/avd.log" 2>&1 || true
CFG="$ANDROID_AVD_HOME/ci30.avd/config.ini"
if [ -f "$CFG" ]; then
  if grep -q '^disk.dataPartition.size=' "$CFG"; then sed -i -E 's/^disk.dataPartition.size=.*/disk.dataPartition.size=2048M/' "$CFG"; else echo 'disk.dataPartition.size=2048M' >> "$CFG"; fi
fi
if ! emulator -list-avds 2>/dev/null | grep -qx ci30; then echo "AVD ci30 WAS NOT CREATED"; tail -30 "$OUT/avd.log"; exit 1; fi

nohup emulator -avd ci30 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -camera-back none -camera-front none -memory 4096 > "$OUT/emulator.log" 2>&1 &
timeout 180 adb wait-for-device || true
b=""
for i in $(seq 1 90); do
  b=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  [ "$b" = "1" ] && break
  if ! pgrep -f qemu-system >/dev/null 2>&1; then echo "emulator process died at loop $i" >> "$OUT/boot.txt"; break; fi
  sleep 2
done
echo "boot_completed='$b' after loop $i" | tee "$OUT/boot.txt"
[ "$b" = "1" ] || { echo "EMULATOR DID NOT BOOT"; tail -20 "$OUT/emulator.log"; exit 1; }
adb shell input keyevent 82 >/dev/null 2>&1 || true
adb shell svc power stayon true >/dev/null 2>&1 || true
adb logcat -c

APK=$(find release-apk -name 'Flash-v1.6.0.apk' 2>/dev/null | head -1)
[ -z "$APK" ] && APK=$(find release-apk -name '*.apk' 2>/dev/null | head -1)
[ -z "$APK" ] && APK=$(ls app/build/outputs/apk/release/*.apk 2>/dev/null | grep -v unsigned | head -1)
[ -z "$APK" ] && { echo "NO RELEASE APK FOUND"; exit 1; }
echo "Installing $APK"
adb uninstall app.flash >/dev/null 2>&1 || true
adb install -r "$APK" > "$OUT/install.log" 2>&1 || { echo "INSTALL FAILED"; tail -10 "$OUT/install.log"; exit 1; }
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb shell input keyevent 224 >/dev/null 2>&1 || true
COMPONENT="app.flash/app.flash.IconNavy"
for c in $(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER app.flash 2>/dev/null | tr -d '\r' | grep "app.flash/" | tail -1); do COMPONENT="$c"; done
adb shell am start -W -n "$COMPONENT" > "$OUT/launch.log" 2>&1 || true
sleep 5

fail=0
check() { if [ "$1" = "1" ]; then echo "OK $2"; else echo "FAIL $2"; fail=1; fi; }
ui() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true; adb pull /sdcard/ui.xml "$OUT/$1.xml" >/dev/null 2>&1 || true; }
has() { grep -qE "text=\"[^\"]*$1[^\"]*\"|content-desc=\"[^\"]*$1[^\"]*\"" "$OUT/$2.xml" 2>/dev/null; }
# Wait up to ~10 s for a pattern to appear (Compose screens render after a short transition).
has_wait() {
  local pattern="$1" name="$2" i
  for i in 1 2 3 4 5 6 7 8; do
    ui "$name"
    if has "$pattern" "$name"; then return 0; fi
    sleep 1.5
  done
  return 1
}
expect() {
  if has_wait "$1" "$2"; then echo "OK $3"; else echo "FAIL $3 ($1)"; fail=1; fi
}
coord() { python3 - "$OUT/$1.xml" "$2" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for n in root.iter('node'):
    t = (n.get('text') or '') + '|' + (n.get('content-desc') or '')
    if sys.argv[2] in t:
        m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds',''))
        if m:
            x = (int(m.group(1)) + int(m.group(3))) // 2
            y = (int(m.group(2)) + int(m.group(4))) // 2
            print(x, y)
            sys.exit(0)
PY
}
tap() {
  local i c
  for i in 1 2 3 4 5 6; do
    ui "$2"
    c=$(coord "$2" "$1")
    [ -n "$c" ] && break
    sleep 1.5
  done
  if [ -z "$c" ]; then echo "NODE NOT FOUND: $1"; fail=1; return 1; fi
  adb shell input tap $c >/dev/null 2>&1
  sleep 2
  echo "Tapped '$1' -> $2"
  return 0
}
alive() {
  if adb shell pidof app.flash >/dev/null 2>&1; then return 0; fi
  echo "APP NOT RUNNING after $1"; fail=1; return 1
}

expect "Discover" 01_discover "Discover visible"
expect "Arbitrage" 01_discover "Arbitrage strategy chip"
expect "Triangle" 01_discover "Triangle strategy chip"
expect "Liquidation" 01_discover "Liquidation strategy chip"
expect "Deploy to arm|Auto Flash ON|Auto Flash OFF" 01_discover "Auto Flash pill"
adb exec-out screencap -p > "$OUT/01_discover.png"

# Toggle a strategy chip off and on again.
tap "Triangle" 02_chip_off
alive 02_chip_off
tap "Triangle" 03_chip_on
alive 03_chip_on
adb exec-out screencap -p > "$OUT/03_chip_on.png"

# Settings > Contracts & Deploy (executor status per chain).
tap "Settings" 04_settings
alive 04_settings
expect "Wallets" 04_settings "Settings home (Wallets)"
expect "Contracts & Deploy|Contracts" 04_settings "Contracts & Deploy entry on Settings"
adb exec-out screencap -p > "$OUT/04_settings.png"

# Open the Deployment sub-screen (Contracts & Deploy card), then system back.
tap "Contracts" 05_deploy
alive 05_deploy
expect "Deploy on all enabled chains|Deployment|Executor" 05_deploy "Settings > Deployment page"
adb exec-out screencap -p > "$OUT/05_deploy.png"
# System back from sub-screen 1 -> Settings home.
adb shell input keyevent 4 >/dev/null 2>&1; sleep 2
expect "Wallets" 06_back1 "System back: Deployment -> Settings home"
# Sub-screen 2: Auto Flash, then system back.
tap "Auto Flash" 07_autoflash
alive 07_autoflash
expect "Auto Flash master switch|Auto Flash" 07_autoflash "Auto Flash sub-screen"
adb shell input keyevent 4 >/dev/null 2>&1; sleep 2; expect "Wallets" 08_back2 "System back: Auto Flash -> Settings home"
# Sub-screen 3: Wallets, then system back.
tap "Wallets" 09_wallets
alive 09_wallets
adb shell input keyevent 4 >/dev/null 2>&1; sleep 2; expect "Wallets" 10_back3 "System back: Wallets -> Settings home"
# System back from Settings home returns to Discover.
adb shell input keyevent 4 >/dev/null 2>&1; sleep 2; expect "Deals" 11_back_discover "System back: Settings -> Discover"

alive final
adb logcat -d -b crash > "$OUT/crash.log" 2>/dev/null || true
app_fatal=$(python3 - "$OUT/crash.log" app.flash <<'PY' 2>/dev/null || echo 0
import sys
try:
    lines = open(sys.argv[1], errors="ignore").read().splitlines()
except OSError:
    print(0); sys.exit()
n = 0
for i, ln in enumerate(lines):
    if "FATAL EXCEPTION" in ln:
        block = lines[i:i+6]
        if any("Process: " + sys.argv[2] in x for x in block) and not any("uiautomator" in x for x in block):
            n += 1
print(n)
PY
)
[ "${app_fatal:-0}" -eq 0 ] && r=1 || r=0; check "$r" "no app FATAL EXCEPTION"
if adb logcat -d 2>/dev/null | grep -q "ANR in app.flash"; then r=0; else r=1; fi; check "$r" "no ANR"
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
adb emu kill >/dev/null 2>&1 || true

{
  echo "<!-- Flash v1.6.0 · CI run ${GITHUB_RUN_ID:-local} · emulator proof -->"
  echo "# Emulator smoke (signed release APK, API 30, run ${GITHUB_RUN_ID:-local})"
  echo
  echo "- APK under test: \`$APK\`"
  echo "- Result: fail=$fail"
  echo "- Checks: boot, install signed release APK, launch, Discover chips + Auto Flash pill, strategy chip toggle, Settings home, Settings > Contracts & Deploy (Deployment), Auto Flash sub-screen, Wallets sub-screen, system back on 3 sub-screens, back to Discover, no app FATAL EXCEPTION, no ANR."
  echo
  echo "## Screenshots"
  for f in "$OUT"/*.png; do [ -f "$f" ] && echo "- $(basename "$f")"; done
} > "$OUT/emulator-proof.md"
echo "EMULATOR SMOKE RESULT: fail=$fail"
exit "$fail"
