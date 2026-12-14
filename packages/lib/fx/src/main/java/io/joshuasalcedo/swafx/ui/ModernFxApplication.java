package io.joshuasalcedo.swafx.ui;

import io.joshuasalcedo.swafx.ui.core.segmented.SegmentedControlMfx;
import io.joshuasalcedo.swafx.ui.core.toggle.SwitchMfx;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import javafx.fxml.FXMLLoader;
import io.joshuasalcedo.swafx.ui.dev.DevLog;
import io.joshuasalcedo.swafx.utils.state.ContextProvider;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMfx;
import io.joshuasalcedo.swafx.ui.dev.DevToolsMfx;
import org.kordamp.ikonli.feather.Feather;
import javafx.application.Application;
import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;
import javafx.util.StringConverter;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// The base of a ModernFX desktop app: it owns JavaFX's `init`, `start` and `stop`, builds the primary window from
/// an [AppConfig], and manages the app's other windows, its routes, its theme and quitting.
///
/// A single-view app:
///
/// ```java
/// public class Hello extends ModernFxApplication {
///     public static void main(String[] args) {
///         launch(args);
///     }
///
///     @Override
///     protected void configure(AppConfig app) {
///         app.title("Hello").content(new Label("Hello, world"));
///     }
/// }
/// ```
///
/// An app with pages: each [#page(String, Supplier)] is a view at a path, and the navigation (a sidebar unless
/// [AppConfig#layout] says otherwise) is made from the paths: `library/books` is the page "books" in the group
/// "library". Pages can be added at any time; the navigation follows.
///
/// ```java
/// public class Notes extends ModernFxApplication {
///     @Override
///     protected void configure(AppConfig app) {
///         app.name("Notes").version("1.2").themeSelector(AppConfig.ThemeSelector.SWITCH)
///                 .command(AppCommand.of("settings", "Settings", this::openSettings)
///                         .icon(Feather.SETTINGS).accelerator("Shortcut+Comma").inNavigation());
///         page("inbox", InboxView::new).icon(Feather.INBOX);
///         page("library/books", BooksView::new);
///         page("library/films", FilmsView::new);
///         page("library/films/recent", RecentFilmsView::new);
///         group("library").label("Library");
///     }
///
///     private void openSettings() {
///         openWindow(WindowSpec.single("settings", w -> createThemeSelector(AppConfig.ThemeSelector.MODES))
///                 .title("Settings").ownedByPrimary().size(420, 240));
///     }
///
///     @Override
///     protected boolean onQuitRequested() {
///         return !hasUnsavedChanges() || confirmDiscard();
///     }
/// }
/// ```
///
/// ## Launching
///
/// In a modular app (a `module-info.java` that `requires io.joshuasalcedo.swafx` and exports the app's package to
/// `javafx.graphics`), a `main` in the subclass calling `launch(args)` is enough. On the classpath (no
/// `module-info.java`), Java refuses a main class that extends `Application` with "JavaFX runtime components are
/// missing": start from a class that doesn't, and launch the app from there.
///
/// ```java
/// public final class Main {
///     public static void main(String[] args) {
///         Application.launch(MyApp.class, args);
///     }
/// }
/// ```
///
/// ## The hooks, in order
///
/// | hook | when | thread | what's there |
/// |------|------|--------|--------------|
/// | [#initialize()] | in `init()`, before any window | the JavaFX launcher thread, **not** the FX thread | [#getParameters()], [#manage(AutoCloseable)], [#config()]. No stages or scenes: load data, open connections |
/// | [#configure(AppConfig)] (optional) | in `start(Stage)`, before the primary window is built | FX thread | the primary [Stage] (not shown), the theme properties, [#config()]. Fill in the config and add the pages |
/// | [#started(Stage)] | after the primary window shows and the first route opened | FX thread | everything: open more windows, navigate |
/// | [#onQuitRequested()] | each time quitting is asked for, before any window closes | FX thread | everything. Return false to cancel |
/// | [#cleanup()] | in `stop()`, after every window closed and before managed resources close | FX thread | the config, the routes; no open windows |
///
/// `stop()` runs once: calling it again does nothing.
/// If `init` or `start` fails, everything acquired so far (managed resources, windows, listeners) is released
/// before the exception goes on to JavaFX, and [#cleanup()] isn't called.
///
/// ## Quitting
///
/// [#requestQuit()] is what the primary window's close button (with [AppConfig.ClosePolicy#QUIT]), the Quit
/// command (Shortcut+Q) and your code call. It asks [#onQuitRequested()], then each managed window's
/// [WindowSpec#onCloseRequest]; if all agree it closes every window and calls [#exit()] (by default
/// `Platform.exit()`, which leads to `stop()`). Asking again while quitting, or after, does nothing. Closing a
/// secondary window only closes that window. With [AppConfig.ClosePolicy#HIDE], closing the primary window only
/// hides it, and JavaFX's implicit exit ([Platform#isImplicitExit()]) decides whether the app ends with the last
/// window.
@NullMarked
public abstract class ModernFxApplication extends Application {

    private final WindowManager windows = new WindowManager(this);
    private final Deque<AutoCloseable> resources = new ArrayDeque<>();
    private final ReadOnlyObjectWrapper<@Nullable Route> currentRoute = new ReadOnlyObjectWrapper<>(this, "currentRoute");
    private final ObjectProperty<ThemeMfx.Mode> themeMode = new SimpleObjectProperty<>(this, "themeMode",
            ThemeMfx.Mode.SYSTEM);
    private final ObjectProperty<ThemeMfx.LookAndFeel> lookAndFeel = new SimpleObjectProperty<>(this, "lookAndFeel",
            ThemeMfx.LookAndFeel.MODERNFX);
    private final ReadOnlyBooleanWrapper dark = new ReadOnlyBooleanWrapper(this, "dark");
    private final Map<String, Route> routes = new LinkedHashMap<>();
    private final Map<String, Route> parents = new LinkedHashMap<>();
    private final List<Route> topRoutes = new ArrayList<>();
    /// Told when pages are added after the shell is built, to rebuild the navigation.
    private @Nullable Runnable routesChanged;
    /// Told when the current page gets a new view (a reload, then navigating to it again).
    private @Nullable Runnable contentChanged;
    private final List<Scene> themedScenes = new ArrayList<>();
    private final List<AppCommand> commands = new ArrayList<>();
    private final ChangeListener<Object> themeChanged = (obs, old, now) -> applyTheme();
    private final AppConfig config = new AppConfig(defaultName(getClass()));
    /// Set once [#configure(AppConfig)] returned: pages added from then on update the navigation.
    private boolean configured;
    private boolean dev;
    private boolean devLogInstalled;
    private static final System.Logger LOG = System.getLogger("io.joshuasalcedo.swafx.ui");
    private @Nullable Stage primary;
    private boolean quitting;
    private boolean quit;
    private boolean disposed;

    // ------------------------------------------------------------------ JavaFX's lifecycle

    /// Calls [#initialize()]. Final: override the hook.
    @Override
    public final void init() throws Exception {
        try {
            initialize();
        } catch (Exception | Error e) {
            releaseAfterFailure(e);
            throw e;
        }
    }

    /// Builds the primary window: [#configure(AppConfig)], then the shell, then shows it and calls
    /// [#started(Stage)]. Final: override the hooks.
    @Override
    public final void start(Stage stage) throws Exception {
        try {
            primary = stage;
            AppConfig app = config;
            configure(app);
            configured = true;
            app.freeze();
            commands.addAll(app.getCommands());
            if (app.isQuitCommand()) {
                commands.add(AppCommand.of("quit", "Quit", this::requestQuit).accelerator("Shortcut+Q"));
            }
            dev = resolveDev(app);
            if (dev) {
                DevLog.get().install();
                devLogInstalled = true;
                commands.add(AppCommand.of("devtools", "Developer tools", this::toggleDevTools).icon(Feather.TOOL)
                        .accelerator("F12").menu("View"));
            }
            LOG.log(System.Logger.Level.DEBUG, "starting {0}: layout {1}, {2} pages, dev mode {3}",
                    getClass().getName(), app.getLayout(), getRoutes().stream().filter(Route::isPage).count(), dev);
            themeMode.set(app.getThemeMode());
            themeMode.addListener(themeChanged);
            lookAndFeel.set(app.getLookAndFeel());
            lookAndFeel.addListener(themeChanged);
            Platform.getPreferences().colorSchemeProperty().addListener(themeChanged);
            applyTheme();

            String initial = app.getInitialRoute();
            if (currentRoute.get() == null) {
                if (initial != null) {
                    navigate(initial);
                } else {
                    firstPage().ifPresent(r -> navigate(r.id()));
                }
            }

            Parent shell = AppShell.build(this, app);
            boolean titleBar = app.isTitleBar();
            stage.setTitle(app.getTitle());
            stage.getIcons().setAll(app.getIcons());
            stage.setMinWidth(app.getMinWidth());
            stage.setMinHeight(app.getMinHeight());
            stage.setMaxWidth(app.getMaxWidth());
            stage.setMaxHeight(app.getMaxHeight());
            if (titleBar) {
                stage.initStyle(StageStyle.UNDECORATED);
            }
            Scene scene = new Scene(root(stage, shell, titleBar), app.getWidth(), app.getHeight());
            stage.setScene(scene);
            dress(scene, true, titleBar ? stage : null);
            stage.setOnCloseRequest(e -> {
                if (config.getClosePolicy() == AppConfig.ClosePolicy.QUIT) {
                    e.consume();
                    requestQuit();
                }
            });
            stage.show();
            if (dev) {
                openDevTools();
            }
            started(stage);
            LOG.log(System.Logger.Level.DEBUG, "started; current page {0}",
                    currentRoute.get() == null ? "none" : currentRoute.get().id());
        } catch (Exception | Error e) {
            releaseAfterFailure(e);
            throw e;
        }
    }

    /// Closes every window, releases the app's listeners, calls [#cleanup()], then closes the managed resources
    /// (newest first). Final: override [#cleanup()]. Safe to call more than once.
    @Override
    public final void stop() throws Exception {
        if (disposed) {
            return;
        }
        Exception failure = null;
        try {
            release();
            cleanup();
        } catch (Exception e) {
            failure = e;
        }
        Exception closing = closeResources();
        if (failure == null) {
            failure = closing;
        } else if (closing != null) {
            failure.addSuppressed(closing);
        }
        if (failure != null) {
            throw failure;
        }
    }

    // ------------------------------------------------------------------ the hooks

    /// Called first, in `init()`, on the JavaFX launcher thread (not the FX thread): load settings or data, open
    /// connections, [#manage(AutoCloseable)] what needs closing. Don't make stages or scenes here.
    protected void initialize() throws Exception {
    }

    /// Fills in the app: name, layout, content, commands, theme, and adds the pages. Called on the FX thread at
    /// the start of `start(Stage)`, before the primary window is built. `app` is [#config()]: the same config,
    /// with whatever the constructor or [#initialize()] already set. Optional: an app with only defaults needs
    /// nothing here.
    protected void configure(AppConfig app) {
    }

    /// Called on the FX thread once the primary window shows and the first route opened.
    protected void started(Stage primaryStage) throws Exception {
    }

    /// Called on the FX thread each time quitting is asked for, before anything closes. Return false to cancel,
    /// for example after asking about unsaved changes. Default true.
    protected boolean onQuitRequested() {
        return true;
    }

    /// Called on the FX thread in `stop()`, after every window closed. Release what [#initialize()] or the app
    /// acquired and didn't [#manage(AutoCloseable)].
    protected void cleanup() throws Exception {
    }

    /// How the app ends once quitting is agreed: `Platform.exit()`, which calls `stop()`. Override for a
    /// different policy (and call `stop()` yourself if you don't exit).
    protected void exit() {
        Platform.exit();
    }

    // ------------------------------------------------------------------ quitting

    /// Asks to quit: [#onQuitRequested()], then every managed window's close request; if all agree, closes every
    /// window and calls [#exit()]. Returns whether the app is quitting. Calling it again while quitting or after
    /// returns true and does nothing more.
    public final boolean requestQuit() {
        if (quit) {
            return true;
        }
        if (quitting) {
            // asked again while onQuitRequested or a window is still deciding
            return false;
        }
        quitting = true;
        try {
            if (!onQuitRequested() || !windows.allAgreeToClose()) {
                LOG.log(System.Logger.Level.DEBUG, "quit cancelled");
                return false;
            }
            LOG.log(System.Logger.Level.DEBUG, "quitting");
            quit = true;
        } finally {
            quitting = false;
        }
        windows.closeAll();
        if (primary != null) {
            primary.hide();
        }
        exit();
        return true;
    }

    /// Whether [#requestQuit()] went through.
    public final boolean isQuitting() {
        return quit;
    }

    // ------------------------------------------------------------------ resources

    /// Closes `resource` when the app stops (or when `init`/`start` fails), newest first. Returns it.
    public final <T extends AutoCloseable> T manage(T resource) {
        synchronized (resources) {
            resources.push(Objects.requireNonNull(resource));
        }
        return resource;
    }

    private @Nullable Exception closeResources() {
        Exception failure = null;
        while (true) {
            AutoCloseable r;
            synchronized (resources) {
                r = resources.poll();
            }
            if (r == null) {
                return failure;
            }
            try {
                r.close();
            } catch (Exception e) {
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
    }

    private void releaseAfterFailure(Throwable failure) {
        try {
            release();
        } catch (RuntimeException e) {
            failure.addSuppressed(e);
        }
        Exception closing = closeResources();
        if (closing != null) {
            failure.addSuppressed(closing);
        }
    }

    /// Closes the windows and drops the app's listeners. Idempotent.
    private void release() {
        if (disposed) {
            return;
        }
        disposed = true;
        if (devLogInstalled) {
            devLogInstalled = false;
            DevLog.get().uninstall();
        }
        Runnable work = () -> {
            windows.closeAll();
            themeMode.removeListener(themeChanged);
            lookAndFeel.removeListener(themeChanged);
            Platform.getPreferences().colorSchemeProperty().removeListener(themeChanged);
            themedScenes.clear();
            if (primary != null && primary.isShowing()) {
                primary.hide();
            }
        };
        if (Platform.isFxApplicationThread()) {
            work.run();
        } else {
            // init() fails on the launcher thread: nothing on the FX side yet
            themeMode.removeListener(themeChanged);
            lookAndFeel.removeListener(themeChanged);
        }
    }

    void requireRunning() {
        if (disposed || quit) {
            throw new IllegalStateException("the app is stopping");
        }
    }

    // ------------------------------------------------------------------ context

    private final ContextProvider context = ContextProvider.global().child("app");

    /// The app's [ContextProvider]: values shared by the whole app and all its windows (the signed-in user, the
    /// open workspace...). Views reach it from any of their nodes with `SOME_CONTEXT.from(node)`; its parent is
    /// [ContextProvider#global()].
    ///
    /// ```java
    /// context().provide(UserContext.USER, signedIn);
    /// ```
    public final ContextProvider context() {
        return context;
    }

    // ------------------------------------------------------------------ the sidebar

    private @Nullable SidebarMfx sidebar;

    /// The app's sidebar, once the window is built with the SIDEBAR layout (yours or the one made from the pages);
    /// null before, and with another layout. Add to it any time, as to any sidebar:
    /// `getSidebar().addGroup("Recent").addItem("Report", null).href("reports/q3")`.
    public final @Nullable SidebarMfx getSidebar() {
        return sidebar;
    }

    void sidebarBuilt(SidebarMfx nav) {
        sidebar = nav;
    }

    // ------------------------------------------------------------------ developer tools

    /// Whether the app runs in dev mode ([AppConfig#dev(boolean)], the `modernfx.dev` property, the
    /// `MODERNFX_DEV` variable, or `--dev`). Known once `start` began.
    public final boolean isDevMode() {
        return dev;
    }

    /// Opens the developer tools window (or brings it to the front): state, logs, memory, the API and the
    /// icons. Opens with the app in dev mode, and F12 toggles it; works outside dev mode too, without logs
    /// captured from before.
    public final ManagedWindow openDevTools() {
        return openWindow(WindowSpec.single(DEV_TOOLS, w -> new DevToolsMfx(this))
                .title(config.getName() + " — Developer tools").size(1040, 700).minSize(640, 420));
    }

    private void toggleDevTools() {
        Optional<ManagedWindow> open = windows.find(DEV_TOOLS);
        if (open.isPresent() && open.get().stage().isFocused()) {
            open.get().close();
        } else {
            openDevTools();
        }
    }

    /// The developer tools window's key in [#windows()].
    public static final String DEV_TOOLS = "modernfx.devtools";

    private boolean resolveDev(AppConfig app) {
        Boolean set = app.getDev();
        if (set != null) {
            return set;
        }
        if (Boolean.getBoolean("modernfx.dev") || "true".equalsIgnoreCase(System.getenv("MODERNFX_DEV"))) {
            return true;
        }
        Parameters params = getParameters();
        return params != null && params.getRaw().contains("--dev");
    }

    // ------------------------------------------------------------------ windows

    /// The app's secondary windows.
    public final WindowManager windows() {
        return windows;
    }

    /// Opens a managed window: [WindowManager#open(WindowSpec)].
    public final ManagedWindow openWindow(WindowSpec spec) {
        return windows.open(spec);
    }

    /// The primary window, once `start` began; null before.
    public final @Nullable Stage getPrimaryStage() {
        return primary;
    }

    /// The app's config: there from the start with its defaults, so the constructor, [#initialize()] and
    /// [#configure(AppConfig)] can all fill it in. It's read when the primary window is built; after that it can't
    /// change (its setters throw).
    ///
    /// ```java
    /// public MyApp() {
    ///     config().name("My App").version("1.0");
    /// }
    /// ```
    public final AppConfig config() {
        return config;
    }

    /// The default name: the class's, without "Application" or "App", in words. `NotesApplication` is "Notes".
    static String defaultName(Class<?> type) {
        String name = type.getSimpleName();
        if (name.isEmpty()) {
            name = type.getSuperclass().getSimpleName();
        }
        name = name.replaceAll("(Application|App)$", "");
        if (name.isEmpty()) {
            return "ModernFX App";
        }
        return name.replaceAll("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])", " ");
    }

    void setUpWindow(ManagedWindow window) {
        if (!configured) {
            throw new IllegalStateException("open windows once the app has started");
        }
        AppConfig app = config;
        WindowSpec spec = window.spec();
        Stage stage = window.stage();
        stage.setTitle(spec.getTitle() != null ? spec.getTitle() : app.getTitle());
        List<javafx.scene.image.Image> icons = spec.getIcons();
        stage.getIcons().setAll(icons != null ? icons : app.getIcons());
        Window owner = spec.isOwnedByPrimary() ? primary : spec.getOwner();
        if (owner != null) {
            stage.initOwner(owner);
        }
        stage.initModality(spec.getModality());
        boolean titleBar = spec.getTitleBar() != null ? spec.getTitleBar() : app.isTitleBar();
        if (titleBar) {
            stage.initStyle(StageStyle.UNDECORATED);
        }
        stage.setResizable(spec.isResizable());
        stage.setMinWidth(spec.getMinWidth());
        stage.setMinHeight(spec.getMinHeight());
        stage.setMaxWidth(spec.getMaxWidth());
        stage.setMaxHeight(spec.getMaxHeight());
        Node content = spec.createContent(window);
        Scene scene = new Scene(root(stage, content, titleBar), spec.getWidth(), spec.getHeight());
        stage.setScene(scene);
        dress(scene, spec.isThemed(), titleBar && spec.isResizable() ? stage : null);
        stage.setOnCloseRequest(e -> {
            if (!window.allowsClose()) {
                e.consume();
            }
        });
        stage.setOnHidden(e -> {
            LOG.log(System.Logger.Level.DEBUG, "closed window {0}", window.id());
            windows.closed(window);
        });
        stage.show();
        LOG.log(System.Logger.Level.DEBUG, "opened window {0}", window.id());
    }

    void releaseWindow(ManagedWindow window) {
        Scene scene = window.stage().getScene();
        if (scene != null) {
            themedScenes.remove(scene);
        }
    }

    /// The window's root: a StackPane (so dialogs and drawers can overlay it), with the title bar on top if any.
    private Parent root(Stage stage, Node content, boolean titleBar) {
        if (!titleBar) {
            return content instanceof StackPane s ? s : new StackPane(content);
        }
        TitleBar bar = new TitleBar(stage, logo(20));
        VBox column = new VBox(bar, content);
        VBox.setVgrow(content, Priority.ALWAYS);
        column.getStyleClass().add("mfx-app-window");
        return new StackPane(column);
    }

    /// Theme, accelerators and, for a custom title bar, resizing from the edges.
    private void dress(Scene scene, boolean themed, @Nullable Stage resizable) {
        ContextProvider.attach(scene, context);
        if (themed && config.isTheme()) {
            ThemeMfx.install(scene, themeMode.get());
            ThemeMfx.setTypography(scene, config.getTypography());
            ThemeMfx.setLookAndFeel(scene, lookAndFeel.get());
            themedScenes.add(scene);
        }
        for (AppCommand c : commands) {
            if (c.accelerator() != null) {
                scene.getAccelerators().put(c.accelerator(), c::run);
            }
        }
        if (resizable != null) {
            TitleBar.installResizer(scene, resizable);
        }
    }

    /// The app's logo at the given size: the config's, or the name's first letter in a square.
    Node logo(double size) {
        AppConfig app = config;
        if (app.getLogo() != null) {
            return app.getLogo().get();
        }
        String name = app.getName();
        return AppShell.letterMark(name, size);
    }

    /// The commands: the config's, then Quit.
    List<AppCommand> commands() {
        return Collections.unmodifiableList(commands);
    }

    // ------------------------------------------------------------------ pages

    /// Adds a page: `view` makes its content the first time it opens (the page keeps it: see [Route]). The path places it in the navigation, parts
    /// separated by `/`: `"inbox"` is a page at the top, `"library/films"` the page "films" in the group
    /// "library", `"library/films/recent"` a page under "films". Parts with no page of their own become groups
    /// ([#group(String)]). The label is the last part; change it, and add an icon, on the returned route.
    ///
    /// Call it in [#configure(AppConfig)] or any time after, on the FX thread: the navigation follows. The
    /// first page added opens first, unless [AppConfig#initialRoute(String)] names another.
    protected final Route page(String path, Supplier<Node> view) {
        Objects.requireNonNull(view, "view");
        Route route = node(path);
        if (route.isPage()) {
            throw new IllegalArgumentException("there is already a page at " + path);
        }
        route.view(view);
        changed();
        if (configured && currentRoute.get() == null) {
            navigate(route.id());
        }
        return route;
    }

    /// Adds a page that shows this node.
    protected final Route page(String path, Node view) {
        Objects.requireNonNull(view, "view");
        return page(path, () -> view);
    }

    /// Adds a page loaded from FXML when it first opens, with its controller made by
    /// [#createController(Class)] and kept on the route ([Route#controller()]).
    ///
    /// ```java
    /// page("settings/general", getClass().getResource("general.fxml"));
    /// ```
    ///
    /// In a modular app, open the controller's package to `javafx.fxml`.
    protected final Route page(String path, URL fxml) {
        Objects.requireNonNull(fxml, "fxml");
        Route[] self = {null};
        Route route = page(path, () -> {
            FXMLLoader loader = new FXMLLoader(fxml);
            loader.setControllerFactory(this::createController);
            try {
                Node view = loader.load();
                self[0].controller(loader.getController());
                return view;
            } catch (IOException e) {
                throw new UncheckedIOException("couldn't load " + fxml, e);
            }
        });
        self[0] = route;
        return route;
    }

    /// Makes the controller an FXML page names. Default: its no-argument constructor. Override to inject
    /// services, or to hand out controllers from a DI container.
    protected Object createController(Class<?> type) {
        try {
            return type.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("couldn't make the controller " + type.getName(), e);
        }
    }

    /// The group at `path` (made if needed), to set its label or icon. A group at the top is a section of the
    /// sidebar; below that, an item whose sub menu holds its pages.
    protected final Route group(String path) {
        Route route = node(path);
        changed();
        return route;
    }

    /// The route at `path`, made with any missing parents.
    private Route node(String path) {
        Objects.requireNonNull(path, "path");
        if (configured && !Platform.isFxApplicationThread()) {
            throw new IllegalStateException("add pages on the JavaFX Application Thread");
        }
        String[] parts = path.split("/");
        Route parent = null;
        StringBuilder id = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) {
                throw new IllegalArgumentException("empty part in the path " + path);
            }
            if (!id.isEmpty()) {
                id.append('/');
            }
            id.append(part);
            Route route = routes.get(id.toString());
            if (route == null) {
                route = new Route(id.toString(), part);
                route.onChange(this::changed);
                routes.put(route.id(), route);
                if (parent == null) {
                    topRoutes.add(route);
                } else {
                    parent.add(route);
                    parents.put(route.id(), parent);
                }
            }
            parent = route;
        }
        return parent;
    }

    private void changed() {
        if (routesChanged != null) {
            routesChanged.run();
        }
    }

    void onRoutesChanged(Runnable rebuild) {
        routesChanged = rebuild;
    }

    void onCurrentContentChanged(Runnable refresh) {
        contentChanged = refresh;
    }

    /// The routes at the top, in the order they were added.
    final List<Route> topRoutes() {
        return Collections.unmodifiableList(topRoutes);
    }

    private Optional<Route> firstPage() {
        return routes.values().stream().filter(Route::isPage).findFirst();
    }

    /// Opens the page at this path (`"library/films"`), or with this label if only one page has it (`"films"`).
    /// Throws for an unknown page or a group.
    public final void navigate(String path) {
        Route route = routes.get(path);
        if (route == null) {
            List<Route> named = routes.values().stream().filter(r -> r.isPage() && r.label().equals(path)).toList();
            if (named.size() == 1) {
                route = named.getFirst();
            }
        }
        if (route == null) {
            throw new IllegalArgumentException("no page " + path);
        }
        if (!route.isPage()) {
            throw new IllegalArgumentException(route.id() + " is a group, not a page");
        }
        // make the view first: if it can't be made, the current page stays
        Node shown = route.content();
        Node view = route.open();
        if (route != currentRoute.get()) {
            LOG.log(System.Logger.Level.DEBUG, "navigate to {0}", route.id());
            currentRoute.set(route);
        } else if (view != shown && contentChanged != null) {
            contentChanged.run();
        }
    }

    /// The open route: read-only, set by [#navigate(String)] and the navigation. Null with no routes.
    public final ReadOnlyObjectProperty<@Nullable Route> currentRouteProperty() {
        return currentRoute.getReadOnlyProperty();
    }

    public final @Nullable Route getCurrentRoute() {
        return currentRoute.get();
    }

    /// The route at this path.
    public final Optional<Route> findRoute(String path) {
        return Optional.ofNullable(routes.get(path));
    }

    /// Every page and group, each before the ones under it.
    public final List<Route> getRoutes() {
        List<Route> out = new ArrayList<>();
        topRoutes.forEach(r -> collect(r, out));
        return out;
    }

    private static void collect(Route route, List<Route> out) {
        out.add(route);
        route.children().forEach(c -> collect(c, out));
    }

    /// The route's parent, or null at the top.
    final @Nullable Route parentOf(Route route) {
        return parents.get(route.id());
    }

    // ------------------------------------------------------------------ theme

    /// The theme mode of every managed window (with theming on), including those opened later.
    public final ObjectProperty<ThemeMfx.Mode> themeModeProperty() {
        return themeMode;
    }

    public final ThemeMfx.Mode getThemeMode() {
        return themeMode.get();
    }

    public final void setThemeMode(ThemeMfx.Mode mode) {
        themeMode.set(Objects.requireNonNull(mode));
    }

    /// The control look of every managed window (independent of the host operating system).
    public final ObjectProperty<ThemeMfx.LookAndFeel> lookAndFeelProperty() {
        return lookAndFeel;
    }

    public final ThemeMfx.LookAndFeel getLookAndFeel() {
        return lookAndFeel.get();
    }

    public final void setLookAndFeel(ThemeMfx.LookAndFeel value) {
        lookAndFeel.set(Objects.requireNonNull(value));
    }

    /// Whether the windows show dark now: [ThemeMfx.Mode#DARK], or SYSTEM on a dark system.
    public final ReadOnlyBooleanProperty darkProperty() {
        return dark.getReadOnlyProperty();
    }

    private void applyTheme() {
        ThemeMfx.Mode mode = themeMode.get();
        LOG.log(System.Logger.Level.DEBUG, "theme {0}", mode);
        dark.set(mode == ThemeMfx.Mode.DARK
                || mode == ThemeMfx.Mode.SYSTEM && Platform.getPreferences().getColorScheme() == ColorScheme.DARK);
        for (Scene scene : List.copyOf(themedScenes)) {
            ThemeMfx.setMode(scene, mode);
            ThemeMfx.setLookAndFeel(scene, lookAndFeel.get());
        }
    }

    /// A control for the app's theme mode, kept in step with [#themeModeProperty()] both ways, in any window:
    /// a "Dark mode" switch ([AppConfig.ThemeSelector#SWITCH]) or Light / Dark / System
    /// ([AppConfig.ThemeSelector#MODES]). NONE gives an empty node.
    public final Node createThemeSelector(AppConfig.ThemeSelector style) {
        return switch (style) {
            case NONE -> new StackPane();
            case SWITCH -> themeSwitch();
            case MODES -> themeModes();
        };
    }

    private Node themeSwitch() {
        SwitchMfx toggle = new SwitchMfx("Dark mode");
        toggle.getStyleClass().add("mfx-app-theme-switch");
        boolean[] updating = {false};
        ChangeListener<Boolean> follow = (obs, old, now) -> {
            updating[0] = true;
            toggle.setSelected(now);
            updating[0] = false;
        };
        // the node holds the listener, the app holds it weakly: closing the window frees the node
        toggle.getProperties().put(ChangeListener.class, follow);
        dark.addListener(new WeakChangeListener<>(follow));
        toggle.setSelected(dark.get());
        toggle.selectedProperty().addListener((obs, old, on) -> {
            if (!updating[0] && on != dark.get()) {
                setThemeMode(on ? ThemeMfx.Mode.DARK : ThemeMfx.Mode.LIGHT);
            }
        });
        return toggle;
    }

    private Node themeModes() {
        SegmentedControlMfx<ThemeMfx.Mode> modes = new SegmentedControlMfx<>(List.of(ThemeMfx.Mode.values()));
        modes.getStyleClass().add("mfx-app-theme-modes");
        modes.setConverter(new StringConverter<>() {
            @Override
            public String toString(ThemeMfx.@Nullable Mode mode) {
                return mode == null ? "" : mode.name().charAt(0) + mode.name().substring(1).toLowerCase();
            }

            @Override
            public ThemeMfx.Mode fromString(String s) {
                return ThemeMfx.Mode.valueOf(s.toUpperCase());
            }
        });
        boolean[] updating = {false};
        ChangeListener<ThemeMfx.Mode> follow = (obs, old, now) -> {
            updating[0] = true;
            modes.setValue(now);
            updating[0] = false;
        };
        modes.getProperties().put(ChangeListener.class, follow);
        themeMode.addListener(new WeakChangeListener<>(follow));
        modes.setValue(themeMode.get());
        modes.valueProperty().addListener((obs, old, now) -> {
            if (updating[0]) {
                return;
            }
            if (now == null) {
                // a segmented control can be cleared: keep showing the mode
                modes.setValue(themeMode.get());
            } else {
                setThemeMode(now);
            }
        });
        return modes;
    }
}
