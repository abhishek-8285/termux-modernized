package com.termux.app.api;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.termux.shared.logger.Logger;

/**
 * Boot receiver to auto-start Termux API Service on device boot.
 * This ensures APIs are always available without manual intervention.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String LOG_TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) ||
            Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action) ||
            "android.intent.action.QUICKBOOT_POWERON".equals(action) ||
            "com.htc.intent.action.QUICKBOOT_POWERON".equals(action)) {
            
            Logger.logInfo(LOG_TAG, "Boot completed - starting Termux API Service");
            
            // Start the background API service
            TermuxAPIService.start(context);
            
            // Write status
            try {
                java.io.File home = new java.io.File("/data/data/com.termux/files/home");
                java.io.File file = new java.io.File(home, ".api_status");
                java.io.FileWriter writer = new java.io.FileWriter(file);
                writer.write("STARTED_ON_BOOT\n");
                writer.close();
            } catch (Exception e) {
                Logger.logError(LOG_TAG, "Failed to write status: " + e.getMessage());
            }
        }
    }
}
