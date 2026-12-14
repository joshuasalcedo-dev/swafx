//! Feature `navigation`: the page's comings and goings reported to Java (`page-load`,
//! `title-changed`, `new-window`, `download`), history, zoom, print, clearing browsing data, the
//! user agent, an open window's settings (`view.<view>.window`) and its taskbar progress
//! (PROTOCOL.md §2.1–2.2).
//!
//! URLs go to Java in events; logs carry at most a URL's origin, never its path or query.

use serde_json::json;
use tao::dpi::LogicalSize;
use tao::window::Window;
use wry::WebViewBuilder;

use crate::frame::Message;
use crate::origin::page_origin;
use crate::payload::{self, NewWindows, Outcome, ProgressBody, WindowBody};
use crate::runtime::{emit, Instance};

/// The page's report handlers, for a window Java opened.
pub(crate) fn handlers<'a>(mut builder: WebViewBuilder<'a>, view: &str, new_windows: Option<NewWindows>, downloads: Option<bool>) -> WebViewBuilder<'a> {
    // Where the page is and what it is called, for a host's address bar and tab title.
    let (load_view, title_view) = (view.to_string(), view.to_string());
    builder = builder
        .with_on_page_load_handler(move |event, url| {
            let state = match event {
                wry::PageLoadEvent::Started => "started",
                wry::PageLoadEvent::Finished => "finished",
            };
            emit(&Message::new(format!("view.{load_view}.page-load")).payload(json!({"state": state, "url": url}).to_string()));
        })
        .with_document_title_changed_handler(move |title| {
            emit(&Message::new(format!("view.{title_view}.title-changed")).payload(json!({ "title": title }).to_string()));
        });
    if let Some(policy) = new_windows {
        let new_window_view = view.to_string();
        builder = builder.with_new_window_req_handler(move |url, _| {
            match policy {
                NewWindows::Browser => open_in_browser(&url),
                NewWindows::Deny => log::debug!("a page asked for a new window ({}): refused", page_origin(&url)),
                NewWindows::Java => emit(&Message::new(format!("view.{new_window_view}.new-window")).payload(json!({ "url": url }).to_string())),
            }
            wry::NewWindowResponse::Deny
        });
    }
    if let Some(allowed) = downloads {
        let (started_view, finished_view) = (view.to_string(), view.to_string());
        builder = builder
            .with_download_started_handler(move |url, path| {
                if allowed {
                    let report = json!({"state": "started", "url": url, "path": path.to_string_lossy()});
                    emit(&Message::new(format!("view.{started_view}.download")).payload(report.to_string()));
                }
                allowed
            })
            .with_download_completed_handler(move |url, path, ok| {
                if allowed {
                    let path = path.map(|p| p.to_string_lossy().into_owned());
                    let report = json!({"state": if ok { "finished" } else { "failed" }, "url": url, "path": path});
                    emit(&Message::new(format!("view.{finished_view}.download")).payload(report.to_string()));
                }
            });
    }
    builder
}

/// The `view.<view>.*` subjects of this feature, for a window Java opened.
pub(crate) fn on_view(action: &str, payload: &[u8], instance: &Instance) -> Outcome {
    let webview = &instance.webview;
    match action {
        "reload" => result(webview.reload()),
        "back" => result(webview.evaluate_script("history.back()")),
        "forward" => result(webview.evaluate_script("history.forward()")),
        "print" => result(webview.print()),
        "clear-browsing-data" => result(webview.clear_all_browsing_data()),
        "zoom" => match payload::zoom(payload) {
            Ok(zoom) => result(webview.zoom(zoom)),
            Err(error) => error,
        },
        "window" => match payload::json::<WindowBody>(payload).and_then(|body| body.check().map(|()| body)) {
            Ok(body) => window_settings(instance.window(), body),
            Err(error) => error,
        },
        "progress" => match payload::json::<ProgressBody>(payload).and_then(|body| body.check().map(|()| body)) {
            Ok(body) => progress(instance.window(), &body),
            Err(error) => error,
        },
        _ => Outcome::error(404, format!("no subject 'view.*.{action}'")),
    }
}

fn result(result: wry::Result<()>) -> Outcome {
    match result {
        Ok(()) => Outcome::ok(),
        Err(e) => Outcome::error(500, e.to_string()),
    }
}

/// `view.<view>.window`: an open window's settings, changed: what the body names. The body is
/// checked ([`WindowBody::check`]) before anything changes, so a `400` changes nothing.
fn window_settings(window: &Window, body: WindowBody) -> Outcome {
    let border = match body.border_color.as_deref() {
        None => None,
        Some([r, g, b]) => Some(Some([*r, *g, *b])),
        Some(_) => Some(None),
    };
    let attention = match body.attention.as_deref() {
        None => None,
        Some("critical") => Some(Some(tao::window::UserAttentionType::Critical)),
        Some("informational") => Some(Some(tao::window::UserAttentionType::Informational)),
        Some(_) => Some(None),
    };
    if let Some(on) = body.decorations {
        window.set_decorations(on);
    }
    if let (Some(width), Some(height)) = (body.max_width, body.max_height) {
        window.set_max_inner_size((width > 0.0 && height > 0.0).then(|| LogicalSize::new(width, height)));
    }
    if let Some(on) = body.minimizable {
        window.set_minimizable(on);
    }
    if let Some(on) = body.maximizable {
        window.set_maximizable(on);
    }
    if let Some(on) = body.closable {
        window.set_closable(on);
    }
    if let Some(on) = body.all_workspaces {
        window.set_visible_on_all_workspaces(on);
    }
    if let Some(on) = body.content_protection {
        window.set_content_protection(on);
    }
    if let Some(on) = body.focusable {
        window.set_focusable(on);
    }
    if let Some([r, g, b, a]) = body.background_color {
        window.set_background_color(Some((r, g, b, a)));
    }
    if let Some(on) = body.shadow {
        shadow(window, on);
    }
    if let Some(kind) = attention {
        window.request_user_attention(kind);
    }
    if let Some(on) = body.skip_taskbar
        && let Err(e) = skip_taskbar(window, on)
    {
        return e;
    }
    if let Some(rgb) = border
        && let Err(e) = border_color(window, rgb)
    {
        return e;
    }
    Outcome::ok()
}

/// The taskbar button's progress (the dock's on macOS, Unity's launcher on Linux); checked by
/// [`ProgressBody::check`].
fn progress(window: &Window, body: &ProgressBody) -> Outcome {
    use tao::window::{ProgressBarState, ProgressState};
    let state = match body.state.as_str() {
        "normal" => ProgressState::Normal,
        "indeterminate" => ProgressState::Indeterminate,
        "paused" => ProgressState::Paused,
        "error" => ProgressState::Error,
        _ => ProgressState::None,
    };
    window.set_progress_bar(ProgressBarState { state: Some(state), progress: body.value, desktop_filename: None });
    Outcome::ok()
}

#[cfg(target_os = "windows")]
fn shadow(window: &Window, on: bool) {
    use tao::platform::windows::WindowExtWindows;
    window.set_undecorated_shadow(on);
}

/// Only Windows draws a shadow of its own for a window without decorations.
#[cfg(not(target_os = "windows"))]
fn shadow(_window: &Window, _on: bool) {}

#[cfg(target_os = "windows")]
fn skip_taskbar(window: &Window, on: bool) -> Result<(), Outcome> {
    use tao::platform::windows::WindowExtWindows;
    window.set_skip_taskbar(on).map_err(|e| Outcome::error(500, e.to_string()))
}

#[cfg(any(target_os = "linux", target_os = "dragonfly", target_os = "freebsd", target_os = "netbsd", target_os = "openbsd"))]
fn skip_taskbar(window: &Window, on: bool) -> Result<(), Outcome> {
    use tao::platform::unix::WindowExtUnix;
    window.set_skip_taskbar(on).map_err(|e| Outcome::error(500, e.to_string()))
}

#[cfg(not(any(target_os = "windows", target_os = "linux", target_os = "dragonfly", target_os = "freebsd", target_os = "netbsd", target_os = "openbsd")))]
fn skip_taskbar(_window: &Window, _on: bool) -> Result<(), Outcome> {
    Err(Outcome::error(501, "skipTaskbar is for Windows and Linux"))
}

/// The frame's border colour (Windows 11, DWMWA_BORDER_COLOR), or the system's own (None).
#[cfg(target_os = "windows")]
fn border_color(window: &Window, rgb: Option<[u8; 3]>) -> Result<(), Outcome> {
    use tao::platform::windows::WindowExtWindows;
    #[link(name = "dwmapi")]
    unsafe extern "system" {
        fn DwmSetWindowAttribute(hwnd: isize, attribute: u32, value: *const core::ffi::c_void, size: u32) -> i32;
    }
    const DWMWA_BORDER_COLOR: u32 = 34;
    const DWMWA_COLOR_DEFAULT: u32 = 0xFFFF_FFFF;
    // COLORREF: 0x00BBGGRR
    let value: u32 = rgb.map_or(DWMWA_COLOR_DEFAULT, |[r, g, b]| (b as u32) << 16 | (g as u32) << 8 | r as u32);
    // SAFETY: a live window's handle, a 4-byte value that outlives the call.
    let done = unsafe { DwmSetWindowAttribute(window.hwnd(), DWMWA_BORDER_COLOR, &value as *const u32 as *const _, 4) };
    if done == 0 { Ok(()) } else { Err(Outcome::error(501, format!("this Windows has no border colour (0x{done:08x}): Windows 11 has"))) }
}

#[cfg(not(target_os = "windows"))]
fn border_color(_window: &Window, _rgb: Option<[u8; 3]>) -> Result<(), Outcome> {
    Err(Outcome::error(501, "a window's border colour is set on Windows 11 only"))
}

use crate::runtime::open_in_browser;

#[cfg(test)]
mod tests {
    use crate::runtime::browsable;

    #[test]
    fn only_web_pages_and_mail_go_to_the_browser() {
        assert!(browsable("https://example.com/a?b=c"));
        assert!(browsable("HTTP://example.com"));
        assert!(browsable("mailto:someone@example.com"));
        assert!(!browsable("file:///C:/Windows/system32/calc.exe"));
        assert!(!browsable("javascript:alert(1)"));
        assert!(!browsable("ms-settings:"));
        assert!(!browsable("https://example.com/\nx"));
        assert!(!browsable("https://a.example/x y"));
    }
}
