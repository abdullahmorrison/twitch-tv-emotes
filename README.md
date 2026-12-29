# twitch-tv-emotes

Adds **BTTV, FFZ and 7TV emotes** to chat in the **official Twitch Android TV app**, so it keeps
Twitch's own look on a Google TV / Android TV while showing third-party emotes, the way
[bttv-android](https://github.com/bttv-android/bttv) does for the phone app.

This repo holds only our own code, patches and build scripts. Twitch's APK is pulled from your own
TV at build time and never committed (`.gitignore` blocks it).

## Status

Recon on Twitch for Android TV **13.0.0.3** showed the app is a thin wrapper: `StarshotActivity` loads
Twitch's TV web app from Twitch's servers into a WebView. The bundled `assets/laserarray/` page is only
the offline error screen. So the build:

1. adds `web/inject.js` to the app as `assets/tvemotes/tvemotes.js`;
2. inserts one call to `tvemotes.api.Web.beforeLoad(webView)` before each `WebView.loadUrl()`
   (`tools/SmaliHook.java`, matched by the call, not by Twitch's class names);
3. `Web.beforeLoad` registers the script as a WebView "document start" script, so it runs before
   Twitch's own scripts on every page load and sees chat connect. Older WebViews get a delayed fallback.

The script reads the channel id from chat's own connection, loads 7TV, BTTV and FFZ emotes, and swaps
emote words in new text for images.

| Part | State |
|---|---|
| Web emote script (`web/inject.js`) | done, tested in a simulated page with sample data |
| WebView hook (`tools/SmaliHook.java`, `mod/.../api/Web.java`) | done, tested on sample smali; compiles |
| No-install test in the official app (`scripts/devtools-probe.sh`) | written; works only if the app allows WebView debugging |
| Build for 13.0.0.3 (`patches/13.0.0.3/config.sh`, `VARIANT=hook`) | built and installed on a TCL Google TV Dec 24 2026; emotes showed in chat after a delay |
| Emote list cache + re-scan of messages already on screen | added after the first install, to cut the start-up delay |
| Lower stream delay (`web/lowlatency.js`): asks for Twitch's low-latency stream (`fast_bread=true`), turns Twitch's prefetch segments into normal segments for the TV's hls.js player, and speeds a live `<video>` up by up to 8% (or jumps ahead) when it drifts behind | first version on the TV Dec 28 2026 (no visible change: player is hls.js, which ignores prefetch segments); prefetch rewrite added after that |
| Most-watched order (`web/watchorder.js`): counts watch time per channel on the TV (30-day half-life) and sorts followed live lists and Home-tab live rows (not search) in Twitch's API responses most-watched first | followed list confirmed working on the TV Dec 28 2026; Home rows added after |
| Keep the picture sharp: trims the stream's quality list to 720p and up, because prefetch segments made the player drop to 284x160 on the TV (Dec 28 2026) | written Dec 29 2026, tested in a simulated page; not yet on the TV |
| Native emote engine (`mod/` minus `api/Web.java`) and smali patch path | kept for a version that renders chat natively |

## Build (on the machine that can reach the TV over adb)

```sh
scripts/setup-tools.sh            # apktool + APKEditor; needs Java 17, Android build-tools, adb
scripts/pull-apk.sh <tv-ip>:5555  # copies the installed Twitch TV app into work/apk
scripts/recon.sh                  # writes work/recon.md: framework + chat classes
scripts/devtools-probe.sh <tv-ip>:5555 --inject   # optional: test in the official app, nothing installed
scripts/build.sh                  # -> dist/twitch-tv-emotes-<version>.apk
                                  #    TVE_DEBUG=1 scripts/build.sh also turns on WebView debugging (adb only),
                                  #    so scripts/devtools-probe.sh <tv> --status can show what the script sees
scripts/install.sh <tv-ip>:5555 --replace-official
```

The patched app is signed with your own key, so Android won't install it over the Play Store copy:
`install.sh` uninstalls the official app first (you sign in to Twitch again once). Keep
`~/.config/twitch-tv-emotes/release.jks` and the `keypass` file next to it (random password, both
readable only by you); future updates must be signed with the same key.

## Checking it on the TV

`adb logcat -s TVEmotes:W` shows whether the hook used the document-start path or the delayed fallback.
With a debug build, `scripts/devtools-probe.sh <tv-ip>:5555 --status` reports the channel id, how many
emotes loaded and how many emote images are on screen.

## Stream delay

`scripts/latency-recon.sh` (reads the decoded app, no TV needed) shows whether video plays in the web
page or in a native player. With a debug build installed, `scripts/devtools-probe.sh <tv> --latency`
shows the page's videos, how far behind live they are and whether the low-latency stream was requested.
If the video turns out to play in a native player, the fix moves to that player's settings instead.

## Updating when Twitch updates

Play Store auto-update will try to replace the mod only if the official app is reinstalled. When
you want a newer Twitch version: pull it, run `recon.sh`, port the hooks into a new
`patches/<version>/` folder (see `docs/porting.md`), build, install.

## Credits

Approach and emote API usage follow bttv-android (MIT). Not affiliated with Twitch, BTTV, FFZ or 7TV.
