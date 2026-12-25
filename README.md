# SwaFX

SwaFX is a JavaFX component library with an optional native WebView. Build a form in FXML, style it with the included themes, and add a browser when your application needs one.

## Showcase

![SwaFX Studio Walkthrough](image/showcase/swafx-showcase.gif)

| MDI Desktop | Detachable Node Panels |
| --- | --- |
| ![MDI Desktop](image/showcase/01-mdi-desktop.png) | ![Detachable Node Panels](image/showcase/02-detachable-nodes.png) |

### Four appearances, light and dark

![SwaFX Appearances Grid](image/showcase/themes-grid.png)

## Run SwaFX Studio

With JDK 25 and Maven 3.9, run the [FXML showcase](samples/showcase/README.md) from the repository root.

```powershell
mvn -Pshowcase -pl samples/showcase -am process-classes
```

Explore the MDI desktop, detachable Node panels and live controls in light or dark mode. This sample runs without native WebView binaries.

## Choose an appearance

Studio's **Appearance** picker switches between ModernFX, Windows 11, macOS and iOS. Each supports light, dark and system mode. In a JavaFX app, set the look on the scene independently of the color mode.

```java
ThemeMfx.install(scene, ThemeMfx.Mode.SYSTEM);
ThemeMfx.setLookAndFeel(scene, ThemeMfx.LookAndFeel.WINDOWS);
```

Use `MACOS`, `IOS` or `MODERNFX` to switch styles. The application builder exposes `windows()`, `macOS()`, `ios()` and `modernFx()`. These are JavaFX styles that work across desktop platforms. Windows and macOS reuse the color palettes and control metrics from `@swaswa/ui-native`. The iOS appearance has a separate stylesheet. No browser runtime is required.

## Try the FXML example

Use JDK 25 and Maven 3.9. From the repository root, run the following commands in PowerShell. The first command installs the snapshot modules in your local Maven repository.

```powershell
mvn install
mvn -f packages/lib/fx/pom.xml compile exec:java "-Dexec.mainClass=io.joshuasalcedo.swafx.FxmlDemo"
```

Type a name and press Enter or click **Say hello**. The form runs without Rust or a native browser. Start with [greeting.fxml](packages/lib/fx/src/main/resources/io/joshuasalcedo/swafx/greeting.fxml), its [controller](packages/lib/fx/src/main/java/io/joshuasalcedo/swafx/GreetingController.java) and the [application](packages/lib/fx/src/main/java/io/joshuasalcedo/swafx/FxmlDemo.java).

```xml
<?import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx?>
<ButtonMfx xmlns:fx="http://javafx.com/fxml/1" text="Save" variant="OUTLINE" size="SM"/>
```

Use the enum names shown in the Java API for style attributes. In a named application module, add `requires io.joshuasalcedo.swafx;` and open your controller package with `opens com.example.ui to javafx.fxml;`. Apply `ThemeMfx.install(scene)` after loading the layout. The [FX guide](packages/lib/fx/README.md) covers the showcase, layout and themes.

## Use the library

After local installation, add the FX dependency to your Maven application.

```xml
<dependency>
    <groupId>io.joshuasalcedo.swafx</groupId>
    <artifactId>swaswa-fx</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

For a live browser, also add `swaswa:swaswa-webview:0.1.0-SNAPSHOT`. On Windows, install stable Rust with the MSVC toolchain, Visual Studio C++ build tools and the WebView2 Runtime. Build the native library from this repository.

```powershell
cargo build --locked -p swaswa-webview-dylib
```

Pass the absolute path of `rust-target/debug/swaswa_webview.dll` to the JVM using `-Dswaswa.webview.library.path=...`. See the [native protocol](packages/crates/webview/PROTOCOL.md) for messages and events.

### Put a live WebView in FXML

The no-argument `WebviewPaneMfx` is a placeholder. Start the runtime off the JavaFX thread. With a running `WebviewClient client`, create the pane on the JavaFX thread and register it before loading the layout.

```java
var browser = new WebviewPaneMfx(client);
var loader = new FXMLLoader(getClass().getResource("browser.fxml"));
loader.getNamespace().put("browser", browser);
Parent root = loader.load();
```

In `browser.fxml`, reference the same instance.

```xml
<?import javafx.scene.layout.StackPane?>
<StackPane xmlns:fx="http://javafx.com/fxml/1">
    <fx:reference source="browser"/>
</StackPane>
```

Call `browser.dispose()` when closing the view. See the [FX guide](packages/lib/fx/README.md) for runtime ownership and overlay behavior.

## Development and license

See [Contributing](CONTRIBUTING.md) for verification commands. SwaFX uses the [Apache License 2.0](LICENSE). The [notices](NOTICE) describe bundled third-party material.
