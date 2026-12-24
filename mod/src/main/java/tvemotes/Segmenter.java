package tvemotes;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a plain chat text run into text and emote pieces. Patches use this to rebuild whatever
 * token type the Twitch TV app uses (the phone mod does the same with ChatTextToken/ChatEmoticonToken).
 *
 * Whitespace is kept exactly as it was, so a message reads the same with emotes off.
 */
public final class Segmenter {
    private Segmenter() {}

    public static final class Piece {
        public final String text;   // the original characters
        public final Emote emote;   // non-null when this piece is an emote

        Piece(String text, Emote emote) { this.text = text; this.emote = emote; }

        public boolean isEmote() { return emote != null; }

        @Override public String toString() { return isEmote() ? "[" + emote + "]" : "\"" + text + "\""; }
    }

    /** Returns null when the text has no third-party emotes, so callers can leave the message untouched. */
    public static List<Piece> split(String text, Emotes emotes, String channelId) {
        if (text == null || text.isEmpty() || emotes == null || emotes.isEmpty()) return null;
        List<Piece> out = null;
        StringBuilder pending = new StringBuilder();
        int i = 0, n = text.length();
        while (i < n) {
            int start = i;
            if (Character.isWhitespace(text.charAt(i))) {
                while (i < n && Character.isWhitespace(text.charAt(i))) i++;
                pending.append(text, start, i);
                continue;
            }
            while (i < n && !Character.isWhitespace(text.charAt(i))) i++;
            String word = text.substring(start, i);
            Emote e = emotes.find(word, channelId);
            if (e == null) {
                pending.append(word);
                continue;
            }
            if (out == null) out = new ArrayList<>();
            if (pending.length() > 0) {
                out.add(new Piece(pending.toString(), null));
                pending.setLength(0);
            }
            out.add(new Piece(word, e));
        }
        if (out == null) return null;
        if (pending.length() > 0) out.add(new Piece(pending.toString(), null));
        return out;
    }
}
