package com.termux.app.api;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import com.termux.R;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sensor, Notification, and Media APIs
 */
public class SensorMediaAPIs {
    private static final String LOG_TAG = "SensorMediaAPIs";
    private static final String NOTIFICATION_CHANNEL = "termux_notifications";
    
    private static SensorManager sensorManager;
    private static Map<Integer, float[]> sensorData = new HashMap<>();
    private static SensorEventListener sensorListener;
    private static MediaPlayer mediaPlayer;
    
    // ==================== SENSORS ====================
    public static String listSensors(Context context) {
        SensorManager sm = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return "Error: No sensor manager";
        
        List<Sensor> sensors = sm.getSensorList(Sensor.TYPE_ALL);
        StringBuilder result = new StringBuilder();
        
        for (Sensor sensor : sensors) {
            result.append(sensor.getType()).append("|")
                  .append(sensor.getName()).append("\n");
        }
        
        return result.length() > 0 ? result.toString() : "No sensors";
    }
    
    public static String startSensor(Context context, int sensorType) {
        TermuxAPIService service = TermuxAPIService.getInstance();
        if (service == null) {
            return "Error: API Service not running (start it first)";
        }
        
        service.startSensor(sensorType);
        return "Sensor " + sensorType + " requested";
    }
    
    public static String readSensor(int sensorType) {
        TermuxAPIService service = TermuxAPIService.getInstance();
        if (service == null) {
            return "Error: API Service not running";
        }
        
        float[] values = service.getSensorData(sensorType);
        if (values == null) {
            return "No data (wait for sensor event)";
        }
        
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) result.append(",");
            result.append(String.format("%.4f", values[i]));
        }
        return result.toString();
    }
    
    public static String stopSensor(Context context) {
        TermuxAPIService service = TermuxAPIService.getInstance();
        if (service != null) {
            service.stopSensors();
            return "Sensors stopped";
        }
        return "No active service";
    }
    
    // Common sensor types for reference
    public static String getSensorTypes() {
        return "1=Accelerometer, 2=Magnetic, 4=Gyroscope, 5=Light, 6=Pressure, 8=Proximity, 11=Gravity, 13=LinearAccel";
    }
    
    // ==================== NOTIFICATIONS ====================
    public static String showNotification(Context context, String title, String message, int id) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return "Error: No notification manager";
        
        // Create channel for Android O+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                NOTIFICATION_CHANNEL,
                "Termux Notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            );
            nm.createNotificationChannel(channel);
        }
        
        Notification notification = new NotificationCompat.Builder(context, NOTIFICATION_CHANNEL)
            .setContentTitle(title)
            .setContentText(message)
            .setSmallIcon(R.drawable.ic_service_notification)
            .setAutoCancel(true)
            .build();
        
        nm.notify(id, notification);
        return "Notification shown (ID: " + id + ")";
    }
    
    public static String cancelNotification(Context context, int id) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return "Error: No notification manager";
        
        nm.cancel(id);
        return "Notification " + id + " cancelled";
    }
    
    public static String cancelAllNotifications(Context context) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return "Error: No notification manager";
        
        nm.cancelAll();
        return "All notifications cancelled";
    }
    
    // ==================== MEDIA PLAYER ====================
    public static String playMedia(Context context, String path) {
        try {
            stopMedia();
            
            mediaPlayer = new MediaPlayer();
            
            if (path.startsWith("http")) {
                mediaPlayer.setDataSource(path);
            } else {
                File file = new File(path);
                if (!file.exists()) {
                    // Try home directory
                    file = new File("/data/data/com.termux/files/home", path);
                }
                if (!file.exists()) {
                    return "Error: File not found";
                }
                mediaPlayer.setDataSource(file.getAbsolutePath());
            }
            
            mediaPlayer.prepare();
            mediaPlayer.start();
            
            return "Playing: " + path + " (" + (mediaPlayer.getDuration() / 1000) + "s)";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
    
    public static String pauseMedia() {
        if (mediaPlayer != null && mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            return "Paused";
        }
        return "Not playing";
    }
    
    public static String resumeMedia() {
        if (mediaPlayer != null && !mediaPlayer.isPlaying()) {
            mediaPlayer.start();
            return "Resumed";
        }
        return "Already playing or no media";
    }
    
    public static String stopMedia() {
        if (mediaPlayer != null) {
            mediaPlayer.stop();
            mediaPlayer.release();
            mediaPlayer = null;
            return "Stopped";
        }
        return "No media playing";
    }
    
    public static String getMediaInfo() {
        if (mediaPlayer == null) {
            return "No media loaded";
        }
        
        int position = mediaPlayer.getCurrentPosition() / 1000;
        int duration = mediaPlayer.getDuration() / 1000;
        boolean playing = mediaPlayer.isPlaying();
        
        return String.format("%s %d/%ds", playing ? "Playing" : "Paused", position, duration);
    }
    
    // ==================== SHARE ====================
    public static String shareText(Context context, String text, String title) {
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_TEXT, text);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            
            Intent chooser = Intent.createChooser(intent, title != null ? title : "Share via");
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(chooser);
            
            return "Share dialog opened";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
    
    public static String shareFile(Context context, String filePath, String mimeType) {
        try {
            File file = new File(filePath);
            if (!file.exists()) {
                file = new File("/data/data/com.termux/files/home", filePath);
            }
            if (!file.exists()) {
                return "Error: File not found";
            }
            
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType(mimeType != null ? mimeType : "*/*");
            intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(file));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            
            Intent chooser = Intent.createChooser(intent, "Share file");
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(chooser);
            
            return "Share dialog opened for: " + file.getName();
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
}
