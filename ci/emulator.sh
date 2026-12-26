#!/usr/bin/env bash
# Drives the real app on an emulator: switches the dots on, opens another app, fakes car movement
# through the emulator's accelerometer and checks what the dots do.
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
running() { [ -n "$(state)" ]; }
stopped() { ! running; }
windows() { adb shell dumpsys window windows | grep -cE 'Window #[0-9]+ Window\{.*MotionDots'; }
two_windows() { [ "$(windows)" = 2 ]; }
sensing() { [ "$(value sensors)" = true ]; }
not_sensing() { [ "$(value sensors)" = false ]; }
four_windows() { [ "$(windows)" = 4 ]; }
screen() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml | tr '>' '\n'
}
tap_text() { # taps the middle of the first element whose text is $1
  local b
  b=$(screen | grep -m1 -i "text=\"$1\"" | grep -oE 'bounds="[^"]+"' | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -n "$b" ] || { echo "no element with text $1"; return 1; }
  # shellcheck disable=SC2086
  set -- $b
  adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
}

SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
adb install -r "$APK" || exit 1
accel 0:9.81:0 # held upright, standing still

adb shell am start -W -n $PKG/.MainActivity >/dev/null
sleep 3
shot 1-first-run
check "asks for the overlay permission" tap_text "권한 설정 열기"
sleep 3
shot 2-permission
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
[ "$SDK" -ge 33 ] && adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell am start -W -n $PKG/.MainActivity >/dev/null
sleep 3
check "dots start by themselves once allowed" running
shot 3-on

# Not the settings app: Android hides every overlay there.
adb shell am start -W -a android.intent.action.SHOW_TIMERS >/dev/null
sleep 5
check "two edge windows over another app" two_windows
check "sensors run" sensing
check "still car, still dots" zero vy
check "still car, no drawing" test "$(value frame)" = false
shot 4-over-clock

accel 0:9.81:2.5 # braking: pushed back toward the person
sleep 1.2
check "braking streams dots up" under vy -80
shot 5-braking
accel 0:9.81:0
sleep 9
check "dots rest after braking" zero vy
accel 0:9.81:-2.5
sleep 1.2
check "speeding up streams dots down" over vy 80
accel 0:9.81:0
sleep 9
accel 2.5:9.81:0
sleep 1.2
check "right turn streams dots left" under vx -80
accel 0:9.81:0
sleep 9

adb logcat -c
# The clock's leftmost tab lies entirely under the left strip of dots.
before=$(screen | grep -ic 'text="alarm".*selected="true"')
tap_text alarm
sleep 3
after=$(screen | grep -ic 'text="alarm".*selected="true"')
echo "alarm tab selected: $before -> $after"
check "a tap on the dots reaches the app below" test "$before" = 0 -a "$after" != 0
blocked=$(adb logcat -d | grep -ci "untrusted touch")
check "no touch was blocked" test "$blocked" = 0
shot 6-after-tap

adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
adb shell am start -W -n $PKG/.MainActivity >/dev/null
sleep 4
shot 7-landscape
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

adb shell am start -W -n $PKG/.MainActivity >/dev/null
sleep 2
adb shell input swipe 500 1800 500 700 600
sleep 2
check "scattered pattern" tap_text "흩뿌리기"
check "all four edges" tap_text "네 면 모두"
sleep 2
check "four edge windows" four_windows
shot 8-settings
adb shell cmd uimode night yes >/dev/null 2>&1
sleep 3
adb shell input swipe 500 1800 500 300 600
sleep 2
shot 8-settings-dark
adb shell input swipe 500 500 500 2000 200
adb shell input swipe 500 500 500 2000 200
sleep 2
shot 8-top-dark
adb shell am start -W -a android.intent.action.SHOW_TIMERS >/dev/null
sleep 3
shot 8-over-clock-dark
adb shell am start -W -n $PKG/.MainActivity >/dev/null
sleep 2
check "the button switches off" tap_text "끄기"
sleep 2
check "service stopped" stopped
shot 9-off

adb shell input keyevent KEYCODE_HOME
sleep 1
adb shell cmd statusbar add-tile $PKG/.DotsTile
sleep 2
adb shell am kill $PKG
sleep 8 # past the grace period in which a former foreground app may still start services
adb shell cmd statusbar expand-settings
sleep 3
shot 10-tile
adb shell cmd statusbar click-tile $PKG/.DotsTile
sleep 4
check "the tile switches on" running
shot 11-tile-on
adb shell cmd statusbar click-tile $PKG/.DotsTile
sleep 3
check "the tile switches off" stopped
adb shell cmd statusbar collapse

adb logcat -d -b crash | tail -40 | tee "$OUT/crash.txt"
check "no crash" test ! -s "$OUT/crash.txt"
exit $FAILED
