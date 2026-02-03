package com.termux.app.api;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.shared.logger.Logger;

import java.util.HashMap;
import java.util.Map;

/**
 * Background service that keeps Termux APIs running persistently.
 */
public class TermuxAPIService extends Service implements SensorEventListener {
    private static final String LOG_TAG = "TermuxAPIService";
    private static final String CHANNEL_ID = "termux_api_channel";
    private static final int NOTIFICATION_ID = 2001;
    
    private static TermuxAPIService instance;
    private boolean isRunning = false;
    
    private SensorManager sensorManager;
    private Map<Integer, float[]> sensorData = new HashMap<>();

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        createNotificationChannel();
        Logger.logInfo(LOG_TAG, "API Service created");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getStringExtra("action") : null;
        
        if ("STOP".equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        
        // Start as foreground service
        startForeground(NOTIFICATION_ID, createNotification());
        isRunning = true;
        Logger.logInfo(LOG_TAG, "API Service started in foreground");
        
        // Write status file
        writeStatus("RUNNING");
        
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        instance = null;
        writeStatus("STOPPED");
        Logger.logInfo(LOG_TAG, "API Service destroyed");
        
        // Restart the service if it was killed
        Intent restartIntent = new Intent(this, TermuxAPIService.class);
        restartIntent.putExtra("action", "START");
        startService(restartIntent);
        
        super.onDestroy();
    }
    
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Restart when user swipes away the app
        Logger.logInfo(LOG_TAG, "Task removed - restarting service");
        Intent restartIntent = new Intent(this, TermuxAPIService.class);
        restartIntent.putExtra("action", "START");
        startService(restartIntent);
        super.onTaskRemoved(rootIntent);
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "Termux API Service",
                NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Background service for Termux APIs");
            channel.setShowBadge(false);
            
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification createNotification() {
        Intent notificationIntent = new Intent(this, TermuxActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Termux API")
            .setContentText("APIs running in background")
            .setSmallIcon(R.drawable.ic_service_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build();
    }

    private void writeStatus(String status) {
        try {
            java.io.File home = new java.io.File("/data/data/com.termux/files/home");
            java.io.File file = new java.io.File(home, ".api_status");
            java.io.FileWriter writer = new java.io.FileWriter(file);
            writer.write(status + "\n");
            writer.close();
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Failed to write status: " + e.getMessage());
        }
    }

    public static boolean isServiceRunning() {
        return instance != null && instance.isRunning;
    }

    public static TermuxAPIService getInstance() {
        return instance;
    }

    // ===== SENSOR METHODS =====
    public void startSensor(int sensorType) {
        if (sensorManager == null) {
            sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        }
        Sensor sensor = sensorManager.getDefaultSensor(sensorType);
        if (sensor != null) {
            sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL);
            Logger.logInfo(LOG_TAG, "Registered sensor: " + sensor.getName());
        }
    }

    public void stopSensors() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
            sensorData.clear();
            Logger.logInfo(LOG_TAG, "Unregistered all sensors");
        }
    }

    public float[] getSensorData(int sensorType) {
        return sensorData.get(sensorType);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        sensorData.put(event.sensor.getType(), event.values.clone());
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    public static void start(Context context) {
        Intent intent = new Intent(context, TermuxAPIService.class);
        intent.putExtra("action", "START");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context) {
        Intent intent = new Intent(context, TermuxAPIService.class);
        intent.putExtra("action", "STOP");
        context.startService(intent);
    }
}
