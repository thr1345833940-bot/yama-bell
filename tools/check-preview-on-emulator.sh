#!/usr/bin/env bash
set -euo pipefail

app=org.yamabell.app.debug
activity="$app/org.yamabell.app.MainActivity"
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
mkdir -p device-artifacts

tap() {
    adb shell uiautomator dump /sdcard/yamabell-window.xml >/dev/null
    adb exec-out cat /sdcard/yamabell-window.xml > device-artifacts/window.xml
    read -r x y < <(python3 - "$1" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET

label = sys.argv[1]
for node in ET.parse("device-artifacts/window.xml").iter("node"):
    if node.attrib.get("text") == label:
        lx, ly, rx, ry = map(int, re.findall(r"\d+", node.attrib["bounds"]))
        if lx < rx and ly < ry:
            print((lx + rx) // 2, (ly + ry) // 2)
            break
else:
    raise SystemExit(f"Control not found: {label}")
PY
)
    adb shell input tap "$x" "$y"
}

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant "$app" android.permission.POST_NOTIFICATIONS
adb shell am start -W -n "$activity"
sleep 3
adb exec-out screencap -p > device-artifacts/bell.png
tap "Timer"
tap "Start bell"
sleep 2
adb shell input keyevent 223
sleep 5
adb shell dumpsys power > device-artifacts/power-during-lock.txt
adb shell dumpsys activity services "$app" > device-artifacts/service-during-lock.txt
grep -q 'isForeground=true' device-artifacts/service-during-lock.txt
grep -q 'YamaBell:ActivePlayback' device-artifacts/power-during-lock.txt
adb shell input keyevent 224
adb shell input keyevent 82
adb shell am start -W -n "$activity"
tap "Stop"
sleep 2
adb shell dumpsys activity services "$app" > device-artifacts/service-after-stop.txt
if grep -q 'isForeground=true' device-artifacts/service-after-stop.txt; then exit 1; fi
tap "Bear reports"
sleep 2
adb exec-out screencap -p > device-artifacts/reports.png
