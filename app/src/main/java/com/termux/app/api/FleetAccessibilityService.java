package com.termux.app.api;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

import com.termux.shared.logger.Logger;

/**
 * Watchdog Service to block unauthorized app switching and settings access.
 */
public class FleetAccessibilityService extends AccessibilityService {
    private static final String LOG_TAG = "FleetAccessibilityService";
    
    // Whitelist of allowed packages
    private static final String PACKAGE_TERMUX = "com.termux";
    private static final String PACKAGE_MAPS = "com.google.android.apps.maps";
    private static final String PACKAGE_SETTINGS = "com.android.settings";
    private static final String PACKAGE_SYSTEMUI = "com.android.systemui";

    public static boolean isAdminMode(Context context) {
        return context.getSharedPreferences("fleet_prefs", Context.MODE_PRIVATE)
                .getBoolean("admin_mode", false);
    }

    public static void setAdminMode(Context context, boolean enabled) {
        context.getSharedPreferences("fleet_prefs", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("admin_mode", enabled)
                .commit(); // Use commit for immediate effect
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (isAdminMode(this)) {
            return; 
        }
        
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || 
            event.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            
            String packageName = String.valueOf(event.getPackageName());
            if (packageName == null || packageName.equals("null") || 
                packageName.equals("android") || packageName.equals(PACKAGE_TERMUX) || 
                packageName.equals(PACKAGE_MAPS)) {
                return;
            }

            // Exempt common system popups and input methods
            if (packageName.contains("inputmethod") || packageName.contains("latin") || 
                packageName.contains("gboard") || packageName.contains("swiftkey") ||
                packageName.contains("com.android.systemui") || packageName.contains("permissioncontroller")) {
                return;
            }

            Logger.logInfo(LOG_TAG, "WATCHDOG TRIGGERED: Blocking => " + packageName);
            
            // ACTION 1: Force Home
            performGlobalAction(GLOBAL_ACTION_HOME);
            
            // ACTION 2: Direct Relaunch (Stronger)
            try {
                Intent intent = new Intent();
                intent.setComponent(new ComponentName(PACKAGE_TERMUX, "com.termux.app.api.FleetKioskActivity"));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(intent);
            } catch (Exception e) {
                Logger.logError(LOG_TAG, "Failed aggressive relaunch: " + e.getMessage());
            }
            
            Toast.makeText(this, "RE-LOCKING DASHBOARD", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onInterrupt() {
        Logger.logInfo(LOG_TAG, "Accessibility Service Interrupted");
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        Logger.logInfo(LOG_TAG, "Accessibility Watchdog Connected");
    }
}
