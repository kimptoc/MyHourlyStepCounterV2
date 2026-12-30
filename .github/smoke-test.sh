#!/usr/bin/env bash
# Installs the shrunk APK on a running emulator and checks the parts R8 could break at
# runtime: launch, foreground service, alarm receivers, and starting again after a reboot.
set -euo pipefail

apk=$1
pkg=com.example.myhourlystepcounterv2

fail() {
  echo "::error::$1"
  adb logcat -d | grep -E "AndroidRuntime|$pkg|StepCounter|HourBoundary|BootReceiver" | tail -150 || true
  exit 1
}

check_healthy() {
  if adb logcat -b crash -d | grep -q "$pkg"; then fail "App crashed: $1"; fi
  if adb logcat -d | grep -E 'NoClassDefFoundError|NoSuchMethodError|NoSuchFieldError|AbstractMethodError' | grep -q "$pkg"; then
    fail "Code missing from the APK: $1"
  fi
  adb shell pidof "$pkg" > /dev/null || fail "App is not running: $1"
  echo "OK: $1"
}

wait_for_service() {
  for _ in $(seq 45); do
    if adb shell dumpsys activity services "$pkg" | grep -q "isForeground=true"; then return; fi
    sleep 2
  done
  fail "Foreground service did not start: $1"
}

become_root() {
  adb root
  adb wait-for-device
}

become_root
adb logcat -c
adb install -g "$apk"

adb shell am start -W -n "$pkg/.MainActivity"
wait_for_service "launch"
sleep 10
check_healthy "launch"

adb shell am broadcast -n "$pkg/.notifications.HourBoundaryReceiver" -a "$pkg.ACTION_HOUR_BOUNDARY"
adb shell am broadcast -n "$pkg/.notifications.StepReminderReceiver" -a "$pkg.ACTION_STEP_REMINDER"
sleep 10
check_healthy "hour change and reminder"

adb reboot
adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 2; done
become_root
wait_for_service "reboot"
check_healthy "reboot"
