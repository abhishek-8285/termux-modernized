package com.termux.app;

public class TermuxBrain {
    // Load the "libtermux_native.so" library on startup
    static {
        System.loadLibrary("termux_native");
    }

    // Native methods implemented in Rust (src/lib.rs)
    public static native void init();
    public static native String processCameraFrame(byte[] data);
    public static native String startAudio();
    public static native String stopAudio();
}
