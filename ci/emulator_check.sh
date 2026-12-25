#!/usr/bin/env bash
# Installs the signed release APK, launches it, opens each bottom tab, and fails on any crash/ANR.
set -u
PKG=com.nabil.ponslauncher
OUT=device-out; mkdir -p "$OUT"
APK=$(ls release-apk/*.apk | head -1)
adb logcat -c
adb install -r "$APK" || { echo "INSTALL FAILED"; exit 1; }
adb shell am start -W -n $PKG/.MainActivity
sleep 12
adb exec-out screencap -p > "$OUT/0_launch.png"
fail=0
tap_text () {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui_$1.xml" >/dev/null 2>&1
  b=$(python3 - "$OUT/ui_$1.xml" "$1" <<'PY'
import re,sys
x=open(sys.argv[1],encoding='utf-8',errors='ignore').read()
for m in re.finditer(r'<node [^>]*>',x):
    n=m.group(0)
    if re.search(r'(text|content-desc)="%s"'%re.escape(sys.argv[2]),n):
        b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)
        if b:
            a=list(map(int,b.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
)
  if [ -z "$b" ]; then echo "TAB NOT FOUND: $1"; fail=1; return; fi
  adb shell input tap $b; sleep 5
  adb exec-out screencap -p > "$OUT/tab_$1.png"
  echo "Opened tab $1"
}
for t in Launchpad Creator Swap Back Settings Home "Open token by address" Cancel; do tap_text "$t"; done
adb logcat -d > "$OUT/logcat.txt"
if ! adb shell pidof $PKG >/dev/null; then echo "APP NOT RUNNING"; fail=1; fi
if grep -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" | grep -q .; then
  echo "CRASH/ANR:"; grep -A30 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -60; fail=1
fi
echo "emulator check result: fail=$fail"
exit $fail
