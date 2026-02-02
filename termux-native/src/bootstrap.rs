//! Bootstrap ZIP Data Provider
//!
//! Rust replacement for termux-bootstrap.c and termux-bootstrap-zip.S
//! Embeds architecture-specific bootstrap ZIPs into the library.

use jni::objects::JClass;
use jni::sys::jbyteArray;
use jni::JNIEnv;

// Select the correct bootstrap ZIP at compile time based on target architecture
#[cfg(target_arch = "aarch64")]
const BOOTSTRAP_ZIP: &[u8] = include_bytes!("../../app/src/main/cpp/bootstrap-aarch64.zip");

#[cfg(target_arch = "arm")]
const BOOTSTRAP_ZIP: &[u8] = include_bytes!("../../app/src/main/cpp/bootstrap-arm.zip");

#[cfg(target_arch = "x86")]
const BOOTSTRAP_ZIP: &[u8] = include_bytes!("../../app/src/main/cpp/bootstrap-i686.zip");

#[cfg(target_arch = "x86_64")]
const BOOTSTRAP_ZIP: &[u8] = include_bytes!("../../app/src/main/cpp/bootstrap-x86_64.zip");

#[cfg(not(any(target_arch = "aarch64", target_arch = "arm", target_arch = "x86", target_arch = "x86_64")))]
const BOOTSTRAP_ZIP: &[u8] = &[];

/// JNI: Get the embedded bootstrap ZIP as a byte array
#[no_mangle]
pub extern "system" fn Java_com_termux_app_TermuxInstaller_getZip<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jbyteArray {
    // Create direct byte array from embedded data
    match env.byte_array_from_slice(BOOTSTRAP_ZIP) {
        Ok(ret) => ret.into_raw(),
        Err(_) => {
            // In case of error (unlikely), return null or handle appropriately
            // JNIEnv::byte_array_from_slice should only fail on OOM or array size limits
            std::ptr::null_mut()
        }
    }
}
