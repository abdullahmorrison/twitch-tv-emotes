# patches/

One folder per Twitch Android TV version, named exactly like its `versionName`.

- `config.sh` says how that version is built. `VARIANT=web` means the TV app is a wrapper around
  Twitch's TV web app: the build adds `web/inject.js` next to `WEB_INDEX` and one `<script>` tag to it,
  using `tools/WebPatch.java`. No Twitch code is decompiled or stored.
- `VARIANT=native` (the default) is the bttv-android style: `*.patch` files are `git diff` output against
  the apktool-decoded app, and `mod/` is compiled into an extra dex. Kept for a future version that
  renders chat natively.

| Version | Variant | Notes |
|---|---|---|
| 13.0.0.3 | web | Twitch TV web app in `assets/laserarray/` |
