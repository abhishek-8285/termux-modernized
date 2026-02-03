package com.termux.app.api;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;

import com.termux.shared.logger.Logger;

import java.util.Locale;

/**
 * Device APIs for Termux - Battery, Vibrate, Flashlight, Clipboard, WiFi, TTS, Volume
 */
public class DeviceAPIs {
    private static final String LOG_TAG = "DeviceAPIs";
    private static TextToSpeech tts;
    private static boolean ttsReady = false;
    private static CameraManager cameraManager;
    private static String cameraId;
    private static boolean flashOn = false;

    // ==================== BATTERY ====================
    public static String getBatteryInfo(Context context) {
        try {
            IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent batteryStatus = context.registerReceiver(null, filter);
            
            if (batteryStatus == null) return "Error: No battery info";
            
            int level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            int status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            int temp = batteryStatus.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
            
            float percent = level * 100 / (float) scale;
            String charging = (status == BatteryManager.BATTERY_STATUS_CHARGING || 
                              status == BatteryManager.BATTERY_STATUS_FULL) ? "charging" : "discharging";
            float tempC = temp / 10.0f;
            
            return String.format("%.0f%% (%s, %.1f°C)", percent, charging, tempC);
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    // ==================== VIBRATE ====================
    public static String vibrate(Context context, long milliseconds) {
        try {
            Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return "Error: No vibrator";
            }
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(milliseconds, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(milliseconds);
            }
            return "Vibrated " + milliseconds + "ms";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    // ==================== FLASHLIGHT ====================
    public static String toggleFlashlight(Context context, boolean on) {
        try {
            if (cameraManager == null) {
                cameraManager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
                String[] ids = cameraManager.getCameraIdList();
                for (String id : ids) {
                    if (cameraManager.getCameraCharacteristics(id)
                            .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE)) {
                        cameraId = id;
                        break;
                    }
                }
            }
            
            if (cameraId == null) return "Error: No flash found";
            
            cameraManager.setTorchMode(cameraId, on);
            flashOn = on;
            return "Flashlight " + (on ? "ON" : "OFF");
        } catch (CameraAccessException e) {
            return "Error: " + e.getMessage();
        }
    }

    // ==================== CLIPBOARD ====================
    public static String getClipboard(Context context) {
        try {
            ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null) return "Error: No clipboard";
            
            ClipData clip = clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return "(empty)";
            
            CharSequence text = clip.getItemAt(0).getText();
            return text != null ? text.toString() : "(no text)";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
    
    public static String setClipboard(Context context, String text) {
        try {
            ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null) return "Error: No clipboard";
            
            ClipData clip = ClipData.newPlainText("Termux", text);
            clipboard.setPrimaryClip(clip);
            return "Copied: " + (text.length() > 20 ? text.substring(0, 20) + "..." : text);
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    // ==================== WIFI INFO ====================
    public static String getWifiInfo(Context context) {
        try {
            WifiManager wifiManager = (WifiManager) context.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wifiManager == null) return "Error: No WiFi manager";
            
            if (!wifiManager.isWifiEnabled()) return "WiFi disabled";
            
            WifiInfo wifiInfo = wifiManager.getConnectionInfo();
            if (wifiInfo == null) return "Not connected";
            
            String ssid = wifiInfo.getSSID().replace("\"", "");
            int rssi = wifiInfo.getRssi();
            int speed = wifiInfo.getLinkSpeed();
            String ip = intToIp(wifiInfo.getIpAddress());
            
            return String.format("%s (IP: %s, %ddBm, %dMbps)", ssid, ip, rssi, speed);
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
    
    private static String intToIp(int ip) {
        return (ip & 0xFF) + "." + ((ip >> 8) & 0xFF) + "." + 
               ((ip >> 16) & 0xFF) + "." + ((ip >> 24) & 0xFF);
    }

    // ==================== NETWORK INFO ====================
    public static String getNetworkInfo(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "Error: No ConnectivityManager";
            
            Network network = cm.getActiveNetwork();
            if (network == null) return "No active network";
            
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            if (caps == null) return "No network capabilities";
            
            StringBuilder info = new StringBuilder();
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) info.append("WiFi ");
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) info.append("Mobile ");
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) info.append("Ethernet ");
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) info.append("(Internet)");
            
            return info.toString().trim();
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    // ==================== TEXT TO SPEECH ====================
    public static void initTTS(Context context) {
        if (tts == null) {
            tts = new TextToSpeech(context, status -> {
                if (status == TextToSpeech.SUCCESS) {
                    tts.setLanguage(Locale.US);
                    ttsReady = true;
                    Logger.logInfo(LOG_TAG, "TTS initialized");
                }
            });
        }
    }
    
    public static String speak(Context context, String text) {
        if (tts == null) {
            initTTS(context);
            // Give TTS time to initialize
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (ttsReady) {
                    tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "termux");
                }
            }, 500);
            return "TTS initializing...";
        }
        
        if (!ttsReady) return "TTS not ready";
        
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "termux");
        return "Speaking: " + (text.length() > 30 ? text.substring(0, 30) + "..." : text);
    }

    // ==================== VOLUME ====================
    public static String getVolume(Context context) {
        try {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) return "Error: No AudioManager";
            
            int media = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            int mediaMax = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int ring = audio.getStreamVolume(AudioManager.STREAM_RING);
            int ringMax = audio.getStreamMaxVolume(AudioManager.STREAM_RING);
            
            return String.format("Media: %d/%d, Ring: %d/%d", media, mediaMax, ring, ringMax);
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
    
    public static String setVolume(Context context, int percent) {
        try {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) return "Error: No AudioManager";
            
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int volume = (int) (max * percent / 100.0);
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0);
            
            return "Volume set to " + percent + "%";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    // ==================== BRIGHTNESS ====================
    public static String getBrightness(Context context) {
        try {
            int brightness = android.provider.Settings.System.getInt(
                context.getContentResolver(), 
                android.provider.Settings.System.SCREEN_BRIGHTNESS
            );
            int percent = brightness * 100 / 255;
            return "Brightness: " + percent + "%";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
}
