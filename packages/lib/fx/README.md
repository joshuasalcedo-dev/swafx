# swaswa-fx (ModernFX)

ModernFX brings the feel of shadcn/ui to JavaFX: light and dark themes, Tailwind-style classes, reusable
controls, an MDI desktop (windows inside a window), and app state that survives a restart. It builds on JavaFX 27
and AtlantaFX. No Spring.

Java module `io.joshuasalcedo.swafx`; packages under `io.joshuasalcedo.swafx.*`. Classes end in `Mfx` (`ButtonMfx`); component style classes
start with `mfx-`.

## Add it to a module

```xml
<dependency>
    <groupId>io.joshuasalcedo.swafx</groupId>
    <artifactId>swaswa-fx</artifactId>
    <version>${project.version}</version>
</dependency>
```

With a `module-info.java`: `requires io.joshuasalcedo.swafx;` (it requires `javafx.controls`, `javafx.fxml`, AtlantaFX,
ControlsFX, Ikonli and Jackson transitively). `javafx-swing` is optional: an app that wraps Swing components
(`NodeComponent.from(title, jComponent)`) adds it itself.

## The showcase

Install both modules with `mvn install` from the repository root first.

```powershell
mvn -f packages/lib/fx/pom.xml compile exec:java
```

The main class defaults to `io.joshuasalcedo.swafx.ModernFXShowcase` (`-Dexec.mainClass=...` overrides it).

In PowerShell, quote every `-D` argument that has a dot in it (`"-Dexec.mainClass=io.joshuasalcedo.swafx.ModernFXShowcase"`,
`"-Dmodernfx.dev=true"`). Unquoted, PowerShell splits it at the first dot and Maven reports an unknown lifecycle
phase such as `.mainClass=...`.

### Dev mode

Add `-Dmodernfx.dev=true` (or set `MODERNFX_DEV=true`, or pass `--dev`, or `AppConfig.dev(true)`) and the
developer tools open with the app: state, logs, memory, the API index and the icons. F12 toggles them.

```sh
mvn -f packages/lib/fx/pom.xml compile exec:java -Dmodernfx.dev=true
```

## Themes and Tailwind classes

Install the theme on a scene, then switch appearance whenever you need to:

```java
ThemeMfx.install(scene);
ThemeMfx.setMode(scene, ThemeMfx.Mode.DARK);              // LIGHT, DARK or SYSTEM
ThemeMfx.setLookAndFeel(scene, ThemeMfx.LookAndFeel.IOS);
```

Dark mode puts the style class `dark` on the scene's root, as shadcn puts it on `<html>`. The stylesheets live in
`io/joshuasalcedo/swafx/` (`tokens.css`, `shadcn.css`, `components.css`, `tailwind.css`, `ios.css`;
`ThemeMfx.stylesheet(name)` gives their URLs); the Geist fonts in `io/joshuasalcedo/swafx/fonts/`.

Style nodes with utility classes:

```java
Tw.set(card, "p-6 gap-4 bg-card rounded-xl border shadow-sm");
Tw.set(title, "text-lg font-semibold dark:text-zinc-100");
Tw.apply(button, "hover:scale-105 transition duration-200");
```

JavaFX CSS has no escapes in class names, so `hover:bg-red-500` becomes the class `hover_bg-red-500` and `p-0.5`
becomes `p-0_5`; `Tw.apply` does that for you.

### Regenerating the styles and components

`tools/` holds two single-file programs, run from `packages/lib/fx` (not part of the Maven build):

- `java tools/GenerateStyles.java` reads `tools/input/tailwind-theme.css` and `tools/input/shadcn-globals.css`
  and writes `tokens.css`, `tailwind.css`, `TwColor.java` and `Tailwind.java`. To change the look, put another
  shadcn theme's `globals.css` in `tools/input` and run it again.
- `java tools/GenerateComponent.java` scaffolds a `ui.core` component and its block in `components.css`.

## State

`Store` is a Redux-style in-memory store; `PersistentStore` saves its state as JSON with versioned migrations:

```java
try (var store = PersistentStore.builder(Settings.class, Settings.DEFAULTS, Settings::reduce)
        .app("Acme", "notes")
        .open()) { ... }
```

`.app(vendor, app)` keeps `state.json` in `AppDirs.data(vendor, app)`:

| OS | Folder |
|---|---|
| Windows | `%APPDATA%\<vendor>\<app>` |
| macOS | `~/Library/Application Support/<vendor>/<app>` |
| Linux | `$XDG_DATA_HOME/<vendor>/<app>` or `~/.local/share/<vendor>/<app>` (vendor in lower case) |

The folder names come only from the app's `vendor` and `app`, never from the library's package, so state saved
before the move to `io.joshuasalcedo.swafx` still loads.

## Web content: WebviewPaneMfx (Windows)

`io.joshuasalcedo.swafx.ui.core.webview.WebviewPaneMfx` shows a native WebView2 page (swaswa-webview) where a region is. The app
adds swaswa-webview (swaswa-fx has it as an optional dependency) and owns the runtime:

```java
WebviewRuntime runtime = WebviewRuntime.forLibrary(null, Path.of(dll), Duration.ofSeconds(30));
runtime.start();                                     // waits for app.ready: not on the JavaFX thread
WebviewClient client = new WebviewClient(runtime.channel(), Duration.ofSeconds(10));

WebviewPaneMfx web = new WebviewPaneMfx(client);     // on the JavaFX thread
web.setUrl("https://example.com");                   // or setHtml(...); the one set last wins
web.eval("document.title").thenAccept(v -> ...);      // completes on the JavaFX thread
web.setOnClosed(() -> ...);                          // the native side closed it
web.dispose();                                       // done with it: closes the view
```

The runtime needs the native library. `forLibrary(name, path, ...)` takes a file `path` (a fresh `cargo build`,
what the showcase uses), or a library `name` it loads from the class path. When `swaswa-webview` is built after
`cargo build -p swaswa-webview-dylib`, its jar carries the library at `natives/windows-x64/swaswa_webview.dll`, so a
dependent module can load it by name with no Rust toolchain of its own:
`WebviewRuntime.forLibrary("swaswa_webview", null, Duration.ofSeconds(30))`.

**Mode OVERLAY** (the default): the page is an undecorated top-level window owned by the pane's stage, placed over
the part of the pane that shows, in physical pixels (each monitor's origin and scale; mixed DPI and monitors at
negative coordinates included). It follows layout, scrolling, window moves and resizes, render-scale and monitor
changes; requests go out one at a time from a worker thread, latest wins, and the JavaFX thread never waits on the
native side. It hides while the stage is iconified or the pane is invisible, detached, zero-size or scrolled out of
view, and closes on `dispose()` and when the stage closes (it opens again if the stage shows again).

**Across windows**: move the pane to another window — an MDI frame detached into its own stage, and docked back —
and the live view is re-owned to that window, keeping its page: no reload, the DOM and JS live on (the view is
re-owned once the new window is showing, and stays hidden until then).

**Airspace**: the page covers anything JavaFX draws in its rectangle. Popup windows owned by the stage (popovers,
menus, combo lists, tooltips) hide it while they overlap it; pass other windows (a dialog `Stage`) to
`hideWhile(window)`. Content drawn in the scene under the rectangle can't show above it. Clicking the page gives
its window the focus, so the stage loses it meanwhile.

**Without it**: off Windows, without swaswa-webview, without a client (`new WebviewPaneMfx()`), or with no runtime
running, the pane is a placeholder saying why. Without swaswa-webview, create the pane with `new` (reflection over
its constructors, as FXML does, needs the `WebviewClient` class).

### Overlay limits

- **Airspace**: the page is a separate native window, so it covers everything JavaFX draws in its rectangle,
  including in-scene dialogs, toasts and anything else not in its own window. Only popup windows (and windows
  passed to `hideWhile`) are handled, by hiding the page while they overlap it.
- **Activation**: showing the page currently activates its window, so the stage loses focus (its title bar greys
  out) each time the page appears, and while the user clicks in the page. This stays until the native side shows
  owned windows without focus (`with_focused(false)`, in packages/crates/webview).
- **Partly scrolled**: the window covers only the part of the pane that shows, so the page's viewport shrinks and
  the page re-lays out to it rather than being clipped.
- **Clipping**: it isn't a scene node, so JavaFX doesn't clip it. Inside a `ScrollPane` (or any clipped ancestor) it
  tracks the pane's visible rectangle (above), but it won't follow a rounded-corner or arbitrary `setClip(...)`
  shape — it always draws as a plain axis-aligned rectangle.
- **Effects and transforms**: for the same reason, JavaFX effects (drop shadows, blurs), node `opacity`, rotations
  and scales set on the pane or an ancestor don't apply to the page. It always draws unrotated, unscaled and fully
  opaque.
- It trails programmatic moves by about a frame (JavaFX moves its own window on the next pulse) and fast drags
  by a request.

Because each pane is a native window carrying all of the limits above, use one `WebviewPaneMfx` per large area — a
window or a big content region (a chat or message pane) — never one per small component. Many small overlays
multiply the airspace, activation and clipping costs for little gain.

### JVM flags

| | Class path (default; tests, `mvn exec:java`) | Module path |
|---|---|---|
| FFM (window handle, swaswa-webview's binding) | `--enable-native-access=ALL-UNNAMED` | `--enable-native-access=io.joshuasalcedo.swafx,io.joshuasalcedo.swafx.webview` |
| The stage's HWND from JavaFX | nothing | `--add-exports javafx.graphics/com.sun.javafx.stage=io.joshuasalcedo.swafx`<br>`--add-exports javafx.graphics/com.sun.javafx.tk.quantum=io.joshuasalcedo.swafx`<br>`--add-exports javafx.graphics/com.sun.glass.ui=io.joshuasalcedo.swafx` |
| swaswa-webview itself | on the class path | `--add-modules io.joshuasalcedo.swafx.webview` if nothing else requires it (io.joshuasalcedo.swafx's `requires static` doesn't resolve it) |

Without the `--add-exports` the handle comes from `User32.FindWindowW` by a temporary unique stage title (a
`Stage` only); the monitor origins then assume logical × scale, exact for the primary monitor. Without native
access Java 25 warns and still runs.

The showcase's `ui.core.webview` page uses the library at `-Dswaswa.webview.library.path` (`mvn exec:java` sets it
to `rust-target/debug/swaswa_webview.dll`; build it with `cargo build -p swaswa-webview-dylib`).

The real smoke test opens windows on the desktop:

```sh
mvn -pl :swaswa-fx -am test "-Dswaswa.webview.library.path=${PWD}\rust-target\debug\swaswa_webview.dll"
```

## Project layout

| Package | What it contains |
|---|---|
| `io.joshuasalcedo.swafx.utils.theme` | Theme and light/dark appearance, typography |
| `io.joshuasalcedo.swafx.utils.tailwind` | `Tw`, utilities and Tailwind colors |
| `io.joshuasalcedo.swafx.utils.state` | `Store`, `PersistentStore`, `AppDirs` |
| `io.joshuasalcedo.swafx.ui` | `ModernFxApplication`, `AppConfig`, routing, builders |
| `io.joshuasalcedo.swafx.ui.core.*` | Reusable controls, including `ui.core.mdi` (the MDI desktop) |
| `io.joshuasalcedo.swafx.ui.valueobjects.*` | Views for common values: users, links, locale, auth |
| `io.joshuasalcedo.swafx.ui.application.*` | Larger screens: chat, auth, media, contacts, settings |
| `io.joshuasalcedo.swafx.ui.dev` | The developer tools |

The library is still evolving: many generated components are placeholders (their body is a `// TODO`).

## Tests

```sh
mvn -pl :swaswa-fx -am test
```

The TestFX tests run headless on TestFX Monocle (`-Dtestfx.headless=true -Dglass.platform=Monocle
-Dmonocle.platform=Headless -Dprism.order=sw`, a 1920×1200 virtual screen), so no display is needed. To watch them
in real windows, clear the flags: `-Dfx.test.argLine=`. Tests run on the class path, not the module path.

`*SmokeTest` classes run in a second surefire execution (`webview-smoke`) with real windows instead of Monocle, and
each is skipped unless its property is set, so a plain `mvn test` opens no real windows:

| Test | Enable with | What it does |
|---|---|---|
| `NativeWindowHandleSmokeTest` (Windows) | `-Dswaswa.fx.windowTests=true` | opens a few small stages; checks the `FindWindowW` fallback finds the same HWND as JavaFX and restores the title |
| `WebviewPaneSmokeTest` | `-Dswaswa.webview.library.path=...` | a real WebView2 overlay through open, eval, move, resize, iconify/restore and close |

```sh
mvn -pl :swaswa-fx -am test "-Dswaswa.fx.windowTests=true"
```

## Licence

Apache License 2.0 (`LICENSE`). Third-party parts are listed in `NOTICE`: the MDI classes come from DesktopPaneFX
(Apache 2.0), the Geist fonts are under the SIL Open Font License (`io/joshuasalcedo/swafx/fonts/OFL.txt`), and the Tailwind
and shadcn inputs in `tools/input` are MIT.
