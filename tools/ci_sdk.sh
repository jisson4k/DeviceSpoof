#!/usr/bin/env bash
# Installs the SDK pieces Mirage 6.0.0 needs into the runner's preinstalled Android SDK.
# The image ships the SDK but does not put sdkmanager on PATH, so find it first.
# API 37 is published as platforms;android-37.0 (minor-versioned platform names),
# so plain "platforms;android-37" no longer exists.
# android-actions/setup-android@v3 is not used: it asks for the removed 'tools' package
# and fails with "Failed to find package 'tools'".
# Keep the platform in sync with app/build.gradle.kts:
#   compileSdk { version = release(37) { minorApiLevel = 2 } }
set -euo pipefail

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
echo "ANDROID_HOME=$SDK" >> "${GITHUB_ENV:-/dev/null}"

SDKM=$(ls -d "$SDK"/cmdline-tools/*/bin/sdkmanager 2>/dev/null | sort -V | tail -1)
if [ -z "$SDKM" ]; then
  echo "sdkmanager not found under $SDK" >&2
  exit 1
fi
echo "sdkmanager: $SDKM"

if ! "$SDKM" --list_installed | grep -q "platforms;android-37.2"; then
  # `yes` gets SIGPIPE when the licence prompt ends; ignore that one status.
  yes | "$SDKM" --licenses > /dev/null 2>&1 || true
  "$SDKM" --install "platforms;android-37.2" "build-tools;37.0.0"
fi

"$SDKM" --list_installed | grep -E "platforms;android-37|build-tools;37.0.0"
