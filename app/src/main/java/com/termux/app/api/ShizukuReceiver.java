package com.termux.app.api;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import com.termux.shared.logger.Logger;

/**
 * Broadcast receiver to execute commands via Shizuku.
 * Usage: am broadcast -a com.termux.execute_shizuku --esa cmd "settings,get,secure,android_id"
 */
public class ShizukuReceiver extends BroadcastReceiver {
    private static final String LOG_TAG = "ShizukuReceiver";
    private static final String ACTION_EXECUTE_SHIZUKU = "com.termux.execute_shizuku";
    private static final String EXTRA_CMD = "cmd";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!ACTION_EXECUTE_SHIZUKU.equals(intent.getAction())) {
            return;
        }

        String[] command = intent.getStringArrayExtra(EXTRA_CMD);
        if (command == null || command.length == 0) {
            Logger.logWarn(LOG_TAG, "No command provided in broadcast");
            return;
        }

        Logger.logInfo(LOG_TAG, "Received Shizuku execution broadcast");

        if (!ShizukuHelper.isAvailable()) {
            Logger.logError(LOG_TAG, "Shizuku is not available");
            return;
        }

        if (!ShizukuHelper.hasPermission()) {
            Logger.logError(LOG_TAG, "Shizuku permission not granted");
            return;
        }

        // Run command in a separate thread to avoid blocking the receiver
        new Thread(() -> {
            java.lang.Process process = ShizukuHelper.runShellCommand(command);
            if (process != null) {
                try {
                    int exitCode = process.waitFor();
                    Logger.logInfo(LOG_TAG, "Shizuku command finished with exit code: " + exitCode);
                } catch (InterruptedException e) {
                    Logger.logError(LOG_TAG, "Shizuku command interrupted: " + e.getMessage());
                }
            }
        }).start();
    }
}
