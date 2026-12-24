#!/usr/bin/env bash
# Checks that the release APK is signed and stays offline, as docs/PRIVACY.md promises.
set -euo pipefail

apk=app/build/outputs/apk/release/app-release.apk
tools="$ANDROID_HOME/build-tools/37.0.0"

"$tools/apksigner" verify --print-certs "$apk"
permissions=$("$tools/aapt2" dump permissions "$apk")
echo "$permissions"
if grep -q "android.permission.INTERNET" <<<"$permissions"; then
  echo "::error::The release APK requests internet access. Remove it or update docs/PRIVACY.md and the Play data safety form."
  exit 1
fi
