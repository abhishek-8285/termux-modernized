//! Bootstrap Module
//!
//! Provides the bootstrap ZIP data to the Java layer.
//! This is a direct Rust replacement for `termux-bootstrap.c`.

use jni::objects::{JByteArray, JClass};
use jni::sys::jbyteArray;
use jni::JNIEnv;

/// The bootstrap ZIP blob is linked at build time.
/// This is populated by the build script from the downloaded bootstrap archives.
extern "C" {
    static blob: [u8; 0];
    static blob_size: i32;
}

/// JNI function: Returns the bootstrap ZIP as a byte array.
///
/// # Safety
/// This function is called from Java via JNI. The `blob` and `blob_size`
/// symbols are provided by the linker from the bootstrap object file.
#[no_mangle]
pub extern "system" fn Java_com_termux_app_TermuxInstaller_getZip<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jbyteArray {
    // Safety: blob and blob_size are linked from the bootstrap object
    let size = unsafe { blob_size as usize };
    let data = unsafe { std::slice::from_raw_parts(blob.as_ptr(), size) };

    // Create a new Java byte array and copy the data
    let result: JByteArray = match env.new_byte_array(size as i32) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };

    // Copy Rust bytes to Java byte array
    // Note: JNI expects i8 (jbyte), but our data is u8
    let data_i8: &[i8] = unsafe { std::mem::transmute(data) };

    if env.set_byte_array_region(&result, 0, data_i8).is_err() {
        return std::ptr::null_mut();
    }

    result.into_raw()
}
