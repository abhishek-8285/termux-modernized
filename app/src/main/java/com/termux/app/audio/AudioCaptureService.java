package com.termux.app.audio;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.HandlerThread;

import androidx.core.app.ActivityCompat;

import com.termux.shared.logger.Logger;

/**
 * AudioCaptureService - Uses Android's AudioRecord API to capture microphone input.
 * This is more reliable than Rust's cpal on Android.
 * 
 * Audio data can be passed to Rust for processing via JNI.
 */
public class AudioCaptureService {
    private static final String LOG_TAG = "AudioCaptureService";
    
    private static final int SAMPLE_RATE = 44100;
    private static final int CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO;
    private static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;
    
    private AudioRecord audioRecord;
    private boolean isRecording = false;
    private HandlerThread recordingThread;
    private Handler recordingHandler;
    
    private static AudioCaptureService instance;
    
    public static synchronized AudioCaptureService getInstance() {
        if (instance == null) {
            instance = new AudioCaptureService();
        }
        return instance;
    }
    
    public String start(Context context) {
        if (isRecording) {
            return "Already recording";
        }
        
        // Check permission
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) 
                != PackageManager.PERMISSION_GRANTED) {
            return "Error: RECORD_AUDIO permission not granted";
        }
        
        int bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT);
        if (bufferSize == AudioRecord.ERROR || bufferSize == AudioRecord.ERROR_BAD_VALUE) {
            return "Error: Invalid buffer size";
        }
        
        try {
            audioRecord = new AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                bufferSize * 2
            );
            
            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                return "Error: AudioRecord failed to initialize";
            }
            
            // Start recording thread
            recordingThread = new HandlerThread("AudioRecordThread");
            recordingThread.start();
            recordingHandler = new Handler(recordingThread.getLooper());
            
            audioRecord.startRecording();
            isRecording = true;
            
            // Start reading audio data
            recordingHandler.post(new AudioReadRunnable(bufferSize));
            
            Logger.logInfo(LOG_TAG, "Audio capture started. Sample Rate: " + SAMPLE_RATE + ", Buffer: " + bufferSize);
            return "Audio Started (Java AudioRecord)";
            
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Failed to start audio: " + e.getMessage());
            return "Error: " + e.getMessage();
        }
    }
    
    public String stop() {
        if (!isRecording) {
            return "Not recording";
        }
        
        isRecording = false;
        
        if (audioRecord != null) {
            try {
                audioRecord.stop();
                audioRecord.release();
            } catch (Exception e) {
                Logger.logError(LOG_TAG, "Error stopping AudioRecord: " + e.getMessage());
            }
            audioRecord = null;
        }
        
        if (recordingThread != null) {
            recordingThread.quitSafely();
            recordingThread = null;
            recordingHandler = null;
        }
        
        Logger.logInfo(LOG_TAG, "Audio capture stopped.");
        return "Audio Stopped";
    }
    
    public boolean isRecording() {
        return isRecording;
    }
    
    private class AudioReadRunnable implements Runnable {
        private final int bufferSize;
        private final short[] audioBuffer;
        
        AudioReadRunnable(int bufferSize) {
            this.bufferSize = bufferSize;
            this.audioBuffer = new short[bufferSize];
        }
        
        @Override
        public void run() {
            if (!isRecording || audioRecord == null) return;
            
            int readResult = audioRecord.read(audioBuffer, 0, bufferSize);
            
            if (readResult > 0) {
                // Calculate RMS (volume level)
                double sum = 0;
                for (int i = 0; i < readResult; i++) {
                    sum += audioBuffer[i] * audioBuffer[i];
                }
                double rms = Math.sqrt(sum / readResult);
                double amplitude = rms / 32768.0; // Normalize to 0-1
                
                // Log periodically (every ~10 reads to avoid spam)
                if (Math.random() < 0.1) {
                    Logger.logInfo(LOG_TAG, String.format("Mic Level: %.4f (samples: %d)", amplitude, readResult));
                }
                
                // TODO: Pass audioBuffer to Rust for processing via JNI
                // byte[] bytes = shortsToBytes(audioBuffer);
                // TermuxBrain.processAudioFrame(bytes);
            }
            
            // Continue reading
            if (isRecording && recordingHandler != null) {
                recordingHandler.post(this);
            }
        }
    }
}
