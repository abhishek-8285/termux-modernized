package com.termux.app.api;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.app.admin.DevicePolicyManager;
import android.os.UserManager;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.termux.shared.logger.Logger;

/**
 * Receiver for Device Administration events.
 * Crucial for preventing uninstallation and enforcing kiosk policies.
 */
public class FleetDeviceAdminReceiver extends DeviceAdminReceiver {
    private static final String LOG_TAG = "FleetDeviceAdminReceiver";

    @Override
    public void onEnabled(@NonNull Context context, @NonNull Intent intent) {
        super.onEnabled(context, intent);
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm != null && dpm.isDeviceOwnerApp(context.getPackageName())) {
            // 1. Prevent App Installation
            dpm.addUserRestriction(getWho(context), UserManager.DISALLOW_INSTALL_APPS);
            dpm.addUserRestriction(getWho(context), UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES);
            
            // 2. Prevent Factory Reset & Safe Boot (So they can't wipe the lock)
            dpm.addUserRestriction(getWho(context), UserManager.DISALLOW_FACTORY_RESET);
            dpm.addUserRestriction(getWho(context), UserManager.DISALLOW_SAFE_BOOT);
            
            // 4. Block ADB / USB Debugging (Safer side block)
            dpm.addUserRestriction(getWho(context), UserManager.DISALLOW_DEBUGGING_FEATURES);
            
            // 5. Disable Status Bar (Bridges the "pull down" gap)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                dpm.setStatusBarDisabled(getWho(context), true);
            }
            
            Logger.logInfo(LOG_TAG, "Device Owner Policies Applied");
        }
        Toast.makeText(context, "Fleet Protection: MAXIMUM LOCKDOWN", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDisabled(@NonNull Context context, @NonNull Intent intent) {
        super.onDisabled(context, intent);
        Logger.logInfo(LOG_TAG, "Device Admin Disabled - Security Alert!");
        Toast.makeText(context, "Fleet Protection Disabled!", Toast.LENGTH_LONG).show();
    }
}
