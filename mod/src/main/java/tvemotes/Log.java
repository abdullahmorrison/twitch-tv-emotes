package tvemotes;

import java.lang.reflect.Method;

/** Logs through android.util.Log when running in the app, stderr otherwise (unit tests). Tag: TVEmotes. */
final class Log {
    private Log() {}
    private static final String TAG = "TVEmotes";
    private static Method i, w;

    static {
        try {
            Class<?> c = Class.forName("android.util.Log");
            i = c.getMethod("i", String.class, String.class);
            w = c.getMethod("w", String.class, String.class);
        } catch (Throwable ignored) { }
    }

    static void i(String msg) { call(i, msg); }
    static void w(String msg) { call(w, msg); }

    private static void call(Method m, String msg) {
        if (m != null) {
            try { m.invoke(null, TAG, msg); return; } catch (Throwable ignored) { }
        }
        System.err.println(TAG + ": " + msg);
    }
}
