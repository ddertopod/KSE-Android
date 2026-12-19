#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ ! -f "$SDK/platforms/android-35/android.jar" ]]; then
  echo 'Install Android SDK Platform 35 and set ANDROID_HOME.' >&2
  exit 1
fi
if ! command -v gradle >/dev/null; then
  echo 'Install Gradle 8.9 (APK build also requires JDK 17).' >&2
  exit 1
fi
gradle --no-daemon :app:assembleDebug
apk=app/build/outputs/apk/debug/app-debug.apk
test -s "$apk"
"$SDK/build-tools/35.0.0/apksigner" verify --verbose "$apk"
echo "$apk"
