#!/usr/bin/env bash
# Builds the patched Twitch TV app from the APK pulled off your TV.
#   web variant (Twitch TV 13.x): add web/inject.js to the bundled web app, then sign with your own key.
#   native variant: decode with apktool, apply patches/<version>/*.patch, add mod/ as a dex, sign.
source "$(dirname "$0")/common.sh"
need git; need java; need zip; need unzip; find_build_tools
[ -d "$WORK/apk" ] || die "run scripts/pull-apk.sh first"

VERSION=$(sed -n 's/.*versionName=\([^ ]*\).*/\1/p' "$WORK/apk/version.txt" | head -1)
[ -n "$VERSION" ] || die "unknown Twitch version (work/apk/version.txt)"
PATCHDIR="$ROOT/patches/$VERSION"
[ -d "$PATCHDIR" ] || die "no patches for Twitch TV $VERSION yet (have: $(ls "$ROOT/patches" | grep -v README | tr '\n' ' ')). Run scripts/recon.sh and see docs/porting.md."

VARIANT=native; WEB_INDEX=""
[ -f "$PATCHDIR/config.sh" ] && source "$PATCHDIR/config.sh"

echo "== merge ($VERSION, $VARIANT build)"
if ls "$WORK"/apk/split_*.apk >/dev/null 2>&1; then apkeditor m -i "$WORK/apk" -o "$WORK/merged.apk" -f >/dev/null
else cp "$WORK/apk/base.apk" "$WORK/merged.apk"; fi

sign() { # $1 = unsigned apk
  if [ ! -f "$KEYSTORE" ]; then
    mkdir -p "$(dirname "$KEYSTORE")"
    keytool -genkeypair -keystore "$KEYSTORE" -alias tve -keyalg RSA -keysize 4096 -validity 36500 \
      -storepass "${TVE_KEYPASS:-tvemotes}" -keypass "${TVE_KEYPASS:-tvemotes}" -dname "CN=twitch-tv-emotes" >/dev/null
    echo "   new signing key at $KEYSTORE (keep it: updates must use the same key)"
  fi
  mkdir -p "$DIST"
  OUT="$DIST/twitch-tv-emotes-$VERSION.apk"
  "$BT/zipalign" -f -p 4 "$1" "$WORK/aligned.apk"
  "$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:${TVE_KEYPASS:-tvemotes}" --out "$OUT" "$WORK/aligned.apk"
  "$BT/apksigner" verify "$OUT" >/dev/null
  echo "built $OUT"
}

if [ "$VARIANT" = web ]; then
  # The TV app is a wrapper around Twitch's TV web app shipped in assets/. We only add one script
  # file and one <script> tag to its index.html; no Twitch code is decompiled or changed.
  [ -n "$WEB_INDEX" ] || die "config.sh must set WEB_INDEX"
  rm -rf "$WORK/web" && mkdir -p "$WORK/web"
  cp "$WORK/merged.apk" "$WORK/unsigned.apk"
  ( cd "$WORK/web" && unzip -q "$WORK/unsigned.apk" "$WEB_INDEX" ) || die "$WEB_INDEX not in the APK (Twitch moved it; rerun recon.sh)"
  cp "$ROOT/web/inject.js" "$WORK/web/$(dirname "$WEB_INDEX")/tvemotes.js"
  echo "== patch $WEB_INDEX"
  java "$ROOT/tools/WebPatch.java" "$WORK/web/$WEB_INDEX" tvemotes.js
  ( cd "$WORK/web" && zip -q "$WORK/unsigned.apk" "$WEB_INDEX" "$(dirname "$WEB_INDEX")/tvemotes.js" )
  zip -q -d "$WORK/unsigned.apk" 'META-INF/*.SF' 'META-INF/*.RSA' 'META-INF/*.EC' 'META-INF/*.DSA' 'META-INF/MANIFEST.MF' >/dev/null 2>&1 || true
  echo "== sign"
  sign "$WORK/unsigned.apk"
  exit 0
fi

echo "== decode"
rm -rf "$WORK/src"
apktool d -f -o "$WORK/src" "$WORK/merged.apk" >/dev/null
( cd "$WORK/src" && git init -q && git add -A && git -c user.email=b@local -c user.name=base commit -qm base && git tag base )

echo "== apply patches"
for p in "$PATCHDIR"/*.patch; do
  [ -e "$p" ] || continue
  echo "   $(basename "$p")"
  ( cd "$WORK/src" && git apply --whitespace=nowarn "$p" ) || die "patch failed: $p (Twitch changed this code; re-port it)"
done

echo "== compile mod"
rm -rf "$WORK/mod-classes" "$WORK/mod-dex" && mkdir -p "$WORK/mod-classes" "$WORK/mod-dex"
javac --release 8 -Xlint:-options -cp "$ANDROID_JAR" -d "$WORK/mod-classes" $(find "$ROOT/mod/src/main/java" -name '*.java')
"$BT/d8" --release --min-api 21 --lib "$ANDROID_JAR" --output "$WORK/mod-dex" $(find "$WORK/mod-classes" -name '*.class')

echo "== rebuild"
apktool b -o "$WORK/unsigned.apk" "$WORK/src" >/dev/null
n=1; while unzip -l "$WORK/unsigned.apk" "classes$([ $n -eq 1 ] && echo '' || echo $n).dex" >/dev/null 2>&1; do n=$((n+1)); done
cp "$WORK/mod-dex/classes.dex" "$WORK/classes$n.dex"
( cd "$WORK" && zip -q -j unsigned.apk "classes$n.dex" )
echo "   mod added as classes$n.dex"

echo "== sign"
sign "$WORK/unsigned.apk"
