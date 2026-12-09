#!/usr/bin/env bash
set -euo pipefail

app=org.yamabell.app.debug
activity="$app/org.yamabell.app.MainActivity"
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
mkdir -p device-artifacts

dump_window() {
    adb shell uiautomator dump /sdcard/yamabell-window.xml >/dev/null &&
        adb exec-out cat /sdcard/yamabell-window.xml > "$1"
}

wait_for_text() {
    local pattern="$1" capture="$2"
    local deadline=$((SECONDS + 45))
    while ((SECONDS < deadline)); do
        if dump_window "$capture" && grep -Eq "text=\"($pattern)\"" "$capture"; then
            return
        fi
        sleep 1
    done
    printf 'Expected report screen text was missing: %s\n' "$pattern" >&2
    return 1
}

tap() {
    dump_window device-artifacts/window.xml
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
wait_for_text 'Data v0\.1\.0 · Pack released 2026-11-30 17:57 JST' device-artifacts/reports-window.xml
tap "7 days"
wait_for_text '0 reports' device-artifacts/reports-week.xml
tap "All reports"
wait_for_text '9 reports' device-artifacts/reports-window.xml
python3 - <<'PY'
import re
import xml.etree.ElementTree as ET

controls = {}
for node in ET.parse("device-artifacts/reports-window.xml").iter("node"):
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    if left < right and top < bottom:
        controls[node.get("text")] = (top, bottom)

assert controls["Check for data update"][1] <= controls["Choose area · Yamanashi Prefecture"][0]
assert controls["Find reports near me"][1] <= controls["All reports"][0]
assert controls["All reports"][1] <= controls["9 reports"][0]
PY
adb exec-out screencap -p > device-artifacts/reports.png

tap "Check for data update"
wait_for_text 'Your data is up to date\.|Updated to data v[^"]+\.|Could not update\. You can still use the saved data\.' \
    device-artifacts/reports-update.xml
adb exec-out screencap -p > device-artifacts/reports-update.png

adb shell cmd connectivity airplane-mode enable
trap 'adb shell cmd connectivity airplane-mode disable >/dev/null' EXIT
tap "Check for data update"
wait_for_text 'Could not update\. You can still use the saved data\.' device-artifacts/reports-offline.xml
adb exec-out screencap -p > device-artifacts/reports-offline.png
