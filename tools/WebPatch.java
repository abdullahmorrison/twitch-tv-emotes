import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adds our emote script to the Twitch TV web app's index.html. Safe to run twice.
 *
 *   java tools/WebPatch.java <index.html> <script-file-name>
 *
 * 1. inserts <script src="NAME"></script> as the first script in <head>, so it runs before the
 *    app's own bundle and can wrap fetch/WebSocket before the app uses them;
 * 2. if the page carries a Content-Security-Policy meta tag, allows the emote APIs and image CDNs.
 */
public class WebPatch {
    static final String API_HOSTS = "https://api.betterttv.net https://7tv.io";
    static final String IMG_HOSTS = "https://cdn.betterttv.net https://cdn.7tv.app https://cdn.frankerfacez.com";
    static final String MARK = "<!-- twitch-tv-emotes -->";

    public static void main(String[] a) throws Exception {
        if (a.length != 2) { System.err.println("usage: WebPatch <index.html> <script>"); System.exit(2); }
        Path p = Paths.get(a[0]);
        String html = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        if (html.contains(MARK)) { System.out.println("already patched: " + p); return; }

        String tag = MARK + "<script src=\"" + a[1] + "\"></script>";
        Matcher head = Pattern.compile("<head[^>]*>", Pattern.CASE_INSENSITIVE).matcher(html);
        Matcher firstScript = Pattern.compile("<script", Pattern.CASE_INSENSITIVE).matcher(html);
        int at;
        if (firstScript.find()) at = firstScript.start();
        else if (head.find()) at = head.end();
        else throw new IllegalStateException("no <head> or <script> in " + p);
        // keep the CSP meta (if it comes after <head>) ahead of our script
        html = html.substring(0, at) + tag + html.substring(at);

        Matcher csp = Pattern.compile("(<meta[^>]*http-equiv=[\"']?Content-Security-Policy[\"']?[^>]*content=\")([^\"]*)(\")",
                Pattern.CASE_INSENSITIVE).matcher(html);
        if (csp.find()) {
            String policy = widen(csp.group(2));
            html = html.substring(0, csp.start(2)) + policy + html.substring(csp.end(2));
            System.out.println("CSP widened: " + policy);
        } else {
            System.out.println("no CSP meta tag");
        }
        Files.write(p, html.getBytes(StandardCharsets.UTF_8));
        System.out.println("patched: " + p);
    }

    static String widen(String policy) {
        policy = add(policy, "connect-src", API_HOSTS);
        policy = add(policy, "img-src", IMG_HOSTS);
        return policy;
    }

    /** Appends hosts to a directive; if the directive is missing, copies default-src (when present) and adds them. */
    static String add(String policy, String directive, String hosts) {
        Matcher m = Pattern.compile("(^|;)\\s*" + directive + "\\s+([^;]*)").matcher(policy);
        if (m.find()) {
            if (m.group(2).contains("*") && !m.group(2).contains("*.")) return policy; // already open
            return policy.substring(0, m.end(2)) + " " + hosts + policy.substring(m.end(2));
        }
        Matcher d = Pattern.compile("(^|;)\\s*default-src\\s+([^;]*)").matcher(policy);
        if (!d.find()) return policy; // no restriction for this directive
        String base = d.group(2).trim();
        String sep = policy.trim().endsWith(";") ? " " : "; ";
        return policy.trim() + sep + directive + " " + base + " " + hosts + ";";
    }
}
