#!/usr/bin/env bash
set -euo pipefail
[[ $(adb get-serialno) == emulator-* && $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
p=com.hafizm.extradialer
check_start() {
  adb shell dumpsys package "$p" | grep -F "versionName=$1"
  adb shell am start -S -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$p/.MainActivity" | tee launch.txt
  grep -F 'Status: ok' launch.txt
  sleep 2
  adb shell pidof "$p"
}
adb install distribution/ExtraDialer-1.0.0.apk
check_start 1.0.0
adb shell cmd role add-role-holder --user 0 android.app.role.DIALER "$p"
adb shell telecom get-default-dialer | grep -F "$p"
adb install -r distribution/ExtraDialer-1.0.1.apk
check_start 1.0.1
adb shell telecom get-default-dialer | grep -F "$p"
adb shell am start -W -a android.intent.action.DIAL -d tel:5550102 -n "$p/.MainActivity"
sleep 2
adb shell uiautomator dump /sdcard/screen.xml
adb shell cat /sdcard/screen.xml | grep -F 'content-desc="5550102"' >/dev/null
echo "Signed update retained the dialer role and opened the requested number."
