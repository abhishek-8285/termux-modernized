package com.termux.app.api;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.provider.ContactsContract;
import android.provider.Telephony;
import android.telephony.SmsManager;
import android.telephony.TelephonyManager;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;

import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Extended Device APIs - Camera, SMS, Call, Contacts
 */
public class ExtendedAPIs {
    private static final String LOG_TAG = "ExtendedAPIs";
    
    // ==================== CAMERA ====================
    public interface PhotoCallback {
        void onPhotoTaken(String filePath);
        void onError(String error);
    }
    
    public static void takePhoto(Context context, String filename, PhotoCallback callback) {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.CAMERA) 
                != PackageManager.PERMISSION_GRANTED) {
            callback.onError("Camera permission denied");
            return;
        }
        
        File outputFile = new File("/data/data/com.termux/files/home", 
            filename != null ? filename : "photo_" + System.currentTimeMillis() + ".jpg");
            
        Intent intent = new Intent(context, TermuxCameraActivity.class);
        intent.putExtra("outputFile", outputFile.getAbsolutePath());
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
        
        callback.onPhotoTaken("Initiating capture (activity launching)...");
    }
    
    // ==================== SMS ====================
    public static String sendSMS(Context context, String phone, String message) {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) 
                != PackageManager.PERMISSION_GRANTED) {
            return "Error: SMS permission denied";
        }
        
        try {
            SmsManager smsManager = SmsManager.getDefault();
            smsManager.sendTextMessage(phone, null, message, null, null);
            return "SMS sent to " + phone;
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
    
    public static String listSMS(Context context, int limit) {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) 
                != PackageManager.PERMISSION_GRANTED) {
            return "Error: SMS read permission denied";
        }
        
        StringBuilder result = new StringBuilder();
        try {
            Cursor cursor = context.getContentResolver().query(
                Telephony.Sms.CONTENT_URI,
                new String[]{Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE},
                null, null, Telephony.Sms.DATE + " DESC"
            );
            
            if (cursor != null) {
                int count = 0;
                while (cursor.moveToNext() && count < limit) {
                    String address = cursor.getString(0);
                    String body = cursor.getString(1);
                    long date = cursor.getLong(2);
                    int type = cursor.getInt(3);
                    
                    String typeStr = type == Telephony.Sms.MESSAGE_TYPE_INBOX ? "IN" : "OUT";
                    result.append(typeStr).append("|").append(address).append("|")
                          .append(body.substring(0, Math.min(50, body.length()))).append("\n");
                    count++;
                }
                cursor.close();
            }
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
        
        return result.length() > 0 ? result.toString() : "No messages";
    }
    
    // ==================== CALL ====================
    public static String makeCall(Context context, String phone) {
        try {
            Intent intent = new Intent(Intent.ACTION_CALL);
            intent.setData(Uri.parse("tel:" + phone));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return "Calling " + phone;
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
    
    public static String getCallInfo(Context context) {
        try {
            TelephonyManager tm = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm == null) return "Error: No telephony";
            
            StringBuilder info = new StringBuilder();
            info.append("Network: ").append(tm.getNetworkOperatorName()).append("\n");
            info.append("SIM: ").append(tm.getSimState() == TelephonyManager.SIM_STATE_READY ? "Ready" : "Not Ready");
            
            // Network type requires permission - skip if not granted
            if (ActivityCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) 
                    == PackageManager.PERMISSION_GRANTED) {
                try {
                    info.append("\nType: ").append(getNetworkType(tm.getDataNetworkType()));
                } catch (SecurityException e) {
                    info.append("\nType: (Permission Denied by System)");
                    Logger.logError(LOG_TAG, "SecurityException despite checkSelfPermission: " + e.getMessage());
                } catch (Exception e) {
                    info.append("\nType: Unknown (Error)");
                }
            } else {
                info.append("\nType: (Need READ_PHONE_STATE permission)");
            }
            
            return info.toString();
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
    
    private static String getNetworkType(int type) {
        switch (type) {
            case TelephonyManager.NETWORK_TYPE_LTE: return "4G LTE";
            case TelephonyManager.NETWORK_TYPE_NR: return "5G";
            case TelephonyManager.NETWORK_TYPE_HSDPA:
            case TelephonyManager.NETWORK_TYPE_HSPA: return "3G";
            case TelephonyManager.NETWORK_TYPE_EDGE:
            case TelephonyManager.NETWORK_TYPE_GPRS: return "2G";
            default: return "Unknown";
        }
    }
    
    // ==================== CONTACTS ====================
    public static String listContacts(Context context, int limit) {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) 
                != PackageManager.PERMISSION_GRANTED) {
            return "Error: Contacts permission denied";
        }
        
        StringBuilder result = new StringBuilder();
        try {
            Cursor cursor = context.getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                },
                null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            );
            
            if (cursor != null) {
                int count = 0;
                while (cursor.moveToNext() && count < limit) {
                    String name = cursor.getString(0);
                    String number = cursor.getString(1);
                    result.append(name).append("|").append(number).append("\n");
                    count++;
                }
                cursor.close();
            }
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
        
        return result.length() > 0 ? result.toString() : "No contacts";
    }
}
