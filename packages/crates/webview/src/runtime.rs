//! The event loop and everything done on it. One loop owns every window and webview: Tao allows a
//! single event loop per process (and on macOS only on the first thread), and Tao and Wry objects
//! may only be touched on the thread running it. So [`send`] (any thread) hands each message to the
//! loop through an [`EventLoopProxy`], and [`run`] blocks its thread until `app.quit`.
//!
//! Messages in are routed by subject: `app.*` and `view.*` here (PROTOCOL.md §2.1), any other
//! subject the [`Extension`] owns to it. Messages out go to the callback [`run`] was given, all as
//! frames.
//!
//! Not in this port (PROTOCOL.md marks them): the page bridge and custom protocol (§2.3–2.4), the
//! inspector and its reports (§5.4–5.5) and sounds (§5.6). Their subjects are answered `404`.
//!
//! The Cargo features (`window`, `devtools`, `cookie-store`, `dialog`, `navigation`) add subjects,
//! `app.open` keys and events; a subject whose feature this build leaves out is answered `404 '…'
//! is not implemented in this port`, an `app.open` key `400`. None of them ever reaches a window an
//! extension opened ([`Opener::Extension`]): what such a window is built with is [`attachments`]'
//! answer for it, and its view answers their subjects `403`.

use std::collections::HashMap;
use std::rc::Rc;
use std::panic::{self, AssertUnwindSafe};
use std::sync::Mutex;

use serde_json::json;
use tao::dpi::{LogicalPosition, LogicalSize, PhysicalPosition, PhysicalSize};
use tao::event::{Event, StartCause, WindowEvent};
use tao::event_loop::{ControlFlow, EventLoopBuilder, EventLoopProxy, EventLoopWindowTarget};
use tao::platform::run_return::EventLoopExtRunReturn;
use tao::window::{Window, WindowBuilder, WindowId};
use wry::{WebContext, WebView, WebViewBuilder};

use crate::extension::{CookieError, Extension, Now, WindowSpec, Windows};
use crate::frame::Message;
use crate::payload::{self, BoundsBody, CookieRecord, OpenRequest, Outcome, PositionBody, SizeBody, WebViewInfo};

/// Who opened a window: Java (`app.open`), an extension ([`Windows::open`]), or `app.warm` (a
/// hidden webview that is no view).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Opener {
    Java,
    Extension,
    Warm,
}

/// What a webview is built with beyond its page: what the page can reach and what is reported
/// about it. A window an extension opens gets nothing but its own script, whatever features are on.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Attachments {
    /// An IPC handler (`window.ipc`). None in this port yet (the page bridge, §2.3).
    pub ipc: bool,
    /// Custom protocols the webview serves. None in this port yet (§2.4).
    pub custom_protocols: Vec<&'static str>,
    /// Scripts the runtime adds to every page; the window's own `initializationScript` aside.
    pub runtime_scripts: Vec<&'static str>,
    /// The window's own `initializationScript`.
    pub own_script: bool,
    /// The developer tools can be opened.
    pub devtools: bool,
    /// What the page does that is reported to Java, by event: `page-load`, `title-changed`,
    /// `new-window`, `download`, `file-drop`.
    pub page_reports: Vec<&'static str>,
    /// The window reports its size, position, focus and state (`resized`, `moved`, …).
    pub window_reports: bool,
    /// A user agent other than the engine's.
    pub user_agent: bool,
    /// The page's theme is set (WebView2).
    pub page_theme: bool,
    /// A person moving or sizing the window is reported (`move`, feature `dock`).
    pub moves: bool,
}

/// What a window `opener` opens with `open` is built with.
pub fn attachments(open: &OpenRequest, opener: Opener) -> Attachments {
    if opener != Opener::Java {
        return Attachments { own_script: open.initialization_script.is_some(), ..Attachments::default() };
    }
    #[allow(unused_mut)]
    let mut attachments = Attachments {
        own_script: open.initialization_script.is_some(),
        devtools: open.devtools,
        ..Attachments::default()
    };
    #[cfg(feature = "window")]
    {
        attachments.window_reports = true;
        attachments.page_theme = open.theme != payload::ThemeChoice::System;
        if open.file_drop {
            attachments.page_reports.push("file-drop");
        }
    }
    #[cfg(feature = "dock")]
    {
        attachments.moves = open.parent.is_none() && open.parent_window.is_none();
    }
    #[cfg(feature = "bridge")]
    {
        attachments.ipc = true;
        attachments.custom_protocols = vec![crate::bridge::SCHEME];
        attachments.runtime_scripts = crate::page::scripts(open);
    }
    #[cfg(feature = "navigation")]
    {
        attachments.page_reports.extend(["page-load", "title-changed"]);
        if open.new_windows == Some(payload::NewWindows::Java) {
            attachments.page_reports.push("new-window");
        }
        if open.downloads == Some(true) {
            attachments.page_reports.push("download");
        }
        attachments.user_agent = open.user_agent.is_some();
    }
    attachments
}

/// The `app.open` options of a window an extension opens: every default but what `spec` says.
pub(crate) fn open_request_for(spec: WindowSpec) -> OpenRequest {
    let mut open = OpenRequest::defaults();
    open.url = Some(spec.url);
    open.title = spec.title;
    open.width = spec.width;
    open.height = spec.height;
    open.headless = !spec.visible;
    open.initialization_script = spec.initialization_script;
    open.data_directory = spec.data_directory;
    open.decorations = spec.decorations;
    open
}

/// Receives each message as a frame (`frame`, `length` bytes), valid only during the call. Mostly
/// called on the event loop thread (log records may come from any thread): it must return quickly.
pub type MessageCallback = extern "C" fn(*const u8, usize);

/// The protocol version, sent on `app.ready`.
pub const PROTOCOL: &str = "1";

/// What the event loop is handed from outside its own callback: Java's messages, and (feature
/// `bridge`) what a page sent that the loop must act on.
pub(crate) enum ToLoop {
    Message(Message),
    #[cfg(feature = "bridge")]
    Page { view: String, event: crate::page::PageEvent },
}

/// The loop's windows' target.
pub(crate) type Target = EventLoopWindowTarget<ToLoop>;

/// Set while the loop runs: how other threads reach it.
static PROXY: Mutex<Option<EventLoopProxy<ToLoop>>> = Mutex::new(None);

/// Set while the loop runs: where messages go.
static ON_MESSAGE: Mutex<Option<MessageCallback>> = Mutex::new(None);

/// Sends a message to the callback [`run`] was given; dropped when no loop runs.
pub(crate) fn emit(message: &Message) {
    let callback = *ON_MESSAGE.lock().unwrap_or_else(|e| e.into_inner());
    if let Some(callback) = callback {
        let frame = message.encode();
        callback(frame.as_ptr(), frame.len());
    }
}

/// Why [`send`] did not take a message.
#[derive(Debug, PartialEq, Eq)]
pub enum NotSent {
    NotRunning,
}

/// Hands a message to the event loop and returns at once. Callable from any thread.
pub fn send(message: Message) -> Result<(), NotSent> {
    let proxy = PROXY.lock().unwrap_or_else(|e| e.into_inner()).clone().ok_or(NotSent::NotRunning)?;
    proxy.send_event(ToLoop::Message(message)).map_err(|_| NotSent::NotRunning)
}

/// Hands the loop something of its own; dropped when no loop runs.
#[cfg(feature = "bridge")]
pub(crate) fn post(event: ToLoop) {
    let proxy = PROXY.lock().unwrap_or_else(|e| e.into_inner()).clone();
    if let Some(proxy) = proxy {
        let _ = proxy.send_event(event);
    }
}

/// Where a view's webview is: in a window of its own, or (feature `dock`) inside another.
pub(crate) enum Frame {
    /// A window of its own.
    Own(Rc<Window>),
    /// Embedded in another view's window (`parent`), or adopted into it (in `container`, a window
    /// of ours there). `window` is that view's.
    #[cfg(feature = "dock")]
    Embedded { parent: String, window: Rc<Window>, container: Option<isize> },
    /// Embedded in another program's or toolkit's window (`parentWindow`), in `container`, a
    /// window of ours there.
    #[cfg(feature = "dock")]
    Foreign { parent: isize, container: isize },
}

impl Frame {
    /// The window of its own, if it has one.
    pub(crate) fn own(&self) -> Option<&Rc<Window>> {
        match self {
            Frame::Own(window) => Some(window),
            #[cfg(feature = "dock")]
            _ => None,
        }
    }
}

/// One view: its webview and where it is. Fields drop in order: the webview before its window,
/// and the context only after the webview that uses it.
pub(crate) struct Instance {
    pub(crate) webview: WebView,
    pub(crate) frame: Frame,
    pub(crate) title: String,
    /// Docked in another program's window (`ownerWindow`): it never takes the focus by itself.
    pub(crate) owned: bool,
    /// An owned window Java showed and has not hidden. On Windows it is shown without Tao (which
    /// would activate it), so Tao believes it hidden; whatever Tao does to it later is followed by
    /// showing it again, still without activating it ([`keep_owned_shown`]).
    pub(crate) owned_shown: std::cell::Cell<bool>,
    pub(crate) opener: Opener,
    /// What the window reports (feature `window`); None for a window that reports nothing.
    #[cfg(feature = "window")]
    pub(crate) reports: Option<crate::window::Reports>,
    /// Its developer tools can be opened.
    #[cfg(feature = "devtools")]
    devtools: bool,
    /// The view whose window owns this one (`owner`): it closes first.
    #[cfg(feature = "dock")]
    pub(crate) owner: Option<String>,
    /// An embedded view a person moves and sizes in its window (`floating`).
    #[cfg(feature = "dock")]
    pub(crate) floating: bool,
    /// A view torn off into a window of its own (`detach`): its webview is sized with the window.
    #[cfg(feature = "dock")]
    pub(crate) fills: bool,
    /// Its side of the page bridge (feature `bridge`); None for a view without one.
    #[cfg(feature = "bridge")]
    pub(crate) page: Option<crate::page::PageSide>,
    context: Option<Box<WebContext>>,
}

impl Instance {
    /// Its own window. Only for a view that has one: an embedded view refuses every subject about
    /// a window before this is reached ([`crate::dock::embedded`]).
    pub(crate) fn window(&self) -> &Window {
        match &self.frame {
            Frame::Own(window) => window,
            #[cfg(feature = "dock")]
            _ => panic!("an embedded view has no window of its own"),
        }
    }

    /// Its own window, if it has one.
    pub(crate) fn own_window(&self) -> Option<&Window> {
        self.frame.own().map(|window| &**window)
    }

    /// The window its page shows in: its own, or the view's it is embedded in; None in another
    /// program's window.
    #[cfg_attr(not(feature = "dialog"), allow(dead_code))]
    pub(crate) fn shown_in(&self) -> Option<&Window> {
        match &self.frame {
            Frame::Own(window) => Some(window),
            #[cfg(feature = "dock")]
            Frame::Embedded { window, .. } => Some(window),
            #[cfg(feature = "dock")]
            Frame::Foreign { .. } => None,
        }
    }

    /// Moved into another window: what it reported about its own window stops.
    #[cfg(feature = "dock")]
    pub(crate) fn reports_off(&mut self) {
        #[cfg(feature = "window")]
        {
            self.reports = None;
        }
    }
}

/// The open windows, by view id and by window.
#[derive(Default)]
pub(crate) struct Views {
    pub(crate) by_id: HashMap<String, Instance>,
    pub(crate) ids_by_window: HashMap<WindowId, String>,
    next_id: u64,
    /// `app.warm`'s webview, and when to make it.
    #[cfg(feature = "window")]
    pub(crate) warm: crate::window::Warm,
}

impl Views {
    /// Closes view `view` and tells Java (`closed`); false if there is none. The views embedded
    /// in its window and the windows it owns close first, each with its `closed`.
    pub(crate) fn close(&mut self, view: &str) -> bool {
        #[cfg(feature = "dock")]
        {
            let dependents: Vec<String> = self
                .by_id
                .iter()
                .filter(|(_, v)| v.owner.as_deref() == Some(view) || matches!(&v.frame, Frame::Embedded { parent, .. } if parent == view))
                .map(|(id, _)| id.clone())
                .collect();
            for dependent in dependents {
                self.close(&dependent);
            }
        }
        let Some(instance) = self.by_id.remove(view) else { return false };
        if let Some(window) = instance.frame.own() {
            self.ids_by_window.remove(&window.id());
        }
        #[cfg(feature = "dock")]
        let container = match &instance.frame {
            Frame::Embedded { container, .. } => *container,
            Frame::Foreign { container, .. } => Some(*container),
            Frame::Own(_) => None,
        };
        drop(instance); // the webview, then (its last reference) its own window: dropping that closes it
        #[cfg(feature = "dock")]
        if let Some(container) = container {
            crate::dock::native::destroy(container);
        }
        emit(&Message::new(format!("view.{view}.closed")));
        true
    }

    /// Moves keyboard focus into the page of `window`, if it is one of ours and shown.
    fn focus_page(&self, window: WindowId) {
        let Some(instance) = self.ids_by_window.get(&window).and_then(|id| self.by_id.get(id)) else {
            return;
        };
        if instance.own_window().is_some_and(Window::is_visible) {
            focus_page(&instance.webview);
        }
    }

    /// Every window, webviews before their windows and contexts (on `app.quit`).
    fn clear(&mut self) {
        #[cfg(feature = "window")]
        self.warm.done();
        // Embedded views and owned windows before what they are in, and containers after their webviews.
        let ids: Vec<String> = self.by_id.keys().cloned().collect();
        for id in ids {
            if self.by_id.contains_key(&id) {
                self.close_quietly(&id);
            }
        }
        self.ids_by_window.clear();
    }

    /// [`Views::close`] without `closed` (on `app.quit`).
    fn close_quietly(&mut self, view: &str) {
        #[cfg(feature = "dock")]
        {
            let dependents: Vec<String> = self
                .by_id
                .iter()
                .filter(|(_, v)| v.owner.as_deref() == Some(view) || matches!(&v.frame, Frame::Embedded { parent, .. } if parent == view))
                .map(|(id, _)| id.clone())
                .collect();
            for dependent in dependents {
                self.close_quietly(&dependent);
            }
        }
        if let Some(instance) = self.by_id.remove(view) {
            #[cfg(feature = "dock")]
            let container = match &instance.frame {
                Frame::Embedded { container, .. } => *container,
                Frame::Foreign { container, .. } => Some(*container),
                Frame::Own(_) => None,
            };
            drop(instance);
            #[cfg(feature = "dock")]
            if let Some(container) = container {
                crate::dock::native::destroy(container);
            }
        }
    }
}

struct State {
    views: Views,
    extension: Box<dyn Extension>,
    /// Some view is embedded in another program's window: the loop wakes now and then to see
    /// whether that window is still there.
    #[cfg(feature = "dock")]
    poll_parents: bool,
}

/// How often the loop looks at foreign parents when nothing else wakes it.
#[cfg(feature = "dock")]
const PARENT_POLL: std::time::Duration = std::time::Duration::from_millis(500);

/// Runs the event loop on this thread until `app.quit`, with `extension` plugged in; returns its
/// exit code. On macOS this must be the process's first thread. Sends `app.ready` once messages
/// can be sent.
pub fn run(on_message: Option<MessageCallback>, extension: Box<dyn Extension>) -> Result<i32, String> {
    let mut proxy = PROXY.lock().unwrap_or_else(|e| e.into_inner());
    if proxy.is_some() {
        return Err("the event loop is already running".into());
    }
    let mut builder = EventLoopBuilder::<ToLoop>::with_user_event();
    any_thread(&mut builder);
    let mut event_loop = builder.build();
    *proxy = Some(event_loop.create_proxy());
    *ON_MESSAGE.lock().unwrap_or_else(|e| e.into_inner()) = on_message;
    drop(proxy);
    crate::logging::install();

    let _running = Running;
    let mut state = State {
        views: Views::default(),
        extension,
        #[cfg(feature = "dock")]
        poll_parents: false,
    };
    Ok(event_loop.run_return(move |event, target, control_flow| {
        // Asleep until the next event, or until the extension has something to do.
        #[allow(unused_mut)]
        let mut wake = state.extension.next_wake();
        #[cfg(feature = "window")]
        {
            wake = [wake, state.views.warm.due()].into_iter().flatten().min();
        }
        #[cfg(feature = "dock")]
        if state.poll_parents {
            wake = [wake, Some(std::time::Instant::now() + PARENT_POLL)].into_iter().flatten().min();
        }
        *control_flow = match wake {
            Some(at) => ControlFlow::WaitUntil(at),
            None => ControlFlow::Wait,
        };
        match event {
            Event::NewEvents(StartCause::Init) => emit(&Message::new("app.ready").header("Protocol", PROTOCOL)),
            #[cfg(feature = "bridge")]
            Event::UserEvent(ToLoop::Page { view, event }) => crate::page::on_page_event(&mut state.views, &view, event),
            Event::UserEvent(ToLoop::Message(message)) => {
                // No panic unwinds out of a handler: the loop keeps running and the sender hears 500.
                let (subject, reply_to) = (message.subject.clone(), message.get("Reply-To").map(str::to_owned));
                if panic::catch_unwind(AssertUnwindSafe(|| handle(message, target, &mut state, control_flow))).is_err() {
                    log::error!("handling '{subject}' panicked");
                    ReplyTo(reply_to).send(Outcome::error(500, "internal error"));
                }
            }
            #[cfg(feature = "window")]
            Event::WindowEvent { window_id, event: WindowEvent::CloseRequested, .. }
                if crate::window::close_requested(&state.views, window_id) => {}
            Event::WindowEvent { window_id, event: WindowEvent::CloseRequested, .. } => {
                if let Some(id) = state.views.ids_by_window.get(&window_id).cloned() {
                    state.views.close(&id);
                    with_extension(target, &mut state, "a closed window", |extension, windows, now| {
                        extension.window_closed(&id, windows, now)
                    });
                }
            }
            // Keys go to the page once its window is active, as in Tauri: WebView2 keeps its own
            // focus, which activating the window alone does not always give back.
            Event::WindowEvent { window_id, event: WindowEvent::Focused(true), .. } => state.views.focus_page(window_id),
            #[cfg(feature = "window")]
            Event::WindowEvent { window_id, event, .. } => crate::window::on_event(&mut state.views, window_id, &event),
            // This round's messages are handled: now the extension's timers whose time has come,
            // then what the windows report and app.warm's webview.
            Event::MainEventsCleared => {
                with_extension(target, &mut state, "the timer", |extension, windows, now| extension.tick(windows, now));
                #[cfg(feature = "window")]
                {
                    crate::window::flush(&mut state.views);
                    crate::window::warm_tick(target, &mut state.views);
                }
                #[cfg(feature = "dock")]
                {
                    state.poll_parents = crate::dock::tick(&mut state.views);
                }
                #[cfg(feature = "bridge")]
                crate::page::flush(&mut state.views);
            }
            _ => {}
        }
    }))
}

/// Clears the proxy and the callback once the loop has returned, even if it unwinds.
struct Running;

impl Drop for Running {
    fn drop(&mut self) {
        *PROXY.lock().unwrap_or_else(|e| e.into_inner()) = None;
        *ON_MESSAGE.lock().unwrap_or_else(|e| e.into_inner()) = None;
    }
}

/// Where a message's reply goes: its `Reply-To`, if it has one.
#[derive(Clone)]
pub(crate) struct ReplyTo(Option<String>);

impl ReplyTo {
    pub(crate) fn send(&self, outcome: Outcome) {
        if let Some(subject) = &self.0 {
            emit(&outcome.to(subject));
        }
    }
}

fn handle(message: Message, target: &Target, state: &mut State, control_flow: &mut ControlFlow) {
    let reply = ReplyTo(message.get("Reply-To").map(str::to_owned));
    let subject = message.subject.clone();
    let tokens: Vec<&str> = subject.split('.').collect();
    let outcome = match tokens.as_slice() {
        ["app", "open"] => match payload::json::<OpenRequest>(&message.payload) {
            Ok(open) => match create_view(open, Opener::Java, target, &mut state.views) {
                Ok(id) => Outcome::json(&json!({ "view": id })),
                Err(error) => error,
            },
            Err(error) => error,
        },
        ["app", "list"] => Outcome::json(&list(&state.views)),
        ["app", "quit"] => {
            // Webviews before their windows and contexts, while the loop is still alive.
            state.views.clear();
            *control_flow = ControlFlow::Exit;
            Outcome::ok()
        }
        #[cfg(feature = "window")]
        ["app", "warm"] => crate::window::warm(&message.payload, &mut state.views),
        #[cfg(feature = "dock")]
        ["app", "cursor"] => crate::dock::cursor(target),
        #[cfg(feature = "dock")]
        ["app", "window-at"] => crate::dock::window_at(&message.payload, &state.views),
        #[cfg(feature = "dialog")]
        ["app", "dialog", kind @ ("file" | "message")] => match dialog(kind, &message.payload, &state.views) {
            Ok(answer) => {
                let later = reply.clone();
                crate::dialog::answer_later(answer, move |outcome| later.send(outcome));
                return;
            }
            Err(error) => error,
        },
        ["app", ..] if not_in_this_port(&subject) => not_implemented(&subject),
        ["view", view, rest @ ..] => {
            #[cfg(feature = "dock")]
            let docked = crate::dock::on_view(view, rest, &message.payload, target, &mut state.views);
            #[cfg(not(feature = "dock"))]
            let docked: Option<Outcome> = None;
            let outcome = match docked {
                Some(outcome) => Some(outcome),
                None => on_view(view, rest, &message, &reply, &mut state.views),
            };
            if let Some(instance) = state.views.by_id.get(*view) {
                keep_owned_shown(instance);
            }
            match outcome {
                Some(outcome) => outcome,
                None => return, // answered later, or not at all (call answers)
            }
        }
        _ if state.extension.owns(&subject) => {
            // Replies and events come back from the extension; some reply later, from a tick.
            if !with_extension(target, state, &subject, |extension, windows, now| extension.handle(&message, windows, now)) {
                reply.send(Outcome::error(500, "internal error"));
            }
            return;
        }
        _ => Outcome::error(404, format!("no subject '{subject}'")),
    };
    reply.send(outcome);
}

/// The dialog `kind` (`file` or `message`) asks for, modal to its `view`'s window if it names one.
#[cfg(feature = "dialog")]
fn dialog(kind: &str, payload: &[u8], views: &Views) -> Result<crate::dialog::Answer, Outcome> {
    let parent = |view: Option<&str>| -> Result<Option<&Window>, Outcome> {
        let Some(view) = view else { return Ok(None) };
        match views.by_id.get(view) {
            None => Err(not_found(view)),
            Some(instance) if instance.opener != Opener::Java => Err(extensions_window(view)),
            Some(instance) => Ok(instance.shown_in()),
        }
    };
    if kind == "file" {
        let body = payload::json::<payload::FileDialogBody>(payload)?;
        let window = parent(body.view.as_deref())?;
        Ok(crate::dialog::file(body, window))
    } else {
        let body = payload::json::<payload::MessageDialogBody>(payload)?;
        let window = parent(body.view.as_deref())?;
        Ok(crate::dialog::message(body, window))
    }
}

/// A message about one view. None when a script callback replies later (eval), or nobody waits for
/// a reply (the answer to a page's call).
fn on_view(view: &str, rest: &[&str], message: &Message, reply: &ReplyTo, views: &mut Views) -> Option<Outcome> {
    let payload = message.payload.as_slice();
    if rest == ["close"] {
        return Some(if views.close(view) { Outcome::ok() } else { not_found(view) });
    }
    let Some(instance) = views.by_id.get_mut(view) else {
        return Some(not_found(view));
    };
    if instance.opener != Opener::Java && java_only(rest) {
        return Some(extensions_window(view));
    }
    #[cfg(feature = "dock")]
    if let Some(outcome) = crate::dock::embedded(view, rest, instance) {
        return Some(outcome);
    }
    #[cfg(feature = "bridge")]
    if let Some(outcome) = crate::page::on_view(rest, message, reply, instance) {
        return outcome;
    }
    Some(match rest {
        ["call", _] => {
            // Java's answer to a page's call (§2.3): no page can call in this port, so nothing
            // waits for it. It carries no Reply-To, so nothing is answered either.
            log::debug!("dropped an answer to a page call for {view}: the page bridge is not in this port");
            return None;
        }
        ["navigate"] => match payload::text(payload) {
            Ok(url) => result(instance.webview.load_url(url)),
            Err(error) => error,
        },
        ["load-html"] => match payload::text(payload) {
            Ok(html) => result(instance.webview.load_html(html)),
            Err(error) => error,
        },
        ["eval"] => match payload::text(payload) {
            Ok(script) => {
                let later = reply.clone();
                let evaluated = instance.webview.evaluate_script_with_callback(script, move |value| {
                    // The webview hands back the value already as JSON; empty when undefined.
                    let body = if value.trim().is_empty() { b"null".to_vec() } else { value.into_bytes() };
                    later.send(Outcome { status: 200, content_type: "application/json", body });
                });
                match evaluated {
                    Ok(()) => return None,
                    Err(e) => Outcome::error(500, e.to_string()),
                }
            }
            Err(error) => error,
        },
        ["cookies"] => match payload::text(payload) {
            Ok(url) => match cookies(instance, url) {
                Ok(cookies) => Outcome::json(&cookies),
                Err(why) => Outcome::error(500, why),
            },
            Err(error) => error,
        },
        ["title"] => match payload::text(payload) {
            Ok(title) => {
                instance.window().set_title(title);
                instance.title = title.to_string();
                Outcome::ok()
            }
            Err(error) => error,
        },
        ["size"] => match payload::json::<SizeBody>(payload) {
            Ok(body) => {
                instance.window().set_inner_size(LogicalSize::new(body.width, body.height));
                Outcome::ok()
            }
            Err(error) => error,
        },
        ["position"] => match payload::json::<PositionBody>(payload) {
            Ok(body) => {
                instance.window().set_outer_position(LogicalPosition::new(body.x, body.y));
                Outcome::ok()
            }
            Err(error) => error,
        },
        ["bounds"] => match payload::json::<BoundsBody>(payload) {
            Ok(body) => {
                set_bounds(instance.window(), body.x, body.y, body.width.max(1), body.height.max(1));
                Outcome::ok()
            }
            Err(error) => error,
        },
        #[cfg(feature = "window")]
        ["show"] if instance.opener == Opener::Java => {
            crate::window::show(instance);
            Outcome::ok()
        }
        ["show"] => {
            show(instance);
            Outcome::ok()
        }
        ["hide"] => {
            instance.owned_shown.set(false);
            instance.window().set_visible(false);
            Outcome::ok()
        }
        #[cfg(feature = "window")]
        ["focus"] if instance.opener == Opener::Java => crate::window::focus(instance),
        ["focus"] if instance.owned => {
            focus_owned(instance);
            Outcome::ok()
        }
        ["focus"] => {
            instance.window().set_focus();
            Outcome::ok()
        }
        #[cfg(feature = "window")]
        [action @ ("state" | "min-size" | "geometry" | "monitors" | "theme" | "handle")] => {
            crate::window::on_view(action, payload, instance)
        }
        #[cfg(feature = "devtools")]
        ["devtools"] => devtools(instance, payload),
        #[cfg(feature = "cookie-store")]
        ["cookies", action @ ("all" | "set" | "delete")] => crate::cookies::on_view(action, payload, instance),
        #[cfg(feature = "navigation")]
        [action @ ("reload" | "back" | "forward" | "zoom" | "print" | "clear-browsing-data" | "window" | "progress")] => {
            crate::navigation::on_view(action, payload, instance)
        }
        _ if not_in_this_port(&message.subject) => not_implemented(&message.subject),
        _ => Outcome::error(404, format!("no subject '{}'", message.subject)),
    })
}

/// `view.<view>.devtools`: opens (`{"open":true}`) or closes (`{"open":false}`) the developer
/// tools, or with no payload only asks. Answers `{"open": true | false | null}`: null on Windows,
/// whose WebView2 can open its tools but neither close them nor say whether they are open.
#[cfg(feature = "devtools")]
fn devtools(instance: &Instance, payload: &[u8]) -> Outcome {
    if !instance.devtools {
        return Outcome::error(400, "its developer tools are off: open the window with devtools");
    }
    let body = match payload::json::<payload::DevtoolsBody>(payload) {
        Ok(body) => body,
        Err(error) => return error,
    };
    match body.open {
        Some(true) => instance.webview.open_devtools(),
        Some(false) => instance.webview.close_devtools(),
        None => {}
    }
    let open = if cfg!(target_os = "windows") { serde_json::Value::Null } else { instance.webview.is_devtools_open().into() };
    Outcome::json(&json!({ "open": open }))
}

/// The subjects a window an extension opened never answers (`403`): every feature's.
fn java_only(rest: &[&str]) -> bool {
    matches!(
        rest,
        ["state" | "min-size" | "geometry" | "monitors" | "theme" | "handle" | "devtools"]
            | ["place" | "front" | "floating" | "adopt" | "detach" | "client"]
            | ["emit" | "frame", ..]
            | ["shortcuts"]
            | ["cookies", "all" | "set" | "delete"]
            | ["reload" | "back" | "forward" | "zoom" | "print" | "clear-browsing-data" | "window" | "progress"]
    )
}

/// `403`: what a window an extension opened refuses.
pub(crate) fn extensions_window(view: &str) -> Outcome {
    Outcome::error(403, format!("view '{view}' is an extension's window"))
}

/// The cookies the page in `instance` would send to `url`. The error carries no names or values.
fn cookies(instance: &Instance, url: &str) -> Result<Vec<CookieRecord>, String> {
    let cookies = instance.webview.cookies_for_url(url).map_err(|error| error.to_string())?;
    Ok(cookie_records(cookies))
}

/// The cookies as Java reads them, values included: credentials, never logged.
pub(crate) fn cookie_records(cookies: Vec<wry::cookie::Cookie<'static>>) -> Vec<CookieRecord> {
    cookies
        .into_iter()
        .map(|cookie| CookieRecord {
            name: cookie.name().to_string(),
            value: cookie.value().to_string(),
            domain: cookie.domain().unwrap_or_default().to_string(),
            path: cookie.path().unwrap_or_default().to_string(),
            http_only: cookie.http_only().unwrap_or(false),
            secure: cookie.secure().unwrap_or(false),
        })
        .collect()
}

fn list(views: &Views) -> Vec<WebViewInfo> {
    views
        .by_id
        .iter()
        .map(|(id, instance)| WebViewInfo {
            view: id.clone(),
            title: instance.title.clone(),
            url: instance.webview.url().unwrap_or_default(),
            data_directory: instance.context.as_ref().and_then(|c| c.data_directory().map(|p| p.to_path_buf())),
        })
        .collect()
}

/// Opens a window and its webview for `opener`; the new view's id. Errors never name the
/// profile's path. A window open makes `app.warm`'s webview unneeded.
#[allow(unused_mut)]
fn create_view(mut open: OpenRequest, opener: Opener, target: &Target, views: &mut Views) -> Result<String, Outcome> {
    let id = format!("wv-{}", views.next_id + 1);
    open.check()?;
    #[cfg(feature = "dock")]
    let (place, owner) = placement(&mut open, opener, views)?;
    #[cfg(not(feature = "dock"))]
    let place = Placement::Window;
    #[allow(unused_mut)]
    let mut instance = build_instance(open, opener, &id, place, target)?;
    #[cfg(feature = "dock")]
    {
        instance.owner = owner;
    }
    views.next_id += 1;
    #[cfg(feature = "window")]
    views.warm.done();
    if let Some(window) = instance.frame.own() {
        views.ids_by_window.insert(window.id(), id.clone());
    }
    views.by_id.insert(id.clone(), instance);
    Ok(id)
}

/// Where a new view's webview goes.
pub(crate) enum Placement {
    /// A window of its own.
    Window,
    /// Embedded in view `parent`'s window.
    #[cfg(feature = "dock")]
    InView { parent: String, window: Rc<Window> },
    /// Embedded in another program's window, by its handle.
    #[cfg(feature = "dock")]
    Foreign { parent: isize },
}

/// Where `open` puts its view, checked: `parent` (an open window of Java's), `owner` (its window's
/// handle becomes `ownerWindow`), or `parentWindow`. The owner's view id, if any.
#[cfg(feature = "dock")]
fn placement(open: &mut OpenRequest, opener: Opener, views: &Views) -> Result<(Placement, Option<String>), Outcome> {
    if opener != Opener::Java {
        return Ok((Placement::Window, None));
    }
    let of_java = |view: &str| -> Result<Rc<Window>, Outcome> {
        match views.by_id.get(view) {
            None => Err(not_found(view)),
            Some(v) if v.opener != Opener::Java => Err(extensions_window(view)),
            Some(Instance { frame: Frame::Own(window), .. }) => Ok(Rc::clone(window)),
            Some(_) => Err(Outcome::error(400, format!("'{view}' is embedded: a view goes into a window"))),
        }
    };
    if let Some(parent) = open.parent.clone() {
        let window = of_java(&parent)?;
        if !cfg!(any(target_os = "windows", target_os = "macos")) {
            return Err(Outcome::error(501, "embedding a view in a window is for Windows and macOS, for now"));
        }
        return Ok((Placement::InView { parent, window }, None));
    }
    if let Some(owner) = open.owner.clone() {
        let window = of_java(&owner)?;
        if !cfg!(target_os = "windows") {
            return Err(Outcome::error(501, "an owned window is for Windows, for now"));
        }
        // It becomes the owner's handle: `owner` and `ownerWindow` are one thing from here on.
        open.owner_window = Some(crate::dock::native::hwnd_of(&window));
        open.owner = None;
        return Ok((Placement::Window, Some(owner)));
    }
    if let Some(parent) = open.parent_window {
        if !cfg!(target_os = "windows") {
            return Err(Outcome::error(501, "parentWindow is for Windows, for now"));
        }
        return Ok((Placement::Foreign { parent }, None));
    }
    Ok((Placement::Window, None))
}

/// A window and its webview, built with what [`attachments`] says for `opener`. `id` is the view
/// id its reports carry.
#[cfg_attr(not(any(feature = "window", feature = "navigation")), allow(unused_variables))]
pub(crate) fn build_instance(
    open: OpenRequest,
    opener: Opener,
    id: &str,
    place: Placement,
    target: &Target,
) -> Result<Instance, Outcome> {
    let attached = attachments(&open, opener);
    open.check()?;
    // Only a window of its own, shown, comes to the front: an embedded view never takes the focus.
    let to_front = matches!(place, Placement::Window) && on_open(&open) == OnOpen::BringToFront;
    if let Some(path) = &open.data_directory
        && let Err(e) = std::fs::create_dir_all(path)
    {
        return Err(Outcome::error(500, format!("cannot create browser profile: {}", e.kind())));
    }
    warn_about_options_not_in_this_port(&open);
    let window = match &place {
        Placement::Window => {
            #[allow(unused_mut)]
            let mut window_builder = window_builder(&open);
            #[cfg(feature = "window")]
            if opener == Opener::Java {
                window_builder = crate::window::window_builder(window_builder, &open);
            }
            match window_builder.build(target) {
                Ok(window) => Some(Rc::new(window)),
                Err(e) => return Err(Outcome::error(500, format!("failed to create the window: {e}"))),
            }
        }
        #[cfg(feature = "dock")]
        _ => None,
    };

    let mut context = open.data_directory.as_ref().map(|path| Box::new(WebContext::new(Some(path.clone()))));
    let mut builder = match context.as_deref_mut() {
        Some(context) => WebViewBuilder::new_with_web_context(context),
        None => WebViewBuilder::new(),
    }
    .with_devtools(attached.devtools)
    // wry focuses a new webview (its default), which activates even a hidden or owned window: only
    // a window that comes to the front on open (on_open) starts with its page focused.
    .with_focused(to_front);
    // The page bridge (feature `bridge`), for what attachments says has one: a window Java opened.
    // Without it there is no IPC handler and no custom protocol; since wry 0.57 a webview without
    // an IPC handler gets no `window.ipc` either.
    #[cfg(feature = "bridge")]
    let page = if attached.ipc {
        #[cfg(feature = "dock")]
        let embedded = !matches!(place, Placement::Window);
        #[cfg(not(feature = "dock"))]
        let embedded = false;
        let (with_bridge, page) = crate::page::attach(builder, id, &open, embedded);
        builder = with_bridge;
        Some(page)
    } else {
        None
    };
    #[cfg(not(feature = "bridge"))]
    debug_assert!(!attached.ipc && attached.custom_protocols.is_empty() && attached.runtime_scripts.is_empty());
    if attached.own_script
        && let Some(script) = &open.initialization_script
    {
        builder = builder.with_initialization_script(script);
    }
    #[cfg(feature = "window")]
    {
        if attached.page_theme {
            builder = crate::window::with_page_theme(builder, open.theme);
        }
        if opener == Opener::Java {
            builder = crate::window::webview_look(builder, &open);
        }
        if attached.page_reports.contains(&"file-drop") {
            let view = id.to_string();
            builder = builder.with_drag_drop_handler(move |event| {
                crate::window::file_drop(&view, event);
                true // the page does not open the file itself
            });
        }
    }
    #[cfg(feature = "navigation")]
    {
        if attached.user_agent
            && let Some(agent) = &open.user_agent
        {
            builder = builder.with_user_agent(agent);
        }
        if attached.page_reports.contains(&"page-load") {
            builder = crate::navigation::handlers(builder, id, open.new_windows, open.downloads);
        }
    }
    if let Some(url) = &open.url {
        builder = builder.with_url(url);
    } else if let Some(html) = &open.html {
        builder = builder.with_html(html);
    }

    let (webview, frame) = match place {
        Placement::Window => {
            let window = window.expect("made above");
            match build_webview(builder, &window) {
                Ok(webview) => (webview, Frame::Own(window)),
                Err(e) => return Err(Outcome::error(500, format!("failed to create the webview: {e}"))),
            }
        }
        #[cfg(feature = "dock")]
        Placement::InView { parent, window } => {
            let (x, y) = (open.x.unwrap_or(0.0), open.y.unwrap_or(0.0));
            let bounds = wry::Rect {
                position: wry::dpi::LogicalPosition::new(x, y).into(),
                size: wry::dpi::LogicalSize::new(open.width, open.height).into(),
            };
            match builder.with_bounds(bounds).with_visible(!open.headless).build_as_child(&*window) {
                Ok(webview) => (webview, Frame::Embedded { parent, window, container: None }),
                Err(e) => return Err(Outcome::error(500, format!("failed to create the webview: {e}"))),
            }
        }
        #[cfg(feature = "dock")]
        Placement::Foreign { parent } => {
            // Made hidden in a container of ours; shown only after it is built, without activating.
            let (x, y) = (open.x.unwrap_or(0.0), open.y.unwrap_or(0.0));
            let container = crate::dock::foreign_container(parent, x, y, open.width, open.height)?;
            let scale = crate::dock::native::scale_of(parent);
            let (width, height) = ((open.width * scale).round().max(1.0) as u32, (open.height * scale).round().max(1.0) as u32);
            let bounds = wry::Rect {
                position: wry::dpi::PhysicalPosition::new(0, 0).into(),
                size: wry::dpi::PhysicalSize::new(width, height).into(),
            };
            match builder.with_bounds(bounds).build_as_child(&crate::dock::RawHwnd(container)) {
                Ok(webview) => {
                    if !open.headless {
                        crate::dock::native::show_no_activate(container);
                    }
                    (webview, Frame::Foreign { parent, container })
                }
                Err(e) => {
                    crate::dock::native::destroy(container);
                    return Err(Outcome::error(500, format!("failed to create the webview: {e}")));
                }
            }
        }
    };

    if to_front && let Some(window) = frame.own() {
        bring_to_front(window);
        focus_page(&webview);
    }
    #[cfg(feature = "dock")]
    if attached.moves
        && let Some(window) = frame.own()
    {
        crate::pointer::watch_moves(crate::dock::native::hwnd_of(window), crate::dock::move_reporter(id.to_string()));
    }

    let owned = open.owner_window.is_some();
    Ok(Instance {
        #[cfg(feature = "window")]
        reports: attached.window_reports.then(|| crate::window::Reports::for_open(&open)),
        #[cfg(feature = "devtools")]
        devtools: attached.devtools,
        #[cfg(feature = "dock")]
        owner: None,
        #[cfg(feature = "dock")]
        floating: false,
        #[cfg(feature = "dock")]
        fills: false,
        #[cfg(feature = "bridge")]
        page,
        webview,
        frame,
        title: open.title,
        owned,
        owned_shown: std::cell::Cell::new(false),
        opener,
        context,
    })
}

/// `app.open` options Java may send that this port accepts but does not act on.
#[cfg_attr(feature = "bridge", allow(unused_variables))]
fn warn_about_options_not_in_this_port(open: &OpenRequest) {
    let capture = open.capture.unwrap_or_default();
    let reports = [capture.api, capture.clicks, capture.dom_events, capture.websocket];
    if reports.into_iter().any(|on| on == Some(true)) {
        log::warn!("capture is not in this port: the window reports nothing");
    }
    #[cfg(not(feature = "bridge"))]
    {
        if open.assets.is_some() {
            log::warn!("assets are not in this port: the window serves no app files");
        }
        if open.origins.as_ref().is_some_and(|origins| !origins.is_empty()) {
            log::warn!("origins are not in this port: no page can call Java");
        }
    }
}

/// Runs `work` on the extension with the loop's windows, then sends what it returns. A panic in
/// `work` is caught and logged here; returns false then.
fn with_extension(
    target: &Target,
    state: &mut State,
    what: &str,
    work: impl FnOnce(&mut dyn Extension, &mut dyn Windows, Now) -> Vec<Message>,
) -> bool {
    let State { views, extension, .. } = state;
    let mut windows = LoopWindows { target, views };
    let result = panic::catch_unwind(AssertUnwindSafe(|| work(extension.as_mut(), &mut windows, Now::current())));
    match result {
        Ok(out) => {
            out.iter().for_each(emit);
            true
        }
        Err(_) => {
            log::error!("extension: handling {what} panicked");
            false
        }
    }
}

/// The loop's windows, as an extension sees them.
struct LoopWindows<'a> {
    target: &'a Target,
    views: &'a mut Views,
}

impl Windows for LoopWindows<'_> {
    fn open(&mut self, spec: WindowSpec) -> Result<String, String> {
        create_view(open_request_for(spec), Opener::Extension, self.target, self.views)
            .map_err(|error| String::from_utf8_lossy(&error.body).into_owned())
    }

    fn cookies(&mut self, view: &str, url: &str) -> Result<Vec<CookieRecord>, CookieError> {
        let instance = self.views.by_id.get(view).ok_or(CookieError::Gone)?;
        cookies(instance, url).map_err(CookieError::Failed)
    }

    fn close(&mut self, view: &str) -> bool {
        self.views.close(view)
    }
}

/// What opening a window does about the focus.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum OnOpen {
    /// A window of its own, shown: in front (or its taskbar button flashes), the page focused.
    BringToFront,
    /// Hidden (headless, such as a refresh), or docked in another program's window (owned): it
    /// takes nothing from the window the user is in. A click into it still focuses its page.
    LeaveFocus,
}

fn on_open(open: &OpenRequest) -> OnOpen {
    if open.headless || open.owner_window.is_some() { OnOpen::LeaveFocus } else { OnOpen::BringToFront }
}

/// `view.<view>.show`. An owned window appears without being activated: its owner (a JavaFX or
/// Swing stage, often on another thread) keeps the foreground and the keyboard. Tao cannot do
/// that for a window built hidden: it shows it with SW_SHOW, which activates it even when it is
/// not focusable. So on Windows an owned window is shown with SetWindowPos(SWP_SHOWWINDOW |
/// SWP_NOACTIVATE), which sends nothing to the owner's thread and waits on nothing there. A click
/// into it still activates it, as any window.
pub(crate) fn show(instance: &Instance) {
    if instance.owned {
        instance.owned_shown.set(true);
        show_without_activating(instance.window());
    } else {
        instance.window().set_visible(true);
    }
}

/// After any message about an owned window: if Java wants it shown but Tao hid it (Tao believes
/// it hidden, see [`show`], and hides it whenever it changes the window's style), shown again
/// without activating it.
pub(crate) fn keep_owned_shown(instance: &Instance) {
    if instance.owned
        && instance.owned_shown.get()
        && let Some(window) = instance.own_window()
        && !window.is_visible()
    {
        show_without_activating(window);
    }
}

/// `view.<view>.focus` of an owned window: Java asked, so it takes the foreground (an owner in
/// this process lets it), and its page the keyboard.
pub(crate) fn focus_owned(instance: &Instance) {
    if instance.window().is_visible() {
        set_foreground(instance.window());
        focus_page(&instance.webview);
    }
}

#[cfg(target_os = "windows")]
#[link(name = "user32")]
unsafe extern "system" {
    fn SetWindowPos(hwnd: isize, after: isize, x: i32, y: i32, cx: i32, cy: i32, flags: u32) -> i32;
    fn SetForegroundWindow(hwnd: isize) -> i32;
}

#[cfg(target_os = "windows")]
fn show_without_activating(window: &Window) {
    use tao::platform::windows::WindowExtWindows;
    const SWP_NOSIZE: u32 = 0x0001;
    const SWP_NOMOVE: u32 = 0x0002;
    const SWP_NOZORDER: u32 = 0x0004;
    const SWP_NOACTIVATE: u32 = 0x0010;
    const SWP_SHOWWINDOW: u32 = 0x0040;
    let flags = SWP_NOSIZE | SWP_NOMOVE | SWP_NOZORDER | SWP_NOACTIVATE | SWP_SHOWWINDOW;
    // SAFETY: the handle is this live window's, on the thread that created it.
    if unsafe { SetWindowPos(window.hwnd(), 0, 0, 0, 0, 0, flags) } == 0 {
        log::debug!("an owned window could not be shown");
    }
}

/// Elsewhere Tao's own show: the window is made unfocusable for the moment it appears.
#[cfg(not(target_os = "windows"))]
fn show_without_activating(window: &Window) {
    window.set_focusable(false);
    window.set_visible(true);
    window.set_focusable(true);
}

#[cfg(target_os = "windows")]
fn set_foreground(window: &Window) {
    use tao::platform::windows::WindowExtWindows;
    // SAFETY: the handle is this live window's, on the thread that created it.
    if unsafe { SetForegroundWindow(window.hwnd()) } == 0 {
        log::debug!("Windows did not let an owned window come to the front");
    }
}

#[cfg(not(target_os = "windows"))]
fn set_foreground(window: &Window) {
    window.set_focus();
}

pub(crate) fn focus_page(webview: &WebView) {
    if let Err(e) = webview.focus() {
        log::debug!("could not move focus into the page: {e}");
    }
}

/// Puts a newly shown window in front. Windows lets a program take the foreground only in some
/// cases (for one, not while another program is in use, as when Java started from a build runs
/// this). If it refuses, the taskbar button flashes instead. Never Tao's `set_focus`, which
/// falls back to injecting an Alt key press into whatever the user is typing in.
#[cfg(target_os = "windows")]
pub(crate) fn bring_to_front(window: &Window) {
    use tao::platform::windows::WindowExtWindows;
    use tao::window::UserAttentionType;

    // SAFETY: the handle is this live window's, on the thread that created it.
    if unsafe { SetForegroundWindow(window.hwnd()) } == 0 {
        log::debug!("Windows did not let the window come to the front: flashing its taskbar button");
        window.request_user_attention(Some(UserAttentionType::Informational));
    }
}

#[cfg(not(target_os = "windows"))]
pub(crate) fn bring_to_front(window: &Window) {
    window.set_focus();
}

#[cfg(target_os = "windows")]
fn any_thread(builder: &mut EventLoopBuilder<ToLoop>) {
    use tao::platform::windows::EventLoopBuilderExtWindows;
    builder.with_any_thread(true);
}

#[cfg(not(any(target_os = "windows", target_os = "macos", target_os = "ios", target_os = "android")))]
fn any_thread(builder: &mut EventLoopBuilder<ToLoop>) {
    use tao::platform::unix::EventLoopBuilderExtUnix;
    builder.with_any_thread(true);
}

/// macOS: the loop must run on the process's first thread; there is no opting out.
#[cfg(any(target_os = "macos", target_os = "ios", target_os = "android"))]
fn any_thread(_builder: &mut EventLoopBuilder<ToLoop>) {}

#[cfg(any(target_os = "windows", target_os = "macos", target_os = "ios", target_os = "android"))]
fn build_webview(builder: WebViewBuilder, window: &Window) -> wry::Result<WebView> {
    builder.build(window)
}

#[cfg(not(any(target_os = "windows", target_os = "macos", target_os = "ios", target_os = "android")))]
fn build_webview(builder: WebViewBuilder, window: &Window) -> wry::Result<WebView> {
    use tao::platform::unix::WindowExtUnix;
    use wry::WebViewBuilderExtUnix;
    let vbox = window.default_vbox().expect("the window has no default vbox");
    builder.build_gtk(vbox)
}

/// Whether the system's browser may be handed `url`: http, https and mailto only, in one piece.
#[cfg(any(feature = "navigation", feature = "bridge"))]
pub(crate) fn browsable(url: &str) -> bool {
    let lower = url.trim().to_ascii_lowercase();
    ["http://", "https://", "mailto:"].iter().any(|scheme| lower.starts_with(scheme))
        && !url.trim().chars().any(|c| c.is_control() || c == ' ' || c == '"')
}

/// Opens `url` in the system's browser, on a thread of its own. `SWASWA_BROWSER=off` (tests)
/// decides and logs, but starts nothing. Logs name the origin only.
#[cfg(any(feature = "navigation", feature = "bridge"))]
pub(crate) fn open_in_browser(url: &str) {
    use crate::origin::page_origin;
    if !browsable(url) {
        log::warn!("a page asked to open what is not a web page ({}): refused", page_origin(url));
        return;
    }
    let url = url.trim().to_string();
    log::info!("opening a page of {} in the system's browser", page_origin(&url));
    if std::env::var("SWASWA_BROWSER").is_ok_and(|v| v == "off") {
        return;
    }
    let spawned = std::thread::Builder::new().name("swaswa-browser".into()).spawn(move || {
        let mut command = if cfg!(target_os = "windows") {
            let mut c = std::process::Command::new("rundll32");
            c.args(["url.dll,FileProtocolHandler", &url]);
            c
        } else if cfg!(target_os = "macos") {
            let mut c = std::process::Command::new("open");
            c.arg(&url);
            c
        } else {
            let mut c = std::process::Command::new("xdg-open");
            c.arg(&url);
            c
        };
        if let Err(error) = command.status() {
            log::warn!("no browser opened the page: {error}");
        }
    });
    if let Err(error) = spawned {
        log::warn!("no browser opened the page: {error}");
    }
}

pub(crate) fn result(result: Result<(), wry::Error>) -> Outcome {
    match result {
        Ok(()) => Outcome::ok(),
        Err(e) => Outcome::error(500, e.to_string()),
    }
}

pub(crate) fn not_found(view: &str) -> Outcome {
    Outcome::error(404, format!("no view '{view}'"))
}

/// The §2.1 subjects this build does not serve (PROTOCOL.md marks them): sounds (`app.play`), the
/// inspector (`capture`, `websocket.<socket>.send`), the page bridge (`emit.<…topic>`), and those
/// of the features this build leaves out.
fn not_in_this_port(subject: &str) -> bool {
    let tokens: Vec<&str> = subject.split('.').collect();
    match tokens.as_slice() {
        ["app", "play"] | ["view", _, "capture"] | ["view", _, "websocket", _, "send"] => true,
        ["view", _, "emit", _, ..] | ["view", _, "frame", _] | ["view", _, "shortcuts"] => !cfg!(feature = "bridge"),
        ["app", "warm"] | ["view", _, "state" | "min-size" | "geometry" | "monitors" | "theme" | "handle"] => !cfg!(feature = "window"),
        ["view", _, "devtools"] => !cfg!(feature = "devtools"),
        ["app", "cursor" | "window-at"] | ["view", _, "place" | "front" | "floating" | "adopt" | "detach" | "client"] => {
            !cfg!(feature = "dock")
        }
        ["view", _, "cookies", "all" | "set" | "delete"] => !cfg!(feature = "cookie-store"),
        ["app", "dialog", "file" | "message"] => !cfg!(feature = "dialog"),
        ["view", _, "reload" | "back" | "forward" | "zoom" | "print" | "clear-browsing-data" | "window" | "progress"] => {
            !cfg!(feature = "navigation")
        }
        _ => false,
    }
}

/// The §4 answer to a subject this port does not serve: `404`, never a panic.
fn not_implemented(subject: &str) -> Outcome {
    Outcome::error(404, format!("'{subject}' is not implemented in this port"))
}


fn window_builder(open: &OpenRequest) -> WindowBuilder {
    let mut builder = WindowBuilder::new()
        .with_title(&open.title)
        .with_inner_size(LogicalSize::new(open.width, open.height))
        .with_resizable(open.resizable)
        .with_decorations(open.decorations)
        .with_visible(!open.headless);
    if let Some(png) = &open.icon {
        // A picture that is not one leaves the program's icon: not worth refusing the window for.
        match crate::icon::from_png_base64(png) {
            Ok(icon) => builder = with_icon(builder, icon),
            Err(reason) => log::warn!("the window's icon is not used: {reason}"),
        }
    }
    owned(builder, open.owner_window)
}

/// The icon in the title bar and the window switcher, and on Windows the taskbar's too.
#[cfg(target_os = "windows")]
fn with_icon(builder: WindowBuilder, icon: tao::window::Icon) -> WindowBuilder {
    use tao::platform::windows::WindowBuilderExtWindows;
    builder.with_taskbar_icon(Some(icon.clone())).with_window_icon(Some(icon))
}

#[cfg(not(target_os = "windows"))]
fn with_icon(builder: WindowBuilder, icon: tao::window::Icon) -> WindowBuilder {
    builder.with_window_icon(Some(icon))
}

#[cfg(target_os = "windows")]
fn owned(builder: WindowBuilder, owner: Option<isize>) -> WindowBuilder {
    use tao::platform::windows::WindowBuilderExtWindows;
    match owner {
        // An owned window stays above its owner and needs no taskbar entry of its own.
        Some(owner) => builder
            .with_owner_window(owner)
            .with_skip_taskbar(true)
            // A docked view must end exactly at its bounds: no drop shadow around it.
            .with_undecorated_shadow(false)
            // Shown without taking the focus from the window it is docked in (a JavaFX or Swing app's).
            .with_focused(false),
        None => builder,
    }
}

#[cfg(not(target_os = "windows"))]
fn owned(builder: WindowBuilder, _owner: Option<isize>) -> WindowBuilder {
    builder
}

/// Places the window so that its outer edge is exactly the given rectangle. An undecorated
/// window on Windows keeps frame metrics that `set_inner_size` adds on top of the size asked for.
fn set_bounds(window: &Window, x: i32, y: i32, width: u32, height: u32) {
    window.set_outer_position(PhysicalPosition::new(x, y));
    window.set_inner_size(PhysicalSize::new(width, height));
    let outer = window.outer_size();
    if outer.width != width || outer.height != height {
        let inner_width = (2 * width).saturating_sub(outer.width).max(1);
        let inner_height = (2 * height).saturating_sub(outer.height).max(1);
        window.set_inner_size(PhysicalSize::new(inner_width, inner_height));
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn open_request(json: serde_json::Value) -> OpenRequest {
        serde_json::from_value(json).expect("a valid app.open payload")
    }

    #[test]
    fn only_a_shown_window_of_its_own_takes_the_focus_on_open() {
        let visible = open_request(json!({ "html": "<input>" }));
        let owned = open_request(json!({ "html": "<input>", "ownerWindow": 4242 }));
        let headless = open_request(json!({ "html": "<input>", "headless": true }));
        let owned_headless = open_request(json!({ "html": "<input>", "ownerWindow": 4242, "headless": true }));

        assert_eq!(on_open(&visible), OnOpen::BringToFront, "in front (or flashing), the page focused");
        assert_eq!(on_open(&owned), OnOpen::LeaveFocus, "no foreground, no flashing, no focus");
        assert_eq!(on_open(&headless), OnOpen::LeaveFocus, "a hidden window never takes focus");
        assert_eq!(on_open(&owned_headless), OnOpen::LeaveFocus);
    }

    #[cfg(target_os = "windows")]
    #[test]
    fn an_owned_window_is_built_not_to_take_the_focus_when_shown() {
        let owned = open_request(json!({ "html": "<input>", "ownerWindow": 4242 }));
        let own = open_request(json!({ "html": "<input>" }));
        assert!(!window_builder(&owned).window.focused, "shown with SW_SHOWNOACTIVATE");
        assert!(window_builder(&own).window.focused);
    }

    #[test]
    fn a_window_an_extension_opens_gets_its_own_script_and_nothing_else() {
        let spec = WindowSpec {
            url: "https://example.com/".into(),
            title: "login".into(),
            width: 520.0,
            height: 760.0,
            decorations: true,
            visible: true,
            data_directory: None,
            initialization_script: Some("/* harvest */".into()),
        };
        let expected = Attachments { own_script: true, ..Attachments::default() };
        assert_eq!(crate::extension::attachments_for(&spec), expected);
        assert_eq!(crate::extension::attachments_for(&WindowSpec { visible: false, ..spec.clone() }), expected);
        let everything = open_request(json!({ "html": "<p>", "devtools": true }));
        assert_eq!(attachments(&everything, Opener::Extension), Attachments::default());
        assert_eq!(attachments(&everything, Opener::Warm), Attachments::default());
    }

    #[test]
    fn a_window_java_opens_gets_what_this_builds_features_give() {
        let java = attachments(&open_request(json!({ "html": "<p>", "devtools": true })), Opener::Java);
        assert!(java.devtools);
        assert_eq!(java.ipc, cfg!(feature = "bridge"));
        assert_eq!(java.custom_protocols.is_empty(), !cfg!(feature = "bridge"));
        assert_eq!(java.runtime_scripts.contains(&"bridge"), cfg!(feature = "bridge"));
        assert_eq!(java.window_reports, cfg!(feature = "window"));
        assert_eq!(java.page_reports.contains(&"page-load"), cfg!(feature = "navigation"));
    }

    #[cfg(all(feature = "window", feature = "navigation"))]
    #[test]
    fn page_reports_follow_the_options() {
        let open = open_request(json!({ "html": "<p>", "fileDrop": true, "newWindows": "java", "downloads": true, "theme": "dark" }));
        let java = attachments(&open, Opener::Java);
        assert_eq!(java.page_reports, ["file-drop", "page-load", "title-changed", "new-window", "download"]);
        assert!(java.page_theme);
        let plain = attachments(&open_request(json!({ "html": "<p>", "newWindows": "deny", "downloads": false })), Opener::Java);
        assert_eq!(plain.page_reports, ["page-load", "title-changed"]);
    }

    #[test]
    fn feature_subjects_are_never_an_extension_windows() {
        for rest in [&["state"][..], &["geometry"], &["handle"], &["devtools"], &["cookies", "all"], &["cookies", "set"], &["window"], &["zoom"]] {
            assert!(java_only(rest), "{rest:?}");
        }
        for rest in [&["eval"][..], &["cookies"], &["close"], &["show"], &["navigate"]] {
            assert!(!java_only(rest), "{rest:?}");
        }
        let refused = extensions_window("wv-3").to("_inbox.1");
        assert_eq!(refused.get("Status"), Some("403"));
    }

    #[test]
    fn a_features_subjects_are_not_implemented_without_it() {
        let cases = [
            ("app.warm", cfg!(feature = "window")),
            ("view.wv-1.geometry", cfg!(feature = "window")),
            ("view.wv-1.devtools", cfg!(feature = "devtools")),
            ("view.wv-1.cookies.all", cfg!(feature = "cookie-store")),
            ("app.dialog.file", cfg!(feature = "dialog")),
            ("view.wv-1.zoom", cfg!(feature = "navigation")),
        ];
        for (subject, built) in cases {
            assert_eq!(not_in_this_port(subject), !built, "{subject}");
        }
    }

    #[test]
    fn dock_subjects_need_their_feature_and_are_never_an_extension_windows() {
        for subject in ["app.cursor", "app.window-at", "view.wv-1.place", "view.wv-1.adopt", "view.wv-1.detach", "view.wv-1.front", "view.wv-1.floating"] {
            assert_eq!(not_in_this_port(subject), !cfg!(feature = "dock"), "{subject}");
        }
        for rest in [&["place"][..], &["adopt"], &["detach"], &["front"], &["floating"]] {
            assert!(java_only(rest), "{rest:?}");
        }
    }

    #[cfg(feature = "dock")]
    #[test]
    fn only_a_window_of_its_own_reports_moves() {
        assert!(attachments(&open_request(json!({ "html": "<p>" })), Opener::Java).moves);
        assert!(!attachments(&open_request(json!({ "html": "<p>", "parent": "wv-1" })), Opener::Java).moves);
        assert!(!attachments(&open_request(json!({ "html": "<p>", "parentWindow": 4242 })), Opener::Java).moves);
        assert!(!attachments(&open_request(json!({ "html": "<p>" })), Opener::Extension).moves);
    }

    #[test]
    fn bridge_subjects_need_their_feature_and_are_never_an_extension_windows() {
        for subject in ["view.wv-1.emit.users.changed", "view.wv-1.frame.chart", "view.wv-1.shortcuts"] {
            assert_eq!(not_in_this_port(subject), !cfg!(feature = "bridge"), "{subject}");
        }
        for rest in [&["emit", "users", "changed"][..], &["frame", "chart"], &["shortcuts"]] {
            assert!(java_only(rest), "{rest:?}");
        }
    }

    #[test]
    fn features_are_listed() {
        assert_eq!(crate::FEATURES.contains(&"window"), cfg!(feature = "window"));
        assert_eq!(crate::FEATURES.contains(&"dialog"), cfg!(feature = "dialog"));
    }

    #[test]
    fn subjects_left_out_of_this_port_are_answered_404() {
        for subject in ["app.play", "view.wv-1.capture", "view.wv-1.websocket.3.send"] {
            assert!(not_in_this_port(subject), "{subject}");
            let reply = not_implemented(subject).to("_inbox.1");
            assert_eq!(reply.get("Status"), Some("404"));
            assert_eq!(reply.get("Content-Type"), Some("text/plain"));
        }
        for subject in ["app.open", "app.list", "view.wv-1.eval", "view.wv-1.emit", "view.wv-1.call.7", "acme.refresh"] {
            assert!(!not_in_this_port(subject), "{subject}");
        }
    }
}
