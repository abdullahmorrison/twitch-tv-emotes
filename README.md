# twitch-tv-emotes

Adds **BTTV, FFZ and 7TV emotes** to chat in the **official Twitch Android TV app**, so it keeps
Twitch's own look on a Google TV / Android TV while showing third-party emotes, the way
[bttv-android](https://github.com/bttv-android/bttv) does for the phone app.

This repo holds only our own code, patches and build scripts. Twitch's APK is pulled from your own
TV at build time and never committed (`.gitignore` blocks it).

## Status

| Part | State |
|---|---|
| Emote engine (`mod/`): loads BTTV, FFZ, 7TV global + channel emotes, priority 7TV > BTTV > FFZ, splits chat text, maps ids to CDN URLs | done, offline tests pass (`scripts/test-mod.sh`) |
| Build pipeline: pull APK from TV, merge splits, decode, apply patches, add mod dex, sign | done, not yet run against the TV APK |
| Recon script that finds the TV app's chat code | done, not yet run |
| Version-specific hooks in `patches/<version>/` | **waiting on the APK from the TV** |
| Web fallback (`web/inject.js`) if the TV app's chat is a WebView | written, unused until recon says so |

## Build (on the machine that can reach the TV over adb)

```sh
scripts/setup-tools.sh            # apktool + APKEditor; needs Java 17, Android build-tools, adb
scripts/pull-apk.sh <tv-ip>:5555  # copies the installed Twitch TV app into work/apk
scripts/recon.sh                  # writes work/recon.md: framework + chat classes
scripts/build.sh                  # -> dist/twitch-tv-emotes-<version>.apk
scripts/install.sh <tv-ip>:5555 --replace-official
```

The patched app is signed with your own key, so Android won't install it over the Play Store copy:
`install.sh` uninstalls the official app first (you sign in to Twitch again once). Keep
`~/.config/twitch-tv-emotes/release.jks`; future updates must be signed with the same key.

## Updating when Twitch updates

Play Store auto-update will try to replace the mod only if the official app is reinstalled. When
you want a newer Twitch version: pull it, run `recon.sh`, port the hooks into a new
`patches/<version>/` folder (see `docs/porting.md`), build, install.

## Credits

Approach and emote API usage follow bttv-android (MIT). Not affiliated with Twitch, BTTV, FFZ or 7TV.
