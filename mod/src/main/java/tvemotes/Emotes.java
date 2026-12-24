package tvemotes;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe registry of loaded emotes.
 *
 * Lookup order when two providers use the same code: channel emotes beat global ones, and within the
 * same scope 7TV beats BTTV beats FFZ (the same order the 7TV browser extension uses).
 */
public final class Emotes {

    private static final Emote.Provider[] ORDER = {
            Emote.Provider.SEVENTV, Emote.Provider.BTTV, Emote.Provider.FFZ };

    // provider -> code -> emote
    private final Map<Emote.Provider, Map<String, Emote>> global = new ConcurrentHashMap<>();
    // channelId -> provider -> code -> emote
    private final Map<String, Map<Emote.Provider, Map<String, Emote>>> channels = new ConcurrentHashMap<>();
    // injected id -> emote, so URL hooks can resolve ids back to images
    private final Map<String, Emote> byInjectedId = new ConcurrentHashMap<>();

    public void putGlobal(Emote.Provider p, Collection<Emote> emotes) {
        global.put(p, index(emotes));
    }

    public void putChannel(String channelId, Emote.Provider p, Collection<Emote> emotes) {
        channels.computeIfAbsent(channelId, k -> new ConcurrentHashMap<>()).put(p, index(emotes));
    }

    public boolean hasChannel(String channelId) {
        return channelId != null && channels.containsKey(channelId);
    }

    public boolean isEmpty() {
        return global.isEmpty() && channels.isEmpty();
    }

    /** Returns the emote a chat word stands for in this channel, or null. */
    public Emote find(String code, String channelId) {
        if (code == null || code.isEmpty()) return null;
        if (channelId != null) {
            Map<Emote.Provider, Map<String, Emote>> ch = channels.get(channelId);
            if (ch != null) {
                for (Emote.Provider p : ORDER) {
                    Map<String, Emote> m = ch.get(p);
                    Emote e = m != null ? m.get(code) : null;
                    if (e != null) return e;
                }
            }
        }
        for (Emote.Provider p : ORDER) {
            Map<String, Emote> m = global.get(p);
            Emote e = m != null ? m.get(code) : null;
            if (e != null) return e;
        }
        return null;
    }

    /** Resolves an id we injected ("TVE-...") back to its emote, or null if it is a Twitch id. */
    public Emote byInjectedId(String id) {
        if (id == null || !id.startsWith(Emote.ID_PREFIX)) return null;
        return byInjectedId.get(id);
    }

    public int size() {
        int n = 0;
        for (Map<String, Emote> m : global.values()) n += m.size();
        for (Map<Emote.Provider, Map<String, Emote>> ch : channels.values())
            for (Map<String, Emote> m : ch.values()) n += m.size();
        return n;
    }

    private Map<String, Emote> index(Collection<Emote> emotes) {
        Map<String, Emote> m = new ConcurrentHashMap<>();
        if (emotes == null) return Collections.unmodifiableMap(m);
        for (Emote e : emotes) {
            m.putIfAbsent(e.code, e);
            byInjectedId.put(e.injectedId(), e);
        }
        return m;
    }

    static List<Emote> none() { return Collections.emptyList(); }
}
