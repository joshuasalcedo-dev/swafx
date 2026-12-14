//! Feature `dock`: views inside other windows (PROTOCOL.md §2.1, §5.9).
//!
//! * Embedded in another view's window (`app.open` with `parent`): a child webview there, placed
//!   with `view.<view>.place`, raised with `front`, moved and sized by a person when `floating`.
//! * Moving between windows (Windows): a window's view into another window (`view.<host>.adopt`,
//!   docking, an MDI child), an embedded view out into a window of its own (`detach`, tearing it off).
//! * Embedded in a window of another toolkit by its native handle (`parentWindow`, Windows): a
//!   JavaFX or Swing stage, whose thread is not ours.
//! * Where the pointer is (`app.cursor`), which of the app's windows is under it (`app.window-at`),
//!   and a person moving or sizing a window (`view.<view>.move`).
//!
//! **Threads.** A foreign parent's window belongs to another thread (the FX thread), which may be
//! busy or blocked. Nothing here waits on it: the view lives in a container window of this thread,
//! made hidden as the parent's child with `WS_EX_NOPARENTNOTIFY` (so making and destroying it sends
//! the parent nothing), shown with `SW_SHOWNA` and placed with `SWP_NOACTIVATE` (so nothing is
//! activated). The webview is a child of that container, on this thread. When the parent's window
//! is destroyed, Windows destroys the container with it: its `WM_DESTROY` closes the view; an
//! `IsWindow` check each round of the loop is the backstop.

use serde_json::json;
use crate::runtime::Target;

use crate::frame::Message;
use crate::payload::{self, AdoptBody, DetachBody, Outcome, PlaceBody, SetOwnerBody, WindowAtBody};
use crate::runtime::{emit, not_found, Frame, Instance, Opener, Views};

/// The subjects about a window of one's own: an embedded view refuses them (`400`).
const WINDOW_SUBJECTS: &[&str] = &[
    "title", "size", "position", "bounds", "state", "min-size", "geometry", "monitors", "theme", "handle", "window", "progress",
];

/// What an embedded view answers itself (`show`, `hide`, `focus`, its place), and what it refuses:
/// the subjects about a window. None for a view of its own window, or a subject that is not about
/// one (`eval`, `navigate`, …).
pub(crate) fn embedded(view: &str, rest: &[&str], instance: &mut Instance) -> Option<Outcome> {
    if matches!(instance.frame, Frame::Own(_)) {
        return None;
    }
    let action = match rest {
        [action] => *action,
        _ => return None,
    };
    Some(match action {
        "show" => show(instance),
        "hide" => hide(instance),
        "focus" => crate::runtime::result(instance.webview.focus()),
        _ if WINDOW_SUBJECTS.contains(&action) => {
            Outcome::error(400, format!("'{view}' is embedded: it has no window of its own; place it with place"))
        }
        _ => return None,
    })
}

/// Shown, without activating anything.
fn show(instance: &Instance) -> Outcome {
    match &instance.frame {
        Frame::Foreign { container, .. } => {
            native::show_no_activate(*container);
            Outcome::ok()
        }
        _ => crate::runtime::result(instance.webview.set_visible(true)),
    }
}

fn hide(instance: &Instance) -> Outcome {
    match &instance.frame {
        Frame::Foreign { container, .. } => {
            native::hide(*container);
            Outcome::ok()
        }
        _ => crate::runtime::result(instance.webview.set_visible(false)),
    }
}

/// The `view.<view>.*` subjects of this feature: `place`, `front`, `floating`, `adopt`, `detach`.
/// None for any other.
pub(crate) fn on_view(
    view: &str,
    rest: &[&str],
    payload: &[u8],
    target: &Target,
    views: &mut Views,
) -> Option<Outcome> {
    let action = match rest {
        [action @ ("place" | "front" | "floating" | "adopt" | "detach" | "client" | "set-owner")] => *action,
        _ => return None,
    };
    let Some(instance) = views.by_id.get(view) else { return Some(not_found(view)) };
    if instance.opener != Opener::Java {
        return Some(crate::runtime::extensions_window(view));
    }
    Some(match action {
        "place" => match payload::json::<PlaceBody>(payload) {
            Ok(body) => place(view, instance, body),
            Err(error) => error,
        },
        "set-owner" => match payload::json::<SetOwnerBody>(payload) {
            Ok(body) => set_owner(view, instance, body),
            Err(error) => error,
        },
        "front" => front(view, instance),
        "client" => client(view, instance),
        "floating" => floating(view, payload, views),
        "adopt" => match payload::json::<AdoptBody>(payload) {
            Ok(body) => native::adopt(view, body, views),
            Err(error) => error,
        },
        _ => match payload::json::<DetachBody>(payload) {
            Ok(body) => native::detach(view, body, target, views),
            Err(error) => error,
        },
    })
}

/// `view.<view>.place`: where an embedded view sits in its window: logical pixels (the parent's
/// scale), or physical with `"physical": true`, from the top left of the parent's client area.
fn place(view: &str, instance: &Instance, body: PlaceBody) -> Outcome {
    if !(body.width >= 0.0 && body.height >= 0.0) {
        return Outcome::error(400, "width and height must not be negative");
    }
    match &instance.frame {
        Frame::Own(_) => Outcome::error(400, format!("'{view}' is a window: move it with position, size or bounds")),
        Frame::Foreign { parent, container } => {
            let scale = if body.physical { 1.0 } else { native::scale_of(*parent) };
            let p = |v: f64| (v * scale).round() as i32;
            let (width, height) = (p(body.width).max(1), p(body.height).max(1));
            native::place(*container, p(body.x), p(body.y), width, height);
            set_webview_bounds(&instance.webview, 0.0, 0.0, width as f64, height as f64, true)
        }
        Frame::Embedded { container: Some(container), window, .. } => {
            let scale = if body.physical { 1.0 } else { window.scale_factor() };
            let p = |v: f64| (v * scale).round() as i32;
            let (width, height) = (p(body.width).max(1), p(body.height).max(1));
            native::place(*container, p(body.x), p(body.y), width, height);
            set_webview_bounds(&instance.webview, 0.0, 0.0, width as f64, height as f64, true)
        }
        Frame::Embedded { container: None, .. } => {
            set_webview_bounds(&instance.webview, body.x, body.y, body.width.max(1.0), body.height.max(1.0), body.physical)
        }
    }
}

pub(crate) fn set_webview_bounds(webview: &wry::WebView, x: f64, y: f64, width: f64, height: f64, physical: bool) -> Outcome {
    use wry::dpi::{LogicalPosition, LogicalSize, PhysicalPosition, PhysicalSize};
    let rect = if physical {
        wry::Rect {
            position: PhysicalPosition::new(x as i32, y as i32).into(),
            size: PhysicalSize::new(width as u32, height as u32).into(),
        }
    } else {
        wry::Rect { position: LogicalPosition::new(x, y).into(), size: LogicalSize::new(width, height).into() }
    };
    crate::runtime::result(webview.set_bounds(rect))
}

/// `view.<view>.client`: where a window's client area (the page's) is on the screen, physical
/// pixels, and the window's scale: what a drop on it is measured against.
fn client(view: &str, instance: &Instance) -> Outcome {
    let Some(window) = instance.own_window() else {
        return Outcome::error(400, format!("'{view}' is embedded: ask the window it is in"));
    };
    match window.inner_position() {
        Ok(at) => {
            let size = window.inner_size();
            Outcome::json(&json!({"x": at.x, "y": at.y, "width": size.width, "height": size.height, "scale": window.scale_factor()}))
        }
        Err(e) => Outcome::error(501, format!("a window's place is not known here: {e}")),
    }
}

/// `view.<view>.set-owner`: re-owns an open owned window to a new owner (its native handle,
/// HWND), keeping its page. For a window of its own only: an embedded or foreign view has no
/// owner to change (`400`). The host repositions it after with `bounds`.
fn set_owner(view: &str, instance: &Instance, body: SetOwnerBody) -> Outcome {
    match &instance.frame {
        Frame::Own(window) => native::set_owner(native::hwnd_of(window), body.owner_window),
        _ => Outcome::error(400, format!("'{view}' is embedded: it has no window of its own to re-own")),
    }
}

/// `view.<view>.front`: an embedded view above the others in its window.
fn front(view: &str, instance: &Instance) -> Outcome {
    match &instance.frame {
        Frame::Own(_) => Outcome::error(400, format!("'{view}' is a window: focus brings a window forward")),
        _ => native::to_front(native::frame_window(instance)),
    }
}

/// `view.<view>.floating`: `true` (text): an embedded view a person moves and sizes inside its
/// window, as an MDI child; its moves are reported (`move`). With the page bridge (feature
/// `bridge`), its page starts a move from a drag region, a sizing from its edges, and raises it
/// when clicked (bridge.js).
fn floating(view: &str, payload: &[u8], views: &mut Views) -> Outcome {
    let on = match payload::text(payload).map(str::trim) {
        Ok("true") => true,
        Ok("false") => false,
        Ok(_) => return Outcome::error(400, "floating is true or false"),
        Err(error) => return error,
    };
    let Some(instance) = views.by_id.get_mut(view) else { return not_found(view) };
    if matches!(instance.frame, Frame::Own(_)) {
        return Outcome::error(400, format!("'{view}' is a window: it floats already"));
    }
    if on && !instance.floating {
        crate::pointer::watch_moves(native::frame_window(instance), move_reporter(view.to_string()));
    }
    instance.floating = on;
    #[cfg(feature = "bridge")]
    crate::page::floating(instance, on);
    Outcome::ok()
}

/// How a person's move of a view's window (or of a floating view in its window) goes to Java:
/// `view.<view>.move`.
pub(crate) fn move_reporter(view: String) -> crate::pointer::OnMove {
    Box::new(move |m: crate::pointer::Move| {
        let (x, y, width, height) = m.bounds;
        let (ctrl, shift, alt) = m.keys;
        emit(&Message::new(format!("view.{view}.move")).payload(
            json!({"phase": m.phase, "x": x, "y": y, "width": width, "height": height, "cursorX": m.cursor.0,
                   "cursorY": m.cursor.1, "ctrl": ctrl, "shift": shift, "alt": alt})
            .to_string(),
        ));
    })
}

/// `app.cursor`: where the pointer is, in physical pixels and in the logical pixels of the monitor
/// it is on, and that monitor's scale.
pub(crate) fn cursor(target: &Target) -> Outcome {
    match target.cursor_position() {
        Ok(at) => {
            let scale = target
                .available_monitors()
                .find(|m| {
                    let (p, s) = (m.position(), m.size());
                    at.x >= p.x as f64 && at.y >= p.y as f64 && at.x < (p.x + s.width as i32) as f64 && at.y < (p.y + s.height as i32) as f64
                })
                .map(|m| m.scale_factor())
                .unwrap_or(1.0);
            Outcome::json(&json!({"x": at.x / scale, "y": at.y / scale, "physicalX": at.x, "physicalY": at.y, "scale": scale}))
        }
        Err(e) => Outcome::error(501, format!("the pointer's place is not known here: {e}")),
    }
}

/// `app.window-at`: which of the app's windows (Java's, of their own) is at a screen point
/// (physical pixels), as the system stacks them; with `except`, the first below that view's window
/// there (the one being dragged). `{"view": null}` when none of ours is there.
pub(crate) fn window_at(payload: &[u8], views: &Views) -> Outcome {
    let at = match payload::json::<WindowAtBody>(payload) {
        Ok(at) => at,
        Err(error) => return error,
    };
    let own = |instance: &Instance| match &instance.frame {
        Frame::Own(window) if instance.opener == Opener::Java => Some(native::hwnd_of(window)),
        _ => None,
    };
    let ours: Vec<(String, isize)> = views.by_id.iter().filter_map(|(id, v)| own(v).map(|h| (id.clone(), h))).collect();
    let hwnd = match at.except.as_deref().and_then(|e| views.by_id.get(e)).and_then(own) {
        Some(except) => {
            let top = crate::pointer::window_below(except, at.x, at.y);
            if ours.iter().any(|(_, h)| *h == top) { top } else { 0 }
        }
        None => crate::pointer::window_at(at.x, at.y),
    };
    let view = ours.into_iter().find(|(_, h)| hwnd != 0 && *h == hwnd).map(|(id, _)| id);
    Outcome::json(&json!({ "view": view }))
}

/// The end of a round: views whose foreign parent is gone are closed (with their `closed`).
/// Whether any view still has a foreign parent: the loop then wakes now and then to check.
pub(crate) fn tick(views: &mut Views) -> bool {
    let gone: Vec<String> = views
        .by_id
        .iter()
        .filter(|(_, v)| match v.frame {
            Frame::Foreign { parent, container } => native::destroyed(container) || !native::is_window(parent),
            _ => false,
        })
        .map(|(id, _)| id.clone())
        .collect();
    for view in gone {
        log::debug!("the window {view} was embedded in is gone: it closes");
        views.close(&view);
    }
    views.by_id.values().any(|v| matches!(v.frame, Frame::Foreign { .. }))
}

/// A foreign parent, checked (`400` unless it is a window), and a hidden container of ours in it.
pub(crate) fn foreign_container(parent: isize, x: f64, y: f64, width: f64, height: f64) -> Result<isize, Outcome> {
    if !native::is_window(parent) {
        return Err(Outcome::error(400, "parentWindow is not a window"));
    }
    let scale = native::scale_of(parent);
    let p = |v: f64| (v * scale).round() as i32;
    match native::container(parent, p(x), p(y), p(width).max(1), p(height).max(1)) {
        0 => Err(Outcome::error(500, "a place for the view could not be made in parentWindow")),
        container => Ok(container),
    }
}

/// A native window handle, as Wry's child webviews take their parent.
pub(crate) struct RawHwnd(pub isize);

#[cfg(target_os = "windows")]
impl wry::raw_window_handle::HasWindowHandle for RawHwnd {
    fn window_handle(&self) -> Result<wry::raw_window_handle::WindowHandle<'_>, wry::raw_window_handle::HandleError> {
        use std::num::NonZeroIsize;
        use wry::raw_window_handle::{RawWindowHandle, Win32WindowHandle, WindowHandle};
        let hwnd = NonZeroIsize::new(self.0).ok_or(wry::raw_window_handle::HandleError::Unavailable)?;
        // SAFETY: a live window of ours (the container), for as long as the webview is built.
        Ok(unsafe { WindowHandle::borrow_raw(RawWindowHandle::Win32(Win32WindowHandle::new(hwnd))) })
    }
}

/// The Windows side: windows of ours inside others, and moving views between windows.
#[cfg(target_os = "windows")]
pub(crate) mod native {
    use std::cell::RefCell;
    use std::collections::HashSet;
    use std::rc::Rc;

    use serde_json::json;
    use crate::runtime::Target;
    use tao::window::Window;
    use windows_sys::Win32::Foundation::{HWND, LPARAM, LRESULT, WPARAM};
    use windows_sys::Win32::UI::HiDpi::GetDpiForWindow;
    use windows_sys::Win32::UI::WindowsAndMessaging::{
        CreateWindowExW, DefWindowProcW, DestroyWindow, GWLP_HWNDPARENT, HWND_TOP, IsWindow, RegisterClassExW, SW_HIDE,
        SW_SHOWNA, SWP_NOACTIVATE, SWP_NOMOVE, SWP_NOSIZE, SWP_NOZORDER, SetWindowLongPtrW, SetWindowPos, ShowWindow,
        WM_DESTROY, WM_ERASEBKGND, WNDCLASSEXW, WS_CHILD, WS_CLIPCHILDREN, WS_CLIPSIBLINGS, WS_EX_NOPARENTNOTIFY,
    };

    use crate::frame::Message;
    use crate::payload::{AdoptBody, DetachBody, Outcome};
    use crate::runtime::{emit, not_found, Frame, Instance, Opener, Views};

    thread_local! {
        /// Containers that got `WM_DESTROY` (their parent's window was destroyed with them).
        static DESTROYED: RefCell<HashSet<isize>> = RefCell::new(HashSet::new());
    }

    const CLASS: &str = "SwaswaWebviewHost\0";

    unsafe extern "system" fn host_proc(hwnd: HWND, message: u32, wparam: WPARAM, lparam: LPARAM) -> LRESULT {
        match message {
            WM_DESTROY => {
                DESTROYED.with(|d| d.borrow_mut().insert(hwnd as isize));
                0
            }
            WM_ERASEBKGND => 1, // the webview paints all of it
            _ => unsafe { DefWindowProcW(hwnd, message, wparam, lparam) },
        }
    }

    fn class() -> *const u16 {
        static NAME: std::sync::OnceLock<Vec<u16>> = std::sync::OnceLock::new();
        thread_local!(static REGISTERED: std::cell::Cell<bool> = const { std::cell::Cell::new(false) });
        let name = NAME.get_or_init(|| CLASS.encode_utf16().collect());
        if !REGISTERED.with(|r| r.get()) {
            let class = WNDCLASSEXW {
                cbSize: std::mem::size_of::<WNDCLASSEXW>() as u32,
                lpfnWndProc: Some(host_proc),
                lpszClassName: name.as_ptr(),
                // SAFETY: zeroed is a valid WNDCLASSEXW for the rest (no icon, cursor, menu).
                ..unsafe { std::mem::zeroed() }
            };
            // SAFETY: a filled class; registering twice fails harmlessly.
            unsafe { RegisterClassExW(&class) };
            REGISTERED.with(|r| r.set(true));
        }
        name.as_ptr()
    }

    /// A hidden window of ours inside `parent` (physical pixels of its client area), for a view.
    /// `WS_EX_NOPARENTNOTIFY`: making and destroying it sends the parent's thread nothing.
    pub fn container(parent: isize, x: i32, y: i32, width: i32, height: i32) -> isize {
        // SAFETY: a registered class; the parent was checked to be a window.
        let hwnd = unsafe {
            CreateWindowExW(
                WS_EX_NOPARENTNOTIFY,
                class(),
                std::ptr::null(),
                WS_CHILD | WS_CLIPCHILDREN | WS_CLIPSIBLINGS,
                x,
                y,
                width,
                height,
                parent as HWND,
                std::ptr::null_mut(),
                std::ptr::null_mut(),
                std::ptr::null(),
            )
        };
        hwnd as isize
    }

    /// A container destroyed by Windows (with its parent), once: the view is closed for it.
    pub fn destroyed(container: isize) -> bool {
        DESTROYED.with(|d| d.borrow().contains(&container))
    }

    pub fn destroy(container: isize) {
        let was = DESTROYED.with(|d| d.borrow_mut().remove(&container));
        if !was && is_window(container) {
            // SAFETY: our own window, on its thread.
            unsafe { DestroyWindow(container as HWND) };
            DESTROYED.with(|d| d.borrow_mut().remove(&container));
        }
    }

    pub fn is_window(hwnd: isize) -> bool {
        // SAFETY: IsWindow takes any value.
        hwnd != 0 && unsafe { IsWindow(hwnd as HWND) } != 0
    }

    /// Physical pixels per logical one of `hwnd`'s monitor (its DPI / 96). Sends nothing.
    pub fn scale_of(hwnd: isize) -> f64 {
        // SAFETY: any window handle; 0 when it is not one.
        let dpi = unsafe { GetDpiForWindow(hwnd as HWND) };
        if dpi == 0 { 1.0 } else { dpi as f64 / 96.0 }
    }

    pub fn show_no_activate(hwnd: isize) {
        // SAFETY: our own window, on its thread.
        unsafe { ShowWindow(hwnd as HWND, SW_SHOWNA) };
    }

    pub fn hide(hwnd: isize) {
        // SAFETY: our own window, on its thread.
        unsafe { ShowWindow(hwnd as HWND, SW_HIDE) };
    }

    /// Moves and sizes a child window inside its parent (physical pixels), activating nothing.
    pub fn place(hwnd: isize, x: i32, y: i32, width: i32, height: i32) {
        // SAFETY: our own window, on its thread.
        unsafe { SetWindowPos(hwnd as HWND, std::ptr::null_mut(), x, y, width.max(1), height.max(1), SWP_NOZORDER | SWP_NOACTIVATE) };
    }

    /// Above its siblings in its window.
    pub fn to_front(hwnd: isize) -> Outcome {
        // SAFETY: our own window, on its thread.
        unsafe { SetWindowPos(hwnd as HWND, HWND_TOP, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE) };
        Outcome::ok()
    }

    pub fn hwnd_of(window: &Window) -> isize {
        use tao::platform::windows::WindowExtWindows;
        window.hwnd()
    }

    /// Changes the owner of a top-level (not child) window: `GWLP_HWNDPARENT` is its owner, despite
    /// the name. The window keeps staying above its owner, hiding and minimizing with it. Re-asserts
    /// its z-order so it sits above the new owner at once, activating nothing. The host places it
    /// again after with `bounds`.
    pub fn set_owner(hwnd: isize, owner: isize) -> Outcome {
        // SAFETY: our own window, on its thread; any isize is a valid new owner (0 removes it).
        unsafe {
            SetWindowLongPtrW(hwnd as HWND, GWLP_HWNDPARENT, owner);
            SetWindowPos(hwnd as HWND, HWND_TOP, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
        }
        Outcome::ok()
    }

    /// Hands the mouse to the system's own moving of a child window, as a press on a title bar
    /// does, from where the pointer is now (a floating view's page started it: bridge.js).
    #[cfg(feature = "bridge")]
    pub fn start_move(hwnd: isize) {
        use windows_sys::Win32::Foundation::POINT;
        use windows_sys::Win32::UI::Input::KeyboardAndMouse::ReleaseCapture;
        use windows_sys::Win32::UI::WindowsAndMessaging::{GetCursorPos, HTCAPTION, PostMessageW, WM_NCLBUTTONDOWN};
        let mut at = POINT { x: 0, y: 0 };
        // SAFETY: our own window, on its thread; a POINT of ours.
        unsafe {
            if GetCursorPos(&mut at) == 0 {
                return;
            }
            // MAKELPARAM(x, y): screen coordinates, 16 bits each.
            let position = ((at.y as u16 as u32) << 16 | (at.x as u16 as u32)) as isize;
            ReleaseCapture();
            PostMessageW(hwnd as HWND, WM_NCLBUTTONDOWN, HTCAPTION as usize, position);
        }
    }

    /// The system's own sizing of a child window from an edge (`n`, `se`, …), kept inside its parent.
    #[cfg(feature = "bridge")]
    pub fn start_size(hwnd: isize, edge: &str) {
        use windows_sys::Win32::UI::Input::KeyboardAndMouse::ReleaseCapture;
        use windows_sys::Win32::UI::WindowsAndMessaging::{PostMessageW, WM_SYSCOMMAND};
        let code = match edge {
            "w" => 1,
            "e" => 2,
            "n" => 3,
            "nw" => 4,
            "ne" => 5,
            "s" => 6,
            "sw" => 7,
            "se" => 8,
            _ => return,
        };
        // SAFETY: our own window, on its thread.
        unsafe {
            ReleaseCapture();
            PostMessageW(hwnd as HWND, WM_SYSCOMMAND, 0xF000 + code, 0); // SC_SIZE + WMSZ_*
        }
    }

    /// The native window a view moves and stacks by: its container, or its webview's own.
    pub fn frame_window(instance: &Instance) -> isize {
        use wry::WebViewExtWindows;
        match &instance.frame {
            Frame::Foreign { container, .. } | Frame::Embedded { container: Some(container), .. } => *container,
            _ => instance.webview.hwnd().0 as isize,
        }
    }

    /// `view.<host>.adopt`: the window's view `body.view` into `host`'s window at the bounds given
    /// (logical pixels), its page running on; its own window goes, without a `closed`.
    pub fn adopt(host: &str, body: AdoptBody, views: &mut Views) -> Outcome {
        use wry::WebViewExtWindows;
        let host_window = match views.by_id.get(host).map(|h| &h.frame) {
            Some(Frame::Own(window)) => Rc::clone(window),
            Some(_) => return Outcome::error(400, format!("'{host}' is embedded: a view moves into a window")),
            None => return not_found(host),
        };
        if body.view == host {
            return Outcome::error(400, "a window cannot take its own view in");
        }
        match views.by_id.get(&body.view) {
            None => return not_found(&body.view),
            Some(child) if child.opener != Opener::Java => return crate::runtime::extensions_window(&body.view),
            Some(child) if !matches!(child.frame, Frame::Own(_)) => {
                return Outcome::error(400, format!("'{}' is embedded already: place or detach it", body.view));
            }
            Some(_) => {}
        }
        let scale = host_window.scale_factor();
        let p = |v: f64| (v * scale).round() as i32;
        let dock = container(hwnd_of(&host_window), p(body.x), p(body.y), p(body.width).max(1), p(body.height).max(1));
        if dock == 0 {
            return Outcome::error(500, "a place for the view could not be made in the window");
        }
        let child = views.by_id.get_mut(&body.view).expect("checked above");
        if let Err(e) = child.webview.reparent(dock) {
            destroy(dock);
            return Outcome::error(500, format!("the view could not move: {e}"));
        }
        if let Frame::Own(window) = &child.frame {
            views.ids_by_window.remove(&window.id());
        }
        // Its own window's last reference goes: the window closes, without a word to Java.
        child.frame = Frame::Embedded { parent: host.to_string(), window: Rc::clone(&host_window), container: Some(dock) };
        child.reports_off();
        let _ = super::set_webview_bounds(&child.webview, 0.0, 0.0, p(body.width).max(1) as f64, p(body.height).max(1) as f64, true);
        show_no_activate(dock);
        to_front(dock);
        let _ = child.webview.set_visible(true);
        crate::pointer::watch_moves(dock, super::move_reporter(body.view.clone()));
        emit(&Message::new(format!("view.{}.reparented", body.view)).payload(json!({ "host": host }).to_string()));
        Outcome::ok()
    }

    /// `view.<view>.detach`: an embedded (or adopted) view out into a window of its own, its page
    /// running on; with `followCursor`, the window follows the mouse as a dragged title bar does.
    pub fn detach(view: &str, body: DetachBody, target: &Target, views: &mut Views) -> Outcome {
        use wry::WebViewExtWindows;
        let Some(instance) = views.by_id.get(view) else { return not_found(view) };
        match &instance.frame {
            Frame::Own(_) => return Outcome::error(400, format!("'{view}' has a window of its own already")),
            Frame::Foreign { .. } => return Outcome::error(400, format!("'{view}' is in another program's window: close it instead")),
            Frame::Embedded { .. } => {}
        }
        if !(body.width > 0.0 && body.height > 0.0) {
            return Outcome::error(400, "a window's size must be positive");
        }
        let title = body.title.clone().unwrap_or_else(|| "WebView".to_string());
        let mut builder = tao::window::WindowBuilder::new()
            .with_title(&title)
            .with_inner_size(tao::dpi::LogicalSize::new(body.width, body.height));
        if let (Some(x), Some(y)) = (body.x, body.y) {
            builder = builder.with_position(tao::dpi::LogicalPosition::new(x, y));
        }
        let window = match builder.build(target) {
            Ok(window) => window,
            Err(e) => return Outcome::error(500, format!("a window could not be made: {e}")),
        };
        if body.follow_cursor
            && body.x.is_none()
            && let Ok(at) = target.cursor_position()
        {
            // Under the pointer, held by its title bar near the middle, as if dragged out by it.
            let half = body.width * window.scale_factor() / 2.0;
            window.set_outer_position(tao::dpi::PhysicalPosition::new(at.x - half, at.y - 12.0));
        }
        let hwnd = hwnd_of(&window);
        if let Err(e) = instance.webview.reparent(hwnd) {
            return Outcome::error(500, format!("the view could not move: {e}"));
        }
        let size = window.inner_size();
        let instance = views.by_id.get_mut(view).expect("there");
        if let Frame::Embedded { container: Some(dock), .. } = &instance.frame {
            destroy(*dock);
        }
        let _ = super::set_webview_bounds(&instance.webview, 0.0, 0.0, size.width as f64, size.height as f64, true);
        let window = Rc::new(window);
        views.ids_by_window.insert(window.id(), view.to_string());
        instance.title = title;
        instance.frame = Frame::Own(window);
        instance.fills = true;
        instance.floating = false;
        crate::pointer::watch_moves(hwnd, super::move_reporter(view.to_string()));
        if body.follow_cursor
            && let Frame::Own(window) = &instance.frame
            && let Err(e) = window.drag_window()
        {
            log::debug!("the torn-off window could not follow the mouse: {e}");
        }
        emit(&Message::new(format!("view.{view}.reparented")).payload(json!({ "host": null }).to_string()));
        Outcome::ok()
    }
}

/// Elsewhere: no foreign parents, no moving between windows (`501`).
#[cfg(not(target_os = "windows"))]
pub(crate) mod native {
    use crate::runtime::Target;
    use tao::window::Window;

    use crate::frame::Message;
    use crate::payload::{AdoptBody, DetachBody, Outcome};
    use crate::runtime::{Instance, Views};

    const ONLY_WINDOWS: &str = "views move between windows on Windows only, for now";

    pub fn container(_parent: isize, _x: i32, _y: i32, _width: i32, _height: i32) -> isize {
        0
    }
    pub fn destroyed(_container: isize) -> bool {
        false
    }
    pub fn destroy(_container: isize) {}
    pub fn is_window(_hwnd: isize) -> bool {
        false
    }
    pub fn scale_of(_hwnd: isize) -> f64 {
        1.0
    }
    pub fn show_no_activate(_hwnd: isize) {}
    pub fn hide(_hwnd: isize) {}
    pub fn place(_hwnd: isize, _x: i32, _y: i32, _width: i32, _height: i32) {}
    pub fn to_front(_hwnd: isize) -> Outcome {
        Outcome::error(501, ONLY_WINDOWS)
    }
    pub fn hwnd_of(_window: &Window) -> isize {
        0
    }
    pub fn set_owner(_hwnd: isize, _owner: isize) -> Outcome {
        Outcome::error(501, ONLY_WINDOWS)
    }
    #[cfg(feature = "bridge")]
    pub fn start_move(_hwnd: isize) {}
    #[cfg(feature = "bridge")]
    pub fn start_size(_hwnd: isize, _edge: &str) {}
    pub fn frame_window(_instance: &Instance) -> isize {
        0
    }
    pub fn adopt(_host: &str, _body: AdoptBody, _views: &mut Views) -> Outcome {
        Outcome::error(501, ONLY_WINDOWS)
    }
    pub fn detach(_view: &str, _body: DetachBody, _target: &Target, _views: &mut Views) -> Outcome {
        Outcome::error(501, ONLY_WINDOWS)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_subject_about_a_window_is_refused_by_an_embedded_view() {
        // What on_view reaches for a view's own window must be here, or an embedded view would get there.
        for subject in ["title", "size", "position", "bounds", "state", "min-size", "geometry", "monitors", "theme", "handle", "window", "progress"] {
            assert!(WINDOW_SUBJECTS.contains(&subject), "{subject}");
        }
    }

    #[test]
    fn set_owner_needs_just_owner_window() {
        assert!(crate::payload::json::<SetOwnerBody>(br#"{"ownerWindow":4242}"#).is_ok());
        // ownerWindow is required (no default), and unknown keys are refused.
        assert!(crate::payload::json::<SetOwnerBody>(b"{}").is_err());
        assert!(crate::payload::json::<SetOwnerBody>(br#"{"ownerWindow":4242,"x":1}"#).is_err());
    }
}
