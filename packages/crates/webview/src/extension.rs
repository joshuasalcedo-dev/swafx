//! The extension point: how a library adds a subject namespace of its own (such as `acme.*`,
//! PROTOCOL.md §8) without this crate knowing about it.
//!
//! Everything here runs on the event loop thread. An extension never sends messages itself: each
//! call returns the messages to send (replies and events) and the loop sends them, so an
//! extension's tests read them directly. The loop catches a panic in any call, logs it, and
//! answers `500` to a message that was waiting for a reply.

use std::path::PathBuf;
use std::time::{Duration, Instant, SystemTime};

use crate::frame::Message;
use crate::payload::{CookieRecord, Outcome};

/// The two clocks: monotonic for waiting, wall-clock for times reported to Java.
#[derive(Debug, Clone, Copy)]
pub struct Now {
    pub instant: Instant,
    pub wall: SystemTime,
}

impl Now {
    pub fn current() -> Self {
        Now { instant: Instant::now(), wall: SystemTime::now() }
    }

    /// `duration` later on both clocks (for tests that drive time by hand).
    pub fn plus(self, duration: Duration) -> Self {
        Now { instant: self.instant + duration, wall: self.wall + duration }
    }
}

/// A window an extension opens. It gets no page bridge and no reports: only its own
/// initialization script, if any, runs in it before the page's scripts.
#[derive(Clone)]
pub struct WindowSpec {
    pub url: String,
    pub title: String,
    /// Logical pixels.
    pub width: f64,
    pub height: f64,
    pub decorations: bool,
    /// False: the window exists but is never shown (a hidden window).
    pub visible: bool,
    /// The profile (cookies, local storage) the webview uses; absolute. None: the default one.
    pub data_directory: Option<PathBuf>,
    /// Run in every page of this window, before the page's own scripts.
    pub initialization_script: Option<String>,
}

/// What a window an extension opens with `spec` is built with: its own script and nothing else,
/// whatever features this build has (no IPC, no custom protocol, no runtime script, no reports).
pub fn attachments_for(spec: &WindowSpec) -> crate::runtime::Attachments {
    let open = crate::runtime::open_request_for(spec.clone());
    crate::runtime::attachments(&open, crate::runtime::Opener::Extension)
}

/// Why cookies could not be read.
#[derive(Debug)]
pub enum CookieError {
    /// The view no longer exists (the window was closed).
    Gone,
    /// The webview failed; the message carries no cookie names or values.
    Failed(String),
}

/// The loop's windows, as an extension sees them. Calls return at once.
pub trait Windows {
    /// Opens a window and its webview; its view id (`wv-<n>`), or why not. The reason never
    /// names the data directory.
    fn open(&mut self, spec: WindowSpec) -> Result<String, String>;

    /// The cookies the page in `view` would send to `url`, HttpOnly ones included. Values are
    /// credentials: never log them.
    fn cookies(&mut self, view: &str, url: &str) -> Result<Vec<CookieRecord>, CookieError>;

    /// Closes the window and tells Java (`view.<view>.closed`); false if it was already gone.
    fn close(&mut self, view: &str) -> bool;
}

/// A subject namespace added to the built-in `app.*` and `view.*` ones.
///
/// The loop routes `app.*` and `view.*` itself; any other subject for which [`Extension::owns`]
/// is true goes to [`Extension::handle`]. After each round of events it calls
/// [`Extension::tick`], and it sleeps no later than [`Extension::next_wake`].
pub trait Extension {
    /// Whether `subject` is one of this extension's.
    fn owns(&self, _subject: &str) -> bool {
        false
    }

    /// A message for this extension. Returns what to send: its reply, unless the reply comes
    /// later (from a later `tick`), and any events.
    fn handle(&mut self, message: &Message, _windows: &mut dyn Windows, _now: Now) -> Vec<Message> {
        let outcome = Outcome::error(404, format!("no subject '{}'", message.subject));
        message.get("Reply-To").map(|to| outcome.to(to)).into_iter().collect()
    }

    /// The user closed window `view` (it is already gone and Java has been told). Not called for
    /// windows closed through [`Windows::close`] or `view.<view>.close`.
    fn window_closed(&mut self, _view: &str, _windows: &mut dyn Windows, _now: Now) -> Vec<Message> {
        Vec::new()
    }

    /// Time passing: the timer and watchdog work whose time has come.
    fn tick(&mut self, _windows: &mut dyn Windows, _now: Now) -> Vec<Message> {
        Vec::new()
    }

    /// When [`Extension::tick`] next has something to do; None when nothing waits.
    fn next_wake(&self) -> Option<Instant> {
        None
    }
}

/// The library without extensions: only `app.*` and `view.*`.
#[derive(Debug, Default, Clone, Copy)]
pub struct NoExtension;

impl Extension for NoExtension {}
