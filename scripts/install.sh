#!/usr/bin/env bash
# Installs the built APK on the TV. Android refuses to install over the Play Store copy because the
# signature differs, so the official app has to be uninstalled first (you'll need to sign in again).
#   usage: scripts/install.sh [adb-serial] [--replace-official]
source "$(dirname "$0")/common.sh"
need adb
ADB=(adb); REPLACE=0
for a in "$@"; do case "$a" in --replace-official) REPLACE=1 ;; *) ADB=(adb -s "$a") ;; esac; done
APK=$(ls -t "$DIST"/twitch-tv-emotes-*.apk 2>/dev/null | head -1)
[ -n "$APK" ] || die "nothing built yet; run scripts/build.sh"
if "${ADB[@]}" shell pm path "$PKG" | grep -q base.apk; then
  installer=$("${ADB[@]}" shell dumpsys package "$PKG" | tr -d '\r' | sed -n 's/.*installerPackageName=\([^ ]*\).*/\1/p' | head -1)
  if [ "$installer" = "com.android.vending" ]; then
    [ $REPLACE -eq 1 ] || die "the official Play Store Twitch app is installed. Re-run with --replace-official to uninstall it first."
    "${ADB[@]}" uninstall "$PKG"
  fi
fi
"${ADB[@]}" install -r "$APK"
echo "installed $(basename "$APK")"
