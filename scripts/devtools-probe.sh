#!/usr/bin/env bash
# Tests the emote script inside the official Twitch TV app, with nothing installed on the TV.
# Works only if the app lets its WebView be debugged. Have the Twitch app open on the TV first.
#   scripts/devtools-probe.sh <tv-ip>:5555            # list the app's web pages
#   scripts/devtools-probe.sh <tv-ip>:5555 --inject   # run web/inject.js in it for 40s and report
#   scripts/devtools-probe.sh <tv-ip>:5555 --status   # report on an installed debug build (TVE_DEBUG=1)
#   scripts/devtools-probe.sh <tv-ip>:5555 --latency  # how a debug build plays video and how far behind live it is
#   scripts/devtools-probe.sh <tv-ip>:5555 --watch    # watch-time ranking and which API calls got sorted
# The script lasts only until the Twitch app is closed. Nothing on the TV is changed.
source "$(dirname "$0")/common.sh"
set +o pipefail
need adb; need curl
ADB=(adb -s "$1"); MODE="${2:-}"
pid=$("${ADB[@]}" shell pidof "$PKG" | tr -d '\r')
[ -n "$pid" ] || die "the Twitch app isn't running on the TV; open it and try again"
sock=$("${ADB[@]}" shell cat /proc/net/unix | tr -d '\r' | grep -oE "webview_devtools_remote_$pid\b" | head -1)
if [ -z "$sock" ]; then
  echo "RESULT: the Twitch app does not allow WebView debugging (no devtools socket for pid $pid)."
  echo "Other debuggable sockets on the TV:"; "${ADB[@]}" shell cat /proc/net/unix | tr -d '\r' | grep -oE '@[a-z_]*devtools_remote[_0-9]*' | sort -u
  exit 0
fi
"${ADB[@]}" forward tcp:9333 "localabstract:$sock" >/dev/null
trap '"${ADB[@]}" forward --remove tcp:9333 >/dev/null 2>&1 || true' EXIT
echo "RESULT: debugging is allowed. Pages:"
curl -s http://127.0.0.1:9333/json/list | grep -E '"(type|url|title|webSocketDebuggerUrl)"' | sed 's/^ */  /'
[ -n "$MODE" ] || exit 0
ws=$(curl -s http://127.0.0.1:9333/json/list | tr -d '\n' | sed 's/},/}\n/g' | grep '"type": *"page"' | grep 'twitch\.tv' \
  | grep -oE '"webSocketDebuggerUrl": *"[^"]+"' | head -1 | sed 's/.*"\(ws[^"]*\)"/\1/')
[ -n "$ws" ] || die "no page to attach to"
case "$MODE" in
  --inject) java "$ROOT/tools/Cdp.java" "$ws" inject "$ROOT/web/inject.js" 40 ;;
  --status) java "$ROOT/tools/Cdp.java" "$ws" status ;;
  --latency) java "$ROOT/tools/Cdp.java" "$ws" latency ;;
  --watch) java "$ROOT/tools/Cdp.java" "$ws" watch ;;
  *) die "unknown option $MODE" ;;
esac
