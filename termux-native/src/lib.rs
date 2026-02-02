//! Termux Native Library
//!
//! This crate provides safe Rust implementations of native components
//! for the Termux Android application.
//!
//! ## Modules
//! - `bootstrap` - Bootstrap ZIP data provider (replaces termux-bootstrap.c)
//! - `terminal` - PTY/subprocess management (replaces termux.c)
//! - `local_socket` - Unix domain socket operations (replaces local-socket.cpp)

// mod bootstrap;
mod terminal;
mod local_socket;

// pub use bootstrap::*;
pub use terminal::*;
pub use local_socket::*;

use android_logger::Config;
use log::LevelFilter;

/// Initialize Android logger for native code
#[no_mangle]
pub extern "system" fn JNI_OnLoad(
    vm: jni::JavaVM,
    _reserved: *mut std::ffi::c_void,
) -> jni::sys::jint {
    // Initialize Android logger
    android_logger::init_once(
        Config::default()
            .with_max_level(LevelFilter::Debug)
            .with_tag("termux-native"),
    );

    log::info!("termux-native library loaded");
    
    jni::sys::JNI_VERSION_1_6
}
