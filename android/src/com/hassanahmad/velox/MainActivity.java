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
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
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
    private Vibrator vibrator;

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
        web.setHapticFeedbackEnabled(true);
        vibrator = Build.VERSION.SDK_INT >= 31
            ? ((VibratorManager) getSystemService(VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator()
            : (Vibrator) getSystemService(VIBRATOR_SERVICE);
        // Full screen: status and navigation bars hide; a swipe from the edge shows them briefly.
        // Only the camera cutout is kept clear, so nothing draws under the hole punch.
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        web.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = 0, left = 0, right = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets cut = insets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout());
                top = cut.top; left = cut.left; right = cut.right;
            } else if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                top = insets.getDisplayCutout().getSafeInsetTop();
                left = insets.getDisplayCutout().getSafeInsetLeft();
                right = insets.getDisplayCutout().getSafeInsetRight();
            }
            v.setPadding(left, top, right, 0);
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        hideSystemBars();
        web.loadUrl("https://" + HOST + "/index.html");
    }

    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c == null) return;
            c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    /** Plays a named moment on the phone's haptic engine. Newer phones get their tuned primitives. */
    private void playHaptic(String name, float strength) {
        float s = Math.max(0.05f, Math.min(1f, strength));
        int sdk = Build.VERSION.SDK_INT;
        switch (name) {
            case "tap": feedback(HapticFeedbackConstants.CLOCK_TICK); break;
            case "select": feedback(sdk >= 34 ? HapticFeedbackConstants.SEGMENT_TICK : HapticFeedbackConstants.CLOCK_TICK); break;
            case "detent":
                if (!compose(new int[]{VibrationEffect.Composition.PRIMITIVE_TICK}, new float[]{s * 0.7f}, new int[]{0}))
                    feedback(sdk >= 34 ? HapticFeedbackConstants.SEGMENT_FREQUENT_TICK : HapticFeedbackConstants.CLOCK_TICK);
                break;
            case "hold":
                if (!compose(new int[]{lowTick()}, new float[]{s}, new int[]{0}))
                    feedback(HapticFeedbackConstants.CLOCK_TICK);
                break;
            case "on": feedback(sdk >= 34 ? HapticFeedbackConstants.TOGGLE_ON : sdk >= 30 ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.VIRTUAL_KEY); break;
            case "off": feedback(sdk >= 34 ? HapticFeedbackConstants.TOGGLE_OFF : HapticFeedbackConstants.CLOCK_TICK); break;
            case "open": feedback(sdk >= 30 ? HapticFeedbackConstants.GESTURE_START : HapticFeedbackConstants.CLOCK_TICK); break;
            case "close": feedback(sdk >= 30 ? HapticFeedbackConstants.GESTURE_END : HapticFeedbackConstants.CLOCK_TICK); break;
            case "start":
                if (!compose(new int[]{VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, VibrationEffect.Composition.PRIMITIVE_CLICK},
                        new float[]{0.5f, 1f}, new int[]{0, 40}))
                    feedback(sdk >= 30 ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.LONG_PRESS);
                break;
            case "stop":
                if (!compose(new int[]{VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, thud()},
                        new float[]{0.6f, 1f}, new int[]{0, 30}))
                    feedback(HapticFeedbackConstants.LONG_PRESS);
                break;
            case "lock": feedback(sdk >= 30 ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.VIRTUAL_KEY); break;
            case "alert":
                if (!compose(new int[]{thud(), thud()}, new float[]{1f, 1f}, new int[]{0, 110}))
                    feedback(sdk >= 30 ? HapticFeedbackConstants.REJECT : HapticFeedbackConstants.LONG_PRESS);
                break;
            case "error": feedback(sdk >= 30 ? HapticFeedbackConstants.REJECT : HapticFeedbackConstants.LONG_PRESS); break;
            default: feedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }
    private static int lowTick() {
        return Build.VERSION.SDK_INT >= 31 ? VibrationEffect.Composition.PRIMITIVE_LOW_TICK : VibrationEffect.Composition.PRIMITIVE_TICK;
    }
    private static int thud() {
        return Build.VERSION.SDK_INT >= 31 ? VibrationEffect.Composition.PRIMITIVE_THUD : VibrationEffect.Composition.PRIMITIVE_CLICK;
    }
    private void feedback(int constant) {
        web.performHapticFeedback(constant);
    }
    /** Plays primitives if this phone's motor supports all of them; returns false so callers can fall back. */
    private boolean compose(int[] primitives, float[] scales, int[] delays) {
        if (Build.VERSION.SDK_INT < 30 || vibrator == null || !vibrator.hasVibrator()) return false;
        if (!vibrator.areAllPrimitivesSupported(primitives)) return false;
        VibrationEffect.Composition c = VibrationEffect.startComposition();
        for (int i = 0; i < primitives.length; i++) c.addPrimitive(primitives[i], scales[i], delays[i]);
        try { vibrator.vibrate(c.compose()); } catch (RuntimeException e) { return false; }
        return true;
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
        @JavascriptInterface public void haptic(String name, float strength) {
            runOnUiThread(() -> playHaptic(name == null ? "tap" : name, strength));
        }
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
