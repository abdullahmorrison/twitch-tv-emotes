package tvemotes.api;

import java.util.List;

import tvemotes.Emote;
import tvemotes.Emotes;
import tvemotes.Loader;
import tvemotes.Segmenter;

/**
 * The only class smali patches should call. Every method catches everything: a bug in the mod must
 * never crash the Twitch app, it should just fall back to stock behaviour.
 *
 * Wiring (filled in per Twitch TV version in patches/):
 *   1. app start            -> Hooks.onAppStart()
 *   2. channel opened        -> Hooks.onChannelChanged(twitchUserId)
 *   3. chat text run built   -> Hooks.split(text) and rebuild tokens from the pieces
 *   4. emote image URL built -> Hooks.urlForId(emoteId) and use it when non-null
 */
public final class Hooks {
    private Hooks() {}

    public static final Emotes EMOTES = new Emotes();
    private static final Loader LOADER = new Loader(EMOTES);
    private static volatile String currentChannel;

    public static void onAppStart() {
        try { LOADER.loadGlobals(); } catch (Throwable ignored) { }
    }

    public static void onChannelChanged(String twitchUserId) {
        try {
            if (twitchUserId == null) return;
            currentChannel = twitchUserId;
            LOADER.loadGlobals();
            LOADER.loadChannel(twitchUserId);
        } catch (Throwable ignored) { }
    }

    public static void onChannelChanged(int twitchUserId) {
        onChannelChanged(String.valueOf(twitchUserId));
    }

    public static void onChannelChanged(long twitchUserId) {
        onChannelChanged(String.valueOf(twitchUserId));
    }

    /** Pieces of a chat text run, or null when nothing in it is a third-party emote. */
    public static List<Segmenter.Piece> split(String text) {
        try { return Segmenter.split(text, EMOTES, currentChannel); } catch (Throwable t) { return null; }
    }

    /** True for ids we injected, so the app's own emote lookups can be skipped for them. */
    public static boolean isOurs(String emoteId) {
        return emoteId != null && emoteId.startsWith(Emote.ID_PREFIX);
    }

    /** Image URL for an id we injected at 2x (sharp on a 1080p/4K TV), or null for Twitch's own emotes. */
    public static String urlForId(String emoteId) {
        return urlForId(emoteId, 2);
    }

    public static String urlForId(String emoteId, int scale) {
        try {
            Emote e = EMOTES.byInjectedId(emoteId);
            return e != null ? e.url(scale) : null;
        } catch (Throwable t) { return null; }
    }
}
