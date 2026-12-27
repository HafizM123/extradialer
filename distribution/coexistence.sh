#!/usr/bin/env bash
set -euo pipefail
[[ $(adb get-serialno) == emulator-* && $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
old=com.hafizm.extradialer
phone=hafiz.secretary.phone
verify_role() {
  adb shell telecom get-default-dialer | tr -d '\r' | grep -Fx "$1"
}
select_role() {
  adb shell cmd role add-role-holder --user 0 android.app.role.DIALER "$1"
  verify_role "$1"
}
adb install distribution/ExtraDialer-1.0.1.apk
select_role "$old"
adb install distribution/Phone-1.0.2.apk
verify_role "$old"
adb shell pm list packages | tr -d '\r' | grep -Fx "package:$old"
adb shell pm list packages | tr -d '\r' | grep -Fx "package:$phone"
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$phone/.MainActivity" | tee launch.txt
grep -F 'Status: ok' launch.txt
select_role "$phone"
adb shell am start -W -a android.intent.action.DIAL -d tel:5550102 -n "$phone/.MainActivity"
sleep 2
adb shell uiautomator dump /sdcard/screen.xml
adb shell cat /sdcard/screen.xml | grep -F 'content-desc="5550102"' >/dev/null
select_role "$old"
echo "Both signed packages installed, role switched both ways and Phone displayed the requested number."
