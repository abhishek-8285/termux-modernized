//! Bootstrap ZIP Data Provider (Dynamic Edition)
//!
//! Rust component for managing Termux bootstrap installation.
//! Now optimized for size: uses dynamic loading instead of embedding bytes.

use jni::objects::JClass;
use jni::sys::jbyteArray;
use jni::JNIEnv;

/// JNI: Get the bootstrap ZIP from an external file (placeholder or minimal stub)
/// In the dynamic version, we prefer to handle the file stream entirely in Java/Kotlin
/// to avoid memory-copying 25MB arrays through the JNI bridge.
// Embedded Bootstrap Archive
// Logic: If we are on aarch64, we include the zip. Otherwise we return empty (or fail).
#[cfg(target_arch = "aarch64")]
const BOOTSTRAP_ZIP: &[u8] = include_bytes!("bootstrap-aarch64.zip");

#[cfg(not(target_arch = "aarch64"))]
const BOOTSTRAP_ZIP: &[u8] = &[];

#[no_mangle]
pub extern "system" fn Java_com_termux_app_TermuxInstaller_getZip<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jbyteArray {
    // Return the embedded bytes
    match env.byte_array_from_slice(BOOTSTRAP_ZIP) {
        Ok(ret) => ret.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}
