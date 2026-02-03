use jni::JNIEnv;
use jni::objects::{JClass, JString, JByteArray};
use jni::sys::{jstring};
use log::{info, LevelFilter};
use android_logger::Config;

// Restore the core modules so they are compiled into the library!
pub mod terminal;
pub mod local_socket;
pub mod bootstrap;
pub mod audio;

// ... (previous helper functions)

#[no_mangle]
pub extern "system" fn Java_com_termux_app_TermuxBrain_startAudio<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let result = match audio::start_audio_system() {
        Ok(msg) => msg,
        Err(e) => format!("Error: {}", e),
    };
    
    env.new_string(result).expect("Couldn't create java string").into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_termux_app_TermuxBrain_stopAudio<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let result = audio::stop_audio_system();
    env.new_string(result).expect("Couldn't create java string").into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_termux_app_TermuxBrain_init(
    _env: JNIEnv,
    _class: JClass,
) {
    android_logger::init_once(
        Config::default().with_max_level(LevelFilter::Info).with_tag("TermuxRustBrain"),
    );
    info!("🦀 Rust Brain Initialized! Memory Safe and Blazingly Fast.");
}

#[no_mangle]
pub extern "system" fn Java_com_termux_app_TermuxBrain_processCameraFrame<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    input: JByteArray<'local>,
) -> jstring {
    // 1. Convert Java byte[] to Rust Vec<u8>
    let _input_data = env.convert_byte_array(&input).unwrap_or(vec![]);
    
    // 2. DO HEAVY PROCESSING HERE
    let size = _input_data.len();
    info!("🦀 Received frame of size: {} bytes. Processing in Rust...", size);

    // 3. Return result to Java
    let output = format!("Processed {} bytes via Rust!", size);
    let output_ptr = env.new_string(output).expect("Couldn't create java string!");
    
    // Return raw pointer to Java
    output_ptr.into_raw()
}
