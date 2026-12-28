#!/usr/bin/env bash
# Builds the patched Twitch TV app from the APK pulled off your TV.
#   hook variant (Twitch TV 13.x): hook WebView.loadUrl so web/inject.js runs in Twitch's TV web app.
#   web variant: add web/inject.js to a web app bundled in assets/.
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
  # The key's password is random and kept next to the key, both readable only by you.
  local dir; dir="$(dirname "$KEYSTORE")"; local passfile="$dir/keypass"
  mkdir -p "$dir" && chmod 700 "$dir"
  if [ -n "${TVE_KEYPASS:-}" ]; then pass="$TVE_KEYPASS"
  elif [ -f "$passfile" ]; then pass="$(cat "$passfile")"
  else
    pass="$(head -c 32 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 32)"
    if [ -f "$KEYSTORE" ]; then # key made by an older build with the shared default password
      keytool -storepasswd -keystore "$KEYSTORE" -storepass tvemotes -new "$pass" >/dev/null
      echo "   moved your existing key off the default password"
    fi
    (umask 077; printf '%s' "$pass" > "$passfile")
  fi
  if [ ! -f "$KEYSTORE" ]; then
    keytool -genkeypair -keystore "$KEYSTORE" -alias tve -keyalg RSA -keysize 4096 -validity 36500 \
      -storepass "$pass" -keypass "$pass" -dname "CN=twitch-tv-emotes" >/dev/null
    echo "   new signing key at $KEYSTORE (keep it and $passfile: updates must use the same key)"
  fi
  chmod 600 "$KEYSTORE" "$passfile" 2>/dev/null || true
  mkdir -p "$DIST"
  OUT="$DIST/twitch-tv-emotes-$VERSION.apk"
  "$BT/zipalign" -f -p 4 "$1" "$WORK/aligned.apk"
  "$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$pass" --key-pass "pass:$pass" --out "$OUT" "$WORK/aligned.apk"
  "$BT/apksigner" verify "$OUT" >/dev/null
  echo "built $OUT"
}

build_mod_dex() {
  echo "== compile mod"
  rm -rf "$WORK/mod-classes" "$WORK/mod-dex" && mkdir -p "$WORK/mod-classes" "$WORK/mod-dex"
  javac --release 8 -Xlint:-options -cp "$ANDROID_JAR" -d "$WORK/mod-classes" $(find "$ROOT/mod/src/main/java" -name '*.java')
  "$BT/d8" --release --min-api 21 --lib "$ANDROID_JAR" --output "$WORK/mod-dex" $(find "$WORK/mod-classes" -name '*.class')
}

add_mod_dex() { # $1 = apk; adds mod as the next classesN.dex
  local n=2
  while unzip -l "$1" "classes$n.dex" >/dev/null 2>&1; do n=$((n+1)); done
  cp "$WORK/mod-dex/classes.dex" "$WORK/classes$n.dex"
  ( cd "$WORK" && zip -q -j "$1" "classes$n.dex" )
  echo "   mod added as classes$n.dex"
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

if [ "$VARIANT" = hook ]; then
  # The TV app loads Twitch's TV web app from Twitch's servers into a WebView. We add the emote script
  # as an asset, put one call to tvemotes.api.Web.beforeLoad() before each WebView.loadUrl(), and add
  # our small helper as an extra dex. Resources are left as they are (apktool -r).
  echo "== decode (code only)"
  rm -rf "$WORK/src"
  apktool d -f -r -o "$WORK/src" "$WORK/merged.apk" >/dev/null
  echo "== hook loadUrl calls"
  java "$ROOT/tools/SmaliHook.java" "$WORK/src"
  mkdir -p "$WORK/src/assets/tvemotes"
  cat "$ROOT/web/inject.js" "$ROOT/web/lowlatency.js" "$ROOT/web/watchorder.js" > "$WORK/src/assets/tvemotes/tvemotes.js"
  echo "   script: emotes + lower stream delay + most-watched order"
  rm -f "$WORK/src/assets/tvemotes/debug"
  if [ "${TVE_DEBUG:-0}" = 1 ]; then
    echo on > "$WORK/src/assets/tvemotes/debug"
    echo "   debug build: WebView debugging will be on (reachable over adb only)"
  fi
  build_mod_dex
  echo "== rebuild"
  apktool b -o "$WORK/unsigned.apk" "$WORK/src" >/dev/null
  add_mod_dex "$WORK/unsigned.apk"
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

build_mod_dex
echo "== rebuild"
apktool b -o "$WORK/unsigned.apk" "$WORK/src" >/dev/null
add_mod_dex "$WORK/unsigned.apk"

echo "== sign"
sign "$WORK/unsigned.apk"
