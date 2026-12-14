//! Feature `window`: a window's state, size limits, geometry, monitors, theme and native handle
//! (`view.<view>.state|min-size|geometry|monitors|theme|handle`), `app.warm`, and the events a
//! window reports to Java (PROTOCOL.md §2.2): `close-requested`, `resized`, `moved`, `focused`,
//! `scale`, `system-theme`, `window-state`, `file-drop`.
//!
//! Only windows Java opened report anything: a window an extension opened has no [`Reports`].
//! Sizes and positions are reported at most once per round of the loop (the last of the round),
//! and the focus once the round is over, when Windows has settled which window is active.

use std::path::PathBuf;
use std::time::{Duration, Instant};

use serde_json::json;
use tao::dpi::LogicalSize;
use tao::event::WindowEvent;
use crate::runtime::Target;
use tao::window::{Fullscreen, Window, WindowId};
use wry::WebView;

use crate::frame::Message;
use crate::payload::{self, Geometry, Monitor, OpenRequest, Outcome, SizeBody, StateBody, ThemeChoice, WarmBody};
use crate::runtime::{emit, Instance, Opener, Views};

/// How long `app.warm` waits for a window to open before starting the engine itself: an app that
/// opens one at once starts the engine with it, not twice.
const WARM_DELAY: Duration = Duration::from_millis(50);

/// What one window Java opened reports, and what it last reported.
#[derive(Debug, Default)]
pub(crate) struct Reports {
    /// The close button asks Java (`close-requested`) instead of closing.
    pub confirm_close: bool,
    resized: Option<(f64, f64)>,
    moved: Option<(f64, f64)>,
    /// Minimized, maximized, fullscreen: as last reported.
    shown: (bool, bool, bool),
    focused: bool,
}

impl Reports {
    pub fn for_open(open: &OpenRequest) -> Self {
        Reports { confirm_close: open.confirm_close, shown: (false, open.maximized, open.fullscreen), ..Default::default() }
    }
}

/// `app.warm`: a hidden webview that is no view, made [`WARM_DELAY`] after the request unless a
/// window opens first, and dropped once one is open.
#[derive(Default)]
pub(crate) struct Warm {
    at: Option<Instant>,
    profile: Option<PathBuf>,
    instance: Option<Instance>,
}

impl Warm {
    /// When the loop must wake for it.
    pub fn due(&self) -> Option<Instant> {
        self.at
    }

    /// A window is open: the engine runs; the warm-up's work is done.
    pub fn done(&mut self) {
        self.at = None;
        self.instance = None;
    }
}

/// `app.warm`.
pub(crate) fn warm(payload: &[u8], views: &mut Views) -> Outcome {
    let body = match payload::json::<WarmBody>(payload).and_then(|body| body.check().map(|()| body)) {
        Ok(body) => body,
        Err(error) => return error,
    };
    if views.warm.instance.is_none() && views.by_id.is_empty() {
        views.warm.profile = body.data_directory;
        views.warm.at = Some(Instant::now() + WARM_DELAY);
    }
    Outcome::ok()
}

/// Starts the engine if `app.warm` asked and its time has come.
pub(crate) fn warm_tick(target: &Target, views: &mut Views) {
    let Some(at) = views.warm.at else { return };
    if Instant::now() < at {
        return;
    }
    views.warm.at = None;
    let mut open = OpenRequest::defaults();
    open.title = "swaswa".into();
    open.width = 1.0;
    open.height = 1.0;
    open.headless = true;
    open.data_directory = views.warm.profile.take();
    match crate::runtime::build_instance(open, Opener::Warm, "warm", crate::runtime::Placement::Window, target) {
        Ok(instance) => views.warm.instance = Some(instance),
        Err(error) => log::debug!("the browser engine did not start early ({})", error.status),
    }
}

/// The `view.<view>.*` subjects of this feature, for a window Java opened.
pub(crate) fn on_view(action: &str, payload: &[u8], instance: &mut Instance) -> Outcome {
    let window = instance.window();
    match action {
        "state" => match payload::json::<StateBody>(payload) {
            Ok(body) => {
                if let Some(on) = body.minimized {
                    window.set_minimized(on);
                }
                if let Some(on) = body.maximized {
                    window.set_maximized(on);
                }
                if let Some(on) = body.fullscreen {
                    window.set_fullscreen(on.then_some(Fullscreen::Borderless(None)));
                }
                if let Some(on) = body.always_on_top {
                    window.set_always_on_top(on);
                }
                if let Some(on) = body.resizable {
                    window.set_resizable(on);
                }
                Outcome::ok()
            }
            Err(error) => error,
        },
        "min-size" => match payload::json::<SizeBody>(payload) {
            Ok(body) => {
                let size = (body.width > 0.0 && body.height > 0.0).then(|| LogicalSize::new(body.width, body.height));
                window.set_min_inner_size(size);
                Outcome::ok()
            }
            Err(error) => error,
        },
        "geometry" => Outcome::json(&geometry(window)),
        "monitors" => Outcome::json(&monitors(window)),
        "theme" => match payload::theme(payload) {
            Ok(theme) => {
                window.set_theme(window_theme(theme));
                page_theme(&instance.webview, theme)
            }
            Err(error) => error,
        },
        "handle" => native_handle(window),
        _ => Outcome::error(404, format!("no subject 'view.*.{action}'")),
    }
}

/// `view.<view>.show`: shown, restored if minimized, and, for a window of its own, in front with
/// its page focused, as when it opened. An owned window shows without taking the focus.
pub(crate) fn show(instance: &Instance) {
    if instance.window().is_minimized() {
        instance.window().set_minimized(false);
    }
    crate::runtime::show(instance);
    if !instance.owned {
        crate::runtime::bring_to_front(instance.window());
        crate::runtime::focus_page(&instance.webview);
    }
}

/// `view.<view>.focus`: restored if minimized, in front (or its taskbar button flashes when
/// Windows refuses), its page focused. Answers whether it is now the active window.
pub(crate) fn focus(instance: &Instance) -> Outcome {
    let window = instance.window();
    if window.is_minimized() {
        window.set_minimized(false);
    }
    if instance.owned {
        crate::runtime::focus_owned(instance);
    } else {
        crate::runtime::bring_to_front(window);
        crate::runtime::focus_page(&instance.webview);
    }
    Outcome::json(&json!({ "focused": active(window) }))
}

/// A window event: recorded or reported for a window that reports (one Java opened), ignored
/// for any other.
pub(crate) fn on_event(views: &mut Views, window_id: WindowId, event: &WindowEvent) {
    let Some(id) = views.ids_by_window.get(&window_id).cloned() else { return };
    let Some(instance) = views.by_id.get_mut(&id) else { return };
    let Some(window) = instance.frame.own() else { return };
    let Some(reports) = instance.reports.as_mut() else { return };
    match event {
        WindowEvent::Resized(size) => {
            let size = size.to_logical::<f64>(window.scale_factor());
            reports.resized = Some((size.width, size.height));
            // Minimized, maximized and fullscreen change with a resize: reported when they do.
            let shown = (window.is_minimized(), window.is_maximized(), window.fullscreen().is_some());
            if shown != reports.shown {
                if shown.0 != reports.shown.0 {
                    // Minimized: the page is not seen (its visibilitychange) and the engine does not draw it.
                    let _ = instance.webview.set_visible(!shown.0);
                }
                reports.shown = shown;
                let (minimized, maximized, fullscreen) = shown;
                emit(&Message::new(format!("view.{id}.window-state")).payload(
                    json!({"minimized": minimized, "maximized": maximized, "fullscreen": fullscreen}).to_string(),
                ));
            }
        }
        WindowEvent::Moved(position) => {
            let position = position.to_logical::<f64>(window.scale_factor());
            reports.moved = Some((position.x, position.y));
        }
        WindowEvent::ScaleFactorChanged { scale_factor, .. } => {
            emit(&Message::new(format!("view.{id}.scale")).payload(json!({ "scale": scale_factor }).to_string()));
        }
        WindowEvent::ThemeChanged(theme) => {
            let theme = if *theme == tao::window::Theme::Dark { "dark" } else { "light" };
            emit(&Message::new(format!("view.{id}.system-theme")).payload(json!({ "theme": theme }).to_string()));
        }
        _ => {}
    }
}

/// Whether the close button of `window_id` asks Java instead of closing; tells Java if so.
pub(crate) fn close_requested(views: &Views, window_id: WindowId) -> bool {
    let Some(id) = views.ids_by_window.get(&window_id) else { return false };
    match views.by_id.get(id).and_then(|instance| instance.reports.as_ref()) {
        Some(reports) if reports.confirm_close => {
            emit(&Message::new(format!("view.{id}.close-requested")));
            true
        }
        _ => false,
    }
}

/// The end of a round: each reporting window's last size and position, and its focus if it changed.
pub(crate) fn flush(views: &mut Views) {
    for (id, instance) in views.by_id.iter_mut() {
        let Some(window) = instance.frame.own() else { continue };
        let Some(reports) = instance.reports.as_mut() else { continue };
        if let Some((width, height)) = reports.resized.take() {
            emit(&Message::new(format!("view.{id}.resized")).payload(json!({"width": width, "height": height}).to_string()));
        }
        if let Some((x, y)) = reports.moved.take() {
            emit(&Message::new(format!("view.{id}.moved")).payload(json!({"x": x, "y": y}).to_string()));
        }
        let focused = active(window);
        if focused != reports.focused {
            reports.focused = focused;
            emit(&Message::new(format!("view.{id}.focused")).payload(json!({ "focused": focused }).to_string()));
        }
    }
}

/// Files dragged onto a window opened with `fileDrop`: `enter` and `drop` with their paths,
/// `leave`. Positions are physical pixels from the page's top left. Paths go to Java, never to a log.
pub(crate) fn file_drop(view: &str, event: wry::DragDropEvent) {
    let (kind, paths, position) = match event {
        wry::DragDropEvent::Enter { paths, position } => ("enter", paths, Some(position)),
        wry::DragDropEvent::Drop { paths, position } => ("drop", paths, Some(position)),
        wry::DragDropEvent::Leave => ("leave", Vec::new(), None),
        _ => return, // over: dozens a second, and nothing new
    };
    let paths: Vec<String> = paths.iter().map(|p| p.to_string_lossy().into_owned()).collect();
    let (x, y) = position.unwrap_or_default();
    emit(&Message::new(format!("view.{view}.file-drop"))
        .payload(json!({"kind": kind, "paths": paths, "x": x, "y": y}).to_string()));
}

/// Whether `window` is the active one. On Windows the foreground window: Tao's own flag also
/// drops while its webview holds the keyboard.
pub(crate) fn active(window: &Window) -> bool {
    #[cfg(target_os = "windows")]
    {
        use tao::platform::windows::WindowExtWindows;
        #[link(name = "user32")]
        unsafe extern "system" {
            fn GetForegroundWindow() -> isize;
        }
        // SAFETY: no arguments; returns a handle or 0.
        let foreground = unsafe { GetForegroundWindow() };
        foreground != 0 && foreground == window.hwnd()
    }
    #[cfg(not(target_os = "windows"))]
    {
        window.is_focused()
    }
}

pub(crate) fn geometry(window: &Window) -> Geometry {
    let scale = window.scale_factor();
    let position = window.outer_position().unwrap_or_default().to_logical::<f64>(scale);
    let size = window.inner_size().to_logical::<f64>(scale);
    Geometry {
        x: position.x,
        y: position.y,
        width: size.width,
        height: size.height,
        scale_factor: scale,
        minimized: window.is_minimized(),
        maximized: window.is_maximized(),
        fullscreen: window.fullscreen().is_some(),
        focused: active(window),
        visible: window.is_visible(),
    }
}

/// The monitors, in the window's own logical pixels (as [`geometry`]'s are).
fn monitors(window: &Window) -> Vec<Monitor> {
    let scale = window.scale_factor();
    let key = |m: &tao::monitor::MonitorHandle| (m.position(), m.size());
    let primary = window.primary_monitor().map(|m| key(&m));
    let current = window.current_monitor().map(|m| key(&m));
    window
        .available_monitors()
        .map(|m| {
            let position = m.position().to_logical::<f64>(scale);
            let size = m.size().to_logical::<f64>(scale);
            Monitor {
                name: m.name().unwrap_or_default(),
                x: position.x,
                y: position.y,
                width: size.width,
                height: size.height,
                scale_factor: m.scale_factor(),
                primary: primary == Some(key(&m)),
                current: current == Some(key(&m)),
            }
        })
        .collect()
}

pub(crate) fn window_theme(theme: ThemeChoice) -> Option<tao::window::Theme> {
    match theme {
        ThemeChoice::System => None,
        ThemeChoice::Light => Some(tao::window::Theme::Light),
        ThemeChoice::Dark => Some(tao::window::Theme::Dark),
    }
}

#[cfg(target_os = "windows")]
fn webview_theme(theme: ThemeChoice) -> wry::Theme {
    match theme {
        ThemeChoice::System => wry::Theme::Auto,
        ThemeChoice::Light => wry::Theme::Light,
        ThemeChoice::Dark => wry::Theme::Dark,
    }
}

/// The page's `prefers-color-scheme`. WebView2 is told; WebKit follows the window's appearance.
#[cfg(target_os = "windows")]
fn page_theme(webview: &WebView, theme: ThemeChoice) -> Outcome {
    use wry::WebViewExtWindows;
    match webview.set_theme(webview_theme(theme)) {
        Ok(()) => Outcome::ok(),
        Err(e) => Outcome::error(500, e.to_string()),
    }
}

#[cfg(not(target_os = "windows"))]
fn page_theme(_webview: &WebView, _theme: ThemeChoice) -> Outcome {
    Outcome::ok()
}

/// The page's theme from the start (WebView2; WebKit follows the window).
#[cfg(target_os = "windows")]
pub(crate) fn with_page_theme(builder: wry::WebViewBuilder, theme: ThemeChoice) -> wry::WebViewBuilder {
    use wry::WebViewBuilderExtWindows;
    if theme == ThemeChoice::System { builder } else { builder.with_theme(webview_theme(theme)) }
}

#[cfg(not(target_os = "windows"))]
pub(crate) fn with_page_theme(builder: wry::WebViewBuilder<'_>, _theme: ThemeChoice) -> wry::WebViewBuilder<'_> {
    builder
}

/// The window's native handle, for code that talks to the system itself.
#[cfg(target_os = "windows")]
fn native_handle(window: &Window) -> Outcome {
    use tao::platform::windows::WindowExtWindows;
    Outcome::json(&json!({"kind": "hwnd", "handle": window.hwnd() as i64}))
}

#[cfg(target_os = "macos")]
fn native_handle(window: &Window) -> Outcome {
    use tao::platform::macos::WindowExtMacOS;
    Outcome::json(&json!({"kind": "nswindow", "handle": window.ns_window() as usize as i64}))
}

#[cfg(not(any(target_os = "windows", target_os = "macos")))]
fn native_handle(_window: &Window) -> Outcome {
    Outcome::error(501, "a window's native handle is given on Windows and macOS only")
}

/// The page's look of this feature: see-through, and its colour before it draws.
pub(crate) fn webview_look<'a>(mut builder: wry::WebViewBuilder<'a>, open: &OpenRequest) -> wry::WebViewBuilder<'a> {
    if open.transparent {
        builder = builder.with_transparent(true);
    }
    if let Some([r, g, b, a]) = open.background_color {
        builder = builder.with_background_color((r, g, b, a));
    }
    builder
}

/// The window options of this feature, on the builder.
pub(crate) fn window_builder(mut builder: tao::window::WindowBuilder, open: &OpenRequest) -> tao::window::WindowBuilder {
    use tao::dpi::LogicalPosition;
    builder = builder
        .with_transparent(open.transparent)
        .with_maximized(open.maximized)
        .with_always_on_top(open.always_on_top)
        .with_theme(window_theme(open.theme));
    if let (Some(x), Some(y)) = (open.x, open.y) {
        builder = builder.with_position(LogicalPosition::new(x, y));
    }
    if open.fullscreen {
        builder = builder.with_fullscreen(Some(Fullscreen::Borderless(None)));
    }
    if let (Some(width), Some(height)) = (open.min_width, open.min_height) {
        builder = builder.with_min_inner_size(LogicalSize::new(width, height));
    }
    if let Some([r, g, b, a]) = open.background_color {
        builder = builder.with_background_color((r, g, b, a));
    }
    builder
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_window_that_confirms_its_close_starts_with_what_it_was_opened_with() {
        let open: OpenRequest = payload::json(br#"{"confirmClose":true,"maximized":true}"#).unwrap();
        let reports = Reports::for_open(&open);
        assert!(reports.confirm_close);
        assert_eq!(reports.shown, (false, true, false));
    }
}
