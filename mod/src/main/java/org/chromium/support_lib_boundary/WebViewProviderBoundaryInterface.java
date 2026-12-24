package org.chromium.support_lib_boundary;

import java.lang.reflect.InvocationHandler;

/** Minimal copy of the AndroidX WebKit boundary interface; see WebViewProviderFactoryBoundaryInterface. */
public interface WebViewProviderBoundaryInterface {
    InvocationHandler addDocumentStartJavaScript(String script, String[] allowedOriginRules);
}
