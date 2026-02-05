package com.termux.app.api;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import com.termux.app.TermuxBrain;
import com.termux.app.audio.AudioCaptureService;
import com.termux.app.location.LocationService;
import com.termux.shared.logger.Logger;

import java.nio.charset.StandardCharsets;

public class RustTestReceiver extends BroadcastReceiver {
    private static final String LOG_TAG = "RustTestReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if ("com.termux.TEST_RUST".equals(intent.getAction())) {
            String command = intent.getStringExtra("command");
            String payload = intent.getStringExtra("payload");
            
            if (command != null) {
                handleCommand(context, command, payload);
                return;
            }
            
            // Default: Rust Brain processing
            if (payload == null) payload = "Default Ping";
            Logger.logInfo(LOG_TAG, "Rust Test: " + payload);
            
            try {
                byte[] inputData = payload.getBytes(StandardCharsets.UTF_8);
                String result = TermuxBrain.processCameraFrame(inputData);
                respond(context, "Rust: " + result);
            } catch (UnsatisfiedLinkError e) {
                respond(context, "Rust Error: " + e.getMessage());
            }
        }
    }
    
    private void handleCommand(Context context, String command, String payload) {
        String result;
        
        switch (command) {
            // ===== AUDIO =====
            case "AUDIO_START":
                result = AudioCaptureService.getInstance().start(context);
                break;
            case "AUDIO_STOP":
                result = AudioCaptureService.getInstance().stop();
                break;
                
            // ===== BACKGROUND SERVICE =====
            case "SERVICE_START":
                TermuxAPIService.start(context);
                result = "API Service starting...";
                writeResult(context, ".api_status", "STARTING");
                break;
            case "SERVICE_STOP":
                TermuxAPIService.stop(context);
                result = "API Service stopping...";
                writeResult(context, ".api_status", "STOPPING");
                break;
            case "SERVICE_STATUS":
                result = TermuxAPIService.isServiceRunning() ? "Service: RUNNING" : "Service: STOPPED";
                writeResult(context, ".api_status", result);
                break;
                
            case "FLEET_KIOSK":
                Intent kioskIntent = new Intent(context, FleetKioskActivity.class);
                kioskIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(kioskIntent);
                result = "Launching Fleet Kiosk...";
                break;
                
            // ===== LOCATION =====
            case "GPS_GET":
                Toast.makeText(context, "📍 Acquiring GPS...", Toast.LENGTH_SHORT).show();
                LocationService.getLocation(context, new LocationService.LocationCallback() {
                    @Override
                    public void onLocationReceived(double lat, double lon, float acc) {
                        String loc = String.format("%.6f,%.6f (±%.0fm)", lat, lon, acc);
                        respond(context, "GPS: " + loc);
                        writeResult(context, "gps.txt", String.format("%.6f,%.6f", lat, lon));
                    }
                    @Override
                    public void onError(String error) {
                        respond(context, "GPS Error: " + error);
                        writeResult(context, "gps.txt", "ERROR: " + error);
                    }
                });
                return;
                
            case "GPS_IP":
                Toast.makeText(context, "📍 IP lookup...", Toast.LENGTH_SHORT).show();
                LocationService.getLocationByIP(context, new LocationService.LocationCallback() {
                    @Override
                    public void onLocationReceived(double lat, double lon, float acc) {
                        String loc = String.format("%.6f,%.6f", lat, lon);
                        respond(context, "Location: " + loc);
                        writeResult(context, "location.txt", loc);
                    }
                    @Override
                    public void onError(String error) {
                        respond(context, "IP Error: " + error);
                        writeResult(context, "location.txt", "ERROR: " + error);
                    }
                });
                return;
                
            // ===== BATTERY =====
            case "BATTERY":
                result = DeviceAPIs.getBatteryInfo(context);
                writeResult(context, "battery.txt", result);
                break;
                
            // ===== VIBRATE =====
            case "VIBRATE":
                long ms = 500;
                if (payload != null) {
                    try { ms = Long.parseLong(payload); } catch (Exception ignored) {}
                }
                result = DeviceAPIs.vibrate(context, ms);
                break;
                
            // ===== FLASHLIGHT =====
            case "FLASH_ON":
                result = DeviceAPIs.toggleFlashlight(context, true);
                break;
            case "FLASH_OFF":
                result = DeviceAPIs.toggleFlashlight(context, false);
                break;
                
            // ===== CLIPBOARD =====
            case "CLIP_GET":
                result = DeviceAPIs.getClipboard(context);
                writeResult(context, "clipboard.txt", result);
                break;
            case "CLIP_SET":
                result = DeviceAPIs.setClipboard(context, payload != null ? payload : "");
                break;
                
            // ===== NETWORK =====
            case "WIFI":
                result = DeviceAPIs.getWifiInfo(context);
                writeResult(context, "wifi.txt", result);
                break;
            case "NETWORK":
                result = DeviceAPIs.getNetworkInfo(context);
                writeResult(context, "network.txt", result);
                break;
                
            // ===== TTS =====
            case "SPEAK":
                result = DeviceAPIs.speak(context, payload != null ? payload : "Hello from Termux");
                break;
                
            // ===== VOLUME =====
            case "VOLUME_GET":
                result = DeviceAPIs.getVolume(context);
                writeResult(context, "volume.txt", result);
                break;
            case "VOLUME_SET":
                int vol = 50;
                if (payload != null) {
                    try { vol = Integer.parseInt(payload); } catch (Exception ignored) {}
                }
                result = DeviceAPIs.setVolume(context, vol);
                break;
                
            // ===== BRIGHTNESS =====
            case "BRIGHTNESS":
                result = DeviceAPIs.getBrightness(context);
                writeResult(context, "brightness.txt", result);
                break;
                
            // ===== CAMERA =====
            case "PHOTO":
                String filename = payload != null ? payload : "photo.jpg";
                Toast.makeText(context, "📷 Taking photo...", Toast.LENGTH_SHORT).show();
                ExtendedAPIs.takePhoto(context, filename, new ExtendedAPIs.PhotoCallback() {
                    @Override
                    public void onPhotoTaken(String filePath) {
                        respond(context, "Photo: " + filePath);
                        writeResult(context, "photo.txt", filePath);
                    }
                    @Override
                    public void onError(String error) {
                        respond(context, "Photo Error: " + error);
                        writeResult(context, "photo.txt", "ERROR: " + error);
                    }
                });
                return;
                
            // ===== SMS =====
            case "SMS_SEND":
                if (payload == null || !payload.contains("|")) {
                    result = "Usage: --es payload \"phone|message\"";
                } else {
                    String[] parts = payload.split("\\|", 2);
                    result = ExtendedAPIs.sendSMS(context, parts[0], parts[1]);
                }
                break;
            case "SMS_LIST":
                int smsLimit = 10;
                if (payload != null) {
                    try { smsLimit = Integer.parseInt(payload); } catch (Exception ignored) {}
                }
                result = ExtendedAPIs.listSMS(context, smsLimit);
                writeResult(context, "sms.txt", result);
                break;
                
            // ===== CALL =====
            case "CALL":
                if (payload == null) {
                    result = "Usage: --es payload \"phone_number\"";
                } else {
                    result = ExtendedAPIs.makeCall(context, payload);
                }
                break;
            case "CALL_INFO":
                result = ExtendedAPIs.getCallInfo(context);
                writeResult(context, "call_info.txt", result);
                break;
                
            // ===== CONTACTS =====
            case "CONTACTS":
                int contactLimit = 50;
                if (payload != null) {
                    try { contactLimit = Integer.parseInt(payload); } catch (Exception ignored) {}
                }
                result = ExtendedAPIs.listContacts(context, contactLimit);
                writeResult(context, "contacts.txt", result);
                break;
                
            // ===== SENSORS =====
            case "SENSOR_LIST":
                result = SensorMediaAPIs.listSensors(context);
                writeResult(context, "sensors.txt", result);
                break;
            case "SENSOR_START":
                int sensorType = 1; // Accelerometer default
                if (payload != null) {
                    try { sensorType = Integer.parseInt(payload); } catch (Exception ignored) {}
                }
                result = SensorMediaAPIs.startSensor(context, sensorType);
                break;
            case "SENSOR_READ":
                int readType = 1;
                if (payload != null) {
                    try { readType = Integer.parseInt(payload); } catch (Exception ignored) {}
                }
                result = SensorMediaAPIs.readSensor(readType);
                writeResult(context, "sensor_data.txt", result);
                break;
            case "SENSOR_STOP":
                result = SensorMediaAPIs.stopSensor(context);
                break;
            case "SENSOR_TYPES":
                result = SensorMediaAPIs.getSensorTypes();
                break;
                
            // ===== NOTIFICATIONS =====
            case "NOTIFY":
                if (payload == null) {
                    result = "Usage: --es payload \"title|message\"";
                } else {
                    String[] parts = payload.split("\\|", 2);
                    String title = parts[0];
                    String msg = parts.length > 1 ? parts[1] : "";
                    result = SensorMediaAPIs.showNotification(context, title, msg, (int)(System.currentTimeMillis() % 10000));
                }
                break;
            case "NOTIFY_CANCEL":
                int notifyId = 0;
                if (payload != null) {
                    try { notifyId = Integer.parseInt(payload); } catch (Exception ignored) {}
                }
                result = SensorMediaAPIs.cancelNotification(context, notifyId);
                break;
            case "NOTIFY_CLEAR":
                result = SensorMediaAPIs.cancelAllNotifications(context);
                break;
                
            // ===== MEDIA =====
            case "MEDIA_PLAY":
                if (payload == null) {
                    result = "Usage: --es payload \"file_or_url\"";
                } else {
                    result = SensorMediaAPIs.playMedia(context, payload);
                }
                break;
            case "MEDIA_PAUSE":
                result = SensorMediaAPIs.pauseMedia();
                break;
            case "MEDIA_RESUME":
                result = SensorMediaAPIs.resumeMedia();
                break;
            case "MEDIA_STOP":
                result = SensorMediaAPIs.stopMedia();
                break;
            case "MEDIA_INFO":
                result = SensorMediaAPIs.getMediaInfo();
                writeResult(context, "media.txt", result);
                break;
                
            // ===== SHARE =====
            case "SHARE_TEXT":
                if (payload == null) {
                    result = "Usage: --es payload \"text to share\"";
                } else {
                    result = SensorMediaAPIs.shareText(context, payload, "Share from Termux");
                }
                break;
            case "SHARE_FILE":
                if (payload == null) {
                    result = "Usage: --es payload \"file_path\"";
                } else {
                    result = SensorMediaAPIs.shareFile(context, payload, null);
                }
                break;
                
            // ===== HELP =====
            case "HELP":
                result = "Commands: AUDIO_START, AUDIO_STOP, GPS_GET, GPS_IP, BATTERY, " +
                        "VIBRATE, FLASH_ON, FLASH_OFF, CLIP_GET, CLIP_SET, WIFI, NETWORK, " +
                        "SPEAK, VOLUME_GET, VOLUME_SET, BRIGHTNESS, PHOTO, SMS_SEND, SMS_LIST, " +
                        "CALL, CALL_INFO, CONTACTS, SENSOR_LIST, SENSOR_START, SENSOR_READ, " +
                        "SENSOR_STOP, NOTIFY, NOTIFY_CANCEL, MEDIA_PLAY, MEDIA_PAUSE, " +
                        "MEDIA_STOP, SHARE_TEXT, SHARE_FILE, SERVICE_START, SERVICE_STOP";
                writeResult(context, "help.txt", result);
                break;
                
            default:
                result = "Unknown: " + command + ". Use HELP.";
        }
        
        respond(context, result);
    }
    
    private void respond(Context context, String message) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
        Logger.logInfo(LOG_TAG, message);
    }
    
    private void writeResult(Context context, String filename, String content) {
        try {
            java.io.File home = new java.io.File("/data/data/com.termux/files/home");
            java.io.File file = new java.io.File(home, filename);
            java.io.FileWriter writer = new java.io.FileWriter(file);
            writer.write(content + "\n");
            writer.close();
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Write failed: " + e.getMessage());
        }
    }
}
