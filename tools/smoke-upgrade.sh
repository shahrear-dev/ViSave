#!/usr/bin/env bash
# Disposable CI emulator only. This proves the source upgrade path with one test
# signing identity. It cannot establish compatibility with a distributed APK.
set -euo pipefail
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
pkg=dev.shahrear.visave.preview7
component="$pkg/dev.shahrear.visave.DashboardActivity"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
start() {
    adb shell am start -W -n "$component" | grep 'Status: ok'
    sleep 3
    adb shell pidof "$pkg"
}
adb install -t upgrade-baseline/app/build/outputs/apk/debug/app-debug.apk
start
adb exec-out run-as "$pkg" cat shared_prefs/appearance.xml > "$tmp/before"
grep -q 'transfers.v1' "$tmp/before"
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
start
adb exec-out run-as "$pkg" cat shared_prefs/appearance.xml > "$tmp/after"
cmp "$tmp/before" "$tmp/after"
echo "Emulator test-key upgrade retained the original local preferences."
