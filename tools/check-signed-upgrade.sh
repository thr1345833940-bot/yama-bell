#!/usr/bin/env bash
set -euo pipefail

app=org.yamabell.app
activity="$app/.MainActivity"
mkdir -p device-artifacts

capture_text() {
    local label="$1" file="$2"
    for attempt in 1 2 3 4 5 6; do
        if adb shell uiautomator dump /sdcard/yamabell-upgrade.xml >/dev/null 2>&1 &&
           adb exec-out cat /sdcard/yamabell-upgrade.xml > "$file"; then
            if grep -Fq "text=\"$label\"" "$file"; then return 0; fi
            if grep -q 'Pixel Launcher isn.t responding' "$file"; then
                adb shell am force-stop com.google.android.apps.nexuslauncher
                adb shell am start -W -n "$activity"
            fi
        fi
        sleep 1
    done
    cat "$file" >&2
    return 1
}

adb install v0.1.0/YamaBell-0.1.0.apk
adb shell am start -W -n "$activity"
adb shell dumpsys package "$app" | grep 'versionName=0.1.0'
capture_text Timer device-artifacts/previous.xml
read -r x y < <(python3 - <<'PY'
import re
import xml.etree.ElementTree as ET

for node in ET.parse('device-artifacts/previous.xml').iter('node'):
    if node.attrib.get('text') == 'Timer':
        bounds = list(map(int, re.findall(r'\d+', node.attrib['bounds'])))
        print((bounds[0] + bounds[2]) // 2, (bounds[1] + bounds[3]) // 2)
        break
else:
    raise SystemExit('Timer could not be selected')
PY
)
adb shell input tap "$x" "$y"
sleep 2
adb install -r v0.1.1/YamaBell-0.1.1.apk
adb shell am start -W -n "$activity"
adb shell dumpsys package "$app" | grep -E 'versionName=0[.]1[.]1
adb shell dumpsys package "$app" | grep -F 'versionCode=6 '
capture_text 'Start timer mode' device-artifacts/stable.xml
adb exec-out screencap -p > device-artifacts/stable-after-upgrade.png
echo 'Signed upgrade retained the 0.1.0 timer mode'

adb shell dumpsys package "$app" | grep -F 'versionCode=5 '
capture_text 'Start timer mode' device-artifacts/stable.xml
adb exec-out screencap -p > device-artifacts/stable-after-upgrade.png
echo 'Signed upgrade retained the beta03 timer mode'
