package android.webkit;

import android.content.pm.PackageInfo;

/**
 * Hidden in Android. androidx.webkit reads the loaded WebView package from here by reflection (below API 26,
 * i.e. on desktop): it is the embedded Chromium, see {@link WebView#getCurrentWebViewPackage()}.
 */
public final class WebViewFactory {
    private WebViewFactory() {
    }

    public static PackageInfo getLoadedPackageInfo() {
        return WebView.getCurrentWebViewPackage();
    }
}
