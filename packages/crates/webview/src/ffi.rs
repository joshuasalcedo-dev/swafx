//! The FFM transport (PROTOCOL.md §6). The library Java loads exports three functions:
//!
//! ```text
//! wv_run(on_message)        runs the event loop on this thread until app.quit; returns its exit
//!                           code, or -1 if a loop already runs. Frames arrive on the callback.
//! wv_send(frame, length)    hands one frame to the loop from any thread: 0 taken, 1 no loop is
//!                           running, 2 the frame is malformed or over a limit.
//! wv_version()              a string the library owns; never freed.
//! ```
//!
//! This crate is an rlib, so it does not export them itself: the library that plugs in its
//! [`Extension`] writes `export_ffi!(its extension)` once at its root. No panic crosses the
//! boundary: each function catches it and answers with an error code instead.

use std::panic::{self, AssertUnwindSafe};

use crate::extension::Extension;
use crate::frame;
use crate::runtime::{self, MessageCallback, NotSent};

/// What `wv_run` does: runs the event loop on the calling thread until `app.quit`, with the
/// extension `extension` makes. The loop's exit code, or -1 if a loop is already running or it
/// panicked.
pub fn run(on_message: Option<MessageCallback>, extension: impl FnOnce() -> Box<dyn Extension>) -> i32 {
    match panic::catch_unwind(AssertUnwindSafe(|| runtime::run(on_message, extension()))) {
        Ok(Ok(code)) => code,
        Ok(Err(_)) | Err(_) => -1,
    }
}

/// What `wv_send` does: hands one frame to the event loop and returns at once. 0 taken, 1 no loop
/// is running, 2 the frame is malformed or over a limit (PROTOCOL.md §1). Anything wrong with what
/// the frame asks for comes back as a reply.
///
/// # Safety
/// `frame` is null or points to `length` readable bytes, valid for the duration of the call.
pub unsafe fn send(frame: *const u8, length: usize) -> i32 {
    if frame.is_null() {
        return 2;
    }
    let bytes = unsafe { std::slice::from_raw_parts(frame, length) };
    panic::catch_unwind(AssertUnwindSafe(|| match frame::decode(bytes) {
        Err(_) => 2,
        Ok(message) => match runtime::send(message) {
            Ok(()) => 0,
            Err(NotSent::NotRunning) => 1,
        },
    }))
    .unwrap_or(2)
}

/// Exports `wv_run`, `wv_send` and `wv_version` (PROTOCOL.md §6) from the calling crate, with
/// `$extension` (an expression making a fresh [`Extension`]) plugged into each run of the loop.
/// `wv_version` is the calling crate's version. Use it once, at the root of the cdylib.
#[macro_export]
macro_rules! export_ffi {
    ($extension:expr) => {
        /// Runs the event loop on the calling thread until `app.quit`; returns its exit code, or
        /// -1 if a loop is already running or it panicked (PROTOCOL.md §6).
        #[unsafe(no_mangle)]
        pub extern "C" fn wv_run(on_message: ::core::option::Option<$crate::MessageCallback>) -> i32 {
            $crate::ffi::run(on_message, || -> ::std::boxed::Box<dyn $crate::Extension> {
                ::std::boxed::Box::new($extension)
            })
        }

        /// Hands one frame to the event loop and returns at once: 0 taken, 1 no loop is running,
        /// 2 the frame is malformed or over a limit (PROTOCOL.md §6).
        ///
        /// # Safety
        /// `frame` is null or points to `length` readable bytes, valid for the duration of the call.
        #[unsafe(no_mangle)]
        pub unsafe extern "C" fn wv_send(frame: *const u8, length: usize) -> i32 {
            unsafe { $crate::ffi::send(frame, length) }
        }

        /// The library's version, a NUL-terminated string owned by the library (never freed by
        /// the caller).
        #[unsafe(no_mangle)]
        pub extern "C" fn wv_version() -> *const ::std::ffi::c_char {
            const VERSION: &::std::ffi::CStr =
                match ::std::ffi::CStr::from_bytes_with_nul(concat!(env!("CARGO_PKG_VERSION"), "\0").as_bytes()) {
                    Ok(version) => version,
                    Err(_) => panic!("the crate version contains a NUL byte"),
                };
            VERSION.as_ptr()
        }
    };
}

#[cfg(test)]
mod tests {
    mod exported {
        crate::export_ffi!(crate::NoExtension);
    }

    use std::ffi::CStr;

    use exported::{wv_send, wv_version};

    use crate::frame;

    #[test]
    fn version_is_the_crate_version() {
        let version = unsafe { CStr::from_ptr(wv_version()) };
        assert_eq!(version.to_str().unwrap(), env!("CARGO_PKG_VERSION"));
    }

    #[test]
    fn send_refuses_bad_frames_and_a_stopped_loop() {
        let good = frame::Message::new("app.list").header("Reply-To", "_inbox.1").encode();
        let bad = b"MSG app..list 2 0\r\n\r\n";
        unsafe {
            assert_eq!(wv_send(good.as_ptr(), good.len()), 1, "no loop is running");
            assert_eq!(wv_send(bad.as_ptr(), bad.len()), 2);
            assert_eq!(wv_send(std::ptr::null(), 0), 2);
        }
    }
}
