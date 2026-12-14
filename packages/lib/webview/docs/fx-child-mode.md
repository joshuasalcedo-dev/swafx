# WebviewPaneMfx CHILD mode: what the webview offers, and an API sketch

For the swaswa-fx agent. This is what `swaswa-webview` (feature `dock` of the native runtime,
`swaswa_webview.dll`) gives a JavaFX pane that embeds a webview *inside* its stage, instead of the
OVERLAY mode's owned window above it. Nothing here changes `packages/lib/fx`; it is the contract
CHILD mode builds on. PROTOCOL.md §5.9 is the native side's statement of it.

## What the native side does

| Need | Call | Notes |
|---|---|---|
| Embed in the stage | `client.open(WindowOptions.url(u).parentWindow(stageHwnd).position(x, y).size(w, h).visible(false))` | `stageHwnd`: the HWND `NativeWindowHandle` already finds. Made hidden in a container window of ours, a child of the stage. Returns once the webview exists (0.3–2.5 s: WebView2's start). |
| Bounds relative to the stage | `client.place(view, x, y, w, h)` | Logical pixels of the stage's monitor (its DPI), from the top left of the stage's **client area** (no title bar, no borders): JavaFX scene coordinates when the scene fills the stage. |
| Physical variant | `client.placePhysical(view, x, y, w, h)` | When the pane has physical pixels already (`Geometry`/`ScreenMetrics`). |
| Show / hide | `client.show(view)` / `client.hide(view)` | `SW_SHOWNA` / `SW_HIDE`: never activates, the stage keeps the focus. |
| Focus the page | `client.focus(view)` | Moves the keyboard into the page (a click does too). |
| Close | `client.close(view)` | `closed` follows. |
| Stage destroyed | nothing to call | Windows destroys our container with the stage: `Closed(view)` arrives within one loop round (≤ 500 ms backstop). A later `close` answers `WebviewNotFoundException`: ignore it. |
| Events | `client.on(view, Closed.class, ...)`, `PageLoad`, `TitleChanged` | An embedded view reports no `Resized`/`Moved`/`Focused`: the pane knows its own bounds. |
| Refused | `geometry`, `size`, `position`, `bounds`, `title`, `state`, `theme`, `handle`, … | `WebviewBadRequestException` (400): an embedded view has no window of its own. |
| Elsewhere | Linux, macOS | `WebviewNotSupportedException` (501): keep OVERLAY mode there. |

## Threads (what the smoke tests prove)

`WebviewNativeSmokeTest.aViewEmbeddedInABusyForeignWindowNeverWaitsForItAndClosesWithIt` blocks the
parent window's thread for 12 s and runs open, place (both units), show, hide, show and eval
meanwhile: each answers in 0–250 ms (open: WebView2's own time), the foreground never moves, and
destroying the parent closes the view. So:

- Calls may be made from any thread; **never from the FX thread** (they block until the reply).
  Keep the pane's worker (`submit(...)`) as OVERLAY mode does.
- The native side never waits on the FX thread. The FX thread may block for any time.
- Do not make the FX thread wait for a webview reply (`Platform.runLater(() -> client.eval(...))`
  or `fx(...)` around a client call): the call would answer, but the FX thread would stall meanwhile.

## Behaviour to design for

- **Z-order.** The webview is a native child window: it paints over every JavaFX node in its
  rectangle. JavaFX popups (`ContextMenu`, `Tooltip`, `ComboBox` lists) are windows of their own and
  do show above it; anything drawn in the scene graph over the pane does not. Hide the view
  (`hide`) or shrink its rectangle while a scene-graph overlay (a dialog layer, a drawer) covers it.
- **Iconify / restore.** The child hides and shows with the stage by itself: no call needed.
- **Move.** Moving the stage moves the child with it: no call needed (OVERLAY mode had to follow).
- **Resize / layout.** Call `place` on every layout change of the pane (bounds in scene).
- **DPI.** Logical `place` uses the parent's current DPI: after the stage moves to a monitor of
  another scale (`Window.renderScaleX` changes), call `place` again; or use `placePhysical` with
  the render scale applied.
- **Focus.** Clicking into the page gives it the keyboard; Tab inside the page stays in the page.
  To give the keyboard back to JavaFX, `stage.requestFocus()` / a node's `requestFocus()`.
- **Closing order.** On `dispose`, `close(view)` before the stage closes; if the stage closes
  first, `Closed` arrives anyway.

## API sketch for the pane

```java
/// Where a pane's webview lives: over the stage (OVERLAY, every platform) or in it (CHILD, Windows).
enum Mode { OVERLAY, CHILD }

/// What ViewHost gains (ClientViewHost implements it on WebviewClient).
interface ViewHost {
    // existing: open(OpenSpec) for OVERLAY (ownerWindow), bounds(view, PhysicalRect), show, hide, close, navigate, ...

    /// CHILD: embedded in `spec.parentWindow()`, hidden, at `spec.bounds()` in the stage's client area.
    String openChild(ChildSpec spec);

    /// CHILD: the view's place in the stage's client area. Logical pixels (scene coordinates).
    void place(String view, LogicalRect inScene);

    /// CHILD: the same in physical pixels, when the pane computed them.
    void placePhysical(String view, PhysicalRect inClient);
}

record ChildSpec(@Nullable String url, @Nullable String html, long parentWindow, LogicalRect bounds) {}
record LogicalRect(double x, double y, double width, double height) {}

/// ClientViewHost, CHILD:
public String openChild(ChildSpec spec) {
    WindowOptions options = WindowOptions.create().parentWindow(spec.parentWindow())
            .position(spec.bounds().x(), spec.bounds().y()).size(spec.bounds().width(), spec.bounds().height())
            .visible(false);
    if (spec.url() != null) options.withUrl(spec.url()); else if (spec.html() != null) options.withHtml(spec.html());
    return client.open(options);
}
public void place(String view, LogicalRect r) { client.place(view, r.x(), r.y(), r.width(), r.height()); }
public void placePhysical(String view, PhysicalRect r) { client.placePhysical(view, r.x(), r.y(), r.width(), r.height()); }
```

`WebviewPaneMfx` in CHILD mode: compute the pane's bounds in scene (`localToScene(getLayoutBounds())`)
on layout, `place` them from the worker, `show` once placed and visible, `hide` when the pane is not
visible or covered, and treat `Closed` for its view as the stage having gone (state `CLOSED`, no
`close` call). `ClientViewHost.classify` maps `WebviewNotSupportedException` to "use OVERLAY".
