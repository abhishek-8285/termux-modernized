//! Terminal/PTY Module
//!
//! Rust replacement for terminal-emulator/src/main/jni/termux.c
//! Provides subprocess creation with PTY allocation.

use jni::objects::{JClass, JIntArray, JObjectArray, JString};
use jni::sys::{jint, jsize};
use jni::JNIEnv;
use std::ffi::CString;
use std::os::unix::io::RawFd;
use std::ptr;

/// Throw a RuntimeException with the given message
fn throw_runtime_exception(env: &mut JNIEnv, message: &str) -> jint {
    let _ = env.throw_new("java/lang/RuntimeException", message);
    -1
}

/// Create a subprocess with PTY allocation
///
/// # Safety
/// This function performs fork() and interacts with raw file descriptors.
fn create_subprocess(
    cmd: &CString,
    cwd: &CString,
    argv: &[CString],
    envp: &[CString],
    rows: jint,
    columns: jint,
    cell_width: jint,
    cell_height: jint,
) -> Result<(RawFd, libc::pid_t), &'static str> {
    // Open the pseudo-terminal master
    let ptm = unsafe { libc::open(b"/dev/ptmx\0".as_ptr() as *const libc::c_char, libc::O_RDWR | libc::O_CLOEXEC) };
    if ptm < 0 {
        return Err("Cannot open /dev/ptmx");
    }

    // Grant and unlock the PTY
    if unsafe { libc::grantpt(ptm) } != 0 || unsafe { libc::unlockpt(ptm) } != 0 {
        unsafe { libc::close(ptm) };
        return Err("Cannot grantpt()/unlockpt()");
    }

    // Get the slave device name
    let mut devname: [libc::c_char; 64] = [0; 64];
    if unsafe { libc::ptsname_r(ptm, devname.as_mut_ptr(), devname.len()) } != 0 {
        unsafe { libc::close(ptm) };
        return Err("Cannot ptsname_r()");
    }

    // Enable UTF-8 mode and disable flow control
    let mut tios: libc::termios = unsafe { std::mem::zeroed() };
    unsafe { libc::tcgetattr(ptm, &mut tios) };
    tios.c_iflag |= libc::IUTF8;
    tios.c_iflag &= !(libc::IXON | libc::IXOFF);
    unsafe { libc::tcsetattr(ptm, libc::TCSANOW, &tios) };

    // Set initial window size
    let sz = libc::winsize {
        ws_row: rows as u16,
        ws_col: columns as u16,
        ws_xpixel: (columns * cell_width) as u16,
        ws_ypixel: (rows * cell_height) as u16,
    };
    unsafe { libc::ioctl(ptm, libc::TIOCSWINSZ, &sz) };

    // --- PRE-FORK ALLOCATIONS ---
    // Prepare raw pointers for the child to avoid ANY allocations or drops in child
    let cmd_ptr = cmd.as_ptr();
    let cwd_ptr = cwd.as_ptr();
    
    let mut c_argv: Vec<*const libc::c_char> = argv.iter().map(|s| s.as_ptr()).collect();
    c_argv.push(ptr::null());
    let c_argv_ptr = c_argv.as_ptr();

    let mut c_envp: Vec<*const libc::c_char> = envp.iter().map(|s| s.as_ptr()).collect();
    c_envp.push(ptr::null());
    let c_envp_ptr = c_envp.as_ptr();

    // Fork the process
    let pid = unsafe { libc::fork() };
    if pid < 0 {
        unsafe { libc::close(ptm) };
        return Err("Fork failed");
    } else if pid > 0 {
        // Parent process
        return Ok((ptm, pid));
    }

    // --- CHILD PROCESS START ---
    // ABSOLUTELY NO RUST OBJECT DROPS OR ALLOCATIONS HERE.
    // DONT even use Vec<_> or CString references if possible.
    
    unsafe {
        // Unblock all signals
        let mut signals: libc::sigset_t = std::mem::zeroed();
        libc::sigfillset(&mut signals);
        libc::sigprocmask(libc::SIG_UNBLOCK, &signals, ptr::null_mut());

        // Close master, create new session
        libc::close(ptm);
        libc::setsid();

        // Open slave PTY
        let pts = libc::open(devname.as_ptr(), libc::O_RDWR);
        if pts < 0 {
            libc::_exit(1);
        }

        // Redirect stdin/stdout/stderr to PTY
        libc::dup2(pts, 0);
        libc::dup2(pts, 1);
        libc::dup2(pts, 2);

        // Close file descriptors using raw libc only
        let dir = libc::opendir(b"/proc/self/fd\0".as_ptr() as *const libc::c_char);
        if !dir.is_null() {
            let dfd = libc::dirfd(dir);
            loop {
                let entry = libc::readdir(dir);
                if entry.is_null() {
                    break;
                }
                
                // Pure C atoi logic
                let mut fd: i32 = 0;
                let mut p = (*entry).d_name.as_ptr();
                while *p != 0 {
                    let c = *p;
                    if c >= 48 && c <= 57 { // '0'-'9'
                        fd = fd * 10 + (c - 48) as i32;
                    } else {
                        fd = -1;
                        break;
                    }
                    p = p.add(1);
                }

                if fd > 2 && fd != dfd {
                    libc::close(fd);
                }
            }
            libc::closedir(dir);
        }

        // Clear and set environment
        libc::clearenv();
        let mut eptr = c_envp_ptr;
        while !(*eptr).is_null() {
            libc::putenv(*eptr as *mut libc::c_char);
            eptr = eptr.add(1);
        }

        // Change to working directory
        libc::chdir(cwd_ptr);

        // Execute the command
        libc::execvp(cmd_ptr, c_argv_ptr);

        // If we get here, exec failed. Use abort to avoid standard cleanup.
        libc::abort();
    }

    // Unreachable
    #[allow(unreachable_code)]
    Err("unreachable")
}

/// JNI: Create a subprocess with PTY
#[no_mangle]
pub extern "system" fn Java_com_termux_terminal_JNI_createSubprocess<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cmd: JString<'local>,
    cwd: JString<'local>,
    args: JObjectArray<'local>,
    env_vars: JObjectArray<'local>,
    process_id_array: JIntArray<'local>,
    rows: jint,
    columns: jint,
    cell_width: jint,
    cell_height: jint,
) -> jint {
    // Convert command and cwd
    let cmd_str: String = match env.get_string(&cmd) {
        Ok(s) => s.into(),
        Err(_) => return throw_runtime_exception(&mut env, "Failed to get cmd string"),
    };
    let cwd_str: String = match env.get_string(&cwd) {
        Ok(s) => s.into(),
        Err(_) => return throw_runtime_exception(&mut env, "Failed to get cwd string"),
    };
    let cmd_c = match CString::new(cmd_str.clone()) {
        Ok(c) => c,
        Err(_) => return throw_runtime_exception(&mut env, "Invalid cmd string"),
    };
    let cwd_c = match CString::new(cwd_str) {
        Ok(c) => c,
        Err(_) => return throw_runtime_exception(&mut env, "Invalid cwd string"),
    };

    // Convert args array
    let mut argv: Vec<CString> = Vec::new();
    let args_len = env.get_array_length(&args).unwrap_or(0) as jsize;
    for i in 0..args_len {
        if let Ok(obj) = env.get_object_array_element(&args, i) {
            if !obj.is_null() {
                let jstr = JString::from(obj);
                let rust_str: String = match env.get_string(&jstr) {
                    Ok(s) => s.into(),
                    Err(_) => continue,
                };
                if let Ok(c) = CString::new(rust_str) {
                    argv.push(c);
                }
            }
        }
    }

    // Convert environment variables
    let mut envp: Vec<CString> = Vec::new();
    let env_len = env.get_array_length(&env_vars).unwrap_or(0) as jsize;
    for i in 0..env_len {
        if let Ok(obj) = env.get_object_array_element(&env_vars, i) {
            if !obj.is_null() {
                let jstr = JString::from(obj);
                let rust_str: String = match env.get_string(&jstr) {
                    Ok(s) => s.into(),
                    Err(_) => continue,
                };
                if let Ok(c) = CString::new(rust_str) {
                    envp.push(c);
                }
            }
        }
    }

    // Create the subprocess
    match create_subprocess(&cmd_c, &cwd_c, &argv, &envp, rows, columns, cell_width, cell_height) {
        Ok((ptm, pid)) => {
            // Set process ID in output array
            let pid_arr = [pid as jint];
            if env.set_int_array_region(&process_id_array, 0, &pid_arr).is_err() {
                return throw_runtime_exception(&mut env, "Failed to set process ID");
            }
            ptm as jint
        }
        Err(msg) => throw_runtime_exception(&mut env, msg),
    }
}

/// JNI: Set PTY window size
#[no_mangle]
pub extern "system" fn Java_com_termux_terminal_JNI_setPtyWindowSize(
    _env: JNIEnv,
    _class: JClass,
    fd: jint,
    rows: jint,
    cols: jint,
    cell_width: jint,
    cell_height: jint,
) {
    let sz = libc::winsize {
        ws_row: rows as u16,
        ws_col: cols as u16,
        ws_xpixel: (cols * cell_width) as u16,
        ws_ypixel: (rows * cell_height) as u16,
    };
    unsafe { libc::ioctl(fd, libc::TIOCSWINSZ, &sz) };
}

/// JNI: Set PTY UTF-8 mode
#[no_mangle]
pub extern "system" fn Java_com_termux_terminal_JNI_setPtyUTF8Mode(
    _env: JNIEnv,
    _class: JClass,
    fd: jint,
) {
    let mut tios: libc::termios = unsafe { std::mem::zeroed() };
    unsafe { libc::tcgetattr(fd, &mut tios) };
    if tios.c_iflag & libc::IUTF8 == 0 {
        tios.c_iflag |= libc::IUTF8;
        unsafe { libc::tcsetattr(fd, libc::TCSANOW, &tios) };
    }
}

/// JNI: Wait for process to exit
#[no_mangle]
pub extern "system" fn Java_com_termux_terminal_JNI_waitFor(
    _env: JNIEnv,
    _class: JClass,
    pid: jint,
) -> jint {
    let mut status: libc::c_int = 0;
    unsafe { libc::waitpid(pid, &mut status, 0) };

    if libc::WIFEXITED(status) {
        libc::WEXITSTATUS(status)
    } else if libc::WIFSIGNALED(status) {
        -(libc::WTERMSIG(status))
    } else {
        0
    }
}

/// JNI: Close file descriptor
#[no_mangle]
pub extern "system" fn Java_com_termux_terminal_JNI_close(
    _env: JNIEnv,
    _class: JClass,
    fd: jint,
) {
    unsafe { libc::close(fd) };
}
