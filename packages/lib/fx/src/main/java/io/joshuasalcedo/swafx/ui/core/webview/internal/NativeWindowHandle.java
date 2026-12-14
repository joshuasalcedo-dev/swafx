package io.joshuasalcedo.swafx.ui.core.webview.internal;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// The native window handle (HWND) of a JavaFX window, on Windows, and the physical origin of a monitor. Every
/// reach into JavaFX's internals lives here.
///
/// **The handle.** First JavaFX's own: `WindowHelper.getPeer(stage)` (a `WindowStage`) →
/// `getPlatformWindow()` (a glass `Window`) → `getNativeWindow()`, the HWND. These are public members of packages
/// javafx.graphics does not export. On the class path (the default for apps and tests) that needs no flags. With
/// io.joshuasalcedo.swafx on the module path, add:
///
/// ```
/// --add-exports javafx.graphics/com.sun.javafx.stage=io.joshuasalcedo.swafx
/// --add-exports javafx.graphics/com.sun.javafx.tk.quantum=io.joshuasalcedo.swafx
/// --add-exports javafx.graphics/com.sun.glass.ui=io.joshuasalcedo.swafx
/// ```
///
/// If that fails (the flags are missing, or a JavaFX release moved things), the fallback asks Windows:
/// `User32.FindWindowW` for a title made unique for the moment (`swaswa-fx-<uuid>`), then the stage gets its own
/// title back. Only a [Stage] has a title to use. Both steps run on the JavaFX thread and neither waits on another
/// thread. FFM needs native access: `--enable-native-access=ALL-UNNAMED` on the class path, `=io.joshuasalcedo.swafx` on the
/// module path (without it Java 25 only warns).
///
/// **The monitor's origin.** JavaFX's public `Screen` gives a monitor's logical bounds and scale but not where it
/// starts in physical pixels; the glass `Screen` with the same logical bounds does (`getPlatformX/Y`). Without it
/// (same flags), [ScreenMetrics#uniform] assumes origin × scale, which is exact for the primary monitor and for
/// setups where every monitor has the same scale.
@NullMarked
public final class NativeWindowHandle {

    private static final System.Logger LOG = System.getLogger(NativeWindowHandle.class.getName());

    private NativeWindowHandle() {
    }

    /// Whether this is Windows, the only system the webview pane places native windows on.
    public static boolean isWindows() {
        return System.getProperty("os.name", "").startsWith("Windows");
    }

    /// The HWND of `window`, which must be showing; on the JavaFX thread.
    ///
    /// @throws IllegalStateException when neither JavaFX's handle nor the title lookup gives one, saying why
    public static long of(Window window) {
        return of(window, true);
    }

    /// [#of(Window)], optionally without JavaFX's own handle: tests force the title lookup this way.
    static long of(Window window, boolean javaFxHandle) {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("a window's native handle is read on the JavaFX application thread");
        }
        if (!isWindows()) {
            throw new IllegalStateException("native window handles are read on Windows only");
        }
        if (!window.isShowing()) {
            throw new IllegalStateException("the window is not showing, so it has no native window yet");
        }
        String glassFailure;
        try {
            if (!javaFxHandle) {
                throw new IllegalStateException("JavaFX's handle not asked for");
            }
            long handle = viaGlass(window);
            if (handle != 0 && User32.isWindow(handle)) {
                return handle;
            }
            glassFailure = "JavaFX gave no usable handle (" + handle + ")";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            glassFailure = "JavaFX's internal window handle is not reachable (" + e.getClass().getSimpleName()
                    + "; on the module path add --add-exports javafx.graphics/com.sun.javafx.stage,"
                    + "com.sun.javafx.tk.quantum,com.sun.glass.ui=io.joshuasalcedo.swafx)";
        }
        if (!(window instanceof Stage stage)) {
            throw new IllegalStateException(glassFailure + ", and the title lookup needs a Stage");
        }
        OptionalLong found;
        try {
            found = viaTitle(stage);
        } catch (RuntimeException | LinkageError e) {
            throw new IllegalStateException(glassFailure + ", and User32.FindWindowW failed ("
                    + e.getClass().getSimpleName() + ")", e);
        }
        if (found.isEmpty()) {
            throw new IllegalStateException(glassFailure + ", and User32.FindWindowW found no window by its title");
        }
        LOG.log(System.Logger.Level.DEBUG, "operation=fx.webview.handle source=title reason=glass-unavailable");
        return found.getAsLong();
    }

    /// The monitor's logical origin, physical origin and scale; on the JavaFX thread.
    public static ScreenMetrics metrics(Screen screen) {
        Rectangle2D b = screen.getBounds();
        double sx = screen.getOutputScaleX();
        double sy = screen.getOutputScaleY();
        return platformOrigin(b).map(o -> new ScreenMetrics(b.getMinX(), b.getMinY(), o[0], o[1], sx, sy))
                .orElseGet(() -> ScreenMetrics.uniform(b.getMinX(), b.getMinY(), sx, sy));
    }

    // ------------------------------------------------------------------ JavaFX internals

    private static long viaGlass(Window window) throws ReflectiveOperationException {
        Class<?> helper = Class.forName("com.sun.javafx.stage.WindowHelper");
        Object peer = helper.getMethod("getPeer", Window.class).invoke(null, window);
        if (peer == null) {
            return 0;
        }
        Method platformWindow = findPublic(peer.getClass(), "getPlatformWindow");
        Object glass = platformWindow.invoke(peer);
        if (glass == null) {
            return 0;
        }
        return (long) findPublic(glass.getClass(), "getNativeWindow").invoke(glass);
    }

    /// The physical origin of the glass screen with these logical bounds.
    private static Optional<int[]> platformOrigin(Rectangle2D logical) {
        try {
            Class<?> glassScreen = Class.forName("com.sun.glass.ui.Screen");
            List<?> screens = (List<?>) glassScreen.getMethod("getScreens").invoke(null);
            Method x = glassScreen.getMethod("getX");
            Method y = glassScreen.getMethod("getY");
            Method w = glassScreen.getMethod("getWidth");
            Method h = glassScreen.getMethod("getHeight");
            Method px = glassScreen.getMethod("getPlatformX");
            Method py = glassScreen.getMethod("getPlatformY");
            for (Object s : screens) {
                if ((int) x.invoke(s) == (int) Math.round(logical.getMinX())
                        && (int) y.invoke(s) == (int) Math.round(logical.getMinY())
                        && (int) w.invoke(s) == (int) Math.round(logical.getWidth())
                        && (int) h.invoke(s) == (int) Math.round(logical.getHeight())) {
                    return Optional.of(new int[] {(int) px.invoke(s), (int) py.invoke(s)});
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOG.log(System.Logger.Level.DEBUG, "operation=fx.webview.screen-origin outcome=unavailable error={0}",
                    e.getClass().getSimpleName());
        }
        return Optional.empty();
    }

    /// A public method of `type` (declared by it or a public supertype). Made accessible when the module system
    /// allows (the class path); otherwise its declaring class must be public and its package exported.
    private static Method findPublic(Class<?> type, String name) throws NoSuchMethodException {
        Method m = type.getMethod(name);
        m.trySetAccessible();
        return m;
    }

    // ------------------------------------------------------------------ Windows

    private static OptionalLong viaTitle(Stage stage) {
        String old = stage.getTitle();
        String unique = "swaswa-fx-" + UUID.randomUUID();
        stage.setTitle(unique);
        try {
            long handle = User32.findWindow(unique);
            return handle == 0 ? OptionalLong.empty() : OptionalLong.of(handle);
        } finally {
            stage.setTitle(old);
        }
    }

    /// The few User32 functions this needs, through FFM; loaded on first use.
    static final class User32 {
        private static final Linker LINKER = Linker.nativeLinker();
        private static @Nullable MethodHandle findWindowW;
        private static @Nullable MethodHandle isWindow;

        private User32() {
        }

        private static synchronized void load() {
            if (findWindowW != null) {
                return;
            }
            SymbolLookup user32 = SymbolLookup.libraryLookup("user32", Arena.global());
            findWindowW = LINKER.downcallHandle(user32.find("FindWindowW").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            isWindow = LINKER.downcallHandle(user32.find("IsWindow").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        }

        static long findWindow(String title) {
            load();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment name = arena.allocateFrom(title, StandardCharsets.UTF_16LE);
                MemorySegment hwnd = (MemorySegment) findWindowW.invokeExact(MemorySegment.NULL, name);
                return hwnd.address();
            } catch (Throwable t) {
                throw t instanceof RuntimeException r ? r : new IllegalStateException("FindWindowW failed", t);
            }
        }

        static boolean isWindow(long hwnd) {
            load();
            try {
                return (int) isWindow.invokeExact(MemorySegment.ofAddress(hwnd)) != 0;
            } catch (Throwable t) {
                throw t instanceof RuntimeException r ? r : new IllegalStateException("IsWindow failed", t);
            }
        }
    }
}
