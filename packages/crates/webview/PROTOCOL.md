# swaswa webview protocol, version 1

How Java, the native side (Rust) and, from step 3, the page talk to each other. It is modelled on
[NATS](https://docs.nats.io/reference/reference-protocols/nats-protocol): a message is a
**subject** to route on, **headers** to describe it, and a **payload** of bytes that nobody in the
middle reads. Each side implements this document on its own; the fixtures in
[`protocol/fixtures`](protocol/fixtures) are the conformance tests every implementation runs.

> **Internal.** Apps never see any of this: Java apps use `WebviewClient` and `View`
> (`swaswa-webview`), pages use `window.__swaswa`. This document is for the
> implementations (`packages/crates/webview` in Rust, `io.joshuasalcedo.swafx.webview.protocol`/`runtime` in Java),
> and for anyone writing another one.
>
> The generic library includes the page bridge and custom protocol. Inspector reports and sounds
> are reserved protocol features.
>
> **Features.** Rows marked *(feature `x`)* exist only in a library built with that Cargo feature
> of `swaswa-webview-ffi`: `window`, `devtools`, `cookie-store`, `dialog`, `navigation`, `dock`, `bridge`.
> `swaswa_webview` has them all. Without its feature a subject is
> answered `404 '<subject>' is not implemented in this port` and an `app.open` key `400`, as an
> unknown one. Whatever the build, a window an extension opens (§8) gets none of them: it reports
> nothing, and its view answers their subjects `403`.

## 1. Messages

A message has:

| Part | What it is |
|---|---|
| subject | where it goes, e.g. `view.wv-1.eval` (§2) |
| headers | name/value pairs, e.g. `Reply-To: _inbox.42` (§3) |
| payload | bytes, possibly empty, described by `Content-Type`; passed on unread by anyone routing it |

### 1.1 Encoding

One encoding, the same over FFM today and over any later transport (a socket, the page):

```
MSG <subject> <header-length> <payload-length>\r\n
<header block>
<payload>
```

- The first line is ASCII: `MSG`, the subject, then two decimal lengths in bytes, single spaces
  between them, ending in `\r\n`.
- The **header block** is zero or more `Name: value\r\n` lines followed by one empty `\r\n` line.
  `header-length` counts the whole block including that final `\r\n`, so it is at least 2.
- The **payload** is exactly `payload-length` bytes, then the frame ends: no trailing `\r\n`.
  Over FFM a frame is one buffer of exactly this size; a stream transport reads frames back to back.
- Lengths have no sign, no leading zeros (except `0` itself) and fit in a signed 64-bit integer.

An empty message to a subject:

```
MSG app.list 2 0\r\n
\r\n
```

### 1.2 Decoding order

So that every implementation names the same error for the same bad frame, check in this order and
stop at the first failure:

1. The first line, up to the first `\r\n` (at most 300 bytes), is printable ASCII and exactly
   `MSG <subject> <header-length> <payload-length>`: `bad-line`.
2. The subject is at most 256 bytes (`too-large`) and valid (§2): `bad-subject`.
3. Both lengths are plain decimals, and `header-length` is at least 2: `bad-length`.
4. The lengths are within the limits (§1.3): `too-large`. Decided from the line alone, before
   reading or buffering the rest.
5. What follows the line is exactly `header-length + payload-length` bytes: fewer is `truncated`,
   more is `bad-length`.
6. The header block is well formed (§3) and ends in an empty line: `bad-header`.

### 1.3 Limits

| Limit | Value | Over it |
|---|---|---|
| subject | 256 bytes | the frame is refused |
| header block | 64 KiB | the frame is refused |
| payload | 64 MiB | the frame is refused, or answered `413` (§4) |

A refused frame is never half-processed: the receiver drops it and, if it can tell who sent it
(§4), answers with `400` or `413`.

## 2. Subjects

- Tokens separated by `.`. A token is one or more of `A-Z a-z 0-9 - _`. No empty tokens, no
  whitespace, no other characters. Case-sensitive.
- Some subjects end in a **tail** of several tokens that is one value, e.g. the command in
  `view.wv-1.invoke.users.find` is `users.find`. Tails are marked `<…tail>` below.
- `_inbox.<n>` subjects are reply addresses a sender makes up (§4); they carry only replies.

### 2.1 From Java to the native side

| Subject | Payload | Reply |
|---|---|---|
| `app.open` | `application/json`: window options (§5.1) | `200`, `{"view":"wv-1"}` |
| `app.list` | none | `200`, a list of views (§5.2) |
| `app.quit` | none | `200`, then every window closes and the loop ends |
| `app.warm` *(feature `window`)* | none, or `{"dataDirectory":"/abs"}`: the profile the first window will use | `200`. Starts the browser engine (WebView2's browser process) 50 ms later in a hidden webview that is no view (not listed, no events), unless a window opens first; it goes once a window is open. The first window then opens in ~100 ms instead of ~450. Nothing when a window is open already |
| `app.dialog.file` *(feature `dialog`)* | a file dialog (§5.7) | `200`, `{"paths":[…]}` once the user chooses; empty if cancelled |
| `app.dialog.message` *(feature `dialog`)* | a message box (§5.7) | `200`, `{"answer":"ok\|cancel\|yes\|no"}` once the user answers |
| `app.cursor` *(feature `dock`)* | none | `200`, `{"x","y","physicalX","physicalY","scale"}`: the pointer, in the logical pixels of the monitor it is on and in physical pixels |
| `app.window-at` *(feature `dock`)* | `{"x":…,"y":…,"except":"wv-1"}`, physical screen pixels; `except` optional | `200`, `{"view":"wv-2"}` or `{"view":null}`: which of the app's windows (views of their own, Java's) is there as the system stacks them; with `except`, the first below that view's window (Windows; elsewhere always `null`) |
| `app.play` *(not implemented in this port)* | the bytes of an MP3, WAV, Ogg Vorbis or FLAC, up to 4 MiB (§5.6) | `200` once it starts, `415` if it is not a sound; here `404` |
| `view.<view>.navigate` | `text/plain`: the URL | `200` |
| `view.<view>.load-html` | `text/html`: the page | `200` |
| `view.<view>.eval` | `text/javascript`: a script | `200`, `application/json`: its value |
| `view.<view>.cookies` | `text/plain`: the URL | `200`, a list of cookies (§5.3) |
| `view.<view>.cookies.all` *(feature `cookie-store`)* | none | `200`, every cookie of the view's browser profile (§5.3) |
| `view.<view>.cookies.set` / `cookies.delete` *(feature `cookie-store`)* | a cookie (§5.3) | `200`; `400` for a name or value a cookie cannot hold, or no domain on a page with no site |
| `view.<view>.devtools` *(feature `devtools`)* | `{"open":true\|false}`, or none to ask | `200`, `{"open":bool}` (`null` on Windows, which cannot tell); `400` unless the window was opened with `devtools` |
| `view.<view>.title` | `text/plain`: the title | `200` |
| `view.<view>.size` | `{"width":800,"height":600}` logical pixels | `200` |
| `view.<view>.position` | `{"x":10,"y":10}` logical pixels | `200` |
| `view.<view>.bounds` | `{"x":0,"y":0,"width":800,"height":600}` physical pixels | `200` |
| `view.<view>.show` / `hide` / `focus` / `close` | none | `200`. With feature `window`, `show` and `focus` restore a minimized window and bring a window of its own to the front (its taskbar button flashes when the system refuses), its page focused; an owned window (`ownerWindow`) shows without taking the focus. `focus` then answers `{"focused":bool}`: whether it is the active window |
| `view.<view>.state` *(feature `window`)* | `{"minimized":bool,"maximized":bool,"fullscreen":bool,"alwaysOnTop":bool,"resizable":bool}`, keys left out stay as they are | `200` |
| `view.<view>.min-size` *(feature `window`)* | `{"width":400,"height":300}` logical pixels; `0` for none | `200` |
| `view.<view>.geometry` *(feature `window`)* | none | `200`, where the window is and how it is shown (§5.8) |
| `view.<view>.monitors` *(feature `window`)* | none | `200`, `[{"name","x","y","width","height","scaleFactor","primary","current"}]` in the window's logical pixels |
| `view.<view>.handle` *(feature `window`)* | none | `200`, `{"kind":"hwnd","handle":…}` on Windows, `{"kind":"nswindow",…}` on macOS; `501` elsewhere |
| `view.<view>.theme` *(feature `window`)* | `text/plain`: `system`, `light` or `dark` | `200`: the window's frame and the page's `prefers-color-scheme` |
| `view.<view>.reload` / `back` / `forward` / `print` / `clear-browsing-data` *(feature `navigation`)* | none | `200` |
| `view.<view>.place` *(feature `dock`)* | `{"x":0,"y":40,"width":800,"height":560}`, logical pixels of its window's scale, or physical with `"physical":true`, from the top left of the window's client area | `200`: where an embedded view sits (§5.9); `400` for a view of its own window |
| `view.<view>.front` *(feature `dock`)* | none | `200`: an embedded view above the others in its window; `400` for a window |
| `view.<view>.floating` *(feature `dock`)* | `text/plain`: `true` or `false` | `200`: an embedded view a person moves and sizes inside its window (an MDI child); its moves are reported (`move`). The page starts a move or a sizing through the page bridge (§2.4, not in this port yet) |
| `view.<host>.adopt` *(feature `dock`)* | `{"view":"wv-2","x","y","width","height"}`, logical pixels | `200`: the window's view `view` moves into `host`'s window, its page running on; its own window goes without a `closed`, and `reparented` follows. `400` when either is embedded; Windows, `501` elsewhere |
| `view.<view>.detach` *(feature `dock`)* | `{"title","x","y","width","height","followCursor":bool}`, logical pixels; `x`, `y` optional | `200`: an embedded or adopted view out into a window of its own, its page running on; with `followCursor` it follows the mouse until let go. `reparented` follows. Windows, `501` elsewhere |
| `view.<view>.client` *(feature `dock`)* | none | `200`, `{"x","y","width","height","scale"}`: where the window's client area is on the screen, physical pixels, and its scale; `400` for an embedded view |
| `view.<view>.set-owner` *(feature `dock`)* | `{"ownerWindow":…}`, a native handle (HWND) | `200`: re-owns a view's own owned window (`ownerWindow`) to a new owner, keeping its page, so a host moves it between its windows without the view being recreated; it stays above the new owner and the host places it again with `bounds`. `400` for an embedded or foreign view (it has no window of its own); Windows, `501` elsewhere |
| `view.<view>.zoom` *(feature `navigation`)* | `text/plain`: a number above 0, `1` is 100% | `200` |
| `view.<view>.window` *(feature `navigation`)* | `{"decorations","borderColor":[r,g,b] or [],"maxWidth","maxHeight","minimizable","maximizable","closable","skipTaskbar","allWorkspaces","contentProtection","focusable","shadow","backgroundColor":[r,g,b,a],"attention":"critical\|informational\|none"}`, keys left out stay as they are; max `0` by `0` takes the limit off | `200`; `400` changes nothing; `501` for `borderColor` before Windows 11 and elsewhere, `skipTaskbar` on macOS. `shadow` is Windows' only. *Not implemented in this port:* `badge`, `backdrop` |
| `view.<view>.progress` *(feature `navigation`)* | `{"state":"none\|normal\|indeterminate\|paused\|error","value":0-100}` | `200`: the taskbar button's progress |
| `view.<view>.capture` *(not implemented in this port)* | `{"api":true,"clicks":false,...}`, keys left out keep their setting (§5.4) | `200` |
| `view.<view>.websocket.<socket>.send` *(not implemented in this port)* | `text/plain`: one text frame | `200`, or `404` if the socket is unknown or not open |
| `view.<view>.emit.<…topic>` *(feature `bridge`)* | `application/json`: the data | `200` once handed to the page |
| `view.<view>.call.<call>` *(feature `bridge`)* | the answer to a page's call (§2.3) | none |

Every message from Java except `view.<view>.call.<call>` carries `Reply-To`; the native side
answers each exactly once (§4).

### 2.2 From the native side to Java

| Subject | Payload | Notes |
|---|---|---|
| `app.ready` | none | first message; header `Protocol: 1` |
| `app.log` | `{"level":"warn","target":"wry::…","message":"…"}` | native log records; may arrive from any thread |
| `view.<view>.closed` | none | the window closed, by the user or `close` |
| `view.<view>.close-requested` *(feature `window`)* | none | the user asked to close a window opened with `confirmClose`; it stays open until Java sends `close` |
| `view.<view>.resized` *(feature `window`)* | `{"width":800,"height":600}` | the new inner size, logical pixels; at most one per round of the loop |
| `view.<view>.moved` *(feature `window`)* | `{"x":10,"y":10}` | the new outer position, logical pixels; at most one per round of the loop |
| `view.<view>.focused` *(feature `window`)* | `{"focused":true}` | the window became, or stopped being, the active one; decided at the end of a round |
| `view.<view>.scale` *(feature `window`)* | `{"scale":1.5}` | the window moved to a display of another scale |
| `view.<view>.system-theme` *(feature `window`)* | `{"theme":"dark\|light"}` | the system's theme changed |
| `view.<view>.window-state` *(feature `window`)* | `{"minimized":bool,"maximized":bool,"fullscreen":bool}` | any of them changed |
| `view.<view>.file-drop` *(feature `window`)* | `{"kind":"enter\|drop\|leave","paths":["…"],"x":0,"y":0}` | files dragged onto a window opened with `fileDrop`; position in physical pixels from the page's top left |
| `view.<view>.page-load` *(feature `navigation`)* | `{"state":"started\|finished","url":"…"}` | every navigation, the first page's too |
| `view.<view>.title-changed` *(feature `navigation`)* | `{"title":"…"}` | the page's `document.title` changed |
| `view.<view>.new-window` *(feature `navigation`)* | `{"url":"…"}` | a page asked for a new window in a window opened with `newWindows: "java"`; nothing opened |
| `view.<view>.reparented` *(feature `dock`)* | `{"host":"wv-2"}` or `{"host":null}` | the view moved into `host`'s window (`adopt`), or out into one of its own (`detach`) |
| `view.<view>.move` *(feature `dock`)* | `{"phase":"started\|moving\|ended","x","y","width","height","cursorX","cursorY","ctrl","shift","alt"}`, physical pixels | a person moving or sizing a window of its own, or a floating view in its window: when they start, about 30 times a second while they do, when they let go (Windows) |
| `view.<view>.download` *(feature `navigation`)* | `{"state":"started\|finished\|failed","url":"…","path":"…" or null}` | in a window opened with `downloads: true` |
| `view.<view>.log` *(not implemented in this port)* | `{"level":"warn","message":"…"}` | the page's console and uncaught errors (capture `console`) |
| `view.<view>.api-call` *(not implemented in this port)* | §5.5 | capture `api` |
| `view.<view>.click` *(not implemented in this port)* | §5.5 | capture `clicks` |
| `view.<view>.dom-event` *(not implemented in this port)* | §5.5 | capture `domEvents` |
| `view.<view>.websocket` *(not implemented in this port)* | `{"socket":3,"url":"…","direction":"open|in|out|close","frame":"…"}` | capture `websocket` |
| `view.<view>.invoke.<…command>` *(feature `bridge`)* | the page's arguments, untouched | always on; header `Reply-To: view.<view>.call.<call>` |
| `view.<view>.request` *(feature `bridge`)* | the request body, untouched | a page's request to a controller route (§2.4); headers `Method`, `Path` (e.g. `/users/42`, still percent-encoded), `Query` (raw, may be empty), `Content-Type`, `Reply-To`; answered like a call, `204` for no content |
| `view.<view>.asset` *(feature `bridge`)* | none | a page's request for one of the app's files (§2.4); headers `Root` (the window's `assets`, §5.1), `Path` (checked, e.g. `assets/main.js`), `Reply-To`; answered `200` with the file and its `Content-Type`, or `404` |
| `_inbox.…` | a reply (§4) | |

The `<view>` in a subject is set by the native side from the window the message came from. A page
can never choose it.

### 2.3 Calls from the page *(feature `bridge`)*

A page's `invoke("users.find", {id: 42})` arrives as `view.wv-1.invoke.users.find` with
`Reply-To: view.wv-1.call.7`. Java answers by sending a message to that subject, with a `Status`
header: `200` and the value, or an error status and a `text/plain` message. The native side
delivers it to the page, which settles its promise. The page's arguments and Java's answer pass
through the native side unread.

### 2.4 The page's side *(feature `bridge`)*

UI actions take the fast channel, data takes the custom protocol. A call is a UI action when its
arguments are at most 64 KiB; the page decides, Java does not see the difference.

**UI actions: the webview's IPC.** The page posts one frame, `MSG invoke.<…command>` with a `Call`
header (the page's own number for the call). The native side checks the page's origin, sends Java
`view.<view>.invoke.<…command>`, and settles the call with Java's answer by running
`window.__swaswa.settle(<call>, <status>, <value>, <fetch>)` in the page. Everything in that
script is written by the native side as JSON (the status as a number, the value parsed and written
out again), never pasted in as received; an answer that is not JSON settles as `500`. An answer over
64 KiB is settled with `<fetch>` = `calls/<call>` instead, and the page fetches it (below). A
settle script only runs while the page showing is one the window allows.

**Data: the `swaswa` custom protocol**, `https://swaswa.localhost/` on Windows and Android,
`swaswa://localhost/` elsewhere. Nothing outside the webview can reach it, and nothing it
carries is run as a script.

| Request | Becomes |
|---|---|
| `POST invoke/<…command>`, body: the arguments | `view.<view>.invoke.<…command>` to Java, body unread; Java's answer (§2.3) is the response, `Status` and bytes unchanged |
| `POST calls/<call>` | the large answer to an IPC call (above), once |
| `GET`, `POST`, `PUT`, `PATCH`, `DELETE` `api/<path>[?query]` | `view.<view>.request` to Java (§2.2), the body unread; Java's answer is the response. The routes are a `@WebViewController`'s, and the TypeScript client the annotation processor generates calls them |
| `POST events` | held until Java emits a large push; answered with the waiting `view.<view>.emit.<…topic>` messages as frames (§1.1), each with a `Seq` header, `Content-Type: application/x-swaswa-frames` |
| `GET app/<path>` | `view.<view>.asset` to Java (§2.2), for a window opened with `assets`; Java's answer is the response. An empty path or one ending in `/` is `index.html` |

**The app's files** answer before the origin check: a page loading itself and the files it links
to sends no `Origin`. They are the app's code, never its data, and only a window opened with
`assets` serves any (`404` otherwise). A path is refused natively with `400`, before Java sees it,
unless every segment is non-empty, does not start with `.`, and has only letters, digits and
`._-~@+`: so no `..`, no hidden files, no backslashes or drives, and nothing percent-encoded that
could smuggle one in. Java checks the same rule again and serves only directories it opened windows
with. The page's origin (`https://swaswa.localhost` on Windows) is the window's default allowed
origin, so the app's page uses the bridge and the controllers. Browsers send no `Origin` on a
same-origin `GET`, so without one a request's origin is taken from headers pages cannot set:
`Sec-Fetch-Site: same-origin` means the protocol's own origin, and otherwise the origin of the
`Referer`. With neither, the request has no origin, and no window allows it.

- Both channels answer only origins the window allows: by default the origin of the URL it
  opened, or `null` for HTML it was given; `WindowOptions.origins(...)` sets the list. Over IPC a
  refused call settles as `403`; over the custom protocol the browser hides the `403` from the page
  as a failed fetch. Java never sees a refused call.
- Arguments are sent as `text/plain` (a CORS "simple" request, so no preflight per call) and are
  JSON by the bridge's rule; the native side labels them `application/json` for Java.
- **Pushes** (`view.<view>.emit.<…topic>`) take the same split. One with at most 64 KiB of data is
  run in the page as `window.__swaswa.deliver(<seq>, <topic>, <data>)`, written by the native
  side as JSON (data that is not JSON is refused with `400`). The small pushes of one round of the
  event loop go out together as one script, and before any call answer that follows them. A larger
  push goes to the held `events` request.
- Every push that goes out is numbered (`<seq>`, or the `Seq` header) in one sequence per window,
  and the page hands them to listeners in that order, whichever channel each took. A number that
  never arrives is skipped after 100 ms.
- Large pushes made before the page has polled once are dropped, as with no listeners. While the
  page polls, up to 16 MiB of them wait for it; beyond that a push fails with `503`.
- When the window closes, the held poll is answered `410` and open calls `503`.

## 3. Headers

- `Name: value` lines. Names are one or more of `A-Z a-z 0-9 -`, compared without regard to case.
  Values are UTF-8 without `\r` or `\n`; spaces around the value are trimmed.
- A name may appear more than once; receivers that expect one value take the first.

| Header | Meaning |
|---|---|
| `Reply-To` | the subject to answer on (§4) |
| `Status` | on replies and call answers: an HTTP status code (§4) |
| `Content-Type` | what the payload is; `application/json` when left out |
| `Protocol` | on `app.ready`: the protocol version, `1` |

Unknown headers are ignored and passed on.

## 4. Replies and errors

A reply is a message sent to the `Reply-To` subject of the message it answers, with a `Status`
header. Its payload is the result (`200`), or a `text/plain` message saying what went wrong.
Senders pick their own `_inbox.<n>` subjects and match replies by them.

| Status | When |
|---|---|
| `200` | done |
| `400` | the payload or subject is malformed, e.g. `size` without `height` |
| `403` | the view is a window an extension opened, and the subject is one it never answers (a feature's) |
| `404` | no such view, socket or subject |
| `413` | the payload is over a limit |
| `500` | it failed on the native side, e.g. the webview refused a URL |
| `501` | this system cannot do it, e.g. `handle` on Linux |
| `503` | the event loop is stopping |

Every message that has `Reply-To` gets exactly one reply, unless the loop stops first; then the
sender fails what is still waiting.

## 5. Payloads

JSON payloads are objects with `camelCase` keys. Receivers reject unknown keys in what they are
sent (`400`), so a typo fails loudly instead of being half-understood.

### 5.1 Window options (`app.open`)

| Key | Type | Default |
|---|---|---|
| `url` | string | |
| `html` | string, used when there is no `url` | |
| `title` | string | `"WebView"` |
| `width`, `height` | number, logical pixels | `1024`, `768` |
| `resizable`, `decorations` | boolean | `true` |
| `devtools`, `headless` | boolean | `false` |
| `initializationScript` | string | |
| `dataDirectory` | absolute path | |
| `ownerWindow` | integer, native handle (Windows) | |
| `capture` | §5.4 | console only |
| `navigation` *(feature `bridge`)* | allowed origins for navigation, external links open in the system browser | no guard |
| `shortcuts` *(feature `bridge`)* | array of keyboard shortcuts such as `Mod+S` | `[]` |
| `origins` | array of origins | the origin of `url`, or `null` |
| `assets` | string, a class path directory Java serves the app's files from | none |
| `icon` | string, a PNG in base64 (1 MB at most): the window's icon in its title bar, the taskbar and the window switcher; one that is not a PNG is ignored with a warning | the program's icon |
| `minWidth`, `minHeight` *(feature `window`)* | number, logical pixels: the smallest the user can resize it to; both or neither | none |
| `maximized`, `fullscreen`, `alwaysOnTop` *(feature `window`)* | boolean | `false` |
| `confirmClose` *(feature `window`)* | boolean: the close button sends `close-requested` instead of closing | `false` |
| `theme` *(feature `window`)* | `system`, `light` or `dark`: the frame and the page's `prefers-color-scheme` | `system` |
| `fileDrop` *(feature `window`)* | boolean: files dropped on the window are reported (`file-drop`), not opened by the page | `false` |
| `x`, `y` *(feature `window`)* | number, logical pixels: the outer position; both or neither | the system's choice |
| `userAgent` *(feature `navigation`)* | string | the engine's |
| `newWindows` *(feature `navigation`)* | `browser` (the system's browser opens http, https and mailto links), `deny`, or `java` (`new-window` is sent; nothing opens) | the engine's own behaviour |
| `downloads` *(feature `navigation`)* | boolean: `true` downloads go ahead and are reported (`download`), `false` they are refused | the engine's own behaviour (they go ahead, unreported) |
| `transparent` *(feature `window`)* | boolean: see-through where the page is, with `backgroundColor` alpha `0` | `false` |
| `backgroundColor` *(feature `window`)* | `[r, g, b, a]`, 0 to 255: what shows before the page draws | the engine's |
| `parent` *(feature `dock`)* | a view id: the webview is embedded in that view's window at `x`, `y` (default `0`), `width` × `height`, instead of opening one (§5.9). Window options do not apply. `404` if the view is not open, `403` for an extension's, `400` for an embedded one; Windows and macOS, `501` elsewhere | |
| `owner` *(feature `dock`)* | a view id: that view's window owns this one: it stays above it, is minimized with it, has no taskbar entry, and closes (with its `closed`) before it. Windows, `501` elsewhere | |
| `parentWindow` *(feature `dock`)* | integer, the native handle (HWND) of another program's or toolkit's window, a JavaFX stage say: the webview is embedded in it at `x`, `y` (logical pixels of that window's scale), `width` × `height` (§5.9). `400` if it is not a window; Windows, `501` elsewhere | |
| `maxWidth`, `maxHeight`, `minimizable`, `maximizable`, `closable`, `skipTaskbar`, `allWorkspaces`, `contentProtection`, `focusable`, `titleBar`, `trafficLights`, `shadow`, `backdrop` *(not implemented in this port)* | | refused with `400`; several are set after opening with `view.<view>.window` |

`parent`, `owner`, `parentWindow` and `ownerWindow` exclude each other (`400`); so do half pairs
(`x` without `y`).

### 5.2 Views (`app.list`)

`[{"view":"wv-1","title":"…","url":"…","dataDirectory":"…" or null}]`

### 5.3 Cookies (`view.<view>.cookies`)

`[{"name":"…","value":"…","domain":"…","path":"…","httpOnly":true,"secure":true}]`. Values are
credentials: implementations must not log them.

To set or delete one *(feature `cookie-store`)*: `{"name":"…","value":"…","domain":"…","path":"/",
"secure":false,"httpOnly":false,"sameSite":"Strict|Lax|None","maxAge":3600}`. Only `name` is
needed; `domain` defaults to the page's host and `path` to `/`; without `maxAge` it is a session
cookie. A delete finds the cookie by name, domain and path.

### 5.4 Capture switches *(not implemented in this port)*

`{"api":bool,"clicks":bool,"domEvents":bool,"websocket":bool,"console":bool}`. Only `console` is
on unless set.

### 5.5 Page reports *(not implemented in this port)*

As the inspector scripts write them, minus any `viewId` or `sessionKey` the page claims:

- `api-call`: `method`, `url`, `status`, `durationMs`, `requestBody`, `responseBody`,
  `requestHeaders`, `responseHeaders`, `cookies`
- `click`: `selector`, `targetSelector`, `tag`, `text`, `x`, `y`, `button`, and what describes the
  element (`id`, `classes`, `role`, `ariaLabel`, `href`, `title`, `dataAttrs`)
- `dom-event`: `kind` (`click`, `hover`, `input`, `keyDown`, …), `element` (a snapshot), `x`, `y`,
  `button`, `key`

### 5.6 Sounds *(not implemented in this port)*

`app.play` plays the app's own sound once on the default output device, such as the sound that
goes with a notification the app shows. It is decoded before the reply, so bytes that are not a
sound are answered `415`; it then plays on a thread of its own and never holds the loop up.

### 5.7 Dialogs *(feature `dialog`)*

`app.dialog.file`: `{"kind":"open|open-many|save|folder","title":"…","directory":"/abs/dir","fileName":"…",
"filters":[{"name":"Images","extensions":["png","jpg"]}],"view":"wv-1"}`. Only `kind` is required.
With `view`, the dialog is modal to that window (`404` if there is none, `403` for an extension's
window). The reply comes when the user closes the dialog; the loop goes on meanwhile.

`app.dialog.message`: `{"title":"…","text":"…","level":"info|warning|error","buttons":"ok|ok-cancel|yes-no|yes-no-cancel","view":"wv-1"}`.
Only `text` is required. Closing the box without a button answers `cancel` (`no` for `yes-no`).

### 5.8 Geometry (`view.<view>.geometry`) *(feature `window`)*

`{"x":…,"y":…,"width":…,"height":…,"scaleFactor":1.25,"minimized":false,"maximized":false,
"fullscreen":false,"focused":true,"visible":true}`: the outer position and inner size in logical
pixels, and physical pixels per logical one.

### 5.9 Embedded views *(feature `dock`)*

A view embedded in another view's window (`parent`), adopted into one (`adopt`) or embedded in
another program's window (`parentWindow`) has no window of its own:

- It refuses what is about a window (`title`, `size`, `position`, `bounds`, `state`, `min-size`,
  `geometry`, `monitors`, `theme`, `handle`, `window`, `progress`) with `400`. `show`, `hide` and
  `focus` act on it in its window; `place` moves and sizes it there; everything about its page
  (`navigate`, `eval`, cookies…) is as for any view.
- It reports no window events (`resized`, `moved`, `focused`…), and never takes the focus by
  itself: it is made hidden or shown without activating anything, and the webview is not focused
  when it is made. A click into its page focuses it, as in any window.
- It closes, with its `closed`, before the view it is embedded in or owned by.

**In another program's window (`parentWindow`, Windows).** The webview lives in a container
window of the native side's own, a child of that window. The other window belongs to another
thread (JavaFX's FX thread), which may be busy or blocked at any time; nothing the native side does
waits on it:

- The container is made hidden with `WS_EX_NOPARENTNOTIFY`, so making and destroying it sends that
  thread nothing; it is shown with `SW_SHOWNA` and placed with `SWP_NOACTIVATE`. `app.open` answers
  once the webview is made; it is shown then, unless `headless`.
- `place` takes the parent's client area's coordinates: logical pixels of the parent's monitor
  (its DPI), or `"physical": true`, as a toolkit that knows its own pixels gives them.
- When the other window is destroyed, Windows destroys the container with it: the view closes,
  with its `closed`, within one round of the event loop (an `IsWindow` check each round, at least
  every 500 ms, is the backstop).
- The FX thread may wait on Java; Java must not make it wait on something that needs the FX thread
  (no blocking call into the native side from the FX thread while the stage is being destroyed or
  laid out): the native side never waits on the FX thread, so a call from another thread always
  answers.

## 6. The FFM transport

```c
int32_t wv_run(void (*on_message)(const uint8_t *frame, size_t length));
int32_t wv_send(const uint8_t *frame, size_t length);
const char *wv_version(void);
```

- `wv_run` runs the event loop on the calling thread and calls `on_message` with each frame from
  the native side; the buffer is valid only during the call. Returns when the loop ends, with its
  exit code; `-1` if a loop already runs.
- `wv_send` hands one frame to the loop from any thread and returns at once: `0` taken, `1` no loop
  is running, `2` the frame is malformed or over a limit. Everything else, including errors about
  what the frame asks for, comes back as a reply.
- `wv_quit`, `wv_call`, `wv_submit`, `wv_actions` and `wv_free` go away: `app.quit` and replies
  replace them.
- The runtime is an rlib. The generic `swaswa_webview` dynamic library uses
  `swaswa_webview_ffi::export_ffi!` with `NoExtension` and every optional feature.
  Load one library per process.

## 7. Conformance

[`protocol/fixtures`](protocol/fixtures) holds the cases every implementation must pass:

- `frames.json`: frames and what they decode to, or the error they must raise, and frames
  implementations must encode exactly.
- `subjects.json`: valid and invalid subjects.
- `headers.json`: valid and invalid header blocks.
- `payloads.json`: per subject, payloads the native side takes and refuses with `400`, reply
  examples, and every event with examples and the Java record it decodes into. Each case names the
  feature its subject needs.

Error kinds are names, not messages: `bad-line`, `bad-subject`, `bad-header`, `bad-length`,
`truncated`, `too-large`.

## 8. Extension windows

Extensions use `Windows::open(WindowSpec)`. An extension may supply an initialization script.
Extension windows receive no Java bridge, custom protocol, runtime script, page reports or
window controls. The isolation tests in `../webview-dylib/tests/extension_windows.rs` cover
both hidden and visible windows with every feature enabled.
