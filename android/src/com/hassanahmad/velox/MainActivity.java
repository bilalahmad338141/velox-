package com.hassanahmad.velox;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.GnssStatus;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.WindowManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;

/** Hosts the bundled Velox web app offline and lends it Android location and wake lock. */
public final class MainActivity extends Activity {
    private static final String HOST = "velox.local";
    private static final int LOCATION_REQUEST = 41;
    private WebView web;
    private String pendingOrigin;
    private GeolocationPermissions.Callback pendingCallback;
    private LocationManager locations;
    private GnssStatus.Callback gnssCallback;
    private volatile String gnssJson = null;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setGeolocationEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !isLocal(request.getUrl());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String path = uri.getPath();
                if (isLocal(uri) && path != null && path.matches("/[a-zA-Z0-9_./-]+") && !path.contains("..")) {
                    try {
                        return new WebResourceResponse(mime(path), null, getAssets().open(path.substring(1)));
                    } catch (IOException ignored) { }
                }
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Missing", null, new ByteArrayInputStream(new byte[0]));
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                if (!isLocal(Uri.parse(origin + "/"))) { callback.invoke(origin, false, false); return; }
                if (hasLocation()) { callback.invoke(origin, true, false); return; }
                pendingOrigin = origin;
                pendingCallback = callback;
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_REQUEST);
            }
        });
        locations = (LocationManager) getSystemService(LOCATION_SERVICE);
        web.addJavascriptInterface(new Bridge(), "VeloxAndroid");
        setContentView(web);
        web.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        web.loadUrl("https://" + HOST + "/index.html");
    }

    private static String mime(String path) {
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".js")) return "text/javascript";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".woff2")) return "font/woff2";
        if (path.endsWith(".json")) return "application/json";
        return "text/html";
    }
    private static boolean isLocal(Uri uri) {
        return "https".equals(uri.getScheme()) && HOST.equals(uri.getAuthority());
    }
    private boolean hasLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /** Listens to the GNSS chip so the GPS panel can show satellites. Needs precise location. */
    private void watchSatellites() {
        if (gnssCallback != null || locations == null) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        gnssCallback = new GnssStatus.Callback() {
            @Override public void onSatelliteStatusChanged(GnssStatus status) {
                try {
                    int seen = status.getSatelliteCount(), used = 0;
                    double sum = 0;
                    JSONArray sats = new JSONArray();
                    JSONObject groups = new JSONObject();
                    for (int i = 0; i < seen; i++) {
                        boolean inFix = status.usedInFix(i);
                        double cn0 = status.getCn0DbHz(i);
                        sats.put(new JSONArray().put(cn0).put(inFix));
                        if (inFix) {
                            used++;
                            sum += cn0;
                            String key = String.valueOf(status.getConstellationType(i));
                            groups.put(key, groups.optInt(key) + 1);
                        }
                    }
                    gnssJson = new JSONObject().put("inView", seen).put("used", used)
                        .put("avg", used > 0 ? sum / used : 0).put("groups", groups).put("sats", sats).toString();
                } catch (JSONException ignored) { }
            }
            @Override public void onStopped() { gnssJson = null; }
        };
        try {
            locations.registerGnssStatusCallback(gnssCallback, new Handler(Looper.getMainLooper()));
        } catch (SecurityException e) { gnssCallback = null; }
    }
    private void stopSatellites() {
        if (gnssCallback != null && locations != null) locations.unregisterGnssStatusCallback(gnssCallback);
        gnssCallback = null;
        gnssJson = null;
    }

    private final class Bridge {
        @JavascriptInterface public String gnss() {
            runOnUiThread(MainActivity.this::watchSatellites);
            return gnssJson;
        }
        @JavascriptInterface public boolean locationEnabled() {
            if (locations == null) return true;
            if (Build.VERSION.SDK_INT >= 28) return locations.isLocationEnabled();
            return locations.isProviderEnabled(LocationManager.GPS_PROVIDER)
                || locations.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        }
        @JavascriptInterface public void openLocationSettings() {
            runOnUiThread(() -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        }
        @JavascriptInterface public void openAppSettings() {
            runOnUiThread(() -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        }
        @JavascriptInterface public void keepAwake(boolean on) {
            runOnUiThread(() -> {
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code != LOCATION_REQUEST || pendingCallback == null) return;
        pendingCallback.invoke(pendingOrigin, hasLocation(), false);
        pendingCallback = null;
        pendingOrigin = null;
    }
    @Override protected void onStop() {
        stopSatellites();
        super.onStop();
    }
    @Override public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        web.removeJavascriptInterface("VeloxAndroid");
        web.destroy();
        super.onDestroy();
    }
}
