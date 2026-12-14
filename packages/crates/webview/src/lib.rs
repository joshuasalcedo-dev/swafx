//! swaswa's webview, the generic part: a native webview runtime driven over frames (PROTOCOL.md). One
//! event loop owns every window and webview; messages come in through `wv_send` and go out through
//! the callback given to `wv_run`.
//!
//! This crate knows nothing about what runs in its windows. A library built on it adds its own
//! subject namespace by implementing [`Extension`], and exports the three FFI functions with
//! [`export_ffi!`]:
//!
//! ```ignore
//! swaswa_webview_ffi::export_ffi!(my_crate::MyExtension::default());
//! ```
//!
//! * [`frame`]: the frame codec and subject/header rules (PROTOCOL.md §1–3).
//! * [`payload`]: payloads and replies (§4–5).
//! * [`runtime`]: the event loop and the built-in `app.*` / `view.*` subjects (§2).
//! * [`extension`]: the extension point and the window/cookie API extensions use.
//! * [`ffi`]: what `export_ffi!` exports (§6).
//!
//! Cargo features add capabilities (none by default; [`FEATURES`] lists this build's):
//! `window`, `devtools`, `cookie-store`, `dialog`, `navigation`, `dock`, `bridge`. Whatever is on, a window an
//! extension opens gets none of them: [`extension::attachments_for`] says what it gets.

#[cfg(feature = "bridge")]
pub mod bridge;
#[cfg(test)]
mod conformance;
#[cfg(feature = "cookie-store")]
mod cookies;
#[cfg(feature = "dialog")]
mod dialog;
#[cfg(feature = "dock")]
mod dock;
pub mod extension;
pub mod ffi;
pub mod frame;
mod icon;
mod logging;
#[cfg(feature = "navigation")]
mod navigation;
#[cfg(feature = "bridge")]
mod page;
pub mod origin;
pub mod payload;
#[cfg(feature = "dock")]
mod pointer;
pub mod runtime;
#[cfg(feature = "window")]
mod window;

pub use extension::{CookieError, Extension, NoExtension, Now, WindowSpec, Windows};
pub use frame::Message;
pub use payload::{CookieRecord, Outcome};
pub use runtime::{Attachments, MessageCallback};

/// The Cargo features this build has, in PROTOCOL.md's order.
pub const FEATURES: &[&str] = &[
    #[cfg(feature = "window")]
    "window",
    #[cfg(feature = "devtools")]
    "devtools",
    #[cfg(feature = "cookie-store")]
    "cookie-store",
    #[cfg(feature = "dialog")]
    "dialog",
    #[cfg(feature = "navigation")]
    "navigation",
    #[cfg(feature = "dock")]
    "dock",
    #[cfg(feature = "bridge")]
    "bridge",
];
