# patches/

One folder per Twitch Android TV version, named exactly like its `versionName`.

- `config.sh` says how that version is built. `VARIANT=hook` (Twitch TV 13.x) hooks every
  `WebView.loadUrl()` so `web/inject.js` runs in Twitch's TV web app, which loads from Twitch's servers.
- `VARIANT=web` is for a web app bundled in assets: the build adds `web/inject.js` next to `WEB_INDEX` and one `<script>` tag to it,
  using `tools/WebPatch.java`. No Twitch code is decompiled or stored.
- `VARIANT=native` (the default) is the bttv-android style: `*.patch` files are `git diff` output against
  the apktool-decoded app, and `mod/` is compiled into an extra dex. Kept for a future version that
  renders chat natively.

| Version | Variant | Notes |
|---|---|---|
| 13.0.0.3 | hook | Twitch TV web app loaded from Twitch's servers by `StarshotActivity` |
