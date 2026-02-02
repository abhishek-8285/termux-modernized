package com.termux.app.api;

import android.content.pm.PackageManager;

import com.termux.shared.logger.Logger;

import rikka.shizuku.Shizuku;

/**
 * Helper class for Shizuku integration.
 * Provides system-level control without requiring root access.
 *
 * Shizuku allows apps to use system APIs that normally require ADB permissions,
 * without needing a PC connected every time.
 */
public class ShizukuHelper {

    private static final String LOG_TAG = "ShizukuHelper";

    private static boolean sInitialized = false;
    private static boolean sPermissionGranted = false;

    private static final Shizuku.OnRequestPermissionResultListener REQUEST_PERMISSION_LISTENER =
            (requestCode, grantResult) -> {
                sPermissionGranted = grantResult == PackageManager.PERMISSION_GRANTED;
                Logger.logDebug(LOG_TAG, "Shizuku permission result: " +
                        (sPermissionGranted ? "granted" : "denied"));
            };

    private static final Shizuku.OnBinderReceivedListener BINDER_RECEIVED_LISTENER = () -> {
        Logger.logInfo(LOG_TAG, "Shizuku binder received");
        checkPermission();
    };

    private static final Shizuku.OnBinderDeadListener BINDER_DEAD_LISTENER = () -> {
        Logger.logWarn(LOG_TAG, "Shizuku binder dead");
        sPermissionGranted = false;
    };

    /**
     * Initialize Shizuku listeners. Call this in Application.onCreate().
     */
    public static void init() {
        if (sInitialized) {
            return;
        }

        try {
            Shizuku.addRequestPermissionResultListener(REQUEST_PERMISSION_LISTENER);
            Shizuku.addBinderReceivedListener(BINDER_RECEIVED_LISTENER);
            Shizuku.addBinderDeadListener(BINDER_DEAD_LISTENER);
            sInitialized = true;
            Logger.logInfo(LOG_TAG, "Shizuku helper initialized");

            // Check if Shizuku is already running
            if (Shizuku.pingBinder()) {
                checkPermission();
            }
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Failed to initialize Shizuku: " + e.getMessage());
        }
    }

    /**
     * Cleanup Shizuku listeners. Call this when app is destroyed.
     */
    public static void destroy() {
        if (!sInitialized) {
            return;
        }

        try {
            Shizuku.removeRequestPermissionResultListener(REQUEST_PERMISSION_LISTENER);
            Shizuku.removeBinderReceivedListener(BINDER_RECEIVED_LISTENER);
            Shizuku.removeBinderDeadListener(BINDER_DEAD_LISTENER);
            sInitialized = false;
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Failed to cleanup Shizuku: " + e.getMessage());
        }
    }

    /**
     * Check if Shizuku is available and running.
     */
    public static boolean isAvailable() {
        try {
            return Shizuku.pingBinder();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Check if we have Shizuku permission.
     */
    public static boolean hasPermission() {
        return sPermissionGranted;
    }

    /**
     * Request Shizuku permission if not already granted.
     */
    public static void requestPermission(int requestCode) {
        if (!isAvailable()) {
            Logger.logWarn(LOG_TAG, "Cannot request permission: Shizuku is not available");
            return;
        }

        try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                sPermissionGranted = true;
            } else if (Shizuku.shouldShowRequestPermissionRationale()) {
                Logger.logDebug(LOG_TAG, "User previously denied Shizuku permission");
            } else {
                Shizuku.requestPermission(requestCode);
            }
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Failed to request Shizuku permission: " + e.getMessage());
        }
    }

    /**
     * Run a shell command with ADB privileges via Shizuku.
     * @param command The command to run as an array of strings.
     * @return The process object if successful, null otherwise.
     */
    public static java.lang.Process runShellCommand(String[] command) {
        if (!isAvailable() || !hasPermission()) {
            Logger.logWarn(LOG_TAG, "Cannot run shell command: Shizuku not available or permission not granted");
            return null;
        }

        try {
            Logger.logInfo(LOG_TAG, "Running command via Shizuku: " + String.join(" ", command));
            
            // Reflection fallback because newProcess is private in some SDK variants
            java.lang.reflect.Method newProcessMethod = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
            newProcessMethod.setAccessible(true);
            return (java.lang.Process) newProcessMethod.invoke(null, command, null, null);
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Failed to run command via Shizuku (reflection): " + e.getMessage());
            return null;
        }
    }

    private static void checkPermission() {
        try {
            sPermissionGranted = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
            Logger.logDebug(LOG_TAG, "Current Shizuku permission status: " +
                    (sPermissionGranted ? "granted" : "not granted"));
        } catch (Exception e) {
            sPermissionGranted = false;
        }
    }
}
