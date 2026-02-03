package com.termux.app.location;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;

import com.termux.shared.logger.Logger;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Location Service - supports GPS and IP-based geolocation.
 */
public class LocationService {
    private static final String LOG_TAG = "LocationService";
    private static final Executor executor = Executors.newSingleThreadExecutor();
    
    public interface LocationCallback {
        void onLocationReceived(double latitude, double longitude, float accuracy);
        void onError(String error);
    }
    
    /**
     * Get location via IP address (works anywhere with internet).
     * Uses ipwho.is free HTTPS service.
     */
    public static void getLocationByIP(Context context, LocationCallback callback) {
        executor.execute(() -> {
            try {
                // Using ipwho.is - free HTTPS API
                URL url = new URL("https://ipwho.is/?fields=success,latitude,longitude,city,message");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder response = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    response.append(line);
                }
                reader.close();
                
                String json = response.toString();
                Logger.logInfo(LOG_TAG, "IP API response: " + json);
                
                // Simple JSON parsing
                if (json.contains("\"success\":true")) {
                    double lat = parseJsonDouble(json, "latitude");
                    double lon = parseJsonDouble(json, "longitude");
                    
                    new Handler(Looper.getMainLooper()).post(() -> 
                        callback.onLocationReceived(lat, lon, 5000) // ~5km accuracy for IP
                    );
                } else {
                    new Handler(Looper.getMainLooper()).post(() -> 
                        callback.onError("IP lookup failed")
                    );
                }
            } catch (Exception e) {
                Logger.logError(LOG_TAG, "IP geolocation error: " + e.getMessage());
                new Handler(Looper.getMainLooper()).post(() -> 
                    callback.onError("Network error: " + e.getMessage())
                );
            }
        });
    }
    
    private static double parseJsonDouble(String json, String key) {
        String search = "\"" + key + "\":";
        int start = json.indexOf(search) + search.length();
        int end = json.indexOf(",", start);
        if (end == -1) end = json.indexOf("}", start);
        return Double.parseDouble(json.substring(start, end).trim());
    }
    
    public static void getLocation(Context context, LocationCallback callback) {
        // Check permission
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) 
                != PackageManager.PERMISSION_GRANTED) {
            callback.onError("Permission denied");
            return;
        }
        
        LocationManager locationManager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (locationManager == null) {
            callback.onError("No LocationManager");
            return;
        }
        
        // Check providers
        boolean gpsEnabled = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER);
        boolean networkEnabled = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        
        Logger.logInfo(LOG_TAG, "GPS enabled: " + gpsEnabled + ", Network enabled: " + networkEnabled);
        
        if (!gpsEnabled && !networkEnabled) {
            callback.onError("Enable Location in Settings");
            return;
        }
        
        // Try cached location from all providers
        Location lastLocation = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
        if (lastLocation == null) {
            lastLocation = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
        }
        if (lastLocation == null) {
            lastLocation = locationManager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER);
        }
        
        if (lastLocation != null) {
            long ageMinutes = (System.currentTimeMillis() - lastLocation.getTime()) / 60000;
            Logger.logInfo(LOG_TAG, "Using cached location (" + ageMinutes + "m old)");
            callback.onLocationReceived(
                lastLocation.getLatitude(),
                lastLocation.getLongitude(),
                lastLocation.getAccuracy()
            );
            return;
        }
        
        // Request fresh GPS fix (Network provider won't work without Google Play Services)
        // Use GPS directly - need clear sky view
        String provider = gpsEnabled ? LocationManager.GPS_PROVIDER : LocationManager.NETWORK_PROVIDER;
        Logger.logInfo(LOG_TAG, "Requesting fresh fix from " + provider + " (30s timeout)...");
        
        Handler mainHandler = new Handler(Looper.getMainLooper());
        final boolean[] gotFix = {false};
        
        LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(@NonNull Location location) {
                if (!gotFix[0]) {
                    gotFix[0] = true;
                    callback.onLocationReceived(
                        location.getLatitude(),
                        location.getLongitude(),
                        location.getAccuracy()
                    );
                    locationManager.removeUpdates(this);
                }
            }
            
            @Override
            public void onProviderDisabled(@NonNull String p) {
                if (!gotFix[0]) {
                    gotFix[0] = true;
                    callback.onError("Provider disabled: " + p);
                }
            }
            
            @Override public void onProviderEnabled(@NonNull String p) {}
            @Override public void onStatusChanged(String p, int s, Bundle e) {}
        };
        
        try {
            locationManager.requestLocationUpdates(provider, 0, 0, listener, mainHandler.getLooper());
            
            // 30 second timeout for GPS (needs time to acquire satellites)
            mainHandler.postDelayed(() -> {
                if (!gotFix[0]) {
                    gotFix[0] = true;
                    locationManager.removeUpdates(listener);
                    callback.onError("GPS timeout (30s) - need clear sky view");
                }
            }, 30000);
            
        } catch (Exception e) {
            callback.onError("Error: " + e.getMessage());
        }
    }
    
    /**
     * Get location - tries cache first, then requests fresh fix.
     * Uses a background HandlerThread to avoid blocking main thread.
     */
    public static String getLocationSync(Context context) {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) 
                != PackageManager.PERMISSION_GRANTED) {
            return "Error: Permission denied";
        }
        
        LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return "Error: No LocationManager";
        
        // Try all cached providers first
        Location loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
        if (loc == null) loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
        if (loc == null) loc = lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER);
        
        if (loc != null) {
            long ageMinutes = (System.currentTimeMillis() - loc.getTime()) / 60000;
            String ageStr = ageMinutes < 1 ? "now" : ageMinutes + "m ago";
            return String.format("%.6f, %.6f (±%.0fm, %s)", 
                loc.getLatitude(), loc.getLongitude(), loc.getAccuracy(), ageStr);
        }
        
        // No cache - request fresh location
        // Use network provider if available (faster), else GPS
        String provider = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) 
            ? LocationManager.NETWORK_PROVIDER 
            : (lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER : null);
            
        if (provider == null) {
            return "Error: Enable Location in Settings";
        }
        
        Logger.logInfo(LOG_TAG, "Requesting fresh location from " + provider + "...");
        
        // Use a HandlerThread for the location callback
        final Location[] result = new Location[1];
        final CountDownLatch latch = new CountDownLatch(1);
        
        android.os.HandlerThread ht = new android.os.HandlerThread("LocationThread");
        ht.start();
        
        LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(@NonNull Location location) {
                result[0] = location;
                latch.countDown();
                lm.removeUpdates(this);
            }
            @Override public void onProviderDisabled(@NonNull String p) { latch.countDown(); }
            @Override public void onProviderEnabled(@NonNull String p) {}
        };
        
        try {
            lm.requestLocationUpdates(provider, 0, 0, listener, ht.getLooper());
            
            // Wait up to 10 seconds for a fix
            boolean got = latch.await(10, java.util.concurrent.TimeUnit.SECONDS);
            lm.removeUpdates(listener);
            ht.quitSafely();
            
            if (result[0] != null) {
                return String.format("%.6f, %.6f (±%.0fm, fresh)", 
                    result[0].getLatitude(), result[0].getLongitude(), result[0].getAccuracy());
            } else if (!got) {
                return "Error: GPS timeout - go outside for signal";
            }
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Location error: " + e.getMessage());
            return "Error: " + e.getMessage();
        }
        
        return "Error: Location unavailable";
    }
}
