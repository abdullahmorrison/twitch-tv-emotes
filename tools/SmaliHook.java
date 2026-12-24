import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Inserts a call to tvemotes.api.Web.beforeLoad(webView) in front of every WebView loadUrl() call in
 * an apktool-decoded app. Works on any Twitch TV version because it matches the call, not class names.
 * Safe to run twice. Prints every change.
 *
 *   java tools/SmaliHook.java <decoded-app-dir>
 */
public class SmaliHook {
    static final Pattern LOAD_URL = Pattern.compile(
            "^(\\s*)invoke-virtual(/range)?\\s*\\{([^}]*)\\},\\s*L[^;]+;->loadUrl\\(Ljava/lang/String;(Ljava/util/Map;)?\\)V\\s*$");
    static final String CALL = "invoke-static/range {%1$s .. %1$s}, Ltvemotes/api/Web;->beforeLoad(Ljava/lang/Object;)V";

    public static void main(String[] a) throws IOException {
        if (a.length != 1) { System.err.println("usage: SmaliHook <decoded-app-dir>"); System.exit(2); }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(Paths.get(a[0]))) {
            s.filter(p -> p.toString().endsWith(".smali") && p.toString().contains("/smali")).forEach(files::add);
        }
        int hooks = 0;
        for (Path f : files) hooks += patch(f, Paths.get(a[0]));
        System.out.println(hooks + " loadUrl call(s) hooked, " + already + " already hooked");
        if (hooks + already == 0) { System.err.println("no WebView.loadUrl calls found"); System.exit(1); }
    }

    static int already;

    static int patch(Path f, Path root) throws IOException {
        List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
        if (lines.stream().noneMatch(l -> l.contains("->loadUrl(Ljava/lang/String;"))) return 0;
        List<String> out = new ArrayList<>(lines.size() + 4);
        int n = 0;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            Matcher m = LOAD_URL.matcher(line);
            if (m.matches() && previousIsHook(out)) already++;
            else if (m.matches()) {
                String regs = m.group(3).trim();
                String receiver = m.group(2) != null ? regs.split("\\.\\.")[0].trim() : regs.split(",")[0].trim();
                out.add(m.group(1) + String.format(CALL, receiver));
                out.add("");
                System.out.println("  " + root.relativize(f) + ":" + (i + 1) + "  receiver " + receiver);
                n++;
            }
            out.add(line);
        }
        if (n > 0) Files.write(f, out, StandardCharsets.UTF_8);
        return n;
    }

    static boolean previousIsHook(List<String> out) {
        for (int i = out.size() - 1; i >= 0; i--) {
            String l = out.get(i).trim();
            if (l.isEmpty() || l.startsWith(".line")) continue;
            return l.contains("Ltvemotes/api/Web;->beforeLoad");
        }
        return false;
    }
}
