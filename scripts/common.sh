# Shared settings. Sourced by the other scripts.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="$ROOT/work"            # never committed: Twitch's APK and decoded code live here only
DIST="$ROOT/dist"            # never committed: built APKs
TOOLS="$ROOT/.cache/tools"
PKG="${TWITCH_PKG:-tv.twitch.android.app}"
KEYSTORE="${TVE_KEYSTORE:-$HOME/.config/twitch-tv-emotes/release.jks}"

APKTOOL_VER=2.11.1
APKEDITOR_VER=1.4.3

die() { echo "error: $*" >&2; exit 1; }
need() { command -v "$1" >/dev/null 2>&1 || die "'$1' not found. Run scripts/setup-tools.sh first (see README)."; }

apktool() { java -jar "$TOOLS/apktool.jar" "$@"; }
apkeditor() { java -jar "$TOOLS/APKEditor.jar" "$@"; }

# Android SDK build-tools (d8, zipalign, apksigner) and platform android.jar
find_build_tools() {
  local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
  BT="$(ls -d "$sdk"/build-tools/* 2>/dev/null | sort -V | tail -1 || true)"
  ANDROID_JAR="$(ls "$sdk"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 || true)"
  [ -n "$BT" ] && [ -x "$BT/d8" ] || die "Android build-tools not found under $sdk (need d8, zipalign, apksigner)."
  [ -n "$ANDROID_JAR" ] || die "No android.jar under $sdk/platforms."
}
