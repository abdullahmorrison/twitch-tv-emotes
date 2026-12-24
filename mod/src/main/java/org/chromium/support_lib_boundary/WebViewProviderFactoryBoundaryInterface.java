package org.chromium.support_lib_boundary;

import android.webkit.WebView;
import java.lang.reflect.InvocationHandler;

/**
 * Minimal copy of the AndroidX WebKit boundary interface (Apache 2.0, Chromium/AndroidX).
 * Only the method names and parameter types matter: the system WebView looks methods up by them.
 * If the Twitch app already ships the full interface, Android uses that one instead.
 */
public interface WebViewProviderFactoryBoundaryInterface {
    InvocationHandler createWebView(WebView webview);
    String[] getSupportedFeatures();
}
