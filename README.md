# twitch-tv-emotes

Adds **BTTV, FFZ and 7TV emotes** to chat in the **official Twitch Android TV app**, so it keeps
Twitch's own look on a Google TV / Android TV while showing third-party emotes, the way
[bttv-android](https://github.com/bttv-android/bttv) does for the phone app.

This repo holds only our own code, patches and build scripts. Twitch's APK is pulled from your own
TV at build time and never committed (`.gitignore` blocks it).

## Status

Recon on Twitch for Android TV **13.0.0.3** showed the app is a thin wrapper around Twitch's TV web
app, which it ships in `assets/laserarray/`. So the TV build doesn't touch Twitch's code: it adds
`web/inject.js` as `tvemotes.js` and one `<script>` tag to that `index.html`, then re-signs the app.
The script reads the channel id from chat's own connection, loads 7TV, BTTV and FFZ emotes, and
swaps emote words in new text for images.

| Part | State |
|---|---|
| Web emote script (`web/inject.js`) | done, tested in a simulated page with sample data |
| `index.html` patcher (`tools/WebPatch.java`), also widens a Content-Security-Policy if present | done, tested on sample pages |
| Build for 13.0.0.3 (`patches/13.0.0.3/config.sh`) | written, first real run pending |
| Native emote engine (`mod/`) and smali patch path | kept for a future version that renders chat natively |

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
