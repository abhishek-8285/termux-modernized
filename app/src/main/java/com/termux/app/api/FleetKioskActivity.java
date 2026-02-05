package com.termux.app.api;

import android.app.Activity;
import android.app.AlertDialog;
import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.IntentFilter;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import android.os.UserManager;
import android.provider.Settings;

import android.app.admin.DevicePolicyManager;
import com.termux.R;
import com.termux.shared.logger.Logger;

/**
 * Main Kiosk Activity for Fleet Drivers.
 * Acts as a launcher and restricted interface.
 */
public class FleetKioskActivity extends Activity {
    private static final String LOG_TAG = "FleetKioskActivity";
    private static final String ADMIN_PIN = "1234"; // Should be configurable
    
    private TextView statusText;
    private TextView batteryText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_fleet_kiosk);

        statusText = findViewById(R.id.fleet_status);
        batteryText = findViewById(R.id.txt_battery);

        setupButtons();
        startBackgroundServices();
        startUIUpdates();
        hideSystemUI();
        
        // ULTIMATE LOCKDOWN: Lock Task Mode
        if (FleetAccessibilityService.isAdminMode(this)) {
            Logger.logInfo(LOG_TAG, "Running in ADMIN MODE - skipping lockdown");
            // Allow them to navigate, but don't finish() immediately so they can RE-LOCK later
            return;
        }

        try {
            DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
            if (dpm != null && dpm.isDeviceOwnerApp(getPackageName())) {
                Logger.logInfo(LOG_TAG, "Device Owner detected - enforcing hard lock");
                String[] packages = {getPackageName(), "com.google.android.apps.maps"};
                dpm.setLockTaskPackages(new android.content.ComponentName(this, FleetDeviceAdminReceiver.class), packages);
                
                IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
                filter.addCategory(Intent.CATEGORY_HOME);
                filter.addCategory(Intent.CATEGORY_DEFAULT);
                dpm.addPersistentPreferredActivity(new android.content.ComponentName(this, FleetDeviceAdminReceiver.class), filter, new android.content.ComponentName(this, FleetKioskActivity.class));
                
                android.content.ComponentName admin = new android.content.ComponentName(this, FleetDeviceAdminReceiver.class);
                dpm.addUserRestriction(admin, android.os.UserManager.DISALLOW_INSTALL_APPS);
                dpm.addUserRestriction(admin, android.os.UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES);
                dpm.addUserRestriction(admin, android.os.UserManager.DISALLOW_DEBUGGING_FEATURES);
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    dpm.setStatusBarDisabled(admin, true);
                }
                
                startLockTask();
                Logger.logInfo(LOG_TAG, "Started True LockTask Mode");
            } else {
                Logger.logInfo(LOG_TAG, "Not Device Owner - using basic pinning");
                startLockTask(); // Basic pinning fallback
            }
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Failed to start lock task: " + e.getMessage());
        }
    }

    private void startUIUpdates() {
        android.os.Handler handler = new android.os.Handler();
        handler.post(new Runnable() {
            @Override
            public void run() {
                updateUIFromStats();
                handler.postDelayed(this, 5000); // 5 seconds
            }
        });
    }

    private void updateUIFromStats() {
        try {
            java.io.File file = new java.io.File("/data/data/com.termux/files/home/.fleet_heartbeat");
            if (file.exists()) {
                java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(file));
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith("BATTERY=")) {
                        batteryText.setText("🔋 " + line.substring(8));
                    } else if (line.startsWith("LOCATION=")) {
                        TextView gpsText = findViewById(R.id.txt_gps);
                        gpsText.setText("📍 " + line.substring(9));
                    }
                }
                reader.close();
            }
        } catch (Exception ignored) {}
    }

    private void setupButtons() {
        findViewById(R.id.btn_available).setOnClickListener(v -> updateStatus("AVAILABLE", "#4CAF50"));
        findViewById(R.id.btn_on_trip).setOnClickListener(v -> updateStatus("ON TRIP", "#2196F3"));
        findViewById(R.id.btn_break).setOnClickListener(v -> updateStatus("BREAK", "#FF9800"));
        
        findViewById(R.id.btn_call_dispatch).setOnClickListener(v -> {
            // Trigger the CALL API
            Intent intent = new Intent("com.termux.TEST_RUST");
            intent.putExtra("command", "CALL");
            intent.putExtra("payload", "911"); // Replace with actual dispatch number
            sendBroadcast(intent);
            Toast.makeText(this, "Calling Dispatch...", Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.btn_navigate).setOnClickListener(v -> {
            try {
                Intent intent = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");
                if (intent != null) {
                    startActivity(intent);
                } else {
                    Toast.makeText(this, "Google Maps not found", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.btn_take_photo).setOnClickListener(v -> {
            // Launch Camera Activity directly for POD
            Intent intent = new Intent(this, TermuxCameraActivity.class);
            intent.putExtra("outputFile", "/data/data/com.termux/files/home/POD_" + System.currentTimeMillis() + ".jpg");
            startActivity(intent);
            Toast.makeText(this, "Opening Camera...", Toast.LENGTH_SHORT).show();
        });

        // Hidden exit button (Top Right)
        findViewById(R.id.admin_exit_hidden).setOnClickListener(v -> showAdminUnlockDialog());
    }

    private void updateStatus(String status, String color) {
        statusText.setText("Status: " + status);
        // Write to a shared file for the background service to read
        try {
            java.io.File home = new java.io.File("/data/data/com.termux/files/home");
            java.io.File file = new java.io.File(home, ".fleet_status");
            java.io.FileWriter writer = new java.io.FileWriter(file);
            writer.write(status + "\n");
            writer.close();
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Failed to write fleet status");
        }
        Toast.makeText(this, "Status updated: " + status, Toast.LENGTH_SHORT).show();
    }

    private void startBackgroundServices() {
        // Ensure our API service is running
        TermuxAPIService.start(this);
    }

    private void showAdminUnlockDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Admin Unlock");
        final EditText input = new EditText(this);
        input.setHint("Enter Admin PIN");
        builder.setView(input);

        builder.setPositiveButton("Unlock UI", (dialog, which) -> {
            if (input.getText().toString().equals(ADMIN_PIN)) {
                Logger.logInfo(LOG_TAG, "Admin unlocked kiosk - releasing all restrictions");
                try {
                    stopLockTask();
                    DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
                    if (dpm != null && dpm.isDeviceOwnerApp(getPackageName())) {
                        android.content.ComponentName admin = new android.content.ComponentName(FleetKioskActivity.this, FleetDeviceAdminReceiver.class);
                        dpm.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS);
                        dpm.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES);
                        dpm.clearUserRestriction(admin, UserManager.DISALLOW_DEBUGGING_FEATURES);
                        dpm.clearUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET);
                        dpm.clearUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT);
                        dpm.clearUserRestriction(admin, UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA);
                        dpm.clearUserRestriction(admin, UserManager.DISALLOW_SMS);
                        dpm.clearUserRestriction(admin, UserManager.DISALLOW_OUTGOING_CALLS);
                        
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                            dpm.setStatusBarDisabled(admin, false);
                        }
                        
                        // SOFT UNLOCK: Clear the "Preferred Home" status so user can pick their launcher
                        try {
                            dpm.clearPackagePersistentPreferredActivities(admin, getPackageName());
                            Logger.logInfo(LOG_TAG, "Persistent preferred activities cleared for 'Soft Unlock'");
                            
                            // Immediately open Home Settings so the admin can switch back to their real launcher
                            Intent homeIntent = new Intent(Settings.ACTION_HOME_SETTINGS);
                            homeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(homeIntent);
                            
                            Toast.makeText(this, "UNLOCKED: Please select your System Launcher", Toast.LENGTH_LONG).show();
                        } catch (Exception e) {
                            Logger.logError(LOG_TAG, "Failed to clear preferred home: " + e.getMessage());
                        }
                    }
                    FleetAccessibilityService.setAdminMode(this, true);
                } catch (Exception ignored) {}
                
                // DEFINITIVE UNLOCK: Disable the HOME alias so it's no longer a launcher
                try {
                    ComponentName homeAlias = new ComponentName(getPackageName(), "com.termux.app.api.FleetLauncherProxy");
                    getPackageManager().setComponentEnabledSetting(homeAlias,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP);
                    Logger.logInfo(LOG_TAG, "Fleet HOME Alias Disabled");
                } catch (Exception e) {
                    Logger.logError(LOG_TAG, "Failed to disable home alias: " + e.getMessage());
                }

                Toast.makeText(this, "Admin Mode Activated - Kiosk Unlocked", Toast.LENGTH_SHORT).show();
                
                // Force go to home settings or picker
                try {
                    Intent homeIntent = new Intent(Settings.ACTION_HOME_SETTINGS);
                    homeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(homeIntent);
                } catch (Exception ignored) {}
                
                finish(); // Exit the kiosk activity immediately
            } else {
                Toast.makeText(this, "Invalid PIN", Toast.LENGTH_SHORT).show();
            }
        });

        builder.setNegativeButton("Re-Lock Device", (dialog, which) -> {
            if (input.getText().toString().equals(ADMIN_PIN)) {
                FleetAccessibilityService.setAdminMode(this, false);
                try {
                    ComponentName homeAlias = new ComponentName(getPackageName(), "com.termux.app.api.FleetLauncherProxy");
                    getPackageManager().setComponentEnabledSetting(homeAlias,
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                            PackageManager.DONT_KILL_APP);
                } catch (Exception ignored) {}
                Toast.makeText(this, "Kiosk Re-Locked", Toast.LENGTH_SHORT).show();
                // Ensure LockTask is active
                try { startLockTask(); } catch (Exception ignored) {}
            }
        });

        builder.setNeutralButton("Launcher Settings", (dialog, which) -> {
            if (input.getText().toString().equals(ADMIN_PIN)) {
                FleetAccessibilityService.setAdminMode(this, true);
                Intent intent = new Intent(android.provider.Settings.ACTION_HOME_SETTINGS);
                startActivity(intent);
            } else {
                Toast.makeText(this, "Valid PIN required for settings", Toast.LENGTH_SHORT).show();
            }
        });

        builder.setNegativeButton("System Settings", (dialog, which) -> {
            if (input.getText().toString().equals(ADMIN_PIN)) {
                FleetAccessibilityService.setAdminMode(this, true);
                Intent intent = new Intent(android.provider.Settings.ACTION_SETTINGS);
                startActivity(intent);
            } else {
                Toast.makeText(this, "Valid PIN required for settings", Toast.LENGTH_SHORT).show();
            }
        });

        builder.setNeutralButton("Security Watchdog", (dialog, which) -> {
            if (input.getText().toString().equals(ADMIN_PIN)) {
                FleetAccessibilityService.setAdminMode(this, true);
                // Open Accessibility Settings to enable the watchdog
                Intent intent = new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
                startActivity(intent);
                Toast.makeText(this, "Enable 'Termux Accessibility' to lock device", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "Valid PIN required for settings", Toast.LENGTH_SHORT).show();
            }
        });
        
        builder.show();
    }

    private void hideSystemUI() {
        View decorView = getWindow().getDecorView();
        decorView.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemUI();
        }
    }

    @Override
    public void onBackPressed() {
        // Block back button in kiosk mode
        Toast.makeText(this, "Back button disabled in Kiosk Mode", Toast.LENGTH_SHORT).show();
    }
}
