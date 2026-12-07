#!/usr/bin/env bash
set -euo pipefail
pkg=br.com.financeiropro.app.nativebeta
mkdir -p startup-diagnostics
trap 'adb logcat -d -s AndroidRuntime:E > startup-diagnostics/launcher.log 2>&1 || true; adb shell svc wifi enable || true; adb shell svc data enable || true' EXIT
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 36
adb install -r previous-release/previous.apk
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
# Upgrade in place: no uninstall or pm clear between versions.
adb shell dumpsys package "$pkg" > startup-diagnostics/before-upgrade.txt
grep -E 'versionCode=31([[:space:]]|$)' startup-diagnostics/before-upgrade.txt
grep -m1 'firstInstallTime=' startup-diagnostics/before-upgrade.txt > startup-diagnostics/first-install-before.txt
adb shell am force-stop "$pkg"
adb install -r dist/Financeiro-PRO-2.0.2-beta.apk
adb shell dumpsys package "$pkg" > startup-diagnostics/after-upgrade.txt
grep -E 'versionCode=33([[:space:]]|$)' startup-diagnostics/after-upgrade.txt
grep -F 'versionName=2.0.2-beta' startup-diagnostics/after-upgrade.txt
grep -m1 'firstInstallTime=' startup-diagnostics/after-upgrade.txt > startup-diagnostics/first-install-after.txt
cmp startup-diagnostics/first-install-before.txt startup-diagnostics/first-install-after.txt
adb logcat -c
adb shell am start -W -n "$pkg/br.com.financeiropro.app.MainActivity" | tee startup-diagnostics/upgrade-start.txt
grep -q 'Status: ok' startup-diagnostics/upgrade-start.txt
sleep 4
adb shell pidof "$pkg"
adb shell uiautomator dump /sdcard/native-ui.xml
adb pull /sdcard/native-ui.xml startup-diagnostics/upgrade-ui.xml
grep -F 'Entrar' startup-diagnostics/upgrade-ui.xml
grep -F 'Financeiro PRO' startup-diagnostics/upgrade-ui.xml
grep -F 'Acesse sua conta' startup-diagnostics/upgrade-ui.xml
grep -F 'Mostrar senha' startup-diagnostics/upgrade-ui.xml
adb exec-out screencap -p > startup-diagnostics/login.png
grep -F 'password="true"' startup-diagnostics/upgrade-ui.xml
adb logcat -d -s AndroidRuntime:E > startup-diagnostics/launcher.log
if grep -F "Process: $pkg," startup-diagnostics/launcher.log; then exit 1; fi
echo 'PASS: official 2.0.0 to 2.0.2 in-place upgrade and offline startup on API 36. No real account or in-app installer tested.'
