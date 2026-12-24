#!/usr/bin/env bash
# Copies the installed official Twitch app off the TV (base + split APKs). Nothing leaves your network.
#   usage: scripts/pull-apk.sh [adb-serial]      e.g. scripts/pull-apk.sh 192.168.1.50:5555
source "$(dirname "$0")/common.sh"
need adb
ADB=(adb); [ $# -ge 1 ] && ADB=(adb -s "$1")
rm -rf "$WORK/apk" && mkdir -p "$WORK/apk"
paths=$("${ADB[@]}" shell pm path "$PKG" | tr -d '\r' | sed 's/^package://')
[ -n "$paths" ] || die "$PKG is not installed on this device"
for p in $paths; do "${ADB[@]}" pull "$p" "$WORK/apk/$(basename "$p")" >/dev/null; done
"${ADB[@]}" shell dumpsys package "$PKG" | tr -d '\r' | grep -E 'versionName|versionCode|targetSdk' | sed 's/^ *//' | sort -u > "$WORK/apk/version.txt"
"${ADB[@]}" shell getprop ro.product.model | tr -d '\r' > "$WORK/apk/device.txt"
ls -la "$WORK/apk"; cat "$WORK/apk/version.txt"
