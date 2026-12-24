package tvemotes.api;

import android.content.Context;
import android.os.Build;
import android.webkit.WebView;

import org.chromium.support_lib_boundary.WebViewProviderBoundaryInterface;
import org.chromium.support_lib_boundary.WebViewProviderFactoryBoundaryInterface;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Puts the emote script (assets/tvemotes/tvemotes.js) into the Twitch TV app's WebView.
 *
 * The build inserts one call to beforeLoad() in front of every loadUrl() in the app, so this runs
 * before the Twitch TV web app is loaded. It registers the script as a "document start" script, which
 * the system WebView runs before any of the page's own scripts on every load and reload. That lets the
 * script see chat's connection open. On WebViews too old for that, it falls back to running the script
 * a few times after the page has loaded.
 *
 * Never throws: on any failure the app just behaves like the stock app.
 */
public final class Web {
    private Web() {}

    static final String ASSET = "tvemotes/tvemotes.js";
    private static final Map<WebView, Boolean> attached = Collections.synchronizedMap(new WeakHashMap<WebView, Boolean>());
    private static String script;

    public static void beforeLoad(Object maybeWebView) {
        try {
            if (!(maybeWebView instanceof WebView)) return;
            WebView wv = (WebView) maybeWebView;
            if (attached.put(wv, Boolean.TRUE) != null) return;
            String js = script(wv.getContext());
            if (js == null) return;
            if (debugBuild(wv.getContext())) {
                WebView.setWebContentsDebuggingEnabled(true);
                log("debug build: WebView debugging on (adb only)");
            }
            if (addDocumentStartScript(wv, js)) {
                log("document-start script added");
            } else {
                log("document-start not available, using delayed injection");
                for (long delay : new long[] {1500, 4000, 10000, 30000}) {
                    wv.postDelayed(() -> {
                        try { wv.evaluateJavascript(js, null); } catch (Throwable ignored) { }
                    }, delay);
                }
            }
        } catch (Throwable t) {
            log("beforeLoad failed: " + t);
        }
    }

    /** Same mechanism as AndroidX WebViewCompat.addDocumentStartJavaScript, reached by reflection. */
    static boolean addDocumentStartScript(WebView wv, String js) {
        try {
            if (Build.VERSION.SDK_INT < 28) return false;
            ClassLoader wcl = WebView.getWebViewClassLoader();
            Class<?> glue = Class.forName("org.chromium.support_lib_glue.SupportLibReflectionUtil", false, wcl);
            InvocationHandler factory = (InvocationHandler) glue.getDeclaredMethod("createWebViewProviderFactory").invoke(null);
            Method features = WebViewProviderFactoryBoundaryInterface.class.getMethod("getSupportedFeatures");
            String[] supported = (String[]) factory.invoke(null, features, null);
            boolean ok = false;
            if (supported != null) for (String f : supported) if (f != null && f.startsWith("DOCUMENT_START_SCRIPT")) ok = true;
            if (!ok) return false;
            Method create = WebViewProviderFactoryBoundaryInterface.class.getMethod("createWebView", WebView.class);
            InvocationHandler provider = (InvocationHandler) factory.invoke(null, create, new Object[] {wv});
            Method add = WebViewProviderBoundaryInterface.class.getMethod("addDocumentStartJavaScript", String.class, String[].class);
            provider.invoke(null, add, new Object[] {js, new String[] {"*"}});
            return true;
        } catch (Throwable t) {
            log("document-start failed: " + t);
            return false;
        }
    }

    private static synchronized String script(Context ctx) {
        if (script != null) return script;
        try (InputStream in = ctx.getAssets().open(ASSET)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            script = new String(bo.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            log("script asset missing: " + t);
        }
        return script;
    }

    /** Builds made with TVE_DEBUG=1 carry assets/tvemotes/debug, which turns on WebView debugging. */
    private static boolean debugBuild(Context ctx) {
        try (InputStream in = ctx.getAssets().open("tvemotes/debug")) { return true; } catch (Throwable t) { return false; }
    }

    // warn level: TV builds of Android often drop info-level lines from logcat
    private static void log(String m) {
        try { android.util.Log.w("TVEmotes", m); } catch (Throwable ignored) { }
    }
}
