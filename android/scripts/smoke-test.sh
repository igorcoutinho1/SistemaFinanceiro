#!/usr/bin/env bash
set -euo pipefail
pkg=br.com.financeiropro.app.beta
component="$pkg/br.com.financeiropro.app.MainActivity"
mkdir -p startup-diagnostics
cleanup() {
  adb logcat -d -s FinanceiroPRO:I AndroidRuntime:E > startup-diagnostics/launcher.log 2>&1 || true
  adb shell dumpsys activity activities > startup-diagnostics/activities.txt 2>&1 || true
}
trap cleanup EXIT
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 36
adb install -r dist/Financeiro-PRO-1.0.2-beta.apk
adb shell input keyevent 82
adb logcat -c
adb shell am start -W -n "$component" | tee startup-diagnostics/start.txt
grep -q 'Status: ok' startup-diagnostics/start.txt
sleep 10
adb shell pidof "$pkg" | tee startup-diagnostics/pid.txt
test -s startup-diagnostics/pid.txt
adb logcat -d -s FinanceiroPRO:I AndroidRuntime:E > startup-diagnostics/launcher.log
grep -F 'Native launcher ready' startup-diagnostics/launcher.log
grep -E 'Custom Tabs handoff requested|Browser handoff requested' startup-diagnostics/launcher.log
if grep -F "Process: $pkg," startup-diagnostics/launcher.log; then
  echo 'App crashed' >&2; exit 1
fi
adb shell dumpsys activity activities > startup-diagnostics/activities.txt
# A successful handoff is not proof the login page rendered. Return to the native Activity explicitly
# and assert it remains available, without requesting another automatic handoff.
adb shell am start -W -n "$component" | tee startup-diagnostics/reopen.txt
sleep 2
adb shell pidof "$pkg" >/dev/null
adb logcat -d -s FinanceiroPRO:I AndroidRuntime:E > startup-diagnostics/launcher.log
if grep -F "Process: $pkg," startup-diagnostics/launcher.log; then exit 1; fi
echo 'PASS: Android 16 native launcher and browser handoff; no app crash observed.'
