#!/usr/bin/env bash
# Works out what the Twitch TV app is built with and where chat and emotes live, so the hooks
# in patches/ can be written. Writes work/recon.md.
source "$(dirname "$0")/common.sh"
[ -d "$WORK/apk" ] || die "run scripts/pull-apk.sh first"
mkdir -p "$WORK"
if ls "$WORK"/apk/split_*.apk >/dev/null 2>&1; then
  apkeditor m -i "$WORK/apk" -o "$WORK/merged.apk" -f >/dev/null
else
  cp "$WORK"/apk/base.apk "$WORK/merged.apk"
fi
rm -rf "$WORK/recon-src"
apktool d -f -r -o "$WORK/recon-src" "$WORK/merged.apk" >/dev/null
S="$WORK/recon-src"; R="$WORK/recon.md"
{
  echo "# Recon for $PKG"; echo; cat "$WORK/apk/version.txt" 2>/dev/null; echo
  echo "## Framework signals"
  [ -f "$S/assets/index.android.bundle" ] && echo "- React Native JS bundle: assets/index.android.bundle ($(du -h "$S/assets/index.android.bundle" | cut -f1))"
  find "$S/lib" -name 'libhermes*.so' 2>/dev/null | head -1 | sed 's/^/- Hermes engine: /'
  find "$S/lib" -name 'libflutter.so' 2>/dev/null | head -1 | sed 's/^/- Flutter engine: /'
  find "$S/lib" -name 'libcobalt*.so' -o -name 'libcef*.so' 2>/dev/null | head -1 | sed 's/^/- Embedded browser engine: /'
  find "$S/assets" -maxdepth 3 \( -name 'index.html' -o -name '*.js' \) 2>/dev/null | head -10 | sed "s#^$S/#- web asset: #"
  echo "- WebView.loadUrl call sites: $(grep -rl 'Landroid/webkit/WebView;->loadUrl' "$S"/smali* 2>/dev/null | wc -l)"
  grep -rhoE 'https://[a-z0-9.-]*twitch\.tv[^"]*' "$S"/smali* "$S/assets" 2>/dev/null | sort | uniq -c | sort -rn | head -15 | sed 's/^/  /'
  echo; echo "## Smali dirs"; ls -d "$S"/smali* | xargs -n1 basename | sed 's/^/- /'
  echo; echo "## Likely chat classes"
  grep -rlE 'emoticon|Emoticon|ChatMessageToken|MessageToken' "$S"/smali* 2>/dev/null | sed "s#^$S/##" | head -60 | sed 's/^/- /'
  echo; echo "## Emote image URL builders"
  grep -rlE 'static-cdn\.jtvnw\.net/emoticons' "$S"/smali* "$S/assets" 2>/dev/null | sed "s#^$S/##" | head -20 | sed 's/^/- /'
  echo; echo "## Image loaders present"
  for lib in com/bumptech/glide com/facebook/drawee coil io/coil; do ls -d "$S"/smali*/$lib >/dev/null 2>&1 && echo "- $lib"; done
  echo; echo "## Chat transport"
  grep -rlE 'irc-ws\.chat\.twitch\.tv|PRIVMSG' "$S"/smali* "$S/assets" 2>/dev/null | sed "s#^$S/##" | head -10 | sed 's/^/- /'
} > "$R"
cat "$R"
