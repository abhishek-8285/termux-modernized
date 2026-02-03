package com.termux.app.api;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;

import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Transparent activity to capture photo while overcoming background restrictions.
 */
public class TermuxCameraActivity extends Activity {
    private static final String LOG_TAG = "TermuxCameraActivity";
    private String outputFile;
    private CameraDevice cameraDevice;
    private HandlerThread handlerThread;
    private Handler handler;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        // Hide activity
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, 
                           WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, 
                           WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        
        WindowManager.LayoutParams params = getWindow().getAttributes();
        params.alpha = 0.0f;
        getWindow().setAttributes(params);

        outputFile = getIntent().getStringExtra("outputFile");
        if (outputFile == null) {
            outputFile = "/data/data/com.termux/files/home/photo_" + System.currentTimeMillis() + ".jpg";
        }

        takePhoto();
    }

    private void takePhoto() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            finishWithResult("Error: Camera permission denied");
            return;
        }

        CameraManager manager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        try {
            String cameraId = manager.getCameraIdList()[0];
            handlerThread = new HandlerThread("CameraBackground");
            handlerThread.start();
            handler = new Handler(handlerThread.getLooper());

            ImageReader reader = ImageReader.newInstance(1920, 1080, ImageFormat.JPEG, 1);
            reader.setOnImageAvailableListener(this::onImageAvailable, handler);

            manager.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(@NonNull CameraDevice camera) {
                    cameraDevice = camera;
                    captureStillImage(reader);
                }

                @Override
                public void onDisconnected(@NonNull CameraDevice camera) {
                    camera.close();
                }

                @Override
                public void onError(@NonNull CameraDevice camera, int error) {
                    finishWithResult("Error: Camera device error " + error);
                }
            }, handler);

        } catch (Exception e) {
            finishWithResult("Error: " + e.getMessage());
        }
    }

    private void captureStillImage(ImageReader reader) {
        try {
            CaptureRequest.Builder builder = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            builder.addTarget(reader.getSurface());
            builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);

            cameraDevice.createCaptureSession(Arrays.asList(reader.getSurface()), new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(@NonNull CameraCaptureSession session) {
                    try {
                        session.capture(builder.build(), null, handler);
                    } catch (CameraAccessException e) {
                        finishWithResult("Error: Capture failed");
                    }
                }

                @Override
                public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                    finishWithResult("Error: Session configuration failed");
                }
            }, handler);
        } catch (CameraAccessException e) {
            finishWithResult("Error: " + e.getMessage());
        }
    }

    private void onImageAvailable(ImageReader reader) {
        try (Image image = reader.acquireLatestImage()) {
            ByteBuffer buffer = image.getPlanes()[0].getBuffer();
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            
            try (FileOutputStream output = new FileOutputStream(outputFile)) {
                output.write(bytes);
                finishWithResult("Photo saved: " + outputFile);
            } catch (Exception e) {
                finishWithResult("Error saving photo: " + e.getMessage());
            }
        }
    }

    private void finishWithResult(String result) {
        Logger.logInfo(LOG_TAG, result);
        
        // Broadcast result back
        Intent intent = new Intent("com.termux.CAMERA_RESULT");
        intent.putExtra("result", result);
        sendBroadcast(intent);

        if (cameraDevice != null) cameraDevice.close();
        if (handlerThread != null) handlerThread.quitSafely();
        finish();
    }
}
