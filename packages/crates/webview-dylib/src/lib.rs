//! `swaswa_webview`: the generic webview library (PROTOCOL.md), for apps with no extension of
//! their own. It is `swaswa-webview-ffi` with every optional feature on and no extension: only the
//! `app.*` and `view.*` subjects. It exports `wv_run`, `wv_send` and `wv_version` (§6).
//!
//! A process loads one webview library, generic or extended: each runs the
//! process's one event loop.

swaswa_webview_ffi::export_ffi!(swaswa_webview_ffi::NoExtension);
