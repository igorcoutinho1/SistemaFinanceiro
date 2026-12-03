#!/usr/bin/env bash
set -euo pipefail
pkg=br.com.financeiropro.app.nativebeta
mkdir -p startup-diagnostics
trap 'adb logcat -d -s AndroidRuntime:E > startup-diagnostics/launcher.log 2>&1 || true; adb shell svc wifi enable || true; adb shell svc data enable || true' EXIT
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 36
adb install -r dist/Financeiro-PRO-1.1.2-beta.apk
adb shell input keyevent 82
adb logcat -c
adb shell svc wifi disable
adb shell svc data disable
adb shell am start -W -n "$pkg/br.com.financeiropro.app.MainActivity" | tee startup-diagnostics/start.txt
grep -q 'Status: ok' startup-diagnostics/start.txt
sleep 4
adb shell pidof "$pkg"
adb shell uiautomator dump /sdcard/native-ui.xml
adb pull /sdcard/native-ui.xml startup-diagnostics/native-ui.xml
grep -F 'Entrar' startup-diagnostics/native-ui.xml
grep -F 'Financeiro PRO' startup-diagnostics/native-ui.xml
adb logcat -d -s AndroidRuntime:E > startup-diagnostics/launcher.log
if grep -F "Process: $pkg," startup-diagnostics/launcher.log; then exit 1; fi
echo 'PASS: native login screen launches without network on API 36. No real account tested.'
