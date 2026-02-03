//! Audio Engine for Termux Call App
//!
//! Uses `cpal` to interface with AAudio/Oboe on Android.
//! Currently implements a simple "Microphone Monitor" that calculates RMS volume.

use cpal::traits::{DeviceTrait, HostTrait, StreamTrait};
use log::{info, error};
use std::sync::{Arc, Mutex};

pub struct AudioEngine {
    // We hold the stream in an Option so we can drop it to stop.
    stream: Option<cpal::Stream>,
}

// Global singleton pattern for JNI simplicity (similar to Logger)
static mut AUDIO_ENGINE: Option<AudioEngine> = None;

impl AudioEngine {
    fn new() -> Self {
        Self { stream: None }
    }

    pub fn start(&mut self) -> Result<(), String> {
        info!("AudioEngine: Starting...");

        let host = cpal::default_host();
        
        // Find default input device (microphone)
        let device = match host.default_input_device() {
            Some(d) => d,
            None => {
                let msg = "No input device available";
                error!("{}", msg);
                return Err(msg.to_string());
            }
        };

        info!("AudioEngine: Using Input Device: {}", device.name().unwrap_or("Unknown".into()));

        // Use default config
        let config: cpal::StreamConfig = match device.default_input_config() {
            Ok(c) => c.into(),
            Err(e) => {
                let msg = format!("Failed to get default input config: {}", e);
                error!("{}", msg);
                return Err(msg);
            }
        };

        info!("AudioEngine: Input Config: {:?}", config);

        // Define the callback
        let err_fn = |err| error!("Audio Stream Error: {}", err);
        
        let stream = match device.build_input_stream(
            &config,
            move |data: &[f32], _: &_| {
                // Process audio input here
                // For now, calculate simple RMS amplitude to prove it's working
                let mut sum_squares = 0.0;
                for &sample in data {
                    sum_squares += sample * sample;
                }
                let rms = (sum_squares / data.len() as f32).sqrt();
                
                // Log ALL input to verify stream is active (temporary debug)
                info!("Mic Input Level: {:.6} (samples: {})", rms, data.len());
            },
            err_fn,
            None // Timeout
        ) {
            Ok(s) => s,
            Err(e) => {
                let msg = format!("Failed to build input stream: {}", e);
                error!("{}", msg);
                return Err(msg);
            }
        };

        if let Err(e) = stream.play() {
            let msg = format!("Failed to start audio stream: {}", e);
            error!("{}", msg);
            return Err(msg);
        }

        self.stream = Some(stream);
        info!("AudioEngine: Started successfully!");
        Ok(())
    }

    pub fn stop(&mut self) {
        if self.stream.is_some() {
            info!("AudioEngine: Stopping...");
            // Dropping the stream stops it
            self.stream = None;
            info!("AudioEngine: Stopped.");
        }
    }
}

// Public Interface for JNI

pub fn start_audio_system() -> Result<String, String> {
    unsafe {
        if AUDIO_ENGINE.is_none() {
            AUDIO_ENGINE = Some(AudioEngine::new());
        }
        
        if let Some(engine) = AUDIO_ENGINE.as_mut() {
             match engine.start() {
                 Ok(_) => Ok("Audio Started".to_string()),
                 Err(e) => Err(e),
             }
        } else {
            Err("Failed to initialize AudioEngine singleton".to_string())
        }
    }
}

pub fn stop_audio_system() -> String {
    unsafe {
        if let Some(engine) = AUDIO_ENGINE.as_mut() {
            engine.stop();
            "Audio Stopped".to_string()
        } else {
            "Audio Engine was not running".to_string()
        }
    }
}
