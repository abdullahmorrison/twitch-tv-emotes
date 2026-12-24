# Porting the hooks to a Twitch TV version

`scripts/recon.sh` tells you which of the three cases below applies. The emote engine in `mod/`
is the same for all of them; only the few lines that call it change.

## How bttv-android does it (phone app, for reference)

bttv-android (MIT, github.com/bttv-android/bttv) patches the phone app's smali in four places:

| What | Phone app class it patches | Our equivalent call |
|---|---|---|
| Learn which channel is open | `StreamMetadataModelProvider$dataObserver$1`, `ChommentsFetcherImpl` | `Hooks.onChannelChanged(id)` |
| Turn emote words into emote tokens | `ChatMessageFactory` / `SubNoticeChatMessageFactory` -> `Tokenizer.retokenizeLiveChatMessage` (replaces `ChatTextToken`s with `ChatEmoticonToken`s whose id is `"BTTV-"+id`) | `Hooks.split(text)` then rebuild tokens; id = `emote.injectedId()` |
| Give those ids a real image URL | `EmoteUrlUtil`, `AnimatedEmotesUrlUtil` (return BTTV/7TV CDN URL when the id is ours) | `Hooks.urlForId(id)` |
| Size wide emotes correctly | `GlideChatImageTarget(CustomTarget)` | per app, only if wide emotes look squashed |

Its README says it does not support the TV app, and its last release targets phone app 19.0.1.
Every one of those class names is from the phone code base; the TV app has to be read fresh.

## Case A: native Android chat (Kotlin/Java views)

1. In `work/recon-src`, open the classes recon lists under "Likely chat classes" and "Emote image URL builders".
2. Find where a chat message's text is split into text and emote parts. Add, right after the list is built:
   `invoke-static {vX}, Ltvemotes/api/Hooks;->split(Ljava/lang/String;)Ljava/util/List;` per text part, and
   rebuild the list with the app's own emote-token constructor using `piece.emote.injectedId()` as the id.
   A small Java helper in `mod/src/main/java/tvemotes/api/` that knows the app's token classes keeps the smali short
   (add stub classes for them under `mod/stubs/` so javac compiles; stubs are never shipped).
3. Where the emote URL is built from an id, call `Hooks.urlForId` first and return it when non-null.
4. Where the channel/stream model is loaded, call `Hooks.onChannelChanged(channelId)`.
5. Make the changes in `work/src` (created by `build.sh`), then save them:
   `cd work/src && git diff base -- smali* > ../../patches/<version>/emotes.patch`

## Case B: chat is a web page in a WebView (Twitch TV 13.x)

If the page is bundled in `assets/`, add a `patches/<version>/config.sh` with `VARIANT=web` and
`WEB_INDEX=<path to its index.html>`; `build.sh` does the rest. If the page is loaded from a remote
URL instead, patch the WebViewClient's `onPageFinished` to run `web/inject.js` with `evaluateJavascript`.
The script needs no knowledge of Twitch's markup.

## Case C: React Native

- Plain JS bundle: append `web/inject.js`-style logic as a module that wraps the chat message component.
- Hermes bytecode (`libhermes.so` and a binary `index.android.bundle`): the bundle can't be edited
  reliably. Hook at the native image/text layer instead, or fall back to the alternative in the README.
