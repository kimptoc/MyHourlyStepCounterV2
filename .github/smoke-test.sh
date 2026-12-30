#!/usr/bin/env bash
# Installs the shrunk APK on a running emulator and checks the parts R8 could break at
# runtime: launch, foreground service, alarm receivers, and starting again after a reboot.
set -euo pipefail

apk=$1
pkg=com.example.myhourlystepcounterv2

fail() {
  echo "::error::$1"
  echo "Permissions now:"
  adb shell dumpsys package "$pkg" | grep "granted=" || true
  echo "Step permission saved on disk: $(saved_grant)"
  adb logcat -d -s BootReceiver StepCounterFGSvc | head -40 || true
  adb logcat -d | grep -E "AndroidRuntime|$pkg|StepCounter|HourBoundary|BootReceiver" | tail -150 || true
  exit 1
}

# The step permission as Android has saved it for the next boot. Needs root. The file is a
# single line covering every app, so split it into one tag per line first.
saved_grant() {
  adb shell cat /data/misc_de/0/apexdata/com.android.permission/runtime-permissions.xml 2>/dev/null |
    tr -d '\r' | sed 's/></>\n</g' | sed -n "/<package name=\"$pkg\"/,/<\/package>/p" | grep ACTIVITY_RECOGNITION || true
}

# Logs are read in full before matching: piping into `grep -q` under pipefail can turn a match
# into a failure when adb gets SIGPIPE.
check_healthy() {
  local crashes log
  crashes=$(adb logcat -b crash -d)
  if grep -qF "$pkg" <<< "$crashes"; then fail "App crashed: $1"; fi
  pid=$(adb shell pidof "$pkg" | tr -d '\r') || true
  [ -n "$pid" ] || fail "App is not running: $1"
  log=$(adb logcat -d --pid="$pid")
  if grep -qE 'NoClassDefFoundError|ClassNotFoundException|NoSuchMethodError|NoSuchFieldError|AbstractMethodError' <<< "$log"; then
    fail "Code missing from the APK: $1"
  fi
  echo "OK: $1"
}

wait_for_log() {
  local log
  for _ in $(seq 15); do
    log=$(adb logcat -d -s "$1")
    if grep -qF "$2" <<< "$log"; then echo "OK: logged \"$2\""; return; fi
    sleep 2
  done
  fail "Never logged \"$2\""
}

wait_for_service() {
  local services
  for _ in $(seq 45); do
    services=$(adb shell dumpsys activity services "$pkg") || true
    if grep -qF "isForeground=true" <<< "$services"; then return; fi
    sleep 2
  done
  fail "Foreground service did not start: $1"
}

become_root() {
  adb root
  adb wait-for-device
}

become_root
# Reminders are only sent between 8am and 10pm, so pin the clock to midday.
adb shell settings put global auto_time 0
adb shell "date $(date +%m%d)1220"
adb logcat -c
adb install -g "$apk"

adb shell am start -W -n "$pkg/.MainActivity"
wait_for_service "launch"
sleep 10
check_healthy "launch"

adb shell am broadcast -n "$pkg/.notifications.HourBoundaryReceiver" -a "$pkg.ACTION_HOUR_BOUNDARY"
adb shell am broadcast -n "$pkg/.notifications.StepReminderReceiver" -a "$pkg.ACTION_STEP_REMINDER"
wait_for_log HourBoundary "Started foreground service for"
wait_for_log StepReminder "First: Sent reminder notification"
check_healthy "hour change and reminder"

# Android saves permission grants in the background. The emulator has come back up without the
# step permission, which stops the service starting, so wait until the grant is on disk.
for waited in $(seq 0 30); do
  saved=$(saved_grant)
  if grep -qF 'granted="true"' <<< "$saved"; then break; fi
  [ "$waited" -lt 30 ] || fail "Android did not save the step permission within 30s of the tests: ${saved:-not found}"
  sleep 1
done
echo "Step permission on disk after ${waited}s: $saved"
# TEMPORARY: sync left out as a control, to see whether it is what keeps the permission.

adb reboot
adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 2; done
become_root
echo "Step permission on disk after reboot: $(saved_grant)"
wait_for_service "reboot"
check_healthy "reboot"
# A refused service start must back off. Retrying in a tight loop starves the phone after a reboot.
refused=$(adb logcat -d -s HourBoundaryCheckWorker | grep -c "FG service start not allowed$" || true)
[ "$refused" -le 10 ] || fail "Service start refused $refused times: the background check is looping"
echo "OK: service start refused $refused times"
