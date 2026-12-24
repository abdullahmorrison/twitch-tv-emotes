#!/usr/bin/env bash
# Downloads apktool and APKEditor (pinned versions) into .cache/tools and checks for the rest.
# Run this on the machine that builds (the home server that can reach the TV over adb).
source "$(dirname "$0")/common.sh"
mkdir -p "$TOOLS"
need java; need curl; need git; need zip; need unzip
[ -f "$TOOLS/apktool.jar" ] || curl -fL -o "$TOOLS/apktool.jar" \
  "https://github.com/iBotPeaches/Apktool/releases/download/v$APKTOOL_VER/apktool_$APKTOOL_VER.jar"
[ -f "$TOOLS/APKEditor.jar" ] || curl -fL -o "$TOOLS/APKEditor.jar" \
  "https://github.com/REAndroid/APKEditor/releases/download/V$APKEDITOR_VER/APKEditor-$APKEDITOR_VER.jar"
command -v adb >/dev/null || echo "note: adb not found; needed for pull-apk.sh and install.sh (package: android-tools / platform-tools)"
find_build_tools && echo "build-tools: $BT" && echo "android.jar: $ANDROID_JAR"
java -version 2>&1 | head -1
echo "tools ready in $TOOLS"
