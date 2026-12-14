package io.joshuasalcedo.swafx.ui.core.webview;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.awt.image.MultiResolutionImage;
import java.io.File;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Region;
import javafx.stage.Stage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.testfx.util.WaitForAsyncUtils;
import io.joshuasalcedo.swafx.ui.core.webview.internal.NativeWindowHandle;
import io.joshuasalcedo.swafx.ui.core.webview.internal.PhysicalRect;
import io.joshuasalcedo.swafx.webview.client.ViewInfo;
import io.joshuasalcedo.swafx.webview.client.WebviewClient;
import io.joshuasalcedo.swafx.webview.runtime.WebviewRuntime;

/// The real thing: the native library (`-Dswaswa.webview.library.path=...`), real JavaFX windows on the desktop,
/// a WebView2 window over the pane. Checks where Windows itself puts the native window (GetWindowRect), against
/// the stage's client area, as the stage moves, resizes, iconifies and closes. Saves pictures of the stage to
/// target/webview-smoke.
@EnabledIfSystemProperty(named = "swaswa.webview.library.path", matches = ".+")
class WebviewPaneSmokeTest {

    private static final double TOP_BAR = 60;
    private static final String PAGE = """
            <!doctype html><html><body style="margin:0;background:#ff00ff;font:24px system-ui">
            <p style="margin:16px">swaswa-fx overlay smoke</p></body></html>""";

    private static WebviewRuntime runtime;
    private static WebviewClient client;
    private static final Path PICTURES = Path.of("target", "webview-smoke");

    @BeforeAll
    static void start() throws Exception {
        // -Dtest=... also runs it in the default (Monocle) execution: no real window, so no HWND to own the view
        org.junit.jupiter.api.Assumptions.assumeFalse("Monocle".equalsIgnoreCase(System.getProperty("glass.platform")),
                "needs real windows: runs in the webview-smoke execution");
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // fine
        }
        Platform.setImplicitExit(false);
        runtime = WebviewRuntime.forLibrary(null, Path.of(System.getProperty("swaswa.webview.library.path")),
                Duration.ofSeconds(30));
        runtime.start();
        client = new WebviewClient(runtime.channel(), Duration.ofSeconds(10));
        Files.createDirectories(PICTURES);
    }

    @AfterAll
    static void stop() {
        if (runtime != null) {
            runtime.close();
        }
    }

    @Test
    void theOverlayFollowsTheStageThroughMoveResizeIconifyAndClose() throws Exception {
        Stage stage = fx(Stage::new);
        WebviewPaneMfx pane = fx(() -> {
            WebviewPaneMfx p = new WebviewPaneMfx(client);
            p.setHtml(PAGE);
            Region bar = new Region();
            bar.setPrefHeight(TOP_BAR);
            bar.setStyle("-fx-background-color: #2563eb");
            BorderPane root = new BorderPane(p);
            root.setTop(bar);
            stage.setScene(new Scene(root, 900, 600));
            stage.setTitle("swaswa-fx webview smoke");
            stage.setX(140);
            stage.setY(140);
            stage.show();
            return p;
        });
        try {
            await(() -> fx(pane::getState) == WebviewPaneMfx.State.OPEN,
                    () -> "the view opens (state " + fx(pane::getState) + ": " + fx(() -> pane.messageProperty().get()) + ")");
            long overlay = User32.findWindow(pane.nativeTitle());
            assertThat(overlay).as("the native window, by its title").isNotZero();
            await(() -> User32.isWindowVisible(overlay), "shown");

            // load html, eval
            assertThat(fx(() -> pane.eval("1+1")).get(10, TimeUnit.SECONDS).asInt()).isEqualTo(2);
            assertThat(fx(() -> pane.eval("document.body.style.background")).get(10, TimeUnit.SECONDS).asString())
                    .contains("255, 0, 255");

            long owner = fx(() -> NativeWindowHandle.of(stage));
            checkPlacement(stage, pane, overlay, owner);
            picture(stage, "1-open");

            // move
            int before = User32.windowRect(overlay).x();
            fx(() -> {
                stage.setX(stage.getX() + 150);
                return null;
            });
            double scale = fx(stage::getOutputScaleX);
            await(() -> Math.abs(User32.windowRect(overlay).x() - (before + 150 * scale)) <= 1, "moved with the stage");
            checkPlacement(stage, pane, overlay, owner);

            // resize
            int width = User32.windowRect(overlay).width();
            fx(() -> {
                stage.setWidth(stage.getWidth() + 200);
                return null;
            });
            await(() -> Math.abs(User32.windowRect(overlay).width() - (width + 200 * scale)) <= 1, "resized with the stage");
            checkPlacement(stage, pane, overlay, owner);
            picture(stage, "2-moved-resized");

            // iconify, restore
            fx(() -> {
                stage.setIconified(true);
                return null;
            });
            await(() -> !User32.isWindowVisible(overlay), "hidden while iconified");
            fx(() -> {
                stage.setIconified(false);
                return null;
            });
            await(() -> User32.isWindowVisible(overlay), "shown again on restore");
            checkPlacement(stage, pane, overlay, owner);
            picture(stage, "3-restored");

            // close
            String view = fx(() -> pane.viewIdProperty().get());
            fx(() -> {
                stage.close();
                return null;
            });
            await(() -> !User32.isWindow(overlay), "the native window is destroyed");
            await(() -> client.list().stream().map(ViewInfo::view).noneMatch(view::equals), "the view is gone");
            assertThat(fx(pane::getState)).isEqualTo(WebviewPaneMfx.State.WAITING);
        } finally {
            fx(() -> {
                pane.dispose();
                stage.close();
                return null;
            });
        }
    }

    @Test
    void detachingToAnotherStageKeepsTheLivePageWithoutReloading() throws Exception {
        Stage a = fx(Stage::new);
        Stage b = fx(Stage::new);
        WebviewPaneMfx pane = fx(() -> {
            WebviewPaneMfx p = new WebviewPaneMfx(client);
            p.setHtml(PAGE);
            a.setScene(new Scene(new BorderPane(p), 800, 600));
            a.setTitle("swaswa-fx reown A");
            a.setX(120);
            a.setY(120);
            a.show();
            b.setScene(new Scene(new BorderPane(), 800, 600));
            b.setTitle("swaswa-fx reown B");
            b.setX(700);
            b.setY(160);
            return p;
        });
        try {
            await(() -> fx(pane::getState) == WebviewPaneMfx.State.OPEN,
                    () -> "the view opens over A (state " + fx(pane::getState) + ")");
            long overlay = User32.findWindow(pane.nativeTitle());
            assertThat(overlay).as("the native window, by its title").isNotZero();
            await(() -> User32.isWindowVisible(overlay), "shown over A");
            String view = fx(() -> pane.viewIdProperty().get());
            long ownerA = fx(() -> NativeWindowHandle.of(a));
            await(() -> User32.owner(overlay) == ownerA, "owned by stage A");

            // Page state that only survives if the native view is NOT recreated.
            assertThat(fx(() -> pane.eval("window.__keep = 1234; window.__keep")).get(10, TimeUnit.SECONDS).asInt())
                    .isEqualTo(1234);

            // Detach: move the pane's node into stage B, as the MDI desktop reparents a frame's content.
            fx(() -> {
                ((BorderPane) a.getScene().getRoot()).setCenter(null);
                ((BorderPane) b.getScene().getRoot()).setCenter(pane);
                b.show();
                return null;
            });
            long ownerB = fx(() -> NativeWindowHandle.of(b));
            await(() -> User32.owner(overlay) == ownerB && User32.isWindowVisible(overlay), "re-owned to B and shown");

            assertThat(fx(() -> pane.viewIdProperty().get())).as("the same live view: not reopened").isEqualTo(view);
            assertThat(User32.isWindow(overlay)).as("the same native window: not destroyed").isTrue();
            assertThat(fx(() -> pane.eval("window.__keep")).get(10, TimeUnit.SECONDS).asInt())
                    .as("the page kept its JS state across the move (no reload)").isEqualTo(1234);
            assertThat(fx(pane::getState)).isEqualTo(WebviewPaneMfx.State.OPEN);
            picture(b, "4-detached");

            // Reattach to A: re-owned back, still the same live view and page.
            fx(() -> {
                ((BorderPane) b.getScene().getRoot()).setCenter(null);
                ((BorderPane) a.getScene().getRoot()).setCenter(pane);
                return null;
            });
            await(() -> User32.owner(overlay) == ownerA, "re-owned back to A");
            assertThat(fx(() -> pane.viewIdProperty().get())).isEqualTo(view);
            assertThat(fx(() -> pane.eval("window.__keep")).get(10, TimeUnit.SECONDS).asInt()).isEqualTo(1234);
        } finally {
            fx(() -> {
                pane.dispose();
                a.close();
                b.close();
                return null;
            });
        }
    }

    /// Where Windows put the native window: exactly where the pane computed, and, checked independently, inside
    /// the stage's client area at the pane's offset (the top bar), as wide and high as the pane in pixels.
    private static void checkPlacement(Stage stage, WebviewPaneMfx pane, long overlay, long owner) throws Exception {
        await(() -> User32.windowRect(overlay).equals(fx(pane::lastBounds)), "at the pane's computed bounds");
        // JavaFX moves its own native window on the next pulse after setX/setWidth: wait for both to settle
        await(() -> placedOverThePane(stage, pane, overlay, owner), "over the pane in the stage's client area");
        System.out.println("smoke: scale=" + fx(stage::getOutputScaleX) + " client=" + User32.clientRect(owner)
                + " overlay=" + User32.windowRect(overlay));
    }

    private static boolean placedOverThePane(Stage stage, WebviewPaneMfx pane, long overlay, long owner) {
        PhysicalRect actual = User32.windowRect(overlay);
        PhysicalRect client = User32.clientRect(owner);
        double scale = fx(stage::getOutputScaleX);
        double paneWidth = fx(pane::getWidth);
        double paneHeight = fx(pane::getHeight);
        return Math.abs(actual.x() - client.x()) <= 1
                && Math.abs(actual.y() - (client.y() + TOP_BAR * scale)) <= 1
                && Math.abs(actual.width() - paneWidth * scale) <= 1
                && Math.abs(actual.height() - paneHeight * scale) <= 1;
    }

    /// A picture of the stage's area of the screen (the overlay is not in a JavaFX snapshot).
    private static void picture(Stage stage, String name) throws Exception {
        Thread.sleep(400);
        double[] b = fx(() -> new double[] {stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight()});
        Robot robot = new Robot();
        MultiResolutionImage shot = robot.createMultiResolutionScreenCapture(
                new Rectangle((int) b[0], (int) b[1], (int) b[2], (int) b[3]));
        List<java.awt.Image> variants = shot.getResolutionVariants();
        BufferedImage image = (BufferedImage) variants.getLast();
        ImageIO.write(image, "png", new File(PICTURES.toFile(), name + ".png"));
    }

    private static <T> T fx(Callable<T> action) {
        try {
            return WaitForAsyncUtils.asyncFx(action).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static void await(BooleanSupplier condition, String what) {
        await(condition, () -> what);
    }

    private static void await(BooleanSupplier condition, java.util.function.Supplier<String> what) {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < end) {
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
        throw new AssertionError("timed out waiting for: " + what.get());
    }

    /// What the test asks Windows directly.
    static final class User32 {
        private static final Linker LINKER = Linker.nativeLinker();
        private static final SymbolLookup LIB = SymbolLookup.libraryLookup("user32", Arena.global());
        private static final MethodHandle FIND = handle("FindWindowW",
                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        private static final MethodHandle IS_WINDOW = handle("IsWindow",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        private static final MethodHandle IS_VISIBLE = handle("IsWindowVisible",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        private static final MethodHandle WINDOW_RECT = handle("GetWindowRect",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        private static final MethodHandle CLIENT_RECT = handle("GetClientRect",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        private static final MethodHandle CLIENT_TO_SCREEN = handle("ClientToScreen",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        private static final MethodHandle GET_WINDOW = handle("GetWindow",
                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));

        private static MethodHandle handle(String name, FunctionDescriptor d) {
            return LINKER.downcallHandle(LIB.find(name).orElseThrow(), d);
        }

        static long findWindow(String title) {
            try (Arena a = Arena.ofConfined()) {
                return ((MemorySegment) FIND.invokeExact(MemorySegment.NULL,
                        a.allocateFrom(title, StandardCharsets.UTF_16LE))).address();
            } catch (Throwable t) {
                throw new AssertionError(t);
            }
        }

        static boolean isWindow(long hwnd) {
            try {
                return (int) IS_WINDOW.invokeExact(MemorySegment.ofAddress(hwnd)) != 0;
            } catch (Throwable t) {
                throw new AssertionError(t);
            }
        }

        static boolean isWindowVisible(long hwnd) {
            try {
                return (int) IS_VISIBLE.invokeExact(MemorySegment.ofAddress(hwnd)) != 0;
            } catch (Throwable t) {
                throw new AssertionError(t);
            }
        }

        static PhysicalRect windowRect(long hwnd) {
            try (Arena a = Arena.ofConfined()) {
                MemorySegment r = a.allocate(16);
                int ok = (int) WINDOW_RECT.invokeExact(MemorySegment.ofAddress(hwnd), r);
                if (ok == 0) {
                    throw new AssertionError("GetWindowRect failed");
                }
                int l = r.get(ValueLayout.JAVA_INT, 0);
                int t = r.get(ValueLayout.JAVA_INT, 4);
                return new PhysicalRect(l, t, r.get(ValueLayout.JAVA_INT, 8) - l, r.get(ValueLayout.JAVA_INT, 12) - t);
            } catch (Throwable t) {
                throw t instanceof AssertionError e ? e : new AssertionError(t);
            }
        }

        /// The client area in screen pixels.
        static PhysicalRect clientRect(long hwnd) {
            try (Arena a = Arena.ofConfined()) {
                MemorySegment r = a.allocate(16);
                MemorySegment p = a.allocate(8);
                int ok1 = (int) CLIENT_RECT.invokeExact(MemorySegment.ofAddress(hwnd), r);
                int ok2 = (int) CLIENT_TO_SCREEN.invokeExact(MemorySegment.ofAddress(hwnd), p);
                if (ok1 == 0 || ok2 == 0) {
                    throw new AssertionError("GetClientRect/ClientToScreen failed");
                }
                return new PhysicalRect(p.get(ValueLayout.JAVA_INT, 0), p.get(ValueLayout.JAVA_INT, 4),
                        r.get(ValueLayout.JAVA_INT, 8), r.get(ValueLayout.JAVA_INT, 12));
            } catch (Throwable t) {
                throw t instanceof AssertionError e ? e : new AssertionError(t);
            }
        }

        /// The window that owns `hwnd` (GetWindow GW_OWNER), 0 for none.
        static long owner(long hwnd) {
            try {
                return ((MemorySegment) GET_WINDOW.invokeExact(MemorySegment.ofAddress(hwnd), 4)).address(); // GW_OWNER
            } catch (Throwable t) {
                throw new AssertionError(t);
            }
        }
    }
}
