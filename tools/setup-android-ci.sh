#!/usr/bin/env bash
set -euo pipefail

sdk_root="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$RUNNER_TEMP/android-sdk}}"
if [[ ! -f "$sdk_root/platforms/android-36/android.jar" || ! -x "$sdk_root/build-tools/36.0.0/apksigner" ]]; then
    sdkmanager="$sdk_root/cmdline-tools/latest/bin/sdkmanager"
    if [[ ! -x "$sdkmanager" ]]; then
        staging=$(mktemp -d)
        trap 'rm -rf "$staging"' EXIT
        archive="$staging/commandlinetools.zip"
        curl --fail --location --silent --show-error --retry 3 \
            https://dl.google.com/android/repository/commandlinetools-linux-15859902_latest.zip -o "$archive"
        printf '%s  %s\n' '4e4c464f145a7512b57d088ac6c278c03c9eea610886b35a5e0804e74eedf583' "$archive" | sha256sum -c
        unzip -q "$archive" -d "$staging"
        mkdir -p "$sdk_root/cmdline-tools"
        mv "$staging/cmdline-tools" "$sdk_root/cmdline-tools/latest"
    fi
    (
        set +o pipefail
        yes | "$sdkmanager" --sdk_root="$sdk_root" --licenses
    )
    "$sdkmanager" --sdk_root="$sdk_root" 'platforms;android-36' 'build-tools;36.0.0'
fi
printf 'ANDROID_HOME=%s\nANDROID_SDK_ROOT=%s\n' "$sdk_root" "$sdk_root" >> "$GITHUB_ENV"
