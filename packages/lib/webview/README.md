# swaswa-webview

A generic Java binding and Spring Boot starter for the native webview runtime in
[`packages/crates/webview`](../../crates/webview). It speaks that runtime's frames
([PROTOCOL.md](../../crates/webview/PROTOCOL.md)) over FFM. It knows nothing about any product:
a product library (a cdylib that calls `export_ffi!`) adds its own subjects, which go through
`WebviewChannel` unchanged and get typed clients in that product's module.

## Using it

```yaml
swaswa:
  webview:
    enabled: true                 # default false: no beans, nothing loaded
    library:
      name: swaswa_webview          # a jar carries natives/<os>-<arch>/<System.mapLibraryName(name)>
      # path: /path/to/libswaswa_webview.so   # or the file itself; wins over name
    request-timeout: 30s          # the typed client's wait for each reply
    start-timeout: 30s            # waiting for app.ready, and for the loop to stop
```

Use `swaswa_webview` for the generic runtime with all features. A process can load one native WebView library because it owns the event loop.

There is no other default. When enabled, the starter registers `WebviewNative` (the library,
loaded only when the runtime starts), `WebviewRuntime`, `WebviewChannel`, `WebviewClient` and
`WebviewLifecycle`. Any of them is replaced by an application bean of its type. The lifecycle starts
the loop with the context (returning once `app.ready` says `Protocol: 1`), and `app.quit`s it on
shutdown.

```java
String view = client.open(WindowOptions.html("<p>hi</p>").title("Hello").visible(false));
JsonNode two = client.eval(view, "1+1");
client.close(view);                                     // view.<view>.closed follows
Reply reply = channel.request("acme.thing", json, timeout).get().orThrow("acme.thing");
```

Error replies (PROTOCOL.md §4) become typed exceptions with the status and the native side's text:
`WebviewBadRequestException` (400), `WebviewForbiddenException` (403: an extension's window),
`WebviewNotFoundException` (404), `WebviewConflictException` (409), `WebviewNotSupportedException`
(501: not on this system),
`WebviewNotImplementedException` (404 "'…' is not implemented in this port"),
`WebviewPayloadTooLargeException` (413), `WebviewNativeFailureException` (500),
`WebviewStoppingException` (503). No reply in time is a `WebviewTimeoutException`, and no running
loop is a `WebviewUnavailableException`.

### Features

The native runtime's Cargo features add subjects; `WebviewClient` has a method for each, and
`client.view(id)` gives a stateless `View` with the same calls for one view. Events arrive as records
of `io.joshuasalcedo.swafx.webview.event` (`client.on(Resized.class, ...)`, `view.onResized(...)`).

| Feature | Java |
|---|---|
| `window` | `state`, `minSize`, `geometry`, `monitors`, `theme`, `handle`, `warm`; options `minSize`, `maximized`, `fullscreen`, `alwaysOnTop`, `confirmClose`, `theme`, `fileDrop`, `position`, `transparent`, `backgroundColor`; events `CloseRequested`, `Resized`, `Moved`, `Focused`, `ScaleChanged`, `SystemThemeChanged`, `WindowState`, `FileDrop` |
| `devtools` | `devtools(view, open)` |
| `cookie-store` | `allCookies`, `setCookie`, `deleteCookie` (`CookieSpec`) |
| `dialog` | `openFile`, `openFiles`, `saveFile`, `pickFolder` (`FileDialog`), `message` (`MessageDialog`) |
| `navigation` | `reload`, `back`, `forward`, `print`, `clearBrowsingData`, `zoom`, `window` (`WindowChange`), `progress`; options `userAgent`, `newWindows`, `downloads`; events `PageLoad`, `TitleChanged`, `NewWindowRequested`, `Download` |
| `dock` | `place`, `placePhysical`, `front`, `floating`, `adopt`, `detach`, `detachFollowingCursor`, `clientArea`, `cursor`, `windowAt`; options `parent`, `owner`, `parentWindow`; events `ViewReparented`, `WindowMove`; package `io.joshuasalcedo.swafx.webview.dock`: `MdiLayout`, `Docking`, `WindowPlaces`. Embedding in a JavaFX stage by its HWND: [docs/fx-child-mode.md](docs/fx-child-mode.md) |
| `bridge` | `PageBridge`, custom protocols, `emit`, `shortcuts`, `drawFrame` and page commands |

A library built without a feature answers its methods with `WebviewNotImplementedException`. Windows an extension opens answer them with
`WebviewForbiddenException` and report nothing but `Closed`, whatever the build.

### The JVM flag

FFM needs native access: run the application with `--enable-native-access=ALL-UNNAMED`. For
`java -jar` of this jar itself, the manifest carries `Enable-Native-Access: ALL-UNNAMED`. That entry
counts only in the main jar's manifest, so an application jar needs its own entry or the flag.

### On the module path

The jar is the module `io.joshuasalcedo.swafx.webview` (`module-info.java`). It needs Jackson and slf4j; Spring Boot
is optional (`requires static`), so the binding, client and runtime work without it. A module-path
application passes `--enable-native-access=io.joshuasalcedo.swafx.webview` instead of `ALL-UNNAMED`. The tests run
on the class path, as before.

### Platforms

One loop per process, on a platform thread of its own. Windows and Linux are supported. macOS is
not: there the loop must run on the process's main thread. The starter configures nothing on
macOS, and `WebviewRuntime.start()` fails at once with a message that says so.

## Bundling a native library

The default build never runs cargo. The `bundle-native` profile copies a library cargo has already
built into the jar at `natives/<platform>/`:

```
cargo build -p swaswa-webview-dylib
mvn -pl :swaswa-webview package -Dwebview.native.dir="$PWD/rust-target/debug" \
    -Dwebview.native.file=swaswa_webview.dll -Dwebview.native.platform=windows-x64
```

At run time the jar's copy is written once to `<tmp>/swaswa-webview/<content hash>/` and reused.

## Tests

```
mvn -pl :swaswa-webview -am test                       # offline: fixtures, fake native, Spring
cargo build -p swaswa-webview-dylib
mvn -pl :swaswa-webview -am test "-Dswaswa.webview.library.path=$PWD\rust-target\debug\swaswa_webview.dll"
```

The second command also runs `WebviewNativeSmokeTest`, which opens real windows and needs a desktop
session: a hidden one, one that goes through every feature (generic runtime), and a plain visible one. The frame codec runs the shared conformance fixtures from
`packages/crates/webview/protocol/fixtures` directly.
