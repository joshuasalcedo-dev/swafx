package io.joshuasalcedo.swafx.ui.core.webview.internal;

import javafx.stage.Screen;
import javafx.stage.Window;
import org.jspecify.annotations.NullMarked;

/// What the webview pane needs from the windowing system: whether it can place native windows here, a JavaFX
/// window's native handle, and how a monitor maps logical to physical pixels. [#SYSTEM] is the real one
/// ([NativeWindowHandle]); tests give their own.
@NullMarked
public interface WindowSystem {

    /// Windows, through [NativeWindowHandle].
    WindowSystem SYSTEM = new WindowSystem() {
        @Override
        public boolean supported() {
            return NativeWindowHandle.isWindows();
        }

        @Override
        public long handle(Window window) {
            return NativeWindowHandle.of(window);
        }

        @Override
        public ScreenMetrics metrics(Screen screen) {
            return NativeWindowHandle.metrics(screen);
        }
    };

    /// Whether native windows can be placed over JavaFX ones here.
    boolean supported();

    /// The native handle of a showing window; on the JavaFX thread. Throws IllegalStateException, saying why,
    /// when there is none.
    long handle(Window window);

    /// How `screen` maps logical to physical pixels; on the JavaFX thread.
    ScreenMetrics metrics(Screen screen);

    /// Whether swaswa-webview's classes are there (it is an optional dependency); loads none of them.
    static boolean webviewPresent() {
        try {
            Class.forName("io.joshuasalcedo.swafx.webview.client.WebviewClient", false, WindowSystem.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
