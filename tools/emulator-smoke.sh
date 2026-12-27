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
adb shell am instrument -w -e emulatorChecks true "$package.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/instrumentation.txt"
grep -F 'OK (4 tests)' "$out/instrumentation.txt"
