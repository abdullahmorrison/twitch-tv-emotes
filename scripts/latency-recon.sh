#!/usr/bin/env bash
# Looks in the already-decoded Twitch TV app for how it plays video: in the web page, or in a native
# player (Amazon IVS / ExoPlayer / Media3) that the page drives through a JavaScript bridge.
# Reads files on this machine only. Writes work/latency-recon.md.
source "$(dirname "$0")/common.sh"
set +e +o pipefail
S="$WORK/src"; [ -d "$S/smali" ] || S="$WORK/recon-src"
[ -d "$S/smali" ] || die "no decoded app; run scripts/build.sh or scripts/recon.sh first"
R="$WORK/latency-recon.md"
g() { grep "$@" 2>/dev/null || true; }
{
  echo "# Video playback in the TV app ($(basename "$S"))"; echo
  echo "## Native player libraries (package dirs present)"
  for p in com/amazonaws/ivs/player com/google/android/exoplayer2 androidx/media3/exoplayer androidx/media3/common \
           tv/twitch/android/player tv/twitch/android/shared/player com/twitch/android/player android/media/MediaPlayer; do
    ls -d "$S"/smali*/$p >/dev/null 2>&1 && echo "- $p ($(find "$S"/smali*/$p -name '*.smali' | wc -l) classes)"
  done
  echo "- obfuscated IVS/Exo signals:"
  g -rlE 'Lcom/amazonaws/ivs/player/|Landroidx/media3/exoplayer/|Lcom/google/android/exoplayer2/' "$S"/smali* | wc -l | sed 's/^/    files referencing them: /'
  echo; echo "## Low-latency knobs in native code"
  for k in setLiveLowLatencyEnabled setLowLatencyEnabled LiveConfiguration setTargetOffsetMs setLiveTargetOffsetMs \
           setRebufferToLive setLiveMaxPlaybackSpeed setMinBufferMs setBufferForPlaybackMs fast_bread lowLatency low_latency; do
    n=$(g -rl "$k" "$S"/smali* | wc -l); [ "$n" -gt 0 ] && echo "- $k: $n file(s)" && g -rl "$k" "$S"/smali* | head -3 | sed "s#^$S/#    #"
  done
  echo; echo "## JavaScript bridges (addJavascriptInterface) and their names"
  for hit in $(g -rn 'Landroid/webkit/WebView;->addJavascriptInterface' "$S"/smali* | cut -d: -f1,2); do
    f="${hit%%:*}"; l="${hit#*:}"
    echo "- ${f#$S/}:$l"; sed -n "$((l>15?l-15:1)),${l}p" "$f" | g -E 'const-string|new-instance' | sed 's/^ */    /'
  done
  echo; echo "## Methods the page can call on those bridges (@JavascriptInterface)"
  for f in $(g -rl 'Landroid/webkit/JavascriptInterface;' "$S"/smali* | head -20); do
    echo "- ${f#$S/}"
    awk '/^\.method/{m=$0} /Landroid\/webkit\/JavascriptInterface;/{print "    " m}' "$f" | sort -u | head -40
  done
  echo; echo "## Video surfaces in the Starshot activity"
  g -rlE 'Landroid/view/SurfaceView;|Landroid/view/TextureView;|PlayerView' "$S"/smali*/tv/twitch 2>/dev/null | sed "s#^$S/#- #" | head -10
  g -rl 'StarshotActivity' "$S"/smali* | head -5 | sed "s#^$S/#- uses StarshotActivity: #"
} > "$R"
cat "$R"
