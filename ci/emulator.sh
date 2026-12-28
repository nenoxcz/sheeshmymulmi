#!/usr/bin/env bash
# Drives the real app on an emulator: switches the dots on, opens another app, fakes movement
# through the emulator's accelerometer and gyroscope and checks what the dots do.
set -uo pipefail
APK=$1
OUT=$2
PKG=io.github.nenoxcz.sheeshmymulmi
mkdir -p "$OUT"
FAILED=0

check() { # name, command...
  local name=$1
  shift
  if "$@"; then echo "PASS  $name"; else echo "FAIL  $name   [$(state)]"; FAILED=1; fi
}
state() { adb shell dumpsys activity service $PKG/.DotsService 2>/dev/null | tr -d '\r' | grep -o 'dots .*'; }
value() { state | grep -oE "(^| )$1=[^ ]+" | cut -d= -f2; }
over() { awk -v v="$(value "$1")" -v m="$2" 'BEGIN { exit !(v != "" && v > m) }'; }
under() { awk -v v="$(value "$1")" -v m="$2" 'BEGIN { exit !(v != "" && v < m) }'; }
zero() { [ "$(value "$1")" = 0.0 ] || [ "$(value "$1")" = -0.0 ]; }
shot() { adb exec-out screencap -p >"$OUT/$1.png"; }
accel() { adb emu sensor set acceleration "$1" >/dev/null; }
gyro() { adb emu sensor set gyroscope "$1" >/dev/null; }
running() { [ -n "$(state)" ]; }
stopped() { ! running; }
two_windows() { [ "$(adb shell dumpsys window windows | grep -cE 'Window #[0-9]+ Window\{.*MotionDots')" = 2 ]; }
sensing() { [ "$(value sensors)" = true ]; }
not_sensing() { [ "$(value sensors)" = false ]; }
screen() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml | tr '>' '\n'
}
tap() { # taps the middle of the first element whose text or description is $1
  local b
  b=$(screen | grep -m1 -iE "(text|content-desc)=\"$1\"" | grep -oE 'bounds="[^"]+"' | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -n "$b" ] || { echo "no element called $1"; return 1; }
  # shellcheck disable=SC2086
  set -- $b
  adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
}
app() {
  adb shell am start -W -n $PKG/.MainActivity >/dev/null
  sleep 3
}
clock() { # not the settings app: Android hides every overlay there
  adb shell am start -W -a android.intent.action.SHOW_TIMERS >/dev/null
  sleep 4
}

SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
adb install -r "$APK" || exit 1
accel 0:9.81:0 # held upright, standing still
gyro 0:0:0

app
shot 01-off
gyro 0:-1:0
sleep 0.4
shot 02-off-turning
gyro 0:0:0
check "the switch explains the permission" tap "점 켜기"
sleep 2
shot 03-permission
check "opens the permission screen" tap "설정 열기"
sleep 3
app
if [ "$SDK" -ge 33 ]; then
  check "helps when the permission is still off" tap "권한 다시 켜 보기"
  sleep 3
  app
  shot 04-help
  adb shell input keyevent KEYCODE_BACK
  sleep 1
  tap "점 켜기" && sleep 2 && tap "설정 열기" && sleep 3
fi
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
[ "$SDK" -ge 33 ] && adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
app
check "dots start by themselves once allowed" running
shot 05-on

clock
check "two edge windows over another app" two_windows
check "sensors run" sensing
check "still car, still dots" zero vy
check "still car, no drawing" test "$(value frame)" = false
shot 06-over-clock

gyro 0:-1:0 # the phone, or the car, turns right
sleep 1
check "turning right sweeps dots left" under vx -250
gyro 0:1:0
sleep 1
check "turning left sweeps dots right" over vx 250
shot 07-turning
gyro 0:0:0
sleep 5
check "dots rest after turning" zero vx

accel 0:9.81:2.5 # braking: pushed back toward the person
sleep 1.2
check "braking streams dots up" under vy -100
shot 08-braking
accel 0:9.81:0
sleep 9
check "dots rest after braking" zero vy
accel 0:9.81:-2.5
sleep 1.2
check "speeding up streams dots down" over vy 100
accel 0:9.81:0
sleep 9
accel 2.5:9.81:0
sleep 1.2
check "a push to the right streams dots left" under vx -100
accel 0:9.81:0
sleep 9

adb logcat -c
# The clock's leftmost tab lies under the left strip of dots.
before=$(screen | grep -ic 'text="alarm".*selected="true"')
tap alarm
sleep 3
after=$(screen | grep -ic 'text="alarm".*selected="true"')
check "a tap on the dots reaches the app below" test "$before" = 0 -a "$after" != 0
blocked=$(adb logcat -d | grep -ci "untrusted touch")
check "no touch was blocked" test "$blocked" = 0
shot 09-after-tap

adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
app
shot 10-landscape
check "two edge windows after rotation" two_windows
adb shell settings put system user_rotation 0
sleep 3

adb shell input keyevent KEYCODE_SLEEP
sleep 3
check "sensors stop with the screen" not_sensing
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
sleep 4
check "sensors come back" sensing

adb shell cmd uimode night yes >/dev/null 2>&1
app
shot 11-on-dark
clock
shot 12-over-clock-dark
app
check "bigger dots" tap "점 크게"
check "more dots" tap "점 많이"
check "another color" tap "색 주황"
sleep 2
shot 13-changed-dark
check "the button switches off" tap "끄기"
sleep 2
check "service stopped" stopped
shot 14-off-dark
adb shell cmd uimode night no >/dev/null 2>&1

adb shell input keyevent KEYCODE_HOME
sleep 1
adb shell cmd statusbar add-tile $PKG/.DotsTile
sleep 2
adb shell am kill $PKG
sleep 8 # past the grace period in which a former foreground app may still start services
adb shell cmd statusbar expand-settings
sleep 3
adb shell cmd statusbar click-tile $PKG/.DotsTile
sleep 4
check "the tile switches on" running
shot 15-tile-on
adb shell cmd statusbar click-tile $PKG/.DotsTile
sleep 3
check "the tile switches off" stopped
adb shell cmd statusbar collapse

adb logcat -d -b crash | tail -40 | tee "$OUT/crash.txt"
check "no crash" test ! -s "$OUT/crash.txt"
exit $FAILED
