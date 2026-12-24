#!/usr/bin/env bash
# Works out what the Twitch TV app is built with and where chat and emotes live, so the hooks
# in patches/ can be written. Writes work/recon.md. Searches that find nothing are fine.
source "$(dirname "$0")/common.sh"
set +e +o pipefail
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
g() { grep "$@" 2>/dev/null || true; }
ctx() { # file:line -> a few lines around it, minus noise
  local f="${1%%:*}" l="${1#*:}"; l="${l%%:*}"
  echo "  -- ${f#$S/}:$l"; sed -n "$((l>12?l-12:1)),$((l+2))p" "$f" | g -vE '^\s*(\.line|$)' | sed 's/^/     /'
}
{
  echo "# Recon for $PKG"; echo; cat "$WORK/apk/version.txt" 2>/dev/null; echo
  echo "## Framework signals"
  [ -f "$S/assets/index.android.bundle" ] && echo "- React Native JS bundle present"
  find "$S/lib" \( -name 'libhermes*.so' -o -name 'libflutter.so' \) 2>/dev/null | head -3 | sed 's/^/- engine: /'
  echo "- WebView.loadUrl call sites: $(g -rl 'Landroid/webkit/WebView;->loadUrl' "$S"/smali* | wc -l)"
  echo; echo "## Web app"
  echo "### Asset folders with an index.html"
  find "$S/assets" -name 'index.html' 2>/dev/null | sed "s#^$S/#- #"
  echo "### loadUrl call sites (with the code just before each)"
  for hit in $(g -rn 'Landroid/webkit/WebView;->loadUrl' "$S"/smali* | cut -d: -f1,2); do ctx "$hit"; done
  echo "### Launch URL constants"
  g -rhoE '"(https?://[^"]*(localhost\.tv\.twitch\.tv|starshot|tv\.twitch\.tv)[^"]*)"' "$S"/smali* | sort | uniq -c | sort -rn | head -20 | sed 's/^/  /'
  g -rhoE '(REACT_APP_STARSHOT_URL|STARSHOT_LAUNCH_URL)[^,;]{0,160}' "$S"/smali* "$S/assets" "$S/res" | sort -u | head -10 | sed 's/^/  /'
  echo "### How localhost.tv.twitch.tv is served (asset loader / request interception)"
  g -rlE 'WebViewAssetLoader|shouldInterceptRequest' "$S"/smali* | sed "s#^$S/#- #" | head -15
  for hit in $(g -rn 'Landroidx/webkit/WebViewAssetLoader\$Builder;->(setDomain|addPathHandler)' "$S"/smali* | cut -d: -f1,2 | head -6); do ctx "$hit"; done
  g -rhoE '"(laserarray[^"]*|/assets/[^"]*)"' "$S"/smali* | sort -u | head -10 | sed 's/^/  /'
  echo "### WebView setup"
  g -rhoE 'Landroid/webkit/WebSettings;->set[A-Za-z]+' "$S"/smali* | sort | uniq -c | sed 's/^/  /'
  g -rhoE 'Landroid/webkit/WebView;->(addJavascriptInterface|evaluateJavascript|setWebViewClient|setWebContentsDebuggingEnabled)' "$S"/smali* | sort | uniq -c | sed 's/^/  /'
  echo "### Content-Security-Policy"
  for f in $(find "$S/assets" -name 'index.html' 2>/dev/null); do
    echo "- ${f#$S/}:"; g -oiE '<meta[^>]*content-security-policy[^>]*>' "$f" | sed 's/^/    /'
  done
  g -rlE 'Content-Security-Policy' "$S"/smali* | sed "s#^$S/#- set in native code: #" | head -5
  echo "### Scripts loaded by each index.html"
  for f in $(find "$S/assets" -name 'index.html' 2>/dev/null); do
    echo "- ${f#$S/}:"; g -oE '<script[^>]*>' "$f" | head -10 | sed 's/^/    /'
  done
  echo "### Asset folder sizes"
  for d in $(find "$S/assets" -name 'index.html' -exec dirname {} \; 2>/dev/null); do
    echo "- ${d#$S/}: $(du -sh "$d" | cut -f1), $(find "$d" -type f | wc -l) files"
  done
  echo; echo "## Chat in the web bundle"
  for d in $(find "$S/assets" -name 'index.html' -exec dirname {} \; 2>/dev/null); do
    echo "- irc websocket refs: $(g -rlE 'irc-ws\.chat\.twitch\.tv' "$d" | wc -l) file(s)"
    echo "- emote CDN refs: $(g -rlE 'static-cdn\.jtvnw\.net/emoticons' "$d" | wc -l) file(s)"
    echo "- uses fetch for gql: $(g -rlE 'gql\.twitch\.tv' "$d" | wc -l) file(s)"
    echo "- existing BTTV/7TV/FFZ refs: $(g -rliE 'betterttv|7tv\.(io|app)|frankerfacez' "$d" | wc -l) file(s)"
  done
  echo; echo "## Native chat classes (only matters if chat is not in the web app)"
  g -rlE 'ChatMessageToken|EmoticonToken' "$S"/smali* | sed "s#^$S/#- #" | head -20
} > "$R"
cat "$R"
