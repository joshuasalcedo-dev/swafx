//! Feature `bridge`, the event loop's side: what a window Java opened gets so its page and Java can
//! talk (PROTOCOL.md §2.3–2.4), and what comes back from the page.
//!
//! * At `app.open`: the IPC handler (small calls, the page's window actions, shortcuts, canvases
//!   drawn), the `swaswa` custom protocol (large calls, routes, the app's files, held polls), the
//!   bridge script (`bridge.js`, `window.__swaswa`), and, when asked, the shortcut listener and a
//!   navigation guard. A window an extension opens gets none of it ([`crate::runtime::attachments`]).
//! * Java's answers to calls (`view.<view>.call.<n>`), its emits (`view.<view>.emit.<…topic>`) and
//!   its pictures for the page's canvases (`view.<view>.frame.<canvas>`).
//! * What the page asks of its own window (`WIN <action>`): move, minimize, maximize, close, resize
//!   from an edge; for a floating embedded view, move, size and raise it inside its window.
//!
//! The IPC handler runs outside the loop's own callback: it sends Java's messages itself and hands
//! the rest to the loop ([`crate::runtime::ToLoop::Page`]).

use std::collections::HashMap;
use std::sync::{Arc, Mutex};

use serde_json::json;
use wry::WebViewBuilder;

use crate::bridge::{self, Emit, Frame, FromPage, Link};
use crate::frame::Message;
use crate::payload::{OpenRequest, Outcome};
use crate::runtime::{emit, post, Instance, ReplyTo, ToLoop, Views};

/// Small pushes that have built up go out at this size, whatever else is going on.
const PUSH_BATCH: usize = 1024 * 1024;

/// One view's side of the bridge, kept with it.
pub(crate) struct PageSide {
    link: Arc<Mutex<Link>>,
    /// Small pushes waiting to go out as one script: at the end of this round of the event loop,
    /// before the next call answer, or once they add up to [`PUSH_BATCH`].
    pushes: Vec<String>,
    pushes_size: usize,
    /// For each canvas, the picture Java waits to see drawn, and where its reply goes.
    frame_replies: HashMap<String, (u64, ReplyTo)>,
    next_frame: u64,
}

impl Drop for PageSide {
    /// However the view goes, the page's waiting requests are answered while the webview still exists.
    fn drop(&mut self) {
        lock(&self.link).close();
        for (canvas, (_, reply)) in self.frame_replies.drain() {
            reply.send(Outcome::error(410, format!("the view closed before '{canvas}' was drawn")));
        }
    }
}

/// What the page sent that the loop must act on.
pub(crate) enum PageEvent {
    /// A refusal to settle in the page at once (a call from an origin the window does not allow).
    Refuse(String),
    /// An action on the page's own window (`WIN <action>`), from a page the window allows.
    Window(String),
    /// A canvas's picture, drawn, or why not.
    Drawn { canvas: String, seq: u64, error: Option<String> },
}

fn lock(link: &Mutex<Link>) -> std::sync::MutexGuard<'_, Link> {
    link.lock().unwrap_or_else(|e| e.into_inner())
}

/// The origins a window's bridge answers: those given, or the origin of its `url` (`null` for
/// HTML it was given), plus the protocol's own when it serves the app's files. An embedded view
/// answers only origins it was given.
pub(crate) fn origins(open: &OpenRequest, embedded: bool) -> Vec<String> {
    let mut origins = match (&open.origins, embedded, &open.url) {
        (Some(given), _, _) => given.clone(),
        (None, true, _) => Vec::new(),
        (None, false, Some(url)) => bridge::origin_of(url).into_iter().collect(),
        (None, false, None) => vec!["null".to_string()],
    };
    if open.assets.is_some() {
        origins.extend(bridge::origin_of(bridge::base_url()));
    }
    origins
}

/// The runtime's scripts a window with the bridge gets, by name, for [`crate::runtime::Attachments`].
pub(crate) fn scripts(open: &OpenRequest) -> Vec<&'static str> {
    let mut scripts = vec!["bridge"];
    if !open.shortcuts.is_empty() {
        scripts.push("shortcuts");
    }
    if !open.decorations && open.resizable {
        scripts.push("frameless");
    }
    scripts
}

/// The bridge on `builder`, for view `view` opened with `open`: its page side, kept with the view.
pub(crate) fn attach<'a>(mut builder: WebViewBuilder<'a>, view: &str, open: &OpenRequest, embedded: bool) -> (WebViewBuilder<'a>, PageSide) {
    let origins = origins(open, embedded);
    let link = Link::with_assets(view, origins.clone(), open.assets.clone());
    builder = https_scheme(builder).with_initialization_script(bridge::script());
    if !open.shortcuts.is_empty() {
        builder = builder.with_initialization_script(shortcut_script(&open.shortcuts));
    }
    if !open.decorations && open.resizable {
        // No system frame to grab: the bridge resizes the window from the page's edges (bridge.js).
        builder = builder.with_initialization_script("window.__swaswa_frameless = true;");
    }
    if let Some(allowed) = &open.navigation {
        // Where the window's own pages are: its bridge origins, its url's, the app's files', and any
        // given. A link anywhere else opens in the system's browser, never in place of the app.
        let mut home = origins.clone();
        home.extend(open.url.as_deref().and_then(bridge::origin_of));
        home.extend(bridge::origin_of(bridge::base_url()));
        home.extend(allowed.iter().cloned());
        builder = builder.with_navigation_handler(move |url| match bridge::navigation(&url, &home) {
            bridge::Navigation::Stay => true,
            bridge::Navigation::Browser => {
                crate::runtime::open_in_browser(&url);
                false
            }
            bridge::Navigation::Refuse => {
                log::warn!("a page tried to go to a page of {}: refused", bridge::page_origin(&url));
                false
            }
        });
    }
    let (ipc_link, page_link, ipc_view) = (Arc::clone(&link), Arc::clone(&link), view.to_string());
    builder = builder
        .with_ipc_handler(move |request| from_page(&request, &ipc_view, &ipc_link))
        .with_asynchronous_custom_protocol(bridge::SCHEME.into(), move |_, request, responder| {
            let call = lock(&page_link).request(request, responder);
            if let Some(call) = call {
                emit(&call);
            }
        });
    (builder, PageSide { link, pushes: Vec::new(), pushes_size: 0, frame_replies: HashMap::new(), next_frame: 0 })
}

/// What a page sends over IPC: a small call (a frame), an action on its window, a shortcut, a
/// canvas drawn. Anything else is ignored.
fn from_page(request: &wry::http::Request<String>, view: &str, link: &Mutex<Link>) {
    let raw = request.body();
    let page = bridge::page_origin(&request.uri().to_string());
    if let Some(action) = raw.strip_prefix("WIN ") {
        // Only a page the bridge allows moves or closes its window.
        if lock(link).allows(&page) {
            post(ToLoop::Page { view: view.to_string(), event: PageEvent::Window(action.to_string()) });
        }
    } else if let Some(shortcut) = raw.strip_prefix("KEY ") {
        if lock(link).allows(&page) {
            emit(&Message::new(format!("view.{view}.shortcut")).payload(json!({ "shortcut": shortcut }).to_string()));
        }
    } else if let Some(drawn) = raw.strip_prefix("FRM ") {
        // "FRM <seq> <canvas>", or "FRM <seq> <canvas> <why not>".
        let mut parts = drawn.splitn(3, ' ');
        let (seq, canvas, error) = (parts.next(), parts.next(), parts.next());
        if let (Some(Ok(seq)), Some(canvas)) = (seq.map(str::parse::<u64>), canvas)
            && bridge::canvas_name(canvas)
            && lock(link).allows(&page)
        {
            let event = PageEvent::Drawn { canvas: canvas.to_string(), seq, error: error.map(str::to_string) };
            post(ToLoop::Page { view: view.to_string(), event });
        }
    } else if raw.starts_with("MSG ") {
        let outcome = lock(link).from_ipc(raw, &request.uri().to_string());
        match outcome {
            FromPage::Java(call) => emit(&call),
            // Run by the loop, which owns the webview; this handler only borrows the page.
            FromPage::Page(script) => post(ToLoop::Page { view: view.to_string(), event: PageEvent::Refuse(script) }),
            FromPage::Nothing => {}
        }
    }
}

/// The `view.<view>.*` subjects of this feature: `call.<n>`, `emit.<…topic>`, `frame.<canvas>`,
/// `shortcuts`. None for any other; `Some(None)` when the reply comes later, or never (a call's answer).
pub(crate) fn on_view(rest: &[&str], message: &Message, reply: &ReplyTo, instance: &mut Instance) -> Option<Option<Outcome>> {
    let payload = message.payload.as_slice();
    Some(match rest {
        ["call", call] => {
            // Java's answer to the page's call: to the waiting fetch, status and bytes unread, or
            // settled by script for a call that came over IPC. Nobody waits for a reply to it.
            if let (Ok(call), Some(page)) = (call.parse::<u64>(), instance.page.as_mut()) {
                let script = lock(&page.link).answer(call, message.clone());
                if let Some(script) = script {
                    flush_pushes(instance); // pushes sent before this answer arrive before it
                    settle(instance, &script);
                }
            }
            None
        }
        ["emit", topic @ ..] if !topic.is_empty() => {
            let Some(page) = instance.page.as_mut() else { return Some(Some(no_bridge())) };
            let content_type = message.get("Content-Type").unwrap_or("application/json");
            let emitted = lock(&page.link).emit(&topic.join("."), content_type, payload);
            match emitted {
                Emit::Script(script) => {
                    page.pushes_size += script.len();
                    page.pushes.push(script);
                    let full = page.pushes_size >= PUSH_BATCH;
                    if full {
                        flush_pushes(instance);
                    }
                    Some(Outcome::ok())
                }
                Emit::Done(outcome) => Some(outcome),
            }
        }
        ["frame", canvas] => frame(instance, canvas, message, reply),
        ["shortcuts"] => Some(match crate::payload::json::<Vec<String>>(payload) {
            Ok(list) if instance.page.is_some() => crate::runtime::result(instance.webview.evaluate_script(&format!(
                "window.__swaswa_shortcuts = new Set({}); {}",
                serde_json::to_string(&list).unwrap_or_else(|_| "[]".to_string()),
                shortcut_listener()
            ))),
            Ok(_) => no_bridge(),
            Err(error) => error,
        }),
        _ => return None,
    })
}

fn no_bridge() -> Outcome {
    Outcome::error(400, "this view has no page bridge")
}

/// `view.<view>.frame.<canvas>`: a picture for one of the page's canvases (`Format` rgba, png or
/// jpeg; `Width` and `Height` for rgba), drawn by the page; answered once it, or a later one, is on
/// the canvas (`{"drawn":true,"seq":n}`), or skipped by a later one (`{"drawn":false}`).
fn frame(instance: &mut Instance, canvas: &str, message: &Message, reply: &ReplyTo) -> Option<Outcome> {
    if !bridge::canvas_name(canvas) {
        return Some(Outcome::error(400, format!("'{canvas}' is not a canvas name: letters, digits, - and _, up to 64")));
    }
    let (width, height, format) = match picture(message) {
        Ok(picture) => picture,
        Err(error) => return Some(error),
    };
    let Some(page) = instance.page.as_mut() else { return Some(no_bridge()) };
    page.next_frame += 1;
    let seq = page.next_frame;
    lock(&page.link).put_frame(canvas, Frame { seq, width, height, format, bytes: Arc::new(message.payload.clone()) });
    if let Some((_, skipped)) = page.frame_replies.insert(canvas.to_string(), (seq, reply.clone())) {
        skipped.send(Outcome::json(&json!({ "drawn": false })));
    }
    let name = serde_json::to_string(canvas).unwrap_or_default();
    if let Err(error) = instance.webview.evaluate_script(&format!("window.__swaswa && window.__swaswa.frameReady({name}, {seq});")) {
        page.frame_replies.remove(canvas);
        return Some(Outcome::error(500, format!("the page could not be told: {error}")));
    }
    None
}

/// A canvas picture's width, height and format (0 RGBA, 1 PNG, 2 JPEG), from its headers; `400`
/// for a format that is none of them, or RGBA pixels that are not width × height × 4 bytes.
pub(crate) fn picture(message: &Message) -> Result<(u32, u32, u32), Outcome> {
    let number = |name: &str| message.get(name).and_then(|v| v.parse::<u32>().ok()).unwrap_or(0);
    let (width, height) = (number("Width"), number("Height"));
    let format = match message.get("Format").unwrap_or("rgba") {
        "rgba" => 0,
        "png" => 1,
        "jpeg" => 2,
        _ => return Err(Outcome::error(400, "a picture's format is rgba, png or jpeg")),
    };
    if format == 0 && (width == 0 || height == 0 || message.payload.len() as u64 != width as u64 * height as u64 * 4) {
        return Err(Outcome::error(400, "RGBA pixels are width × height × 4 bytes"));
    }
    Ok((width, height, format))
}

/// What the page sent, on the loop.
pub(crate) fn on_page_event(views: &mut Views, view: &str, event: PageEvent) {
    match event {
        PageEvent::Refuse(script) => {
            if let Some(instance) = views.by_id.get(view) {
                // A refusal says nothing but "refused": it goes to whatever page asked.
                if let Err(error) = instance.webview.evaluate_script(&script) {
                    log::debug!("the page could not be told its call was refused: {error}");
                }
            }
        }
        PageEvent::Drawn { canvas, seq, error } => {
            let Some(page) = views.by_id.get_mut(view).and_then(|i| i.page.as_mut()) else { return };
            if page.frame_replies.get(&canvas).is_some_and(|(waiting, _)| *waiting <= seq) {
                let (_, reply) = page.frame_replies.remove(&canvas).expect("there");
                reply.send(match error {
                    None => Outcome::json(&json!({ "drawn": true, "seq": seq })),
                    Some(why) if why.contains("no <canvas") => Outcome::error(404, why),
                    Some(why) => Outcome::error(422, why),
                });
            }
        }
        PageEvent::Window(action) => window_action(views, view, &action),
    }
}

/// What a page asked of its own window. Closing goes the way the close button does: with
/// `confirmClose`, it asks Java first.
fn window_action(views: &mut Views, view: &str, action: &str) {
    let Some(instance) = views.by_id.get(view) else { return };
    #[cfg(feature = "dock")]
    if !matches!(instance.frame, crate::runtime::Frame::Own(_)) {
        // A floating embedded view (an MDI child) moves, sizes and raises itself inside its window.
        if instance.floating {
            let frame = crate::dock::native::frame_window(instance);
            match action {
                "drag" => crate::dock::native::start_move(frame),
                "front" => {
                    let _ = crate::dock::native::to_front(frame);
                }
                resize if resize.starts_with("resize-") => crate::dock::native::start_size(frame, &resize["resize-".len()..]),
                _ => {}
            }
        }
        return;
    }
    let Some(window) = instance.own_window() else { return };
    match action {
        "drag" => {
            if let Err(error) = window.drag_window() {
                log::debug!("the window could not be dragged: {error}");
            }
        }
        "minimize" => window.set_minimized(true),
        "toggle-maximize" => window.set_maximized(!window.is_maximized()),
        "close" => {
            #[cfg(feature = "window")]
            if instance.reports.as_ref().is_some_and(|r| r.confirm_close) {
                emit(&Message::new(format!("view.{view}.close-requested")));
                return;
            }
            views.close(view);
        }
        resize if resize.starts_with("resize-") => {
            // A window without the system's frame, resized from its edge: not while maximized.
            if let Some(direction) = resize_direction(&resize["resize-".len()..])
                && window.is_resizable()
                && !window.is_maximized()
            {
                start_resize(window, direction);
            }
        }
        _ => log::debug!("a page asked its window for something there is not"),
    }
}

fn resize_direction(edge: &str) -> Option<tao::window::ResizeDirection> {
    use tao::window::ResizeDirection;
    Some(match edge {
        "n" => ResizeDirection::North,
        "s" => ResizeDirection::South,
        "e" => ResizeDirection::East,
        "w" => ResizeDirection::West,
        "ne" => ResizeDirection::NorthEast,
        "nw" => ResizeDirection::NorthWest,
        "se" => ResizeDirection::SouthEast,
        "sw" => ResizeDirection::SouthWest,
        _ => return None,
    })
}

/// Windows: hands the mouse to the system's own sizing from that edge, as if the window had a frame
/// there. Tao 0.38's `drag_resize_window` posts a pointer to the cursor's position instead of the
/// position, so the sizing would start from a wrong point; this posts the position.
#[cfg(target_os = "windows")]
fn start_resize(window: &tao::window::Window, direction: tao::window::ResizeDirection) {
    use tao::platform::windows::WindowExtWindows;
    use tao::window::ResizeDirection;
    use windows_sys::Win32::Foundation::POINT;
    use windows_sys::Win32::UI::Input::KeyboardAndMouse::ReleaseCapture;
    use windows_sys::Win32::UI::WindowsAndMessaging::{
        GetCursorPos, HTBOTTOM, HTBOTTOMLEFT, HTBOTTOMRIGHT, HTLEFT, HTRIGHT, HTTOP, HTTOPLEFT, HTTOPRIGHT, PostMessageW,
        WM_NCLBUTTONDOWN,
    };
    let hit = match direction {
        ResizeDirection::North => HTTOP,
        ResizeDirection::South => HTBOTTOM,
        ResizeDirection::East => HTRIGHT,
        ResizeDirection::West => HTLEFT,
        ResizeDirection::NorthEast => HTTOPRIGHT,
        ResizeDirection::NorthWest => HTTOPLEFT,
        ResizeDirection::SouthEast => HTBOTTOMRIGHT,
        ResizeDirection::SouthWest => HTBOTTOMLEFT,
    };
    let mut cursor = POINT { x: 0, y: 0 };
    // SAFETY: this live window's handle, on its thread; a POINT of ours.
    unsafe {
        if GetCursorPos(&mut cursor) == 0 {
            return;
        }
        // MAKELPARAM(x, y): screen coordinates, 16 bits each (negative left of or above the main monitor).
        let position = ((cursor.y as u16 as u32) << 16 | (cursor.x as u16 as u32)) as isize;
        ReleaseCapture();
        PostMessageW(window.hwnd() as _, WM_NCLBUTTONDOWN, hit as usize, position);
    }
}

#[cfg(not(target_os = "windows"))]
fn start_resize(window: &tao::window::Window, direction: tao::window::ResizeDirection) {
    if let Err(error) = window.drag_resize_window(direction) {
        log::debug!("the window could not be resized: {error}");
    }
}

/// The end of a round: each page's waiting pushes, as one script.
pub(crate) fn flush(views: &mut Views) {
    for instance in views.by_id.values_mut() {
        flush_pushes(instance);
    }
}

fn flush_pushes(instance: &mut Instance) {
    let Some(page) = instance.page.as_mut() else { return };
    if page.pushes.is_empty() {
        return;
    }
    let script = page.pushes.join("\n");
    page.pushes.clear();
    page.pushes_size = 0;
    settle(instance, &script);
}

/// Runs a settle or deliver script in the page: only while the page showing is one the bridge
/// allows, so an answer never reaches a page the window navigated to since.
fn settle(instance: &Instance, script: &str) {
    let Some(page) = instance.page.as_ref() else { return };
    let url = instance.webview.url().unwrap_or_default();
    if lock(&page.link).allows(&bridge::page_origin(&url))
        && let Err(error) = instance.webview.evaluate_script(script)
    {
        log::warn!("could not answer the page: {error}");
    }
}

/// `view.<view>.floating`: the page is told it floats, so its edges size it and its title bar
/// moves it (bridge.js).
#[cfg(feature = "dock")]
pub(crate) fn floating(instance: &Instance, on: bool) {
    if instance.page.is_some()
        && let Err(error) = instance.webview.evaluate_script(&format!("window.__swaswa_floating = {on};"))
    {
        log::debug!("the page could not be told it floats: {error}");
    }
}

#[cfg(target_os = "windows")]
fn https_scheme(builder: WebViewBuilder<'_>) -> WebViewBuilder<'_> {
    use wry::WebViewBuilderExtWindows;
    builder.with_https_scheme(true)
}

#[cfg(not(target_os = "windows"))]
fn https_scheme(builder: WebViewBuilder<'_>) -> WebViewBuilder<'_> {
    builder
}

/// The page's listener for the keys the window answers itself: pressed, they do nothing in the
/// page and go to Java (`shortcut`). `Mod` is Ctrl, or Cmd on macOS; letters and digits by their
/// key, not the character shift makes of them. Java changes the list (`view.<view>.shortcuts`).
fn shortcut_script(shortcuts: &[String]) -> String {
    let list = serde_json::to_string(shortcuts).unwrap_or_else(|_| "[]".to_string());
    format!("window.__swaswa_shortcuts = new Set({list}); {}", shortcut_listener())
}

fn shortcut_listener() -> &'static str {
    r#"(() => {
  if (window.__swaswa_keys) return;
  window.__swaswa_keys = true;
  const mac = /Mac/.test(navigator.platform);
  addEventListener('keydown', (e) => {
    const set = window.__swaswa_shortcuts;
    if (!set || set.size === 0 || e.repeat || e.isComposing) return;
    const parts = [];
    if (mac ? e.metaKey : e.ctrlKey) parts.push('Mod');
    if (mac && e.ctrlKey) parts.push('Ctrl');
    if (!mac && e.metaKey) parts.push('Meta');
    if (e.altKey) parts.push('Alt');
    if (e.shiftKey) parts.push('Shift');
    const code = e.code || '';
    const key = code.startsWith('Key') ? code.slice(3) : code.startsWith('Digit') ? code.slice(5)
      : (e.key.length === 1 ? e.key.toUpperCase() : e.key);
    parts.push(key);
    const name = parts.join('+');
    if (!set.has(name)) return;
    e.preventDefault();
    e.stopPropagation();
    if (window.ipc && typeof window.ipc.postMessage === 'function') window.ipc.postMessage('KEY ' + name);
  }, true);
})();"#
}

#[cfg(test)]
mod tests {
    use super::*;

    fn open(json: serde_json::Value) -> OpenRequest {
        serde_json::from_value(json).unwrap()
    }

    #[test]
    fn a_windows_bridge_answers_its_pages_origin_unless_told_otherwise() {
        assert_eq!(origins(&open(json!({"url": "https://App.example/x?y"})), false), ["https://app.example"]);
        assert_eq!(origins(&open(json!({"html": "<p>"})), false), ["null"]);
        assert_eq!(origins(&open(json!({"html": "<p>", "origins": ["https://a.example"]})), false), ["https://a.example"]);
        assert!(origins(&open(json!({"html": "<p>"})), true).is_empty(), "an embedded view answers only origins it was given");
        let with_files = origins(&open(json!({"url": "https://swaswa.localhost/app/", "assets": "web"})), false);
        assert!(with_files.contains(&bridge::origin_of(bridge::base_url()).unwrap()));
    }

    #[test]
    fn scripts_follow_the_options() {
        assert_eq!(scripts(&open(json!({}))), ["bridge"]);
        assert_eq!(scripts(&open(json!({"shortcuts": ["Mod+S"], "decorations": false}))), ["bridge", "shortcuts", "frameless"]);
        assert_eq!(scripts(&open(json!({"decorations": false, "resizable": false}))), ["bridge"]);
    }

    #[test]
    fn the_shortcut_listener_is_written_once_with_the_list_as_json() {
        let script = shortcut_script(&["Mod+S".to_string(), "\"); alert(1); (\"".to_string()]);
        assert!(script.starts_with(r#"window.__swaswa_shortcuts = new Set(["Mod+S","\"); alert(1); (\""]);"#), "{script}");
        assert!(resize_direction("se").is_some() && resize_direction("x").is_none());
    }
}
