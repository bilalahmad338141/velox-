package com.hassanahmad.velox;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.IOException;

public final class MainActivity extends Activity {
    static { System.loadLibrary("velox"); }
    private static final String HOST = "velox.local";
    private static final int LOCATION_REQUEST = 41;
    private WebView web;
    private LocationManager locations;
    private LocationListener listener;
    private int session = -1;
    private boolean requestingPermission;
    private boolean foreground;
    static native double distanceMetres(double a, double b, double c, double d);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(16,23,19));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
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
                        String mime = path.endsWith(".css") ? "text/css" : path.endsWith(".js") ? "text/javascript" :
                            path.endsWith(".svg") ? "image/svg+xml" : path.endsWith(".png") ? "image/png" :
                            path.endsWith(".json") ? "application/json" : path.endsWith(".wasm") ? "application/wasm" : "text/html";
                        return new WebResourceResponse(mime, null, getAssets().open(path.substring(1)));
                    } catch (IOException ignored) { }
                }
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Missing", null, new ByteArrayInputStream(new byte[0]));
            }
        });
        web.addJavascriptInterface(new Bridge(), "VeloxAndroid");
        locations = (LocationManager)getSystemService(Context.LOCATION_SERVICE);
        setContentView(web);
        web.setOnApplyWindowInsetsListener((v,insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        web.loadUrl("https://" + HOST + "/index.html");
    }

    private static boolean isLocal(Uri uri) {
        return "https".equals(uri.getScheme()) && HOST.equals(uri.getAuthority());
    }
    private final class Bridge {
        @JavascriptInterface public double metres(double a,double b,double c,double d) { return distanceMetres(a,b,c,d); }
        @JavascriptInterface public void start(int token) { runOnUiThread(() -> begin(token)); }
        @JavascriptInterface public void stop(int token) { runOnUiThread(() -> { if (token == session) end(); }); }
        @JavascriptInterface public void setLight(boolean light) {
            runOnUiThread(() -> {
                web.setBackgroundColor(light ? Color.rgb(230,237,229) : Color.rgb(16,23,19));
                int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                View decor = getWindow().getDecorView();
                int current = decor.getSystemUiVisibility();
                decor.setSystemUiVisibility(light ? current | flags : current & ~flags);
            });
        }
    }
    private boolean allowed(String permission) { return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED; }
    private void begin(int token) {
        end(); session = token;
        if (!foreground) { signalError(token,2); return; }
        if (allowed(Manifest.permission.ACCESS_FINE_LOCATION) || allowed(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            subscribe(token); return;
        }
        if (!requestingPermission) {
            requestingPermission = true;
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_REQUEST);
        }
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);
        if (code != LOCATION_REQUEST) return;
        requestingPermission = false;
        if (session < 0) return;
        if (allowed(Manifest.permission.ACCESS_FINE_LOCATION) || allowed(Manifest.permission.ACCESS_COARSE_LOCATION)) subscribe(session);
        else signalError(session,1);
    }
    private void subscribe(final int token) {
        boolean precise = allowed(Manifest.permission.ACCESS_FINE_LOCATION);
        String provider = precise && locations.getAllProviders().contains(LocationManager.GPS_PROVIDER)
                ? LocationManager.GPS_PROVIDER : LocationManager.NETWORK_PROVIDER;
        listener = new LocationListener() {
            @Override public void onLocationChanged(Location fix) {
                if (session != token) return;
                try {
                    JSONObject coords = new JSONObject();
                    coords.put("latitude",fix.getLatitude()).put("longitude",fix.getLongitude());
                    coords.put("accuracy",fix.hasAccuracy() ? fix.getAccuracy() : JSONObject.NULL);
                    coords.put("altitude",fix.hasAltitude() ? fix.getAltitude() : JSONObject.NULL);
                    coords.put("speed",fix.hasSpeed() ? fix.getSpeed() : JSONObject.NULL);
                    coords.put("heading",fix.hasBearing() ? fix.getBearing() : JSONObject.NULL);
                    long age = Math.max(0,(SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos())/1000000);
                    JSONObject pos = new JSONObject().put("timestamp",System.currentTimeMillis()-age).put("coords",coords);
                    web.evaluateJavascript("window.veloxFix("+token+","+pos+")",null);
                } catch (JSONException ignored) { signalError(token,2); }
            }
            @Override public void onProviderDisabled(String name) { signalError(token,2); }
            @Override public void onProviderEnabled(String name) { }
            @Override public void onStatusChanged(String name,int status,Bundle extras) { }
        };
        try {
            locations.requestLocationUpdates(provider,1000,0,listener);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (!locations.isProviderEnabled(provider)) signalError(token,2);
        } catch (SecurityException denied) { signalError(token,1); }
          catch (IllegalArgumentException unavailable) { signalError(token,2); }
    }
    private void signalError(int token,int code) { web.evaluateJavascript("window.veloxError("+token+","+code+")",null); }
    private void end() {
        if (listener != null) { locations.removeUpdates(listener); listener = null; }
        session = -1;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    @Override protected void onStart() { super.onStart(); foreground=true; }
    @Override protected void onStop() {
        foreground=false;
        if (session >= 0) {
            end();
            web.evaluateJavascript("window.veloxBackground && window.veloxBackground()",null);
        }
        super.onStop();
    }
    @Override public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        end(); web.removeJavascriptInterface("VeloxAndroid"); web.destroy(); super.onDestroy();
    }
}
