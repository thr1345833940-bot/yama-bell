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
    local deadline=$((SECONDS + 40))
    while ((SECONDS < deadline)); do
        if dump_window "$capture" && grep -Eq "text=\"($pattern)\"" "$capture"; then
            return
        fi
        sleep 1
    done
    printf 'Expected visible text was missing: %s\n' "$pattern" >&2
    return 1
}

screen() {
    adb exec-out screencap -p > "device-artifacts/$1.png"
}

scroll() {
    local direction="$1" x y1 y2
    read -r x y1 y2 < <(adb shell wm size | tail -1 | python3 -c '
import re, sys
width, height = map(int, re.findall(r"\d+", sys.stdin.read())[-2:])
bottom, top = int(height * .74), int(height * .29)
print(width // 2, *((bottom, top) if sys.argv[1] == "down" else (top, bottom)))
' "$direction")
    adb shell input swipe "$x" "$y1" "$x" "$y2" 350
    sleep .3
}

tap() {
    local pattern="$1" direction="${2:-down}" xy
    for attempt in 1 2 3 4 5 6; do
        if dump_window device-artifacts/window.xml && xy=$(python3 - "$pattern" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET

tree = ET.parse("device-artifacts/window.xml")
pattern = re.compile(sys.argv[1], re.DOTALL)
for node in tree.iter("node"):
    if any(pattern.fullmatch(node.get(key, "")) for key in ("text", "content-desc")) and node.get("enabled") == "true":
        lx, ly, rx, ry = map(int, re.findall(r"\d+", node.attrib["bounds"]))
        if lx < rx and ly + 4 < ry:
            print((lx + rx) // 2, (ly + ry) // 2)
            break
else:
    raise SystemExit(1)
PY
); then
            adb shell input tap ${xy}
            return
        fi
        scroll "$direction"
    done
    printf 'Control not visible: %s\n' "$pattern" >&2
    return 1
}

restore_device() {
    adb shell cmd connectivity airplane-mode disable >/dev/null || true
    adb shell cmd location set-location-enabled true >/dev/null || true
    for provider in network fused; do
        adb shell cmd location providers remove-test-provider "$provider" >/dev/null 2>&1 || true
    done
    adb shell appops set com.android.shell android:mock_location default >/dev/null 2>&1 || true
    adb shell settings delete system font_scale >/dev/null || true
    adb shell wm size reset >/dev/null || true
    adb shell wm density reset >/dev/null || true
    adb shell cmd audio set-volume 3 7 >/dev/null || true
}
trap restore_device EXIT

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm clear "$app"
adb shell pm grant "$app" android.permission.POST_NOTIFICATIONS
adb shell cmd audio set-volume 3 7
adb shell am start -W -n "$activity"
if dump_window device-artifacts/startup.xml && grep -q 'text="Pixel Launcher isn.t responding"' device-artifacts/startup.xml; then
    tap 'Close app'
    adb shell am start -W -n "$activity"
fi
wait_for_text 'Start motion mode' device-artifacts/bell-window.xml
python3 - <<'PY'
import re
import xml.etree.ElementTree as ET
tree = ET.parse("device-artifacts/bell-window.xml")
order = {}
for node in tree.iter("node"):
    text = node.get("text")
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    if text in {"Bear reports", "YamaBell", "Settings"}:
        if text not in order or order[text][1] < y1:
            order[text] = (x1 + x2, y1)
assert order["Bear reports"][0] < order["YamaBell"][0] < order["Settings"][0], order
PY
if [[ "${1:-}" == "--location-only" ]]; then
    tap 'Bear reports'
    tap 'Data sources and attribution'
    wait_for_text 'Data sources and attribution' device-artifacts/report-sources.xml
    screen report-sources
    adb shell input keyevent 4
    tap 'Check for data update' up
else
    screen bell-motion
    tap 'Brass trail bell'
    wait_for_text 'Low cowbell' device-artifacts/tone-picker.xml
    screen tone-picker
    tap 'Preview'
    wait_for_text 'Low cowbell' device-artifacts/tone-preview.xml
    tap 'Low cowbell'
    wait_for_text 'Low cowbell' device-artifacts/tone-selected.xml

    tap 'Melody'
    wait_for_text 'Fixed phrase' device-artifacts/melody-window.xml
    tap 'Fixed phrase'
    wait_for_text 'Ring interval' device-artifacts/melody-fixed.xml
    tap 'Step by step'
    tap 'Low'
    screen bell-melody-motion
    tap 'Generated' up
    wait_for_text 'Ring interval' device-artifacts/melody-generated.xml
    screen bell-melody-scheduled
    tap 'Timer' up
    wait_for_text 'Start timer mode' device-artifacts/timer-window.xml
    adb shell cmd audio set-volume 3 0
    adb shell cmd audio adj-mute 3
    adb shell dumpsys audio > device-artifacts/audio-muted.txt
    wait_for_text 'System media volume is muted\. You may be unable to hear the bell\.' device-artifacts/media-muted.xml
    screen bell-muted
    adb shell cmd audio adj-unmute 3
    adb shell cmd audio set-volume 3 7
    tap 'Start timer mode'
    wait_for_text 'Stop bell' device-artifacts/timer-started.xml
    tap 'Bear reports'
    wait_for_text 'Check for data update' device-artifacts/reports-window.xml
    adb shell dumpsys activity services "$app" > device-artifacts/service-after-nav.txt
    grep -q 'isForeground=true' device-artifacts/service-after-nav.txt
    tap 'YamaBell'
    adb shell input keyevent 223
    sleep 5
    adb shell dumpsys power > device-artifacts/power-during-lock.txt
    adb shell dumpsys activity services "$app" > device-artifacts/service-during-lock.txt
    grep -q 'isForeground=true' device-artifacts/service-during-lock.txt
    grep -q 'YamaBell:ActivePlayback' device-artifacts/power-during-lock.txt
    adb shell input keyevent 224
    adb shell input keyevent 82
    adb shell am start -W -n "$activity"
    tap 'Stop bell'
    sleep 2
    adb shell dumpsys activity services "$app" > device-artifacts/service-after-stop.txt
    if grep -q 'isForeground=true' device-artifacts/service-after-stop.txt; then exit 1; fi

    tap 'Bear reports'
    wait_for_text 'Data v0\.1\.0' device-artifacts/reports-window.xml
    wait_for_text 'Pack released 2026-11-30 17:57 JST' device-artifacts/reports-window.xml
    screen reports-overview
    tap '7 days'
    wait_for_text 'No reports in this pack match the search\.' device-artifacts/reports-week.xml
    tap 'All reports'
    wait_for_text '9' device-artifacts/reports-all.xml
    screen reports-count
    tap '.*Human injury.*'
    wait_for_text 'Report details' device-artifacts/report-detail.xml
    screen report-detail
    adb shell input keyevent 4
    tap 'Data sources and attribution'
    wait_for_text 'Data sources and attribution' device-artifacts/report-sources.xml
    screen report-sources
    adb shell input keyevent 4

    tap 'Check for data update' up
    wait_for_text 'Your data is up to date\.|Updated to data v[^"]+\.|Could not update\. You can still use the saved data\.|Could not reach the update server\. Try again when connected\.' \
        device-artifacts/reports-update.xml
    screen reports-update
    adb shell cmd connectivity airplane-mode enable
    tap 'Check for data update'
    wait_for_text 'Could not update\. You can still use the saved data\.|Could not reach the update server\. Try again when connected\.' \
        device-artifacts/reports-offline.xml
    screen reports-offline
    adb shell cmd connectivity airplane-mode disable
fi

adb shell pm revoke "$app" android.permission.ACCESS_COARSE_LOCATION
adb shell am start -W -n "$activity"
tap 'Bear reports'
tap 'Use current location' up
tap '(Don.t allow|Deny)'
wait_for_text 'Location permission is required for nearby reports\. Showing the selected area\.' device-artifacts/location-denied.xml

adb shell pm grant "$app" android.permission.ACCESS_COARSE_LOCATION
adb shell cmd location set-location-enabled false
sleep 1
if dump_window device-artifacts/location-system-dialog.xml && grep -q 'text="No location access"' device-artifacts/location-system-dialog.xml; then
    tap 'Close'
fi
tap 'Use current location' up
wait_for_text 'System location is turned off\. Showing the selected area\.' device-artifacts/location-disabled.xml
screen reports-location-disabled
adb shell cmd location set-location-enabled true

adb shell appops set com.android.shell android:mock_location allow
for provider in network fused; do
    adb shell cmd location providers add-test-provider "$provider"
    adb shell cmd location providers set-test-provider-enabled "$provider" true
done
tap 'Use current location' up
for attempt in 1 2 3 4; do
    for provider in network fused; do
        adb shell cmd location providers set-test-provider-location "$provider" --location 35.643,138.570 --accuracy 100
    done
    sleep .6
done
wait_for_text 'Searched within 5 km' device-artifacts/location-current.xml
wait_for_text '山梨県[^"]*' device-artifacts/location-current.xml
screen reports-location-current
tap '3 km'
wait_for_text 'Searched within 3 km' device-artifacts/location-radius.xml
tap 'Settings'
tap 'Bear reports'
wait_for_text 'Searched within 3 km' device-artifacts/location-after-nav.xml
tap '山梨県.* \(last\)' up
wait_for_text 'Last saved location · [^"]+' device-artifacts/location-last.xml
tap '山梨県[^ ]*' up
wait_for_text 'Choose area' device-artifacts/area-picker.xml
tap 'Niigata Prefecture'
wait_for_text 'Search by administrative area' device-artifacts/location-manual.xml
wait_for_text 'Niigata Prefecture' device-artifacts/location-manual.xml
if grep -q 'text="Radius"' device-artifacts/location-manual.xml; then exit 1; fi

adb shell wm size 640x1120
adb shell wm density 320
adb shell settings put system font_scale 1.5
tap 'Settings'
tap '简体中文'
wait_for_text '熊出没' device-artifacts/small-large-text-zh.xml
screen settings-narrow-zh
tap '山铃'
screen bell-narrow-zh
tap '设置'
tap '日本語'
wait_for_text 'クマ情報' device-artifacts/small-large-text-ja.xml
screen settings-narrow-ja
