package tvemotes;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Fetches emote lists in the background. A failed provider is skipped; chat still works without it. */
public final class Loader {

    static final String BTTV = "https://api.betterttv.net/3/cached";
    static final String STV = "https://7tv.io/v3";

    private final Emotes emotes;
    private final ExecutorService pool = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "tvemotes-loader");
        t.setDaemon(true);
        return t;
    });
    private final Set<String> requested = ConcurrentHashMap.newKeySet();
    private volatile boolean globalsRequested;

    public Loader(Emotes emotes) { this.emotes = emotes; }

    public void loadGlobals() {
        if (globalsRequested) return;
        globalsRequested = true;
        pool.execute(() -> put(null, Emote.Provider.SEVENTV, () -> Parsers.sevenTvSet(obj(STV + "/emote-sets/global"))));
        pool.execute(() -> put(null, Emote.Provider.BTTV, () -> Parsers.bttvList(arr(BTTV + "/emotes/global"))));
        pool.execute(() -> put(null, Emote.Provider.FFZ, () -> Parsers.ffzList(arr(BTTV + "/frankerfacez/emotes/global"))));
    }

    /** Twitch numeric user id of the channel being watched. Safe to call repeatedly. */
    public void loadChannel(String channelId) {
        if (channelId == null || channelId.isEmpty() || !requested.add(channelId)) return;
        pool.execute(() -> put(channelId, Emote.Provider.SEVENTV, () -> Parsers.sevenTvUser(obj(STV + "/users/twitch/" + channelId))));
        pool.execute(() -> put(channelId, Emote.Provider.BTTV, () -> Parsers.bttvChannel(obj(BTTV + "/users/twitch/" + channelId))));
        pool.execute(() -> put(channelId, Emote.Provider.FFZ, () -> Parsers.ffzList(arr(BTTV + "/frankerfacez/users/twitch/" + channelId))));
    }

    private interface Fetch { List<Emote> get() throws Exception; }

    private void put(String channelId, Emote.Provider p, Fetch f) {
        try {
            List<Emote> list = f.get();
            if (channelId == null) emotes.putGlobal(p, list);
            else emotes.putChannel(channelId, p, list);
            Log.i("loaded " + list.size() + " " + p + (channelId == null ? " global" : " for " + channelId));
        } catch (NotFound nf) {
            // channel simply has no emotes on this provider
            if (channelId != null) emotes.putChannel(channelId, p, Emotes.none());
        } catch (Throwable t) {
            Log.w("failed " + p + (channelId == null ? " global" : " " + channelId) + ": " + t);
            if (channelId != null) requested.remove(channelId); // allow a retry on the next channel switch
        }
    }

    static final class NotFound extends IOException { NotFound(String u) { super(u); } }

    private static JSONObject obj(String url) throws Exception { return new JSONObject(get(url)); }
    private static JSONArray arr(String url) throws Exception { return new JSONArray(get(url)); }

    static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(15000);
        c.setRequestProperty("Accept", "application/json");
        try {
            int code = c.getResponseCode();
            if (code == 404) throw new NotFound(url);
            if (code / 100 != 2) throw new IOException("HTTP " + code + " " + url);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int r;
                while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
                return new String(bo.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }
}
