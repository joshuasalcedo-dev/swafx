package io.joshuasalcedo.swafx.ui.core.webview;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.api.FxToolkit;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;
import io.joshuasalcedo.swafx.ui.core.webview.internal.Geometry;
import io.joshuasalcedo.swafx.ui.core.webview.internal.PhysicalRect;
import io.joshuasalcedo.swafx.ui.core.webview.internal.ScreenMetrics;
import io.joshuasalcedo.swafx.ui.core.webview.internal.WindowSystem;
import io.joshuasalcedo.swafx.webview.client.WebviewClient;
import tools.jackson.databind.JsonNode;

/// WebviewPaneMfx in mode OVERLAY, against a fake native side (the real WebviewClient over [FakeChannel]) and a
/// fake window system (a made-up HWND; logical = physical × the screen's scale).
@ExtendWith(ApplicationExtension.class)
class WebviewPaneMfxTest {

    private static final long HWND = 0xABCDL;

    /// The window system tests use: supported (or not), a fixed handle.
    record FakeWindows(boolean supported) implements WindowSystem {
        @Override
        public long handle(Window window) {
            return HWND;
        }

        @Override
        public ScreenMetrics metrics(Screen screen) {
            Rectangle2D b = screen.getBounds();
            return ScreenMetrics.uniform(b.getMinX(), b.getMinY(), screen.getOutputScaleX(), screen.getOutputScaleY());
        }
    }

    private FakeChannel channel;
    private Stage stage;
    private WebviewPaneMfx pane;
    private ScrollPane scroll;
    private VBox scrolled;
    private final AtomicInteger closedCalls = new AtomicInteger();

    @Start
    void start(Stage stage) {
        this.stage = stage;
        channel = new FakeChannel();
        pane = new WebviewPaneMfx(new WebviewClient(channel, Duration.ofSeconds(5)), new FakeWindows(true));
        pane.setPrefSize(400, 300);
        pane.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        pane.setHtml("<p>hello</p>");
        pane.setOnClosed(closedCalls::incrementAndGet);
        Region below = new Region();
        below.setMinHeight(2000);
        scrolled = new VBox(pane, below);
        scroll = new ScrollPane(scrolled);
        StackPane root = new StackPane(scroll);
        stage.setScene(new Scene(root, 800, 600));
        stage.setX(100);
        stage.setY(80);
        stage.show();
    }

    @AfterEach
    void tearDown() throws TimeoutException {
        WaitForAsyncUtils.asyncFx(() -> pane.dispose());
        WaitForAsyncUtils.waitForFxEvents();
        FxToolkit.cleanupStages();
    }

    // ------------------------------------------------------------------ opening

    @Test
    void opensOwnedUndecoratedFixedAndHiddenThenPlacesAndShowsIt(FxRobot robot) {
        awaitShown();
        List<FakeChannel.Request> all = channel.requests();
        assertThat(all).extracting(FakeChannel.Request::action).startsWith("open", "bounds", "show");

        JsonNode open = all.getFirst().json();
        assertThat(open.path("ownerWindow").asLong()).isEqualTo(HWND);
        assertThat(open.path("decorations").asBoolean(true)).isFalse();
        assertThat(open.path("resizable").asBoolean(true)).isFalse();
        assertThat(open.path("headless").asBoolean(false)).as("opens hidden, shown once placed").isTrue();
        assertThat(open.path("width").asDouble()).isEqualTo(400);
        assertThat(open.path("height").asDouble()).isEqualTo(300);
        assertThat(open.path("html").asString()).isEqualTo("<p>hello</p>");
        assertThat(open.path("title").asString()).startsWith("swaswa-fx webview");

        assertThat(bounds(channel.requests("bounds").getFirst())).isEqualTo(expected());
        assertThat(pane.getState()).isEqualTo(WebviewPaneMfx.State.OPEN);
        assertThat(pane.viewIdProperty().get()).isEqualTo("wv-1");
    }

    @Test
    void followsTheWindowAndThePane(FxRobot robot) {
        awaitShown();
        robot.interact(() -> stage.setX(260));
        awaitBounds(expected());
        robot.interact(() -> pane.setPrefSize(500, 250));
        awaitBounds(expected());
        assertThat(expected().width()).isEqualTo(500);
    }

    @Test
    void coalescesBoundsWhileOneIsInFlight(FxRobot robot) {
        awaitShown();
        int before = channel.requests("bounds").size();
        channel.hold("bounds");
        robot.interact(() -> stage.setX(stage.getX() + 1));
        await(() -> channel.waiting() == 1, "the first move's bounds in flight");
        for (int i = 0; i < 30; i++) {
            robot.interact(() -> stage.setX(stage.getX() + 3));
            robot.interact(() -> stage.setWidth(stage.getWidth() + 1));
        }
        assertThat(channel.requests("bounds")).as("nothing more sent while one is in flight").hasSize(before + 1);
        PhysicalRect last = expected();
        channel.release("bounds");
        awaitBounds(last);
        List<FakeChannel.Request> sent = channel.requests("bounds");
        assertThat(sent.size() - before).as("the one in flight, then only the latest").isEqualTo(2);
        assertThat(bounds(sent.getLast())).isEqualTo(last);
    }

    // ------------------------------------------------------------------ reparenting (MDI detach)

    @Test
    void movingToAnotherStageReownsTheLiveViewWithoutReloading(FxRobot robot) {
        // A window system that gives each stage its own handle, so moving the pane changes the owner.
        var handles = new java.util.IdentityHashMap<Window, Long>();
        AtomicInteger next = new AtomicInteger(0xB000);
        WindowSystem perWindow = new WindowSystem() {
            @Override
            public boolean supported() {
                return true;
            }

            @Override
            public long handle(Window window) {
                return handles.computeIfAbsent(window, w -> (long) next.incrementAndGet());
            }

            @Override
            public ScreenMetrics metrics(Screen screen) {
                Rectangle2D b = screen.getBounds();
                return ScreenMetrics.uniform(b.getMinX(), b.getMinY(), screen.getOutputScaleX(), screen.getOutputScaleY());
            }
        };
        FakeChannel ch = new FakeChannel();
        WebviewPaneMfx p = fx(() -> {
            WebviewPaneMfx x = new WebviewPaneMfx(new WebviewClient(ch, Duration.ofSeconds(5)), perWindow);
            x.setPrefSize(300, 200);
            x.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
            x.setHtml("<p>keep me</p>");
            scrolled.getChildren().addFirst(x);
            return x;
        });
        await(() -> "show".equals(ch.lastVisibility()) && p.getState() == WebviewPaneMfx.State.OPEN, "shown over stage A");
        String view = p.viewIdProperty().get();
        long ownerA = ch.requests("open").getFirst().json().path("ownerWindow").asLong();

        // Detach into a second stage, as the MDI desktop reparents a frame's content into a new Stage.
        Stage b = fx(() -> {
            Stage s = new Stage();
            s.setScene(new Scene(new StackPane(), 600, 400));
            s.setX(360);
            s.setY(240);
            return s;
        });
        robot.interact(() -> {
            scrolled.getChildren().remove(p);
            ((StackPane) b.getScene().getRoot()).getChildren().add(p);
            b.show();
        });
        await(() -> !ch.requests("set-owner").isEmpty(), "re-owned to stage B");

        assertThat(p.viewIdProperty().get()).as("the same live view: no reload").isEqualTo(view);
        assertThat(ch.requests("open")).as("no second view opened").hasSize(1);
        assertThat(ch.requests("close")).as("the view is not closed on the move").isEmpty();
        long ownerB = ch.requests("set-owner").getLast().json().path("ownerWindow").asLong();
        assertThat(ownerB).as("re-owned to B's handle").isNotEqualTo(ownerA);

        // Reattach: re-owned back to stage A, still the same view.
        robot.interact(() -> {
            ((StackPane) b.getScene().getRoot()).getChildren().remove(p);
            scrolled.getChildren().addFirst(p);
        });
        await(() -> ch.requests("set-owner").size() >= 2, "re-owned back to stage A");
        assertThat(ch.requests("set-owner").getLast().json().path("ownerWindow").asLong()).isEqualTo(ownerA);
        assertThat(p.viewIdProperty().get()).isEqualTo(view);
        assertThat(ch.requests("open")).hasSize(1);

        robot.interact(() -> {
            p.dispose();
            b.close();
        });
    }

    // ------------------------------------------------------------------ hiding and showing

    @Test
    void hidesWhenInvisibleAndShowsAgain(FxRobot robot) {
        awaitShown();
        robot.interact(() -> pane.setVisible(false));
        awaitVisibility("hide");
        robot.interact(() -> scrolled.setVisible(false));
        robot.interact(() -> pane.setVisible(true));
        assertThat(channel.lastVisibility()).as("an invisible ancestor hides it too").isEqualTo("hide");
        robot.interact(() -> scrolled.setVisible(true));
        awaitVisibility("show");
    }

    @Test
    void hidesWhenDetachedOrZeroSizeAndShowsAgain(FxRobot robot) {
        awaitShown();
        robot.interact(() -> scrolled.getChildren().remove(pane));
        awaitVisibility("hide");
        assertThat(channel.requests("close")).as("detached only hides").isEmpty();
        robot.interact(() -> scrolled.getChildren().addFirst(pane));
        awaitVisibility("show");

        robot.interact(() -> {
            pane.setMinSize(0, 0);
            pane.setPrefSize(0, 0);
        });
        awaitVisibility("hide");
        robot.interact(() -> pane.setPrefSize(300, 200));
        awaitVisibility("show");
        awaitBounds(expected());
    }

    @Test
    void hidesWhenScrolledOutOfViewAndFollowsTheVisiblePart(FxRobot robot) {
        awaitShown();
        robot.interact(() -> scroll.setVvalue(1));
        awaitVisibility("hide");
        robot.interact(() -> scroll.setVvalue(0));
        awaitVisibility("show");
        // partly scrolled: the window covers the part in the viewport only
        robot.interact(() -> scroll.setVvalue(100.0 / (scrolled.getHeight() - scroll.getViewportBounds().getHeight())));
        PhysicalRect part = expected();
        assertThat(part.height()).isEqualTo(200);
        awaitBounds(part);
    }

    @Test
    void hidesWhileTheStageIsIconified(FxRobot robot) {
        awaitShown();
        robot.interact(() -> stage.setIconified(true));
        if (!stage.isIconified()) {
            return; // the headless platform may refuse to iconify; the real smoke test covers it
        }
        awaitVisibility("hide");
        robot.interact(() -> stage.setIconified(false));
        awaitVisibility("show");
    }

    @Test
    void hidesWhileAnOwnedPopupOverlapsIt(FxRobot robot) {
        awaitShown();
        Popup popup = new Popup();
        Region box = new Region();
        box.setPrefSize(120, 80);
        popup.getContent().add(box);
        robot.interact(() -> {
            Bounds on = pane.localToScreen(pane.getLayoutBounds());
            popup.show(stage, on.getMinX() + 20, on.getMinY() + 20);
        });
        awaitVisibility("hide");
        robot.interact(popup::hide);
        awaitVisibility("show");
        // away from the pane it changes nothing
        robot.interact(() -> {
            Bounds on = pane.localToScreen(pane.getLayoutBounds());
            popup.show(stage, on.getMaxX() + 50, on.getMaxY() + 50);
        });
        WaitForAsyncUtils.sleep(200, TimeUnit.MILLISECONDS);
        assertThat(channel.lastVisibility()).isEqualTo("show");
        robot.interact(popup::hide);
    }

    @Test
    void hideWhileWorksForAnyWindowUntilClosed(FxRobot robot) {
        awaitShown();
        Stage dialog = fx(() -> {
            Stage d = new Stage();
            d.setScene(new Scene(new Region(), 200, 150));
            Bounds on = pane.localToScreen(pane.getLayoutBounds());
            d.setX(on.getMinX());
            d.setY(on.getMinY());
            return d;
        });
        WebviewPaneMfx.Registration r = fx(() -> pane.hideWhile(dialog));
        robot.interact(dialog::show);
        awaitVisibility("hide");
        robot.interact(r::close);
        awaitVisibility("show");
        robot.interact(dialog::close);
    }

    // ------------------------------------------------------------------ content

    @Test
    void urlHtmlEvalAndReload(FxRobot robot) throws Exception {
        awaitShown();
        robot.interact(() -> pane.setUrl("https://example.com/a?b=c"));
        await(() -> channel.requests("navigate").size() == 1, "navigate");
        assertThat(channel.requests("navigate").getFirst().payload()).isEqualTo("https://example.com/a?b=c");
        robot.interact(() -> pane.setHtml("<b>two</b>"));
        await(() -> channel.requests("load-html").size() == 1, "load-html");
        assertThat(channel.requests("load-html").getFirst().payload()).isEqualTo("<b>two</b>");

        var result = fx(() -> pane.eval("1+1"));
        assertThat(result.get(5, TimeUnit.SECONDS).asInt()).isEqualTo(42);

        robot.interact(pane::reload);
        await(() -> channel.requests("load-html").size() == 2, "reload of the HTML");
    }

    @Test
    void evalFailsAtOnceWhenNothingIsOpen(FxRobot robot) {
        WebviewPaneMfx idle = fx(() -> new WebviewPaneMfx(new WebviewClient(channel, Duration.ofSeconds(5)),
                new FakeWindows(true)));
        assertThat(fx(() -> idle.eval("1"))).isCompletedExceptionally();
        robot.interact(idle::dispose);
    }

    // ------------------------------------------------------------------ closing

    @Test
    void disposeClosesTheViewAndStopsFollowing(FxRobot robot) {
        awaitShown();
        robot.interact(pane::dispose);
        await(() -> channel.requests("close").size() == 1, "close");
        assertThat(channel.requests("close").getFirst().view()).isEqualTo("wv-1");
        assertThat(pane.getState()).isEqualTo(WebviewPaneMfx.State.DISPOSED);
        int sent = channel.requests().size();
        robot.interact(() -> stage.setX(stage.getX() + 40));
        WaitForAsyncUtils.sleep(200, TimeUnit.MILLISECONDS);
        assertThat(channel.requests()).hasSize(sent);
        await(() -> channel.subscribers() == 0, "the closed-event subscription ends");

        // the native side's closed event for it, after the fact, is tolerated
        channel.nativeClosed("wv-1");
        WaitForAsyncUtils.sleep(200, TimeUnit.MILLISECONDS);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(closedCalls).hasValue(0);
    }

    @Test
    void closingTheStageClosesTheViewAndShowingItOpensANewOne(FxRobot robot) {
        awaitShown();
        robot.interact(stage::hide);
        await(() -> channel.requests("close").size() == 1, "close");
        assertThat(pane.getState()).isEqualTo(WebviewPaneMfx.State.WAITING);
        channel.nativeClosed("wv-1");
        WaitForAsyncUtils.sleep(100, TimeUnit.MILLISECONDS);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(closedCalls).as("our own close is not the native side's").hasValue(0);

        robot.interact(stage::show);
        await(() -> channel.requests("open").size() == 2, "a new view");
        await(() -> "wv-2".equals(pane.viewIdProperty().get()), "wv-2 open");
        awaitVisibility("show");
    }

    @Test
    void theNativeSideClosingItEndsTheViewAndReloadOpensANewOne(FxRobot robot) {
        awaitShown();
        channel.nativeClosed("wv-1");
        await(() -> pane.getState() == WebviewPaneMfx.State.CLOSED, "closed");
        assertThat(closedCalls).hasValue(1);
        assertThat(channel.requests("close")).as("nothing to close: it is gone").isEmpty();
        assertThat(pane.messageProperty().get()).contains("closed");
        int sent = channel.requests().size();
        robot.interact(() -> stage.setX(stage.getX() + 40));
        WaitForAsyncUtils.sleep(200, TimeUnit.MILLISECONDS);
        assertThat(channel.requests()).hasSize(sent);

        robot.interact(pane::reload);
        await(() -> channel.requests("open").size() == 2, "a new view");
        awaitVisibility("show");
    }

    @Test
    void aViewGoneOnTheNativeSideCountsAsClosed(FxRobot robot) {
        awaitShown();
        channel.fail("bounds", 404);
        robot.interact(() -> stage.setX(stage.getX() + 10));
        await(() -> pane.getState() == WebviewPaneMfx.State.CLOSED, "closed after a 404");
        assertThat(closedCalls).hasValue(1);
    }

    @Test
    void aRuntimeThatStoppedLeavesAPlaceholder(FxRobot robot) {
        awaitShown();
        channel.fail("bounds", 503);
        robot.interact(() -> stage.setX(stage.getX() + 10));
        await(() -> pane.getState() == WebviewPaneMfx.State.UNAVAILABLE, "unavailable after a 503");
        assertThat(pane.messageProperty().get()).contains("runtime");
    }

    // ------------------------------------------------------------------ no webview

    @Test
    void offWindowsItIsAPlaceholderAndSendsNothing(FxRobot robot) {
        FakeChannel quiet = new FakeChannel();
        WebviewPaneMfx off = fx(() -> {
            WebviewPaneMfx p = new WebviewPaneMfx(new WebviewClient(quiet, Duration.ofSeconds(5)), new FakeWindows(false));
            p.setHtml("<p>x</p>");
            scrolled.getChildren().add(0, p);
            return p;
        });
        WaitForAsyncUtils.sleep(200, TimeUnit.MILLISECONDS);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(off.getState()).isEqualTo(WebviewPaneMfx.State.UNAVAILABLE);
        assertThat(off.messageProperty().get()).contains("Windows");
        assertThat(quiet.requests()).isEmpty();
        assertThat(quiet.subscribers()).isZero();
        robot.interact(off::dispose);
    }

    @Test
    void withoutAClientItIsAPlaceholder(FxRobot robot) {
        WebviewPaneMfx none = fx(WebviewPaneMfx::new);
        assertThat(none.getState()).isEqualTo(WebviewPaneMfx.State.UNAVAILABLE);
        assertThat(none.messageProperty().get()).contains("WebviewClient");
        assertThat(fx(() -> none.eval("1"))).isCompletedExceptionally();
    }

    // ------------------------------------------------------------------ helpers

    /// Where the pane's visible part is now, in physical pixels, computed independently of the pane.
    private PhysicalRect expected() {
        return fx(() -> {
            Rectangle2D inScene = Geometry.visibleInScene(pane);
            Scene scene = pane.getScene();
            Window w = scene.getWindow();
            Rectangle2D onScreen = new Rectangle2D(inScene.getMinX() + w.getX() + scene.getX(),
                    inScene.getMinY() + w.getY() + scene.getY(), inScene.getWidth(), inScene.getHeight());
            Screen screen = Geometry.screenOf(onScreen);
            return Geometry.toPhysical(onScreen, new FakeWindows(true).metrics(screen));
        });
    }

    private static PhysicalRect bounds(FakeChannel.Request r) {
        JsonNode j = r.json();
        return new PhysicalRect(j.path("x").asInt(), j.path("y").asInt(), j.path("width").asInt(), j.path("height").asInt());
    }

    private void awaitShown() {
        await(() -> "show".equals(channel.lastVisibility()) && pane.getState() == WebviewPaneMfx.State.OPEN, "shown");
    }

    private void awaitVisibility(String what) {
        await(() -> what.equals(channel.lastVisibility()), what);
    }

    private void awaitBounds(PhysicalRect rect) {
        await(() -> {
            List<FakeChannel.Request> b = channel.requests("bounds");
            return !b.isEmpty() && bounds(b.getLast()).equals(rect);
        }, "bounds " + rect);
    }

    /// Runs `action` on the JavaFX thread and returns its result.
    private static <T> T fx(java.util.concurrent.Callable<T> action) {
        try {
            T value = WaitForAsyncUtils.asyncFx(action).get(5, TimeUnit.SECONDS);
            WaitForAsyncUtils.waitForFxEvents();
            return value;
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static void await(BooleanSupplier condition, String what) {
        try {
            WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, condition::getAsBoolean);
        } catch (TimeoutException e) {
            throw new AssertionError("timed out waiting for: " + what, e);
        }
        WaitForAsyncUtils.waitForFxEvents();
    }
}
