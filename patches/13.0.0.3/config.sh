# Twitch for Android TV 13.0.0.3 (versionCode 1100000019), pulled Dec 24 2026.
# Recon: StarshotActivity loads Twitch's TV web app from Twitch's servers into a WebView; the
# bundled assets/laserarray/index.html is only its offline error page (no chat code in it).
# So the build hooks every WebView.loadUrl() call and registers web/inject.js as a document-start script.
VARIANT=hook
