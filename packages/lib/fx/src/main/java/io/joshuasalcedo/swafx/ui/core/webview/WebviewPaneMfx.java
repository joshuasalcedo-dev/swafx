package io.joshuasalcedo.swafx.ui.core.webview;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.PopupWindow;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import io.joshuasalcedo.swafx.ui.core.webview.internal.ClientViewHost;
import io.joshuasalcedo.swafx.ui.core.webview.internal.Geometry;
import io.joshuasalcedo.swafx.ui.core.webview.internal.PhysicalRect;
import io.joshuasalcedo.swafx.ui.core.webview.internal.ScreenMetrics;
import io.joshuasalcedo.swafx.ui.core.webview.internal.ViewHost;
import io.joshuasalcedo.swafx.ui.core.webview.internal.WindowSystem;
import io.joshuasalcedo.swafx.utils.tailwind.Tw;
import io.joshuasalcedo.swafx.webview.client.WebviewClient;
import tools.jackson.databind.JsonNode;

/// A native webview (swaswa-webview: WebView2 on Windows) shown where this region is.
///
/// ```java
/// // the app owns the runtime: one per process, started once, quit on exit
/// WebviewRuntime runtime = WebviewRuntime.forLibrary(null, libraryPath, Duration.ofSeconds(30));
/// runtime.start();                                       // blocks until app.ready: not on the JavaFX thread
/// WebviewClient client = new WebviewClient(runtime.channel(), Duration.ofSeconds(10));
///
/// WebviewPaneMfx web = new WebviewPaneMfx(client);       // then, on the JavaFX thread
/// web.setUrl("https://example.com");
/// web.eval("document.title").thenAccept(title -> ...);    // completes on the JavaFX thread
/// web.dispose();                                         // closes the view; the pane is done
/// ```
///
/// ## Mode OVERLAY
///
/// The page is its own top-level window, owned by the pane's [Stage] (so it stays above it, minimizes with it and
/// has no taskbar entry), undecorated and placed exactly over the part of the pane that shows. It opens the first
/// time the pane shows (attached, visible, non-zero, in a showing window), then follows it:
///
/// - **Where.** The pane's layout bounds, cut by its ancestors' clips (a ScrollPane's viewport) and the scene's
///   edges, in screen coordinates, then physical pixels through the monitor's origin and `outputScaleX/Y`
///   (rounded outward, at least 1×1): mixed-DPI setups and monitors left of or above the primary one included.
///   While the pane is partly scrolled out of view the window covers only the part that shows, so the page's
///   viewport is that part (it relayouts) rather than clipped.
/// - **When.** After every layout pulse, and when the window moves, resizes, changes render scale, or the
///   monitors change. Requests go out one at a time from a worker thread, the latest placement winning; the
///   JavaFX thread never waits for the native side, so the window trails a fast drag by a frame or so.
/// - **Hidden** while the stage is iconified, the pane (or an ancestor) is invisible, detached, zero-size or
///   scrolled fully out of view, or a popup it hides for overlaps it; shown again when that ends.
/// - **Closed** by [#dispose()], and when its stage closes (JavaFX does not tell hide from close): showing the
///   stage again opens a new view with the current [#urlProperty()] or [#htmlProperty()].
/// - **Moved to another window** (an MDI frame detached into its own stage, and back): the live view is re-owned
///   to the new window, keeping its page — no reload, the DOM and JS live on. The view is re-owned once the new
///   window is showing; it stays hidden until then.
///
/// ## Airspace
///
/// The native window covers whatever JavaFX draws in its rectangle: menus, tooltips, popovers, combo box lists,
/// dialogs drawn in the scene and toasts all end up beneath it. Popup windows owned by the pane's window
/// ([PopupWindow]s: the library's popovers, context menus, combo box lists, tooltips) hide the page while they
/// overlap it, through [#hideWhile(Window)], as long as [#hidesForPopupsProperty()] is true. Other windows (a
/// dialog [Stage], say) can be passed to [#hideWhile(Window)]. Content drawn inside the scene under the
/// rectangle cannot show above the page in this mode. Clicking the page activates its window, so the JavaFX stage
/// loses focus while the page has it.
///
/// ## When there is no webview
///
/// Off Windows, without a client ([#WebviewPaneMfx()]), when swaswa-webview is not on the class path (it is an
/// optional dependency; [#available()]), or when the runtime is not running, the pane is a placeholder that says
/// why and loads nothing. Without swaswa-webview, create it with `new WebviewPaneMfx()`: reflection over its
/// constructors (`Class.getConstructors()`, FXML) resolves the `WebviewClient` parameter types and fails.
///
/// Never logs pages, scripts or URLs.
@NullMarked
public class WebviewPaneMfx extends Region {

    public static final String STYLE_CLASS = "mfx-webview-pane";

    /// How the page is put on screen.
    public enum Mode {
        /// A top-level window owned by the stage, kept over the pane.
        OVERLAY
    }

    /// Where the pane is in its life.
    public enum State {
        /// Nothing will load: see [#messageProperty()].
        UNAVAILABLE,
        /// Waiting to show for the first time (or again, after its stage closed).
        WAITING,
        /// `app.open` sent, no view yet.
        OPENING,
        /// A view is open; [#viewIdProperty()] names it.
        OPEN,
        /// The view closed by itself (the native side, or the runtime quitting); [#reload()] opens a new one.
        CLOSED,
        /// [#dispose()] was called.
        DISPOSED
    }

    /// Undoes a [#hideWhile(Window)].
    @FunctionalInterface
    public interface Registration extends AutoCloseable {
        @Override
        void close();
    }

    private static final System.Logger LOG = System.getLogger(WebviewPaneMfx.class.getName());
    private static final AtomicInteger SERIAL = new AtomicInteger();

    private final @Nullable ViewHost host;
    private final WindowSystem windows;
    private final Mode mode;
    private final String nativeTitle = "swaswa-fx webview " + SERIAL.incrementAndGet();
    private final @Nullable ExecutorService worker;
    private @Nullable AutoCloseable closedEvents;

    private final StringProperty url = new SimpleStringProperty(this, "url");
    private final StringProperty html = new SimpleStringProperty(this, "html");
    private final ObjectProperty<@Nullable Runnable> onClosed = new SimpleObjectProperty<>(this, "onClosed");
    private final BooleanProperty hidesForPopups = new SimpleBooleanProperty(this, "hidesForPopups", true);
    private final ReadOnlyObjectWrapper<State> state = new ReadOnlyObjectWrapper<>(this, "state", State.WAITING);
    private final ReadOnlyStringWrapper message = new ReadOnlyStringWrapper(this, "message", "");
    private final ReadOnlyStringWrapper viewId = new ReadOnlyStringWrapper(this, "viewId");

    private final Label placeholderText = new Label();
    private final StackPane placeholder = new StackPane(placeholderText);

    // ---- JavaFX thread
    private int generation;
    private @Nullable Window viewWindow;
    private long ownerHwnd;
    private Content shown = Content.BLANK;
    private boolean htmlIsLatest;
    private @Nullable PhysicalRect lastBounds;
    private @Nullable Scene scene;
    private @Nullable Window window;
    private final Map<Screen, ScreenMetrics> metrics = new HashMap<>();
    private final List<Window> blockers = new ArrayList<>();
    private final Map<Window, Registration> autoBlockers = new HashMap<>();

    // ---- handed to the worker
    private volatile @Nullable Desired desired;
    private final AtomicBoolean syncQueued = new AtomicBoolean();

    // ---- worker thread only
    private @Nullable String sentView;
    private long sentOwner;
    private @Nullable PhysicalRect sentBounds;
    private boolean sentVisible;

    private final Runnable pulse = this::update;
    private final ChangeListener<Object> changed = (obs, old, now) -> update();
    private final ChangeListener<Boolean> showing = (obs, was, now) -> {
        if (!now && viewWindow != null) {
            closeView(State.WAITING, "The window closed; the page opens again when it shows.");
        } else if (now) {
            // a window the view was re-owned to (an MDI frame detached into a not-yet-shown stage) is
            // showing now: resolve its handle so the next update re-owns the live view to it
            resolveOwner();
        }
        update();
    };
    private final ChangeListener<@Nullable Window> windowChanged = (obs, old, now) -> attachWindow(now);
    private final ListChangeListener<Screen> screensChanged = c -> {
        metrics.clear();
        update();
    };
    private final ListChangeListener<Window> windowsChanged = this::windowsChanged;

    /// A placeholder: no client, so no page. For an app that may run without swaswa-webview.
    public WebviewPaneMfx() {
        this(null, WindowSystem.SYSTEM, Mode.OVERLAY, "No webview here: the app gives the pane a WebviewClient "
                + "(swaswa-webview, with its WebviewRuntime started) to show web content.");
    }

    /// A pane over `client`, in mode [Mode#OVERLAY]. The app owns `client`'s runtime and keeps it running.
    public WebviewPaneMfx(WebviewClient client) {
        this(client, Mode.OVERLAY);
    }

    public WebviewPaneMfx(WebviewClient client, Mode mode) {
        this(new ClientViewHost(Objects.requireNonNull(client, "client")), WindowSystem.SYSTEM, mode, null);
    }

    /// Tests: a fake window system under a real client.
    WebviewPaneMfx(WebviewClient client, WindowSystem windows) {
        this(new ClientViewHost(Objects.requireNonNull(client, "client")), windows, Mode.OVERLAY, null);
    }

    private WebviewPaneMfx(@Nullable ViewHost host, WindowSystem windows, Mode mode, @Nullable String unavailable) {
        this.windows = windows;
        this.mode = Objects.requireNonNull(mode, "mode");
        getStyleClass().add(STYLE_CLASS);
        Tw.set(this, "bg-muted rounded-md border");
        placeholderText.setWrapText(true);
        placeholderText.setAlignment(Pos.CENTER);
        placeholderText.textProperty().bind(message.getReadOnlyProperty());
        Tw.set(placeholderText, "text-sm text-muted-foreground");
        placeholder.setPadding(new Insets(16));
        placeholder.getStyleClass().add("mfx-webview-placeholder");
        getChildren().add(placeholder);

        if (host != null && !windows.supported()) {
            unavailable = "Web content shows on Windows only; this is " + System.getProperty("os.name") + ".";
            host = null;
        }
        this.host = host;
        if (host == null) {
            worker = null;
            state.set(State.UNAVAILABLE);
            message.set(Objects.requireNonNull(unavailable));
            return;
        }
        int n = SERIAL.get();
        worker = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("swaswa-fx-webview-" + n + "-", 0).factory());
        message.set("Loading…");
        closedEvents = host.onClosed(id -> Platform.runLater(() -> closedByNative(id)));

        sceneProperty().addListener((obs, old, now) -> attachScene(now));
        layoutBoundsProperty().addListener(changed);
        localToSceneTransformProperty().addListener(changed);
        visibleProperty().addListener(changed);
        hidesForPopups.addListener((obs, was, now) -> attachWindow(window));
        url.addListener((obs, old, now) -> contentChanged(false));
        html.addListener((obs, old, now) -> contentChanged(true));
        Screen.getScreens().addListener(screensChanged);
        Window.getWindows().addListener(windowsChanged);
    }

    /// Whether this process could show web content in a pane: Windows, with swaswa-webview's classes present. The
    /// app still has to start a runtime and pass its client.
    public static boolean available() {
        return WindowSystem.SYSTEM.supported() && WindowSystem.webviewPresent();
    }

    // ------------------------------------------------------------------ properties

    /// The page to load; setting it navigates the open view. The one of url and html set last wins.
    public final StringProperty urlProperty() {
        return url;
    }

    public final @Nullable String getUrl() {
        return url.get();
    }

    public final void setUrl(@Nullable String value) {
        url.set(value);
    }

    /// The HTML to show; setting it loads it in the open view. The one of url and html set last wins.
    public final StringProperty htmlProperty() {
        return html;
    }

    public final @Nullable String getHtml() {
        return html.get();
    }

    public final void setHtml(@Nullable String value) {
        html.set(value);
    }

    /// Runs on the JavaFX thread when the view closed by itself (the native side closed it, or the runtime
    /// stopped); not after [#dispose()] or a stage close.
    public final ObjectProperty<@Nullable Runnable> onClosedProperty() {
        return onClosed;
    }

    public final void setOnClosed(@Nullable Runnable value) {
        onClosed.set(value);
    }

    /// Whether popup windows owned by the pane's window hide the page while they overlap it (default true).
    public final BooleanProperty hidesForPopupsProperty() {
        return hidesForPopups;
    }

    public final boolean isHidesForPopups() {
        return hidesForPopups.get();
    }

    public final void setHidesForPopups(boolean value) {
        hidesForPopups.set(value);
    }

    public final ReadOnlyObjectProperty<State> stateProperty() {
        return state.getReadOnlyProperty();
    }

    public final State getState() {
        return state.get();
    }

    /// What the placeholder says (why nothing shows, when nothing does).
    public final ReadOnlyStringProperty messageProperty() {
        return message.getReadOnlyProperty();
    }

    /// The open view's id (`wv-1`), or null.
    public final ReadOnlyStringProperty viewIdProperty() {
        return viewId.getReadOnlyProperty();
    }

    public final Mode getMode() {
        return mode;
    }

    // ------------------------------------------------------------------ actions

    /// Runs `script` in the page; its value as JSON, on the JavaFX thread. Fails at once when no view is open.
    public CompletableFuture<JsonNode> eval(String script) {
        Objects.requireNonNull(script, "script");
        String id = viewId.get();
        if (state.get() != State.OPEN || id == null || host == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("no page is open (" + state.get() + ")"));
        }
        CompletableFuture<JsonNode> result = new CompletableFuture<>();
        ViewHost h = host;
        boolean queued = submit(() -> {
            try {
                JsonNode value = h.eval(id, script);
                Platform.runLater(() -> result.complete(value));
            } catch (Throwable t) {
                failed(id, "eval", t);
                Platform.runLater(() -> result.completeExceptionally(t));
            }
        });
        if (!queued) {
            result.completeExceptionally(new IllegalStateException("the pane is disposed"));
        }
        return result;
    }

    /// Loads the page again: the HTML, or the current page of a URL. After the view closed by itself
    /// ([State#CLOSED]) or failed to open, opens a new one.
    public void reload() {
        switch (state.get()) {
            case CLOSED -> {
                state.set(State.WAITING);
                message.set("Loading…");
                update();
            }
            case OPEN -> {
                String id = Objects.requireNonNull(viewId.get());
                Content content = shown;
                ViewHost h = Objects.requireNonNull(host);
                submit(() -> {
                    try {
                        if (content.html() != null) {
                            h.loadHtml(id, content.html());
                        } else {
                            h.eval(id, "location.reload()");
                        }
                    } catch (Throwable t) {
                        failed(id, "reload", t);
                    }
                });
            }
            default -> {
                // nothing open yet: it loads when it opens
            }
        }
    }

    /// While `popup` shows and overlaps the pane, the page hides (it would cover the popup). Popup windows owned
    /// by the pane's window are registered by themselves when [#hidesForPopupsProperty()] is true.
    public Registration hideWhile(Window popup) {
        Objects.requireNonNull(popup, "popup");
        blockers.add(popup);
        popup.showingProperty().addListener(changed);
        popup.xProperty().addListener(changed);
        popup.yProperty().addListener(changed);
        popup.widthProperty().addListener(changed);
        popup.heightProperty().addListener(changed);
        update();
        AtomicBoolean done = new AtomicBoolean();
        return () -> {
            if (done.compareAndSet(false, true)) {
                blockers.remove(popup);
                popup.showingProperty().removeListener(changed);
                popup.xProperty().removeListener(changed);
                popup.yProperty().removeListener(changed);
                popup.widthProperty().removeListener(changed);
                popup.heightProperty().removeListener(changed);
                update();
            }
        };
    }

    /// Closes the view and stops following the pane, for good. Call it when the pane is no longer needed: a
    /// detached pane only hides its view.
    public void dispose() {
        if (state.get() == State.DISPOSED) {
            return;
        }
        if (host == null) {
            state.set(State.DISPOSED);
            return;
        }
        closeView(State.DISPOSED, "Closed.");
        attachScene(null);
        Screen.getScreens().removeListener(screensChanged);
        Window.getWindows().removeListener(windowsChanged);
        layoutBoundsProperty().removeListener(changed);
        localToSceneTransformProperty().removeListener(changed);
        visibleProperty().removeListener(changed);
        for (Registration r : List.copyOf(autoBlockers.values())) {
            r.close();
        }
        autoBlockers.clear();
        AutoCloseable events = closedEvents;
        closedEvents = null;
        Objects.requireNonNull(worker).execute(() -> {
            try {
                if (events != null) {
                    events.close();
                }
            } catch (Exception e) {
                LOG.log(System.Logger.Level.DEBUG, "operation=fx.webview.unsubscribe error={0}", e.getClass().getSimpleName());
            }
        });
        worker.shutdown();
    }

    // ------------------------------------------------------------------ for tests

    /// The physical rectangle last computed for the view, or null.
    @Nullable PhysicalRect lastBounds() {
        return lastBounds;
    }

    /// The native window's title (it has no title bar; for finding the window in tests).
    String nativeTitle() {
        return nativeTitle;
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void layoutChildren() {
        Insets in = getInsets();
        placeholder.resizeRelocate(in.getLeft(), in.getTop(), Math.max(0, getWidth() - in.getLeft() - in.getRight()),
                Math.max(0, getHeight() - in.getTop() - in.getBottom()));
    }

    @Override
    protected double computePrefWidth(double height) {
        return 480;
    }

    @Override
    protected double computePrefHeight(double width) {
        return 320;
    }

    // ------------------------------------------------------------------ following the pane

    private void attachScene(@Nullable Scene now) {
        if (scene != null) {
            scene.removePostLayoutPulseListener(pulse);
            scene.windowProperty().removeListener(windowChanged);
        }
        scene = state.get() == State.DISPOSED && now != null ? null : now;
        if (scene != null) {
            scene.addPostLayoutPulseListener(pulse);
            scene.windowProperty().addListener(windowChanged);
        }
        attachWindow(scene == null ? null : scene.getWindow());
    }

    private void attachWindow(@Nullable Window now) {
        if (window != null) {
            window.showingProperty().removeListener(showing);
            window.xProperty().removeListener(changed);
            window.yProperty().removeListener(changed);
            window.widthProperty().removeListener(changed);
            window.heightProperty().removeListener(changed);
            window.renderScaleXProperty().removeListener(changed);
            window.renderScaleYProperty().removeListener(changed);
            window.outputScaleXProperty().removeListener(changed);
            window.outputScaleYProperty().removeListener(changed);
            if (window instanceof Stage stage) {
                stage.iconifiedProperty().removeListener(changed);
            }
        }
        for (Registration r : List.copyOf(autoBlockers.values())) {
            r.close();
        }
        autoBlockers.clear();
        window = state.get() == State.DISPOSED ? null : now;
        if (window != null) {
            window.showingProperty().addListener(showing);
            window.xProperty().addListener(changed);
            window.yProperty().addListener(changed);
            window.widthProperty().addListener(changed);
            window.heightProperty().addListener(changed);
            window.renderScaleXProperty().addListener(changed);
            window.renderScaleYProperty().addListener(changed);
            window.outputScaleXProperty().addListener(changed);
            window.outputScaleYProperty().addListener(changed);
            if (window instanceof Stage stage) {
                stage.iconifiedProperty().addListener(changed);
            }
            for (Window w : List.copyOf(Window.getWindows())) {
                track(w);
            }
        }
        if (viewWindow != null && now != null && now != viewWindow) {
            // the pane moved to another window (e.g. an MDI frame detached): re-own the live view to it
            reownOrReopen(now);
        }
        update();
    }

    /// The pane's window changed under an open view (e.g. an MDI frame detached into its own stage).
    /// Re-owns the live native view to the new window so its page survives (no reload); the following
    /// [#update] re-places it over that window. When the new window is not showing yet, the owner is
    /// resolved once it shows ([#showing]); until then the view stays alive but hidden. Falls back to a
    /// fresh view only when there is no page to keep yet (still opening) or a showing window has no
    /// usable handle.
    private void reownOrReopen(Window now) {
        if (viewId.get() == null) {
            // still OPENING: nothing loaded to keep, and the in-flight open owns the old window
            closeView(State.WAITING, "Loading…");
            return;
        }
        viewWindow = now;
        if (now.isShowing() && !resolveOwner()) {
            // showing, but no handle to own it by: a fresh view is the only option
            closeView(State.WAITING, "Loading…");
            return;
        }
        LOG.log(System.Logger.Level.DEBUG, "operation=fx.webview.reown view={0}", viewId.get());
    }

    /// Resolves the current view window's owner handle once it is showing, so the next [#update] re-owns
    /// the live view to it. False when there is no open view, no showing window, or no usable handle yet.
    private boolean resolveOwner() {
        Window w = viewWindow;
        if (viewId.get() == null || w == null || !w.isShowing()) {
            return false;
        }
        try {
            ownerHwnd = windows.handle(w);
            return true;
        } catch (IllegalStateException e) {
            return false;
        }
    }

    private void windowsChanged(ListChangeListener.Change<? extends Window> c) {
        while (c.next()) {
            for (Window w : c.getRemoved()) {
                Registration r = autoBlockers.remove(w);
                if (r != null) {
                    r.close();
                }
            }
            for (Window w : c.getAddedSubList()) {
                track(w);
            }
        }
    }

    /// A popup window owned (through its owners) by the pane's window hides the page while it overlaps it.
    private void track(Window w) {
        if (!hidesForPopups.get() || window == null || autoBlockers.containsKey(w) || !(w instanceof PopupWindow)) {
            return;
        }
        for (Window o = owner(w); o != null; o = owner(o)) {
            if (o == window) {
                autoBlockers.put(w, hideWhile(w));
                return;
            }
        }
    }

    private static @Nullable Window owner(Window w) {
        if (w instanceof PopupWindow p) {
            return p.getOwnerWindow();
        }
        if (w instanceof Stage s) {
            return s.getOwner();
        }
        return null;
    }

    /// Where the view should be now, or null when it should not show.
    private @Nullable Placement placement() {
        Scene sc = getScene();
        Window w = sc == null ? null : sc.getWindow();
        if (sc == null || w == null || !w.isShowing()) {
            return null;
        }
        if (w instanceof Stage stage && stage.isIconified()) {
            return null;
        }
        Rectangle2D inScene = Geometry.visibleInScene(this);
        if (inScene == null) {
            return null;
        }
        double dx = w.getX() + sc.getX();
        double dy = w.getY() + sc.getY();
        Rectangle2D onScreen = new Rectangle2D(inScene.getMinX() + dx, inScene.getMinY() + dy, inScene.getWidth(),
                inScene.getHeight());
        boolean blocked = false;
        for (Window b : blockers) {
            if (b.isShowing() && b.getWidth() > 0 && b.getHeight() > 0 && Geometry.intersect(onScreen,
                    new Rectangle2D(b.getX(), b.getY(), b.getWidth(), b.getHeight())) != null) {
                blocked = true;
                break;
            }
        }
        Screen screen = Geometry.screenOf(onScreen);
        ScreenMetrics m = metrics.computeIfAbsent(screen, windows::metrics);
        return new Placement(w, Geometry.toPhysical(onScreen, m), !blocked);
    }

    private void update() {
        State s = state.get();
        if (host == null || s == State.UNAVAILABLE || s == State.CLOSED || s == State.DISPOSED) {
            return;
        }
        Placement p = placement();
        if (p != null) {
            lastBounds = p.rect();
        }
        if (s == State.WAITING) {
            if (p != null && p.visible()) {
                open(p);
            }
            return;
        }
        String id = viewId.get();
        if (id == null) {
            return; // OPENING: the open's completion calls this again
        }
        Desired before = desired;
        PhysicalRect rect = p != null ? p.rect() : before != null ? before.bounds() : null;
        Desired now = new Desired(id, ownerHwnd, rect, p != null && p.visible());
        if (!now.equals(before)) {
            desired = now;
            if (syncQueued.compareAndSet(false, true) && !submit(this::sync)) {
                syncQueued.set(false);
            }
        }
    }

    private void open(Placement p) {
        ViewHost h = Objects.requireNonNull(host);
        long owner;
        try {
            owner = windows.handle(p.window());
        } catch (IllegalStateException e) {
            unavailable("Can't place web content over this window: " + e.getMessage());
            return;
        }
        int gen = ++generation;
        Content content = current();
        shown = content;
        viewWindow = p.window();
        ownerHwnd = owner;
        state.set(State.OPENING);
        PhysicalRect rect = p.rect();
        ViewHost.OpenSpec spec = new ViewHost.OpenSpec(content.url(), content.html(), nativeTitle, owner,
                Math.max(1, getWidth()), Math.max(1, getHeight()));
        LOG.log(System.Logger.Level.DEBUG, "operation=fx.webview.open mode={0} bounds={1}", mode, rect);
        submit(() -> {
            String id;
            try {
                id = h.open(spec);
            } catch (Throwable t) {
                Platform.runLater(() -> openFailed(gen, t));
                return;
            }
            sentView = id;
            sentOwner = spec.ownerWindow();
            sentBounds = null;
            sentVisible = false;
            try {
                h.bounds(id, rect);
                sentBounds = rect;
            } catch (Throwable t) {
                failed(id, "bounds", t);
            }
            Platform.runLater(() -> opened(gen, id));
        });
    }

    private void opened(int gen, String id) {
        if (gen != generation) {
            // closed, disposed or moved while it opened: this view is not wanted
            closeQuietly(id);
            return;
        }
        viewId.set(id);
        state.set(State.OPEN);
        message.set("");
        LOG.log(System.Logger.Level.DEBUG, "operation=fx.webview.opened view={0}", id);
        Content now = current();
        if (!now.equals(shown)) {
            send(id, now);
        }
        update();
    }

    private void openFailed(int gen, Throwable t) {
        if (gen != generation) {
            return;
        }
        ViewHost.Failure f = Objects.requireNonNull(host).classify(t);
        LOG.log(System.Logger.Level.WARNING, "operation=fx.webview.open outcome=failed error={0}", f.description());
        viewWindow = null;
        if (f.kind() == ViewHost.Kind.RUNTIME_UNAVAILABLE) {
            unavailable("The webview runtime is not running (" + f.description() + ").");
        } else {
            state.set(State.CLOSED);
            message.set("The page could not open (" + f.description() + ").");
        }
    }

    /// On the worker: brings the native window to the latest [#desired] placement.
    private void sync() {
        syncQueued.set(false);
        Desired d = desired;
        if (d == null || !d.view().equals(sentView)) {
            return;
        }
        ViewHost h = Objects.requireNonNull(host);
        try {
            if (d.owner() != sentOwner) {
                // the view moved to another window: re-own it while hidden, then place it anew below
                if (sentVisible) {
                    h.hide(d.view());
                    sentVisible = false;
                }
                h.setOwner(d.view(), d.owner());
                sentOwner = d.owner();
                sentBounds = null;
            }
            if (!d.visible()) {
                if (sentVisible) {
                    h.hide(d.view());
                    sentVisible = false;
                }
                return;
            }
            if (d.bounds() != null && !d.bounds().equals(sentBounds)) {
                h.bounds(d.view(), d.bounds());
                sentBounds = d.bounds();
            }
            if (!sentVisible) {
                h.show(d.view());
                sentVisible = true;
            }
        } catch (Throwable t) {
            failed(d.view(), "sync", t);
        }
    }

    // ------------------------------------------------------------------ content

    private void contentChanged(boolean isHtml) {
        htmlIsLatest = isHtml;
        String id = viewId.get();
        if (state.get() == State.OPEN && id != null) {
            Content now = current();
            if (!now.equals(shown)) {
                send(id, now);
            }
        }
    }

    private Content current() {
        String u = url.get();
        String h = html.get();
        boolean hasUrl = u != null && !u.isBlank();
        if (h != null && (htmlIsLatest || !hasUrl)) {
            return new Content(null, h);
        }
        return hasUrl ? new Content(u, null) : Content.BLANK;
    }

    private void send(String id, Content content) {
        shown = content;
        ViewHost h = Objects.requireNonNull(host);
        submit(() -> {
            try {
                if (content.url() != null) {
                    h.navigate(id, content.url());
                } else {
                    h.loadHtml(id, content.html() == null ? "" : content.html());
                }
            } catch (Throwable t) {
                failed(id, "load", t);
            }
        });
    }

    // ------------------------------------------------------------------ closing

    /// Closes the open (or opening) view; the pane goes to `next`.
    private void closeView(State next, String why) {
        String id = viewId.get();
        generation++;
        viewId.set(null);
        viewWindow = null;
        desired = null;
        state.set(next);
        message.set(why);
        if (id != null) {
            LOG.log(System.Logger.Level.DEBUG, "operation=fx.webview.close view={0} next={1}", id, next);
            closeQuietly(id);
        }
    }

    private void closeQuietly(String id) {
        ViewHost h = Objects.requireNonNull(host);
        submit(() -> {
            try {
                h.close(id);
            } catch (Throwable t) {
                ViewHost.Failure f = h.classify(t);
                if (f.kind() == ViewHost.Kind.OTHER) {
                    LOG.log(System.Logger.Level.WARNING, "operation=fx.webview.close view={0} outcome=failed error={1}",
                            id, f.description());
                }
            } finally {
                if (id.equals(sentView)) {
                    sentView = null;
                    sentOwner = 0;
                }
            }
        });
    }

    /// `view.<id>.closed`: ours closing (ignored), or the native side closing the open one.
    private void closedByNative(String id) {
        if (!id.equals(viewId.get())) {
            return;
        }
        LOG.log(System.Logger.Level.DEBUG, "operation=fx.webview.closed view={0} by=native", id);
        generation++;
        viewId.set(null);
        viewWindow = null;
        desired = null;
        state.set(State.CLOSED);
        message.set("The page was closed.");
        Runnable handler = onClosed.get();
        if (handler != null) {
            handler.run();
        }
    }

    private void unavailable(String why) {
        // the reason is the pane's own text (window handle, runtime state): no page, script or URL
        LOG.log(System.Logger.Level.WARNING, "operation=fx.webview.unavailable reason={0}", why);
        generation++;
        viewId.set(null);
        viewWindow = null;
        desired = null;
        state.set(State.UNAVAILABLE);
        message.set(why);
    }

    /// On the worker: a call failed. What it means for the pane is decided on the JavaFX thread.
    private void failed(String id, String what, Throwable t) {
        ViewHost.Failure f = Objects.requireNonNull(host).classify(t);
        switch (f.kind()) {
            case VIEW_GONE -> Platform.runLater(() -> closedByNative(id));
            case RUNTIME_UNAVAILABLE -> Platform.runLater(() -> {
                if (state.get() != State.DISPOSED) {
                    unavailable("The webview runtime stopped (" + f.description() + ").");
                }
            });
            case OTHER -> LOG.log(System.Logger.Level.WARNING, "operation=fx.webview.{0} view={1} outcome=failed error={2}",
                    what, id, f.description());
        }
    }

    private boolean submit(Runnable task) {
        try {
            Objects.requireNonNull(worker).execute(task);
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }

    private record Placement(Window window, PhysicalRect rect, boolean visible) {
    }

    private record Desired(String view, long owner, @Nullable PhysicalRect bounds, boolean visible) {
    }

    private record Content(@Nullable String url, @Nullable String html) {
        static final Content BLANK = new Content(null, null);

        @Override
        public String toString() {
            return url != null ? "Content[url]" : html != null ? "Content[html]" : "Content[blank]";
        }
    }
}
