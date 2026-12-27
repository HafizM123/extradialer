#!/usr/bin/env bash
# Use a freshly booted, disposable Android 11 AOSP emulator.
set -euo pipefail
[[ $(adb get-serialno) == emulator-* && $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]] || {
  echo 'This suite requires an Android emulator.' >&2
  exit 1
}
package=com.hafizm.extradialer
out=app/build/reports/device
mkdir -p "$out"
adb install -r -t -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell cmd role add-role-holder --user 0 android.app.role.DIALER "$package"
adb shell telecom get-default-dialer | grep -F "$package"
token="call-$RANDOM-$RANDOM"
(
  for _ in {1..150}; do
    if adb logcat -d -s ExtraDialerCheck:I | grep -F "ready-$token"; then
      adb emu gsm call 5550127
      exit
    fi
    sleep 1
  done
  exit 1
) &
inject=$!
trap 'kill "$inject" 2>/dev/null || true' EXIT
adb shell am instrument -w -e emulatorChecks true -e incomingToken "$token" \
  "$package.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/instrumentation.txt"
grep -F 'OK (5 tests)' "$out/instrumentation.txt"
wait "$inject"
trap - EXIT
