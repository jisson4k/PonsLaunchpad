#!/usr/bin/env bash
# Boots an API 30 emulator, runs the release APK walk (ci/emulator_check.sh), then the debug APK
# instrumented tests. All logs go to device-out/ and are uploaded as the emulator-out artifact.
set -u
mkdir -p device-out
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"
export PATH="$SDK/platform-tools:$SDK/emulator:$SDK/cmdline-tools/latest/bin:$PATH"
export ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
mkdir -p "$ANDROID_AVD_HOME"

{
  echo "== kvm =="; ls -l /dev/kvm || true
  echo "== cpuinfo virt (vmx|svm lines) =="; grep -cE '(vmx|svm)' /proc/cpuinfo || true
  echo "SDK=$SDK"; echo "ANDROID_AVD_HOME=$ANDROID_AVD_HOME"; echo "HOME=$HOME"
  echo "emulator=$(command -v emulator || true)"
  echo "avdmanager=$(command -v avdmanager || true)"
  echo "sdkmanager=$(command -v sdkmanager || true)"
  echo "system image dir: $(ls -d "$SDK"/system-images/android-30/google_apis/x86_64 2>/dev/null || echo missing)"
} > device-out/diag.txt 2>&1
cat device-out/diag.txt

(yes | sdkmanager --licenses >/dev/null 2>&1) || true
if [ ! -d "$SDK/system-images/android-30/google_apis/x86_64" ] || [ ! -x "$SDK/emulator/emulator" ]; then
  sdkmanager "platform-tools" "emulator" "system-images;android-30;google_apis;x86_64" > device-out/sdkmanager.log 2>&1 || { echo "SDKMANAGER FAILED"; tail -20 device-out/sdkmanager.log; }
fi
(echo no | avdmanager create avd -n ci30 -k "system-images;android-30;google_apis;x86_64" -d pixel_6 --force) > device-out/avd.log 2>&1 || true
cat device-out/avd.log
# A 2 GB data partition is plenty for two APKs and keeps the emulator from demanding ~7 GB of free runner disk.
CFG="$ANDROID_AVD_HOME/ci30.avd/config.ini"
if [ -f "$CFG" ]; then
  if grep -q '^disk.dataPartition.size=' "$CFG"; then
    sed -i -E 's/^disk.dataPartition.size=.*/disk.dataPartition.size=2048M/' "$CFG"
  else
    echo 'disk.dataPartition.size=2048M' >> "$CFG"
  fi
fi
echo "== data partition config ==" >> device-out/diag.txt
grep -n 'dataPartition' "$CFG" >> device-out/diag.txt 2>&1 || true
echo "== disk free ==" >> device-out/diag.txt
df -h / "$HOME" >> device-out/diag.txt 2>&1 || true
{
  echo "== avd home =="; ls -la "$ANDROID_AVD_HOME" || true
  echo "== find ci30 =="; find "$HOME" -maxdepth 5 -name 'ci30*' 2>/dev/null | head
  echo "== emulator -list-avds =="; emulator -list-avds || true
} >> device-out/diag.txt 2>&1
if ! emulator -list-avds 2>/dev/null | grep -qx ci30; then
  echo "AVD ci30 WAS NOT CREATED"
  tail -30 device-out/diag.txt
  exit 1
fi

nohup emulator -avd ci30 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -camera-back none -camera-front none -memory 4096 > device-out/emulator.log 2>&1 &
timeout 300 adb wait-for-device || echo "adb wait-for-device timed out" >> device-out/boot.txt
b=""
i=0
for i in $(seq 1 150); do
  b=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  [ "$b" = "1" ] && break
  if ! pidof emulator >/dev/null 2>&1 && ! pgrep -f qemu-system >/dev/null 2>&1; then echo "emulator process died at loop $i" >> device-out/boot.txt; break; fi
  sleep 5
done
echo "boot_completed='$b' after loop $i" | tee -a device-out/boot.txt
tail -20 device-out/emulator.log | tee -a device-out/boot.txt
if [ "$b" != "1" ]; then echo "EMULATOR DID NOT BOOT"; exit 1; fi

adb shell input keyevent 82 || true
chmod +x gradlew
bash ci/emulator_check.sh > device-out/emulator_check.log 2>&1
walk=$?
tail -40 device-out/emulator_check.log
echo "emulator_check exit=$walk" | tee -a device-out/boot.txt
adb uninstall app.flash >/dev/null 2>&1 || true
./gradlew --no-daemon connectedDebugAndroidTest > device-out/connected_test.log 2>&1
tests=$?
echo "connectedDebugAndroidTest exit=$tests" | tee -a device-out/boot.txt
cp -r app/build/reports/androidTests device-out/ 2>/dev/null || true
tail -40 device-out/connected_test.log
adb emu kill >/dev/null 2>&1 || true
exit $(( walk != 0 || tests != 0 ))
