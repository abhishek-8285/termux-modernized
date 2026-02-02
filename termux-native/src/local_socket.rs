//! Local Socket Module
//!
//! Rust replacement for termux-shared/src/main/cpp/local-socket.cpp
//! Provides Unix domain socket operations with JNI bindings.

use jni::objects::{JByteArray, JClass, JObject, JString};
use jni::sys::{jint, jlong, jobject};
use jni::JNIEnv;
use log::{error, warn};
use std::ffi::CString;
use std::os::unix::io::RawFd;
use std::ptr;
use std::time::{SystemTime, UNIX_EPOCH};

const LOG_TAG: &str = "local-socket";

/// Get formatted error message with title
fn get_title_message(title: Option<&str>, msg: &str) -> String {
    match title {
        Some(t) => format!("{}: {}", t, msg),
        None => msg.to_string(),
    }
}

/// Log an error message
fn log_error(msg: &str) {
    error!(target: LOG_TAG, "{}", msg);
}

/// Log a warning message  
fn log_warn(msg: &str) {
    warn!(target: LOG_TAG, "{}", msg);
}

/// Get JNI title string as Rust Option<String>
fn get_title(env: &mut JNIEnv, title: &JString) -> Option<String> {
    if title.is_null() {
        return None;
    }
    env.get_string(title).ok().map(|s| s.into())
}

/// Create a JniResult object to return to Java
fn create_jni_result(
    env: &mut JNIEnv,
    title: Option<&str>,
    retval: jint,
    errno_val: jint,
    errmsg: &str,
    int_data: jint,
) -> jobject {
    let class = match env.find_class("com/termux/shared/jni/models/JniResult") {
        Ok(c) => c,
        Err(_) => {
            log_error(&get_title_message(title, "Failed to find JniResult class"));
            return ptr::null_mut();
        }
    };

    let constructor = match env.get_method_id(&class, "<init>", "(IILjava/lang/String;I)V") {
        Ok(m) => m,
        Err(_) => {
            log_error(&get_title_message(title, "Failed to get JniResult constructor"));
            return ptr::null_mut();
        }
    };

    let full_errmsg = if errmsg.is_empty() {
        String::new()
    } else {
        get_title_message(title, errmsg)
    };

    let errmsg_jstring = match env.new_string(&full_errmsg) {
        Ok(s) => s,
        Err(_) => return ptr::null_mut(),
    };

    let obj = unsafe {
        env.new_object_unchecked(
            &class,
            constructor,
            &[
                jni::objects::JValue::Int(retval).as_jni(),
                jni::objects::JValue::Int(errno_val).as_jni(),
                jni::objects::JValue::Object(&errmsg_jstring).as_jni(),
                jni::objects::JValue::Int(int_data).as_jni(),
            ],
        )
    };

    match obj {
        Ok(o) => o.into_raw(),
        Err(_) => ptr::null_mut(),
    }
}

/// Create success JniResult with int data
fn jni_result_success(env: &mut JNIEnv, title: Option<&str>, int_data: jint) -> jobject {
    create_jni_result(env, title, 0, 0, "", int_data)
}

/// Create success JniResult
fn jni_result_ok(env: &mut JNIEnv, title: Option<&str>) -> jobject {
    create_jni_result(env, title, 0, 0, "", 0)
}

/// Create error JniResult with errno
fn jni_result_errno(env: &mut JNIEnv, title: Option<&str>, prefix: &str) -> jobject {
    let errno_val = std::io::Error::last_os_error().raw_os_error().unwrap_or(0);
    let errmsg = format!("{}: {}", prefix, std::io::Error::from_raw_os_error(errno_val));
    create_jni_result(env, title, -1, errno_val as jint, &errmsg, 0)
}

/// Create error JniResult with custom message
fn jni_result_error(env: &mut JNIEnv, title: Option<&str>, msg: &str) -> jobject {
    create_jni_result(env, title, -1, 0, msg, 0)
}

/// Get current time in milliseconds
fn current_time_millis() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

/// JNI: Create a Unix domain server socket
#[no_mangle]
pub extern "system" fn Java_com_termux_shared_net_socket_local_LocalSocketManager_createServerSocketNative<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    log_title: JString<'local>,
    path_array: JByteArray<'local>,
    backlog: jint,
) -> jobject {
    let title = get_title(&mut env, &log_title);
    let title_ref = title.as_deref();

    // Validate backlog
    if backlog < 1 || backlog > 500 {
        return jni_result_error(&mut env, title_ref, 
            &format!("createServerSocketNative(): Backlog \"{}\" is not between 1-500", backlog));
    }

    // Create socket
    let fd = unsafe { libc::socket(libc::AF_UNIX, libc::SOCK_STREAM, 0) };
    if fd == -1 {
        return jni_result_errno(&mut env, title_ref, "createServerSocketNative(): Create local socket failed");
    }

    // Get path bytes
    let path_len = match env.get_array_length(&path_array) {
        Ok(len) => len as usize,
        Err(_) => {
            unsafe { libc::close(fd) };
            return jni_result_error(&mut env, title_ref, "createServerSocketNative(): Failed to get path length");
        }
    };

    if path_len >= 108 {
        unsafe { libc::close(fd) };
        return jni_result_error(&mut env, title_ref, "createServerSocketNative(): Path passed is too long");
    }

    let mut path_bytes = vec![0i8; path_len];
    if env.get_byte_array_region(&path_array, 0, &mut path_bytes).is_err() {
        unsafe { libc::close(fd) };
        return jni_result_error(&mut env, title_ref, "createServerSocketNative(): Failed to get path bytes");
    }

    // Build sockaddr_un
    let mut addr: libc::sockaddr_un = unsafe { std::mem::zeroed() };
    addr.sun_family = libc::AF_UNIX as u16;
    unsafe {
        // Convert i8 bytes to c_char for sun_path
        let src = path_bytes.as_ptr() as *const libc::c_char;
        let dst = addr.sun_path.as_mut_ptr();
        ptr::copy_nonoverlapping(src, dst, path_len);
    }

    // Bind
    let addr_ptr = &addr as *const libc::sockaddr_un as *const libc::sockaddr;
    if unsafe { libc::bind(fd, addr_ptr, std::mem::size_of::<libc::sockaddr_un>() as libc::socklen_t) } == -1 {
        let result = jni_result_errno(&mut env, title_ref, 
            &format!("createServerSocketNative(): Bind to local socket with fd {} failed", fd));
        unsafe { libc::close(fd) };
        return result;
    }

    // Listen
    if unsafe { libc::listen(fd, backlog) } == -1 {
        let result = jni_result_errno(&mut env, title_ref,
            &format!("createServerSocketNative(): Listen on local socket with fd {} failed", fd));
        unsafe { libc::close(fd) };
        return result;
    }

    jni_result_success(&mut env, title_ref, fd)
}

/// JNI: Close a socket
#[no_mangle]
pub extern "system" fn Java_com_termux_shared_net_socket_local_LocalSocketManager_closeSocketNative<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    log_title: JString<'local>,
    fd: jint,
) -> jobject {
    let title = get_title(&mut env, &log_title);
    let title_ref = title.as_deref();

    if fd < 0 {
        return jni_result_error(&mut env, title_ref, 
            &format!("closeSocketNative(): Invalid fd \"{}\" passed", fd));
    }

    if unsafe { libc::close(fd) } == -1 {
        return jni_result_errno(&mut env, title_ref, 
            &format!("closeSocketNative(): Failed to close socket fd {}", fd));
    }

    jni_result_ok(&mut env, title_ref)
}

/// JNI: Accept a client connection
#[no_mangle]
pub extern "system" fn Java_com_termux_shared_net_socket_local_LocalSocketManager_acceptNative<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    log_title: JString<'local>,
    fd: jint,
) -> jobject {
    let title = get_title(&mut env, &log_title);
    let title_ref = title.as_deref();

    if fd < 0 {
        return jni_result_error(&mut env, title_ref,
            &format!("acceptNative(): Invalid fd \"{}\" passed", fd));
    }

    let client_fd = unsafe { libc::accept(fd, ptr::null_mut(), ptr::null_mut()) };
    if client_fd == -1 {
        return jni_result_errno(&mut env, title_ref,
            &format!("acceptNative(): Failed to accept client on fd {}", fd));
    }

    jni_result_success(&mut env, title_ref, client_fd)
}

/// JNI: Read from socket
#[no_mangle]
pub extern "system" fn Java_com_termux_shared_net_socket_local_LocalSocketManager_readNative<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    log_title: JString<'local>,
    fd: jint,
    data_array: JByteArray<'local>,
    deadline: jlong,
) -> jobject {
    let title = get_title(&mut env, &log_title);
    let title_ref = title.as_deref();

    if fd < 0 {
        return jni_result_error(&mut env, title_ref,
            &format!("readNative(): Invalid fd \"{}\" passed", fd));
    }

    let bytes = match env.get_array_length(&data_array) {
        Ok(len) => len as usize,
        Err(_) => return jni_result_error(&mut env, title_ref, "readNative(): Failed to get array length"),
    };

    let mut buffer = vec![0u8; bytes];
    let mut bytes_read = 0usize;

    while bytes_read < bytes {
        if deadline > 0 && current_time_millis() > deadline {
            return jni_result_error(&mut env, title_ref,
                &format!("readNative(): Deadline \"{}\" timeout", deadline));
        }

        let ret = unsafe {
            libc::read(fd, buffer[bytes_read..].as_mut_ptr() as *mut libc::c_void, bytes - bytes_read)
        };

        if ret == -1 {
            return jni_result_errno(&mut env, title_ref,
                &format!("readNative(): Failed to read on fd {}", fd));
        }
        if ret == 0 {
            break; // EOF
        }
        bytes_read += ret as usize;
    }

    // Copy back to Java array
    let buffer_i8: &[i8] = unsafe { std::mem::transmute(buffer.as_slice()) };
    if env.set_byte_array_region(&data_array, 0, buffer_i8).is_err() {
        return jni_result_error(&mut env, title_ref, "readNative(): Failed to copy data to array");
    }

    jni_result_success(&mut env, title_ref, bytes_read as jint)
}

/// JNI: Send to socket
#[no_mangle]
pub extern "system" fn Java_com_termux_shared_net_socket_local_LocalSocketManager_sendNative<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    log_title: JString<'local>,
    fd: jint,
    data_array: JByteArray<'local>,
    deadline: jlong,
) -> jobject {
    let title = get_title(&mut env, &log_title);
    let title_ref = title.as_deref();

    if fd < 0 {
        return jni_result_error(&mut env, title_ref,
            &format!("sendNative(): Invalid fd \"{}\" passed", fd));
    }

    let bytes = match env.get_array_length(&data_array) {
        Ok(len) => len as usize,
        Err(_) => return jni_result_error(&mut env, title_ref, "sendNative(): Failed to get array length"),
    };

    let mut buffer = vec![0i8; bytes];
    if env.get_byte_array_region(&data_array, 0, &mut buffer).is_err() {
        return jni_result_error(&mut env, title_ref, "sendNative(): Failed to get data from array");
    }

    let mut bytes_sent = 0usize;
    while bytes_sent < bytes {
        if deadline > 0 && current_time_millis() > deadline {
            return jni_result_error(&mut env, title_ref,
                &format!("sendNative(): Deadline \"{}\" timeout", deadline));
        }

        let ret = unsafe {
            libc::send(
                fd,
                buffer[bytes_sent..].as_ptr() as *const libc::c_void,
                bytes - bytes_sent,
                libc::MSG_NOSIGNAL,
            )
        };

        if ret == -1 {
            return jni_result_errno(&mut env, title_ref,
                &format!("sendNative(): Failed to send on fd {}", fd));
        }
        bytes_sent += ret as usize;
    }

    jni_result_ok(&mut env, title_ref)
}

/// JNI: Get available bytes
#[no_mangle]
pub extern "system" fn Java_com_termux_shared_net_socket_local_LocalSocketManager_availableNative<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    log_title: JString<'local>,
    fd: jint,
) -> jobject {
    let title = get_title(&mut env, &log_title);
    let title_ref = title.as_deref();

    if fd < 0 {
        return jni_result_error(&mut env, title_ref,
            &format!("availableNative(): Invalid fd \"{}\" passed", fd));
    }

    let mut available: libc::c_int = 0;
    if unsafe { libc::ioctl(fd, libc::FIONREAD, &mut available) } == -1 {
        return jni_result_errno(&mut env, title_ref,
            &format!("availableNative(): Failed to get available bytes for fd {}", fd));
    }

    jni_result_success(&mut env, title_ref, available)
}

/// Set socket timeout option
fn set_socket_timeout(fd: RawFd, option: libc::c_int, timeout_ms: jint) -> libc::c_int {
    let tv = libc::timeval {
        tv_sec: (timeout_ms / 1000) as libc::time_t,
        tv_usec: ((timeout_ms % 1000) * 1000) as libc::suseconds_t,
    };
    let len = std::mem::size_of::<libc::timeval>() as libc::socklen_t;
    unsafe { libc::setsockopt(fd, libc::SOL_SOCKET, option, &tv as *const _ as *const libc::c_void, len) }
}

/// JNI: Set socket read timeout
#[no_mangle]
pub extern "system" fn Java_com_termux_shared_net_socket_local_LocalSocketManager_setSocketReadTimeoutNative<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    log_title: JString<'local>,
    fd: jint,
    timeout: jint,
) -> jobject {
    let title = get_title(&mut env, &log_title);
    let title_ref = title.as_deref();

    if fd < 0 {
        return jni_result_error(&mut env, title_ref,
            &format!("setSocketReadTimeoutNative(): Invalid fd \"{}\" passed", fd));
    }

    if set_socket_timeout(fd, libc::SO_RCVTIMEO, timeout) == -1 {
        return jni_result_errno(&mut env, title_ref,
            &format!("setSocketReadTimeoutNative(): Failed to set SO_RCVTIMEO for fd {}", fd));
    }

    jni_result_ok(&mut env, title_ref)
}

/// JNI: Set socket send timeout
#[no_mangle]
pub extern "system" fn Java_com_termux_shared_net_socket_local_LocalSocketManager_setSocketSendTimeoutNative<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    log_title: JString<'local>,
    fd: jint,
    timeout: jint,
) -> jobject {
    let title = get_title(&mut env, &log_title);
    let title_ref = title.as_deref();

    if fd < 0 {
        return jni_result_error(&mut env, title_ref,
            &format!("setSocketSendTimeoutNative(): Invalid fd \"{}\" passed", fd));
    }

    if set_socket_timeout(fd, libc::SO_SNDTIMEO, timeout) == -1 {
        return jni_result_errno(&mut env, title_ref,
            &format!("setSocketSendTimeoutNative(): Failed to set SO_SNDTIMEO for fd {}", fd));
    }

    jni_result_ok(&mut env, title_ref)
}

/// JNI: Get peer credentials
#[no_mangle]
pub extern "system" fn Java_com_termux_shared_net_socket_local_LocalSocketManager_getPeerCredNative<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    log_title: JString<'local>,
    fd: jint,
    peer_cred: JObject<'local>,
) -> jobject {
    let title = get_title(&mut env, &log_title);
    let title_ref = title.as_deref();

    if fd < 0 {
        return jni_result_error(&mut env, title_ref,
            &format!("getPeerCredNative(): Invalid fd \"{}\" passed", fd));
    }

    if peer_cred.is_null() {
        return jni_result_error(&mut env, title_ref, "getPeerCredNative(): peerCred passed is null");
    }

    // Get peer credentials
    let mut cred: libc::ucred = unsafe { std::mem::zeroed() };
    cred.pid = -1;
    cred.uid = u32::MAX;
    cred.gid = u32::MAX;

    let mut len: libc::socklen_t = std::mem::size_of::<libc::ucred>() as libc::socklen_t;
    if unsafe {
        libc::getsockopt(
            fd,
            libc::SOL_SOCKET,
            libc::SO_PEERCRED,
            &mut cred as *mut _ as *mut libc::c_void,
            &mut len,
        )
    } == -1
    {
        return jni_result_errno(&mut env, title_ref,
            &format!("getPeerCredNative(): Failed to get peer credentials for fd {}", fd));
    }

    // Set fields on PeerCred object
    let class = match env.get_object_class(&peer_cred) {
        Ok(c) => c,
        Err(_) => return jni_result_error(&mut env, title_ref, "getPeerCredNative(): Failed to get PeerCred class"),
    };

    // Set pid, uid, gid fields
    macro_rules! set_int_field {
        ($name:expr, $value:expr) => {
            if let Err(_) = env.set_field(&peer_cred, $name, "I", jni::objects::JValue::Int($value as jint)) {
                return jni_result_error(&mut env, title_ref,
                    &format!("getPeerCredNative(): Failed to set {} field", $name));
            }
        };
    }

    set_int_field!("pid", cred.pid);
    set_int_field!("uid", cred.uid as i32);
    set_int_field!("gid", cred.gid as i32);

    // Try to get process name from /proc/[pid]/cmdline
    if let Ok(cmdline) = std::fs::read_to_string(format!("/proc/{}/cmdline", cred.pid)) {
        let pname = cmdline.split('\0').next().unwrap_or("");
        let cmdline_spaced = cmdline.replace('\0', " ").trim().to_string();

        if let Ok(pname_jstr) = env.new_string(pname) {
            let _ = env.set_field(&peer_cred, "pname", "Ljava/lang/String;", 
                jni::objects::JValue::Object(&pname_jstr));
        }
        if let Ok(cmdline_jstr) = env.new_string(&cmdline_spaced) {
            let _ = env.set_field(&peer_cred, "cmdline", "Ljava/lang/String;",
                jni::objects::JValue::Object(&cmdline_jstr));
        }
    }

    jni_result_ok(&mut env, title_ref)
}
