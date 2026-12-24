# patches/

One folder per Twitch Android TV version, named exactly like its `versionName`
(for example `patches/13.0.0.3/`). Each folder holds `git diff` output against the apktool-decoded
app, the same way bttv-android stores its patches. They contain only the changed smali lines,
never whole Twitch files.

No version folder exists yet: the first one is written after `scripts/recon.sh` has been run on the
APK pulled from the TV. See `docs/porting.md`.
