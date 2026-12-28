import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tiny Chrome DevTools Protocol client for testing the emote script inside the official, unmodified
 * Twitch TV app (only works if that app allows WebView debugging). Nothing is installed or saved on the
 * TV: the script lives only until the app is closed.
 *
 *   java tools/Cdp.java <ws-debugger-url> eval "<js expression>"
 *   java tools/Cdp.java <ws-debugger-url> inject <script.js> <seconds-to-wait>
 *      (adds the script to run before page scripts, reloads the page, waits, prints a status report)
 *   java tools/Cdp.java <ws-debugger-url> latency
 *      (how the page plays video and how far behind live it is)
 *   java tools/Cdp.java <ws-debugger-url> watch
 *      (watch-time ranking and which Twitch API calls were seen / sorted)
 *   java tools/Cdp.java <ws-debugger-url> status
 *      (prints the status report only, e.g. for a debug build that already carries the script)
 */
public class Cdp {
    static final String REPORT = "JSON.stringify({href: location.href, loaded: !!window.__tvEmotes,"
            + " channelId: window.__tvEmotes && window.__tvEmotes.channelId,"
            + " globalEmotes: window.__tvEmotes && window.__tvEmotes.global.size,"
            + " channelEmotes: window.__tvEmotes && window.__tvEmotes.channel.size,"
            + " emoteImagesOnScreen: document.querySelectorAll('img[src*=\\\"betterttv\\\"],img[src*=\\\"7tv.app\\\"],img[src*=\\\"frankerfacez\\\"]').length})";
    static final String LATENCY = "JSON.stringify({href: location.href, fix: window.__tveLatency || null,"
            + " videos: Array.from(document.querySelectorAll('video')).map(v => ({src: String(v.currentSrc || v.src).slice(0, 40),"
            + "   paused: v.paused, readyState: v.readyState, duration: String(v.duration), t: v.currentTime,"
            + "   bufferedEnd: v.buffered && v.buffered.length ? v.buffered.end(v.buffered.length - 1) : null,"
            + "   rate: v.playbackRate, w: v.videoWidth, h: v.videoHeight})),"
            + " iframes: document.querySelectorAll('iframe').length,"
            + " pageGlobals: (() => { const f = document.createElement('iframe'); document.documentElement.appendChild(f);"
            + "   const base = new Set(Object.getOwnPropertyNames(f.contentWindow)); f.remove();"
            + "   return Object.getOwnPropertyNames(window).filter(k => !base.has(k) && !k.startsWith('__') && !k.startsWith('webpack')).slice(0, 40); })(),"
            + " lowLatencySetting: localStorage.getItem('lowLatencyModeEnabled'),"
            + " streamRequests: performance.getEntriesByType('resource').filter(e => /usher|ttvnw|video-weaver/.test(e.name)).slice(-5)"
            + "   .map(e => e.name.replace(/(sig|token|play_session_id|p)=[^&]*/g, '$1=x').slice(0, 220))})";
    static final AtomicInteger ids = new AtomicInteger(1);
    static final ConcurrentHashMap<Integer, CompletableFuture<String>> pending = new ConcurrentHashMap<>();

    public static void main(String[] a) throws Exception {
        WebSocket ws = HttpClient.newHttpClient().newWebSocketBuilder()
                .buildAsync(URI.create(a[0]), new WebSocket.Listener() {
                    final StringBuilder buf = new StringBuilder();
                    @Override public CompletionStage<?> onText(WebSocket w, CharSequence data, boolean last) {
                        buf.append(data);
                        if (last) {
                            String msg = buf.toString(); buf.setLength(0);
                            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\{\"id\":(\\d+)").matcher(msg);
                            if (m.find()) { CompletableFuture<String> f = pending.remove(Integer.parseInt(m.group(1))); if (f != null) f.complete(msg); }
                        }
                        w.request(1);
                        return null;
                    }
                }).get(10, TimeUnit.SECONDS);

        if (a[1].equals("eval")) {
            System.out.println(call(ws, "Runtime.evaluate", "{\"expression\":" + q(a[2]) + ",\"returnByValue\":true,\"awaitPromise\":true}"));
        } else if (a[1].equals("watch")) {
            System.out.println("watch: " + call(ws, "Runtime.evaluate", "{\"expression\":" + q("JSON.stringify({href: location.href, watch: window.__tveWatch || null})") + ",\"returnByValue\":true}"));
        } else if (a[1].equals("latency")) {
            System.out.println("latency: " + call(ws, "Runtime.evaluate", "{\"expression\":" + q(LATENCY) + ",\"returnByValue\":true}"));
        } else if (a[1].equals("status")) {
            System.out.println("status: " + call(ws, "Runtime.evaluate", "{\"expression\":" + q(REPORT) + ",\"returnByValue\":true}"));
        } else if (a[1].equals("inject")) {
            String js = new String(Files.readAllBytes(Paths.get(a[2])), StandardCharsets.UTF_8);
            System.out.println("page: " + call(ws, "Runtime.evaluate", "{\"expression\":\"location.href\",\"returnByValue\":true}"));
            call(ws, "Page.enable", "{}");
            System.out.println("add script: " + call(ws, "Page.addScriptToEvaluateOnNewDocument", "{\"source\":" + q(js) + "}"));
            call(ws, "Page.reload", "{}");
            int wait = Integer.parseInt(a[3]);
            System.out.println("reloaded; waiting " + wait + "s (open a channel with chat on the TV now if it isn't already)");
            Thread.sleep(wait * 1000L);
            System.out.println("status: " + call(ws, "Runtime.evaluate", "{\"expression\":" + q(REPORT) + ",\"returnByValue\":true}"));
        }
        ws.sendClose(WebSocket.NORMAL_CLOSURE, "").get(5, TimeUnit.SECONDS);
        System.exit(0);
    }

    static String call(WebSocket ws, String method, String params) throws Exception {
        int id = ids.getAndIncrement();
        CompletableFuture<String> f = new CompletableFuture<>();
        pending.put(id, f);
        ws.sendText("{\"id\":" + id + ",\"method\":\"" + method + "\",\"params\":" + params + "}", true).get();
        String r = f.get(30, TimeUnit.SECONDS);
        return r.length() > 6000 ? r.substring(0, 6000) + "..." : r;
    }

    static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default: if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
            }
        }
        return b.append('"').toString();
    }
}
