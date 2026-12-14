//! Payloads (PROTOCOL.md §5) and replies (§4). JSON payloads reject unknown keys, so a typo
//! is a `400`, not a setting quietly ignored.

use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::frame::Message;

/// Payload of `app.open`. `url` wins over `html`; with neither the webview opens blank.
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct OpenRequest {
    pub url: Option<String>,
    pub html: Option<String>,
    #[serde(default = "default_title")]
    pub title: String,
    #[serde(default = "default_width")]
    pub width: f64,
    #[serde(default = "default_height")]
    pub height: f64,
    #[serde(default = "default_true")]
    pub resizable: bool,
    #[serde(default)]
    pub devtools: bool,
    #[serde(default)]
    pub headless: bool,
    #[serde(default)]
    pub initialization_script: Option<String>,
    #[serde(default)]
    pub data_directory: Option<std::path::PathBuf>,
    /// Native handle (HWND) of the window that owns this one. An owned window stays above its
    /// owner, hides with it and has no taskbar entry, so a host can dock it over its own UI.
    #[serde(default)]
    pub owner_window: Option<isize>,
    /// `false` removes the title bar and borders.
    #[serde(default = "default_true")]
    pub decorations: bool,
    /// What the inspector reports from the start; only the console unless given. Accepted so
    /// Java's options stay valid, but not acted on: the inspector is not in this port.
    #[serde(default)]
    pub capture: Option<CaptureBody>,
    /// The origins whose pages may use the bridge (`invoke`, `listen`), e.g. `https://app.example`.
    /// Unless given: the origin of `url`, or `null` (an opaque origin) for `html`. Accepted, but
    /// not acted on: the page bridge is not in this port.
    #[serde(default)]
    pub origins: Option<Vec<String>>,
    /// The app's own files, by the name Java gave them (a class path directory): `GET <base>app/<path>`
    /// is asked of Java as `view.<view>.asset`. None serves no files. Accepted, but not acted on:
    /// the custom protocol is not in this port.
    #[serde(default)]
    pub assets: Option<String>,
    /// The window's icon, a PNG in base64: in its title bar, the taskbar and the window switcher.
    /// None leaves the program's own.
    #[serde(default)]
    pub icon: Option<String>,

    // ---- feature `window` (PROTOCOL.md §5.1) ----
    /// The smallest inner size the user can resize it to, logical pixels.
    #[cfg(feature = "window")]
    #[serde(default)]
    pub min_width: Option<f64>,
    #[cfg(feature = "window")]
    #[serde(default)]
    pub min_height: Option<f64>,
    #[cfg(feature = "window")]
    #[serde(default)]
    pub maximized: bool,
    #[cfg(feature = "window")]
    #[serde(default)]
    pub fullscreen: bool,
    #[cfg(feature = "window")]
    #[serde(default)]
    pub always_on_top: bool,
    /// The close button sends `close-requested` instead of closing; Java closes it.
    #[cfg(feature = "window")]
    #[serde(default)]
    pub confirm_close: bool,
    /// The frame and the page's `prefers-color-scheme`.
    #[cfg(feature = "window")]
    #[serde(default)]
    pub theme: ThemeChoice,
    /// Files dropped on the window are reported (`file-drop`), not opened by the page.
    #[cfg(feature = "window")]
    #[serde(default)]
    pub file_drop: bool,
    /// The outer position, logical pixels; both or neither. Unless given, the system places it.
    /// For an embedded view (`parent`, `parentWindow`): its place in that window, default `0`.
    #[cfg(any(feature = "window", feature = "dock"))]
    #[serde(default)]
    pub x: Option<f64>,
    #[cfg(any(feature = "window", feature = "dock"))]
    #[serde(default)]
    pub y: Option<f64>,
    /// The window is see-through where the page is (with `backgroundColor` alpha 0).
    #[cfg(feature = "window")]
    #[serde(default)]
    pub transparent: bool,
    /// What shows before the page draws, and where it is transparent: `[r, g, b, a]`, 0 to 255.
    #[cfg(feature = "window")]
    #[serde(default)]
    pub background_color: Option<[u8; 4]>,

    // ---- feature `bridge` (PROTOCOL.md §2.4) ----
    /// Origins the window's own pages may also go to; a link anywhere else opens in the system's
    /// browser. `*` lets the window go to any website (a browser). None: no guard.
    #[cfg(feature = "bridge")]
    #[serde(default)]
    pub navigation: Option<Vec<String>>,
    /// Keys the window answers itself (`Mod+S`): pressed in the page, they go to Java (`shortcut`).
    #[cfg(feature = "bridge")]
    #[serde(default)]
    pub shortcuts: Vec<String>,

    // ---- feature `dock` (PROTOCOL.md §5.9) ----
    /// A view id: the webview is embedded in that view's window instead of opening one.
    #[cfg(feature = "dock")]
    #[serde(default)]
    pub parent: Option<String>,
    /// A view id: that view's window owns this one (Windows): above it, minimized with it, closed first.
    #[cfg(feature = "dock")]
    #[serde(default)]
    pub owner: Option<String>,
    /// The native handle (HWND) of another program's or toolkit's window (a JavaFX stage): the
    /// webview is embedded in it, in a container of ours (Windows).
    #[cfg(feature = "dock")]
    #[serde(default)]
    pub parent_window: Option<isize>,

    // ---- feature `navigation` (PROTOCOL.md §5.1) ----
    /// The user agent the page sees and sends; the engine's own unless given.
    #[cfg(feature = "navigation")]
    #[serde(default)]
    pub user_agent: Option<String>,
    /// What a link to a new window (`target=_blank`, `window.open`) does; the engine's own
    /// behaviour unless given.
    #[cfg(feature = "navigation")]
    #[serde(default)]
    pub new_windows: Option<NewWindows>,
    /// `true`: downloads go ahead and are reported (`download`); `false`: they are refused. The
    /// engine's own behaviour (they go ahead, unreported) unless given.
    #[cfg(feature = "navigation")]
    #[serde(default)]
    pub downloads: Option<bool>,
}

impl OpenRequest {
    /// The options an `app.open` with an empty payload has: every default.
    pub fn defaults() -> Self {
        json::<OpenRequest>(b"{}").unwrap_or_else(|_| unreachable!("every app.open key has a default"))
    }

    /// `400` for options that parse but cannot be: a relative profile, half a pair.
    pub fn check(&self) -> Result<(), Outcome> {
        if self.data_directory.as_ref().is_some_and(|path| !path.is_absolute()) {
            return Err(Outcome::error(400, "dataDirectory must be absolute"));
        }
        #[cfg(feature = "dock")]
        {
            let embeddings = [self.parent.is_some(), self.owner.is_some(), self.parent_window.is_some(), self.owner_window.is_some()];
            if embeddings.iter().filter(|on| **on).count() > 1 {
                return Err(Outcome::error(400, "parent, owner, parentWindow and ownerWindow exclude each other"));
            }
            if self.parent_window == Some(0) {
                return Err(Outcome::error(400, "parentWindow is not a window"));
            }
        }
        #[cfg(any(feature = "window", feature = "dock"))]
        if self.x.is_some() != self.y.is_some() {
            return Err(Outcome::error(400, "x and y go together"));
        }
        #[cfg(feature = "window")]
        {
            if self.min_width.is_some() != self.min_height.is_some() {
                return Err(Outcome::error(400, "minWidth and minHeight go together"));
            }
        }
        Ok(())
    }
}

/// `system` follows the system's setting, and changes when it does; `light` and `dark` hold.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "kebab-case")]
pub enum ThemeChoice {
    #[default]
    System,
    Light,
    Dark,
}

/// What a link to a new window does (`newWindows`).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "kebab-case")]
pub enum NewWindows {
    /// The system's browser opens it (http, https and mailto only); the page stays.
    Browser,
    /// Nothing opens.
    Deny,
    /// Nothing opens; Java hears `new-window` and decides.
    Java,
}

/// Payload of `view.<view>.state`: what to change; keys left out stay as they are.
#[derive(Debug, Clone, Copy, Default, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct StateBody {
    pub minimized: Option<bool>,
    pub maximized: Option<bool>,
    pub fullscreen: Option<bool>,
    pub always_on_top: Option<bool>,
    pub resizable: Option<bool>,
}

/// Reply to `view.<view>.geometry` (PROTOCOL.md §5.8): the outer position and inner size in
/// logical pixels, and physical pixels per logical one.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Geometry {
    pub x: f64,
    pub y: f64,
    pub width: f64,
    pub height: f64,
    pub scale_factor: f64,
    pub minimized: bool,
    pub maximized: bool,
    pub fullscreen: bool,
    pub focused: bool,
    pub visible: bool,
}

/// One monitor in the asking window's logical pixels (so it compares with its [`Geometry`]).
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Monitor {
    pub name: String,
    pub x: f64,
    pub y: f64,
    pub width: f64,
    pub height: f64,
    pub scale_factor: f64,
    pub primary: bool,
    pub current: bool,
}

/// Payload of `app.warm`: the browser profile the first window will use, so the engine started
/// early is the one it needs. Empty: the default profile.
#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct WarmBody {
    pub data_directory: Option<std::path::PathBuf>,
}

impl WarmBody {
    pub fn check(&self) -> Result<(), Outcome> {
        if self.data_directory.as_ref().is_some_and(|path| !path.is_absolute()) {
            return Err(Outcome::error(400, "dataDirectory must be absolute"));
        }
        Ok(())
    }
}

/// Payload of `view.<view>.devtools`; empty only asks.
#[derive(Debug, Clone, Copy, Default, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct DevtoolsBody {
    pub open: Option<bool>,
}

/// Payload of `view.<view>.cookies.set` and `.delete` (PROTOCOL.md §5.3). To delete, name, domain
/// and path say which. The value is a credential: deliberately no `Debug`.
#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct CookieBody {
    pub name: String,
    #[serde(default)]
    pub value: String,
    #[serde(default)]
    pub domain: Option<String>,
    #[serde(default)]
    pub path: Option<String>,
    #[serde(default)]
    pub secure: bool,
    #[serde(default)]
    pub http_only: bool,
    /// `Strict`, `Lax` or `None`; the browser's default when absent.
    #[serde(default)]
    pub same_site: Option<String>,
    /// Seconds it lives; a session cookie when absent.
    #[serde(default)]
    pub max_age: Option<i64>,
}

/// Payload of `app.dialog.file` (PROTOCOL.md §5.7).
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct FileDialogBody {
    pub kind: FileDialogKind,
    pub title: Option<String>,
    pub directory: Option<std::path::PathBuf>,
    pub file_name: Option<String>,
    #[serde(default)]
    pub filters: Vec<FileFilter>,
    /// The view whose window the dialog is modal to; none for a free one.
    pub view: Option<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "kebab-case")]
pub enum FileDialogKind {
    Open,
    OpenMany,
    Save,
    Folder,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct FileFilter {
    pub name: String,
    pub extensions: Vec<String>,
}

/// Payload of `app.dialog.message` (PROTOCOL.md §5.7).
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct MessageDialogBody {
    #[serde(default)]
    pub title: String,
    pub text: String,
    #[serde(default)]
    pub level: MessageLevel,
    #[serde(default)]
    pub buttons: MessageButtons,
    pub view: Option<String>,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "kebab-case")]
pub enum MessageLevel {
    #[default]
    Info,
    Warning,
    Error,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "kebab-case")]
pub enum MessageButtons {
    #[default]
    Ok,
    OkCancel,
    YesNo,
    YesNoCancel,
}

/// Payload of `view.<view>.window`: an open window's settings to change; keys left out stay as
/// they are. A max size of 0 by 0 takes the limit off.
#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct WindowBody {
    pub decorations: Option<bool>,
    /// The frame's border colour (Windows 11): `[r, g, b]`, or `[]` for the system's own again.
    pub border_color: Option<Vec<u8>>,
    pub max_width: Option<f64>,
    pub max_height: Option<f64>,
    pub minimizable: Option<bool>,
    pub maximizable: Option<bool>,
    pub closable: Option<bool>,
    pub skip_taskbar: Option<bool>,
    pub all_workspaces: Option<bool>,
    pub content_protection: Option<bool>,
    pub focusable: Option<bool>,
    /// The drop shadow of a window without decorations (Windows).
    pub shadow: Option<bool>,
    pub background_color: Option<[u8; 4]>,
    /// `critical` or `informational`: the taskbar flashes until the app has the focus; `none` stops it.
    pub attention: Option<String>,
}

/// Payload of `view.<view>.place`: where an embedded view sits in its window, from the top left of
/// its client area; logical pixels (its scale) unless `physical`.
#[derive(Debug, Clone, Copy, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct PlaceBody {
    pub x: f64,
    pub y: f64,
    pub width: f64,
    pub height: f64,
    #[serde(default)]
    pub physical: bool,
}

/// Payload of `view.<host>.adopt`: the window's view to take in, and where (logical pixels).
#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct AdoptBody {
    pub view: String,
    pub x: f64,
    pub y: f64,
    pub width: f64,
    pub height: f64,
}

/// Payload of `view.<view>.detach`: the window it goes out into (logical pixels).
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct DetachBody {
    pub title: Option<String>,
    pub x: Option<f64>,
    pub y: Option<f64>,
    pub width: f64,
    pub height: f64,
    /// The window follows the mouse until it is let go, as a dragged title bar.
    #[serde(default)]
    pub follow_cursor: bool,
}

/// Payload of `view.<view>.set-owner`: the native handle (HWND) of the window that owns this one
/// now. Re-owns an open owned window (`ownerWindow`), keeping its page, so a host can move it to
/// another of its windows (a detached MDI frame, say) without the view being recreated.
#[derive(Debug, Clone, Copy, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct SetOwnerBody {
    pub owner_window: isize,
}

/// Payload of `app.window-at`: a screen point (physical pixels), and a view to look past.
#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct WindowAtBody {
    pub x: f64,
    pub y: f64,
    pub except: Option<String>,
}

/// Payload of `view.<view>.progress`: the taskbar button's progress.
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct ProgressBody {
    /// `none`, `normal`, `indeterminate`, `paused` or `error`.
    pub state: String,
    /// 0 to 100.
    #[serde(default)]
    pub value: Option<u64>,
}

fn default_title() -> String {
    "WebView".to_string()
}

fn default_width() -> f64 {
    1024.0
}

fn default_height() -> f64 {
    768.0
}

fn default_true() -> bool {
    true
}

/// Payload of `view.<view>.capture` and `app.open`'s `capture`: each kind of report on or off;
/// kinds left out keep their setting. Parsed (so a typo is still a `400`) but not acted on.
#[derive(Debug, Clone, Copy, Default, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct CaptureBody {
    pub api: Option<bool>,
    pub clicks: Option<bool>,
    pub dom_events: Option<bool>,
    pub websocket: Option<bool>,
    pub console: Option<bool>,
}

/// One open webview, as `app.list` reports it.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct WebViewInfo {
    pub view: String,
    pub title: String,
    pub url: String,
    pub data_directory: Option<std::path::PathBuf>,
}

/// One cookie of a webview's store (PROTOCOL.md §5.3). Values are credentials: deliberately no
/// `Debug`, so they cannot be logged by accident.
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CookieRecord {
    pub name: String,
    pub value: String,
    pub domain: String,
    pub path: String,
    pub http_only: bool,
    pub secure: bool,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct SizeBody {
    pub width: f64,
    pub height: f64,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct PositionBody {
    pub x: f64,
    pub y: f64,
}

/// Position and size in one step, in physical screen pixels.
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct BoundsBody {
    pub x: i32,
    pub y: i32,
    pub width: u32,
    pub height: u32,
}

/// `view.<view>.theme`'s text: `system`, `light` or `dark`.
pub fn theme(payload: &[u8]) -> Result<ThemeChoice, Outcome> {
    let text = text(payload)?.trim();
    serde_json::from_value(text.into()).map_err(|_| Outcome::error(400, "a theme is system, light or dark"))
}

/// `view.<view>.zoom`'s text: a number above 0 (1 is 100%).
pub fn zoom(payload: &[u8]) -> Result<f64, Outcome> {
    match text(payload)?.trim().parse::<f64>() {
        Ok(zoom) if zoom > 0.0 && zoom.is_finite() => Ok(zoom),
        _ => Err(Outcome::error(400, "a zoom is a number above 0 (1 is 100%)")),
    }
}

impl ProgressBody {
    /// `400` for a state that is not one or a value over 100.
    pub fn check(&self) -> Result<(), Outcome> {
        if !matches!(self.state.as_str(), "none" | "normal" | "indeterminate" | "paused" | "error") {
            return Err(Outcome::error(400, "a progress is none, normal, indeterminate, paused or error"));
        }
        if self.value.is_some_and(|v| v > 100) {
            return Err(Outcome::error(400, "a progress value is 0 to 100"));
        }
        Ok(())
    }
}

impl WindowBody {
    /// `400` for settings that cannot be: checked before anything changes.
    pub fn check(&self) -> Result<(), Outcome> {
        if self.border_color.as_ref().is_some_and(|c| !(c.is_empty() || c.len() == 3)) {
            return Err(Outcome::error(400, "a border colour is [r, g, b], or [] for the system's own"));
        }
        if self.max_width.is_some() != self.max_height.is_some() {
            return Err(Outcome::error(400, "maxWidth and maxHeight go together"));
        }
        if self.attention.as_deref().is_some_and(|a| !matches!(a, "critical" | "informational" | "none")) {
            return Err(Outcome::error(400, "attention is critical, informational or none"));
        }
        Ok(())
    }
}

/// How an action went: a `Status` and a payload (PROTOCOL.md §4).
#[derive(Debug, Clone, PartialEq)]
pub struct Outcome {
    pub status: u16,
    pub content_type: &'static str,
    pub body: Vec<u8>,
}

impl Outcome {
    pub fn ok() -> Self {
        Outcome { status: 200, content_type: "application/json", body: Vec::new() }
    }

    pub fn json(value: &impl Serialize) -> Self {
        Outcome { status: 200, content_type: "application/json", body: serde_json::to_vec(value).expect("serializable") }
    }

    /// An error: `status` with a message saying what went wrong.
    pub fn error(status: u16, message: impl Into<String>) -> Self {
        Outcome { status, content_type: "text/plain", body: message.into().into_bytes() }
    }

    /// The reply to send to `reply_to`.
    pub fn to(self, reply_to: &str) -> Message {
        Message::new(reply_to)
            .header("Status", self.status.to_string())
            .header("Content-Type", self.content_type)
            .payload(self.body)
    }
}

/// A JSON payload; empty reads as `{}`.
pub fn json<T: serde::de::DeserializeOwned>(payload: &[u8]) -> Result<T, Outcome> {
    let payload = if payload.iter().all(u8::is_ascii_whitespace) { b"{}".as_slice() } else { payload };
    serde_json::from_slice(payload).map_err(|e| Outcome::error(400, format!("invalid payload: {e}")))
}

/// Any JSON value; empty reads as null.
pub fn value(payload: &[u8]) -> Result<Value, Outcome> {
    if payload.iter().all(u8::is_ascii_whitespace) {
        return Ok(Value::Null);
    }
    serde_json::from_slice(payload).map_err(|e| Outcome::error(400, format!("the payload is not JSON: {e}")))
}

/// A text payload.
pub fn text(payload: &[u8]) -> Result<&str, Outcome> {
    std::str::from_utf8(payload).map_err(|_| Outcome::error(400, "the payload must be UTF-8 text"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn replies_carry_status_and_content_type() {
        let reply = Outcome::error(404, "no view 'wv-9'").to("_inbox.3");
        assert_eq!(reply.subject, "_inbox.3");
        assert_eq!(reply.get("status"), Some("404"));
        assert_eq!(reply.get("content-type"), Some("text/plain"));
        assert_eq!(reply.payload, b"no view 'wv-9'");
    }

    #[test]
    fn payloads_refuse_unknown_keys_and_bad_json() {
        assert_eq!(json::<SizeBody>(br#"{"width":1,"height":2,"depth":3}"#).err().unwrap().status, 400);
        assert_eq!(value(b"{oops").err().unwrap().status, 400);
        assert_eq!(value(b" ").unwrap(), Value::Null);
        assert!(json::<CaptureBody>(b"").is_ok());
    }
}
