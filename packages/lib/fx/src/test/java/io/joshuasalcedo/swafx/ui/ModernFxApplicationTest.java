package io.joshuasalcedo.swafx.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.ui.core.segmented.SegmentedControlMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuButtonMfx;
import io.joshuasalcedo.swafx.ui.core.toggle.SwitchMfx;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Modality;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

/// ModernFxApplication driven through JavaFX's lifecycle as the launcher would: `init()` off the FX thread, then
/// `start(Stage)` and `stop()` on it. `exit()` is recorded instead of ending the toolkit.
class ModernFxApplicationTest {

    /// An app that records its hooks.
    static class TestApp extends ModernFxApplication {
        final List<String> events = Collections.synchronizedList(new ArrayList<>());
        Consumer<AppConfig> setup = app -> app.title("Test").content(new Label("hello"));
        Consumer<TestApp> pages = a -> { };
        boolean allowQuit = true;
        int quitAsked;
        int exits;
        boolean failInStarted;

        private static String thread() {
            return Platform.isFxApplicationThread() ? "fx" : "other";
        }

        @Override
        protected void initialize() {
            events.add("initialize:" + thread());
            manage(() -> events.add("resource closed"));
        }

        @Override
        protected void configure(AppConfig app) {
            Stage s = getPrimaryStage();
            events.add("configure:" + thread() + ":stage=" + (s != null) + ":showing=" + (s != null && s.isShowing()));
            setup.accept(app);
            pages.accept(this);
        }

        @Override
        protected Object createController(Class<?> type) {
            Object controller = super.createController(type);
            if (controller instanceof HelloController hello) {
                hello.madeBy = "TestApp";
            }
            return controller;
        }

        @Override
        protected void started(Stage primaryStage) {
            events.add("started:" + thread() + ":showing=" + primaryStage.isShowing());
            primaryStage.setX(-4000);
            if (failInStarted) {
                openWindow(WindowSpec.multiple("doc", w -> new Label("doc")));
                throw new IllegalStateException("boom");
            }
        }

        @Override
        protected boolean onQuitRequested() {
            quitAsked++;
            events.add("quit?");
            return allowQuit;
        }

        @Override
        protected void cleanup() {
            events.add("cleanup:windows=" + windows().getWindows().size());
        }

        @Override
        protected void exit() {
            exits++;
            events.add("exit");
        }
    }

    private TestApp app;

    @BeforeAll
    static void toolkit() throws Exception {
        FxToolkit.registerPrimaryStage();
        Platform.setImplicitExit(false);
    }

    @AfterEach
    void stopApp() {
        if (app != null) {
            fx(() -> {
                app.stop();
                return null;
            });
        }
    }

    private static <T> T fx(Callable<T> work) {
        try {
            T t = WaitForAsyncUtils.asyncFx(work).get();
            WaitForAsyncUtils.waitForFxEvents();
            return t;
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException r) {
                throw r;
            }
            throw new IllegalStateException(e.getCause());
        }
    }

    private static void run(Runnable work) {
        fx(() -> {
            work.run();
            return null;
        });
    }

    private TestApp launch(Consumer<AppConfig> setup) throws Exception {
        return launch(setup, a -> { });
    }

    private TestApp launch(Consumer<AppConfig> setup, Consumer<TestApp> pages) throws Exception {
        TestApp a = new TestApp();
        a.setup = setup;
        a.pages = pages;
        return launch(a);
    }

    private TestApp launch(TestApp a) throws Exception {
        app = a;
        a.init();
        fx(() -> {
            a.start(new Stage());
            return null;
        });
        return a;
    }

    private Stage primary() {
        return app.getPrimaryStage();
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> all(Node root, Class<T> type) {
        return fx(() -> {
            List<T> out = new ArrayList<>();
            walk(root, type, out);
            return out;
        });
    }

    @SuppressWarnings("unchecked")
    private static <T> void walk(Node n, Class<T> type, List<T> out) {
        if (type.isInstance(n)) {
            out.add((T) n);
        }
        if (n instanceof Parent p) {
            for (Node c : p.getChildrenUnmodifiable()) {
                walk(c, type, out);
            }
        }
    }

    // ------------------------------------------------------------------ lifecycle and quitting

    @Test
    void theHooksRunInOrderOnTheirThreads() throws Exception {
        launch(app -> app.title("Hello").content(new Label("Hello, world")));
        assertThat(app.events).containsExactly("initialize:other", "configure:fx:stage=true:showing=false",
                "started:fx:showing=true");
        assertThat(primary().getTitle()).isEqualTo("Hello");
        assertThat(primary().getStyle()).isEqualTo(StageStyle.DECORATED);
        assertThat(all(primary().getScene().getRoot(), Label.class)).extracting(Label::getText).contains("Hello, world");

        assertThat(fx(app::requestQuit)).isTrue();
        assertThat(primary().isShowing()).isFalse();
        run(() -> {
            try {
                app.stop();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(app.events).containsExactly("initialize:other", "configure:fx:stage=true:showing=false",
                "started:fx:showing=true", "quit?", "exit", "cleanup:windows=0", "resource closed");
    }

    @Test
    void quittingCanBeCancelledByTheAppOrAWindow() throws Exception {
        launch(app -> app.title("T").content(new Label()));
        ManagedWindow doc = fx(() -> app.openWindow(WindowSpec.multiple("doc", w -> new Label("unsaved"))
                .onCloseRequest(w -> false)));
        app.allowQuit = false;
        assertThat(fx(app::requestQuit)).isFalse();
        assertThat(primary().isShowing()).isTrue();
        assertThat(doc.isShowing()).isTrue();
        assertThat(app.exits).isZero();

        // the app agrees, the document doesn't
        app.allowQuit = true;
        assertThat(fx(app::requestQuit)).isFalse();
        assertThat(doc.isShowing()).isTrue();
        assertThat(app.windows().getWindows()).containsExactly(doc);
        assertThat(app.exits).isZero();

        // its close button is refused too
        assertThat(fx(doc::requestClose)).isFalse();
        assertThat(doc.isShowing()).isTrue();
    }

    @Test
    void quittingTwiceQuitsOnce() throws Exception {
        launch(app -> app.title("T").content(new Label()));
        run(() -> {
            app.requestQuit();
            app.requestQuit();
            // the close button and Shortcut+Q after the quit do nothing more
            ManagedWindow.Windows.requestClose(primary());
        });
        assertThat(app.quitAsked).isEqualTo(1);
        assertThat(app.exits).isEqualTo(1);
        assertThat(app.isQuitting()).isTrue();
        assertThatThrownBy(() -> fx(() -> app.openWindow(WindowSpec.single("late", w -> new Label()))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theCloseButtonAndShortcutQRequestQuitting() throws Exception {
        launch(app -> app.title("T").content(new Label()));
        app.allowQuit = false;
        run(() -> ManagedWindow.Windows.requestClose(primary()));
        assertThat(app.quitAsked).isEqualTo(1);
        assertThat(primary().isShowing()).as("cancelled").isTrue();
        Runnable quit = primary().getScene().getAccelerators()
                .get(new KeyCodeCombination(KeyCode.Q, KeyCombination.SHORTCUT_DOWN));
        assertThat(quit).isNotNull();
        run(quit);
        assertThat(app.quitAsked).isEqualTo(2);
    }

    @Test
    void theHidePolicyClosesOnlyThePrimaryWindow() throws Exception {
        launch(app -> app.title("T").content(new Label()).closePolicy(AppConfig.ClosePolicy.HIDE));
        ManagedWindow doc = fx(() -> app.openWindow(WindowSpec.multiple("doc", w -> new Label())));
        run(() -> ManagedWindow.Windows.requestClose(primary()));
        assertThat(primary().isShowing()).isFalse();
        assertThat(doc.isShowing()).isTrue();
        assertThat(app.quitAsked).isZero();
        assertThat(app.exits).isZero();
    }

    @Test
    void aFailedStartReleasesWhatItAcquired() throws Exception {
        TestApp a = new TestApp();
        a.failInStarted = true;
        app = a;
        a.init();
        assertThatThrownBy(() -> fx(() -> {
            a.start(new Stage());
            return null;
        })).hasMessageContaining("boom");
        assertThat(a.events).contains("resource closed");
        assertThat(a.windows().getWindows()).isEmpty();
        assertThat(a.getPrimaryStage().isShowing()).isFalse();
        assertThat(a.events).doesNotContain("cleanup:windows=0");

        TestApp b = new TestApp();
        b.setup = config -> {
            throw new IllegalArgumentException("bad config");
        };
        b.init();
        assertThatThrownBy(() -> fx(() -> {
            b.start(new Stage());
            return null;
        })).hasMessageContaining("bad config");
        assertThat(b.events).contains("resource closed");
    }

    @Test
    void stopRunsOnce() throws Exception {
        launch(app -> app.title("T").content(new Label()));
        run(() -> {
            try {
                app.stop();
                app.stop();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(app.events.stream().filter(e -> e.startsWith("cleanup"))).hasSize(1);
        assertThat(app.events.stream().filter(e -> e.equals("resource closed"))).hasSize(1);
    }

    // ------------------------------------------------------------------ the config

    /// An app that sets its config in the constructor and has no configure().
    static class NotesWorkspaceApplication extends ModernFxApplication {
        NotesWorkspaceApplication() {
            config().version("4.2").content(new Label("from the constructor"));
        }

        @Override
        protected void exit() {
        }
    }

    @Test
    void theConfigIsThereFromTheStartAndConfigureIsOptional() throws Exception {
        NotesWorkspaceApplication a = new NotesWorkspaceApplication();
        assertThat(a.config().getName()).as("from the class").isEqualTo("Notes Workspace");
        a.init();
        fx(() -> {
            a.start(new Stage());
            a.getPrimaryStage().setX(-4000);
            return null;
        });
        try {
            assertThat(a.getPrimaryStage().getTitle()).isEqualTo("Notes Workspace");
            assertThat(all(a.getPrimaryStage().getScene().getRoot(), Label.class)).extracting(Label::getText)
                    .contains("from the constructor");
            assertThatThrownBy(() -> a.config().title("too late")).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("configure()");
        } finally {
            fx(() -> {
                a.stop();
                return null;
            });
        }
    }

    @Test
    void configureGetsTheSameConfig() throws Exception {
        TestApp a = new TestApp();
        a.config().name("Set early");
        a.setup = config -> {
            assertThat(config).isSameAs(a.config());
            assertThat(config.getName()).isEqualTo("Set early");
            config.content(new Label());
        };
        launch(a);
        assertThat(primary().getTitle()).isEqualTo("Set early");
    }

    @Test
    void theDefaultNameIsTheClassInWords() {
        assertThat(ModernFxApplication.defaultName(NotesWorkspaceApplication.class)).isEqualTo("Notes Workspace");
        assertThat(ModernFxApplication.defaultName(TestApp.class)).isEqualTo("Test");
        assertThat(ModernFxApplication.defaultName(io.joshuasalcedo.swafx.ui.examples.HelloApp.class)).isEqualTo("Hello");
    }

    // ------------------------------------------------------------------ windows

    @Test
    void aSingleInstanceWindowOpensOnceAndComesToTheFront() throws Exception {
        launch(app -> app.title("T").content(new Label()));
        WindowSpec settings = WindowSpec.single("settings", w -> new Label("settings")).title("Settings")
                .ownedByPrimary();
        ManagedWindow first = fx(() -> app.openWindow(settings));
        ManagedWindow doc = fx(() -> app.openWindow(WindowSpec.multiple("doc", w -> new Label("doc"))));
        run(() -> doc.focus());
        run(() -> first.stage().setIconified(true));
        ManagedWindow again = fx(() -> app.openWindow(settings));
        assertThat(again).isSameAs(first);
        assertThat(app.windows().findAll("settings")).hasSize(1);
        assertThat(first.stage().isIconified()).isFalse();
        WaitForAsyncUtils.waitFor(5, java.util.concurrent.TimeUnit.SECONDS, () -> first.stage().isFocused());
        assertThat(first.stage().isFocused()).isTrue();
        assertThat(first.stage().getTitle()).isEqualTo("Settings");
        assertThat(primary().isShowing()).isTrue();
    }

    @Test
    void documentsOpenManyTimesAndLeaveTheRegistryWhenClosed() throws Exception {
        launch(app -> app.title("T").content(new Label()));
        List<String> seen = new ArrayList<>();
        app.windows().getWindows().addListener((javafx.collections.ListChangeListener<ManagedWindow>) c ->
                seen.add("size " + c.getList().size()));
        WindowSpec doc = WindowSpec.multiple("doc", w -> new Label(w.id())).title("Untitled");
        ManagedWindow a = fx(() -> app.openWindow(doc));
        ManagedWindow b = fx(() -> app.openWindow(doc));
        ManagedWindow c = fx(() -> app.openWindow(doc));
        assertThat(List.of(a.id(), b.id(), c.id())).doesNotHaveDuplicates();
        assertThat(app.windows().findAll("doc")).containsExactly(a, b, c);
        assertThat(a.scene()).isNotSameAs(b.scene());

        assertThat(fx(b::requestClose)).isTrue();
        run(() -> c.stage().close());
        assertThat(app.windows().getWindows()).containsExactly(a);
        assertThat(app.windows().find("doc")).containsSame(a);
        assertThatThrownBy(() -> app.windows().getWindows().clear()).isInstanceOf(UnsupportedOperationException.class);
        // closing a secondary window leaves the app running
        assertThat(primary().isShowing()).isTrue();
        assertThat(app.exits).isZero();
        assertThat(seen).containsExactly("size 1", "size 2", "size 3", "size 2", "size 1");

        assertThat(fx(() -> app.windows().close("doc"))).isTrue();
        assertThat(app.windows().getWindows()).isEmpty();
    }

    @Test
    void ownershipAndModalityAreJavaFxs() throws Exception {
        launch(app -> app.title("T").content(new Label()));
        ManagedWindow dialog = fx(() -> app.openWindow(WindowSpec.single("about", w -> new Label("about"))
                .ownedByPrimary().modality(Modality.WINDOW_MODAL).resizable(false).size(300, 200)));
        ManagedWindow doc = fx(() -> app.openWindow(WindowSpec.multiple("doc", w -> new Label())));
        assertThat(dialog.stage().getOwner()).isSameAs(primary());
        assertThat(dialog.stage().getModality()).isEqualTo(Modality.WINDOW_MODAL);
        assertThat(dialog.stage().isResizable()).isFalse();
        assertThat(dialog.scene().getWidth()).as("the size is the content's; the frame adds to the stage").isEqualTo(300);
        assertThat(doc.stage().getOwner()).isNull();
        assertThat(doc.stage().getModality()).isEqualTo(Modality.NONE);
        // an owned window closes with its owner, and leaves the registry
        ManagedWindow owned = fx(() -> app.openWindow(WindowSpec.multiple("tool", w -> new Label()).owner(doc.stage())));
        run(doc::close);
        assertThat(owned.isShowing()).isFalse();
        assertThat(app.windows().getWindows()).containsExactly(dialog);
    }

    // ------------------------------------------------------------------ theme

    @Test
    void theThemeReachesEveryWindowAndTheSelectorsFollow() throws Exception {
        launch(app -> app.title("T").content(new Label()).themeMode(ThemeMfx.Mode.LIGHT)
                .themeSelector(AppConfig.ThemeSelector.SWITCH));
        SwitchMfx toggle = all(primary().getScene().getRoot(), SwitchMfx.class).getFirst();
        ManagedWindow settings = fx(() -> app.openWindow(WindowSpec.single("settings",
                w -> app.createThemeSelector(AppConfig.ThemeSelector.MODES))));
        @SuppressWarnings("unchecked")
        SegmentedControlMfx<ThemeMfx.Mode> modes = all(settings.scene().getRoot(), SegmentedControlMfx.class).getFirst();
        assertThat(ThemeMfx.isDark(primary().getScene())).isFalse();
        assertThat(modes.getValue()).isEqualTo(ThemeMfx.Mode.LIGHT);

        run(() -> app.setThemeMode(ThemeMfx.Mode.DARK));
        assertThat(ThemeMfx.isDark(primary().getScene())).isTrue();
        assertThat(ThemeMfx.isDark(settings.scene())).isTrue();
        assertThat(toggle.isSelected()).isTrue();
        assertThat(modes.getValue()).isEqualTo(ThemeMfx.Mode.DARK);

        // a window opened after the change gets it
        ManagedWindow later = fx(() -> app.openWindow(WindowSpec.multiple("doc", w -> new Label())));
        assertThat(ThemeMfx.isDark(later.scene())).isTrue();
        ManagedWindow plain = fx(() -> app.openWindow(WindowSpec.multiple("raw", w -> new Label()).themed(false)));
        assertThat(plain.scene().getStylesheets()).isEmpty();

        // the selector in one window changes all of them
        run(() -> modes.setValue(ThemeMfx.Mode.LIGHT));
        assertThat(app.getThemeMode()).isEqualTo(ThemeMfx.Mode.LIGHT);
        assertThat(ThemeMfx.isDark(primary().getScene())).isFalse();
        assertThat(ThemeMfx.isDark(later.scene())).isFalse();
        assertThat(toggle.isSelected()).isFalse();
        run(() -> toggle.setSelected(true));
        assertThat(app.getThemeMode()).isEqualTo(ThemeMfx.Mode.DARK);
        assertThat(modes.getValue()).isEqualTo(ThemeMfx.Mode.DARK);
        assertThat(ThemeMfx.isDark(settings.scene())).isTrue();
    }

    @Test
    void themingIsOnInSystemModeByDefaultAndCanBeTurnedOff() throws Exception {
        launch(app -> app.title("T").content(new Label()));
        assertThat(app.getThemeMode()).isEqualTo(ThemeMfx.Mode.SYSTEM);
        assertThat(ThemeMfx.mode(primary().getScene())).isEqualTo(ThemeMfx.Mode.SYSTEM);
        run(() -> {
            try {
                app.stop();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        launch(app -> app.title("T").content(new Label()).theme(false));
        assertThat(primary().getScene().getStylesheets()).isEmpty();
    }

    // ------------------------------------------------------------------ pages and layouts

    /// The library: two pages in a group, one with a page under it.
    private static void library(TestApp a) {
        a.page("library/books", () -> new Label("books view")).label("Books");
        a.page("library/films", () -> new Label("films view")).label("Films");
        a.page("library/films/recent", () -> new Label("recent view")).label("Recent");
        a.group("library").label("Library");
    }

    private static void inboxAndLibrary(TestApp a) {
        a.page("inbox", () -> new Label("inbox view")).label("Inbox");
        library(a);
    }

    @Test
    void pagesMakeASidebarByDefaultAndItFollowsTheCurrentPage() throws Exception {
        launch(app -> app.name("Notes").version("1.2")
                .command(AppCommand.of("settings", "Settings", () -> { }).inNavigation()), ModernFxApplicationTest::inboxAndLibrary);
        assertThat(app.getCurrentRoute().id()).as("the first page by default").isEqualTo("inbox");
        Parent root = primary().getScene().getRoot();
        assertThat(all(root, io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMfx.class)).as("a sidebar by default").hasSize(1);
        assertThat(all(root, Label.class)).extracting(Label::getText).contains("inbox view", "1.2");
        assertThat(app.findRoute("library").orElseThrow().isPage()).as("made from the paths").isFalse();
        assertThat(app.findRoute("library/films").orElseThrow().children()).extracting(Route::id)
                .containsExactly("library/films/recent");

        run(() -> app.navigate("library/films/recent"));
        assertThat(all(root, Label.class)).extracting(Label::getText).contains("recent view").doesNotContain("inbox view");
        assertThat(all(root, SidebarMenuButtonMfx.class).stream().filter(SidebarMenuButtonMfx::isActive)).isEmpty();
        SidebarMenuButtonMfx books = all(root, SidebarMenuButtonMfx.class).stream()
                .filter(b -> b.getText().equals("Books")).findFirst().orElseThrow();
        run(books::fire);
        assertThat(app.getCurrentRoute().id()).isEqualTo("library/books");
        assertThat(books.isActive()).isTrue();
        // by label, when only one page has it
        run(() -> app.navigate("Recent"));
        assertThat(app.getCurrentRoute().id()).isEqualTo("library/films/recent");
        assertThat(all(root, SidebarMenuButtonMfx.class)).extracting(SidebarMenuButtonMfx::getText).contains("Settings");
        assertThatThrownBy(() -> fx(() -> {
            app.navigate("library");
            return null;
        })).hasMessageContaining("group");
        assertThatThrownBy(() -> fx(() -> {
            app.navigate("nope");
            return null;
        })).hasMessageContaining("no page");
    }

    @Test
    void aPageKeepsItsViewUntilReloaded() throws Exception {
        int[] made = {0};
        launch(app -> app.title("T"), a -> {
            a.page("form", () -> {
                made[0]++;
                return new io.joshuasalcedo.swafx.ui.core.input.InputMfx("name");
            });
            a.page("other", () -> new Label("other"));
        });
        Route form = app.findRoute("form").orElseThrow();
        Node first = form.content();
        run(() -> ((javafx.scene.control.TextField) first).setText("typed"));
        run(() -> app.navigate("other"));
        run(() -> app.navigate("form"));
        assertThat(form.content()).isSameAs(first);
        assertThat(((javafx.scene.control.TextField) form.content()).getText()).isEqualTo("typed");
        assertThat(made[0]).isEqualTo(1);
        // reload: a new view, shown at once when it's the current page
        run(() -> {
            form.reload();
            app.navigate("form");
        });
        assertThat(made[0]).isEqualTo(2);
        assertThat(form.content()).isNotSameAs(first);
        assertThat(all(primary().getScene().getRoot(), javafx.scene.control.TextField.class)).containsExactly(
                (javafx.scene.control.TextField) form.content());
    }

    @Test
    void aPageCanBeFxmlWithItsController() throws Exception {
        launch(app -> app.title("T"), a -> a.page("hello", ModernFxApplicationTest.class.getResource("hello.fxml")));
        Route hello = app.getCurrentRoute();
        HelloController controller = hello.controller();
        assertThat(controller).isNotNull();
        assertThat(controller.greeting.getText()).isEqualTo("Hello from FXML");
        assertThat(controller.madeBy).as("made by createController").isEqualTo("TestApp");
        assertThat(all(primary().getScene().getRoot(), Label.class)).extracting(Label::getText).contains("Hello from FXML");
    }

    @Test
    void pagesAddedLaterShowUpInTheNavigation() throws Exception {
        launch(app -> app.name("Grows"), a -> a.page("first", () -> new Label("first view")));
        Parent root = primary().getScene().getRoot();
        run(() -> {
            app.page("later", () -> new Label("later view")).label("Later");
            app.page("more/deep", () -> new Label("deep view"));
        });
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(all(root, SidebarMenuButtonMfx.class)).extracting(SidebarMenuButtonMfx::getText).contains("Later", "deep");
        SidebarMenuButtonMfx later = all(root, SidebarMenuButtonMfx.class).stream()
                .filter(b -> b.getText().equals("Later")).findFirst().orElseThrow();
        run(later::fire);
        assertThat(later.isActive()).isTrue();
        assertThat(all(root, Label.class)).extracting(Label::getText).contains("later view");
        // an app that starts with no pages gets the first one it adds
        run(() -> {
            try {
                app.stop();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        launch(app -> app.name("Empty").layout(AppConfig.Layout.SIDEBAR), a -> { });
        assertThat(app.getCurrentRoute()).isNull();
        run(() -> app.page("now", () -> new Label("now view")));
        assertThat(app.getCurrentRoute().id()).isEqualTo("now");
    }

    @Test
    void yourOwnSidebarWithLinksToThePages() throws Exception {
        io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMfx mine = new io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMfx();
        mine.addBrand("Mine", null);
        io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuItemMfx inbox = mine.addGroup("Work")
                .addItem("Inbox", org.kordamp.ikonli.feather.Feather.INBOX).href("inbox").badge("3");
        io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuItemMfx settings = mine.addGroup("Account")
                .addItem("Settings", null);
        io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuSubButtonMfx general = settings.addSub("General")
                .href("settings/general");
        launch(app -> app.name("Own").layout(l -> l.sidebar(mine)), a -> {
            a.page("inbox", () -> new Label("inbox view"));
            a.page("settings/general", () -> new Label("general view"));
        });
        assertThat(app.getSidebar()).isSameAs(mine);
        assertThat(inbox.getButton().isActive()).as("the first page's link").isTrue();
        assertThat(settings.isExpanded()).isFalse();

        run(general::fire);
        assertThat(app.getCurrentRoute().id()).isEqualTo("settings/general");
        assertThat(general.isActive()).isTrue();
        assertThat(inbox.getButton().isActive()).isFalse();
        // the programmatic way marks the same links
        run(() -> app.navigate("inbox"));
        assertThat(inbox.getButton().isActive()).isTrue();
        assertThat(general.isActive()).isFalse();
        // clicking an item without an href opens its sub menu
        run(() -> settings.setExpanded(false));
        run(() -> settings.getButton().fire());
        assertThat(settings.isExpanded()).isTrue();
        assertThat(all(primary().getScene().getRoot(), Label.class)).extracting(Label::getText).contains("inbox view");
    }

    @Test
    void theMadeSidebarCanBeChangedToo() throws Exception {
        launch(app -> app.name("Made").layout(l -> l.sidebar(s -> s.addGroup("Extra")
                .addItem("Help", org.kordamp.ikonli.feather.Feather.HELP_CIRCLE).href("help"))), a -> {
            a.page("home", () -> new Label("home view"));
            a.page("help", () -> new Label("help view"));
        });
        SidebarMenuButtonMfx help = all(primary().getScene().getRoot(), SidebarMenuButtonMfx.class).stream()
                .filter(b -> "help".equals(b.getHref())).findFirst().orElseThrow();
        run(help::fire);
        assertThat(app.getCurrentRoute().id()).isEqualTo("help");
        assertThat(help.isActive()).isTrue();
        // and after start, like any sidebar
        run(() -> app.getSidebar().addGroup("Later").addItem("Home again", null).href("home"));
        assertThat(all(primary().getScene().getRoot(), SidebarMenuButtonMfx.class))
                .extracting(SidebarMenuButtonMfx::getText).contains("Home again");
    }

    @Test
    void theAppsContextReachesAllItsWindows() throws Exception {
        io.joshuasalcedo.swafx.utils.state.Context<String> workspace =
                io.joshuasalcedo.swafx.utils.state.Context.of("workspace", String.class);
        launch(app -> app.title("T").content(new Label()));
        app.context().provide(workspace, "swaswa");
        Label inSettings = new Label();
        fx(() -> app.openWindow(WindowSpec.single("settings", w -> inSettings)));
        assertThat(workspace.from(inSettings)).isEqualTo("swaswa");
        assertThat(workspace.from(primary().getScene().getRoot())).isEqualTo("swaswa");
        assertThat(app.context().parent()).isSameAs(io.joshuasalcedo.swafx.utils.state.ContextProvider.global());
    }

    @Test
    void aPathHoldsOnePage() throws Exception {
        TestApp a = new TestApp();
        a.pages = t -> {
            t.page("x", Label::new);
            t.page("x", Label::new);
        };
        app = a;
        a.init();
        assertThatThrownBy(() -> fx(() -> {
            a.start(new Stage());
            return null;
        })).hasMessageContaining("already a page at x");
    }

    @Test
    void theMenuBarHasTheCommandsThePagesAndTheTheme() throws Exception {
        launch(app -> app.name("Notes").layout(AppConfig.Layout.MENU_BAR).initialRoute("library/films")
                .themeSelector(AppConfig.ThemeSelector.MODES), ModernFxApplicationTest::library);
        MenuBar bar = all(primary().getScene().getRoot(), MenuBar.class).getFirst();
        assertThat(bar.getMenus()).extracting(m -> m.getText()).containsExactly("File", "Library", "View");
        MenuItem quit = bar.getMenus().getFirst().getItems().getLast();
        assertThat(quit.getText()).isEqualTo("Quit");
        List<RadioMenuItem> radios = new ArrayList<>();
        bar.getMenus().forEach(m -> collect(m.getItems(), radios));
        RadioMenuItem films = radios.stream().filter(r -> "route-library/films".equals(r.getId())).findFirst().orElseThrow();
        RadioMenuItem books = radios.stream().filter(r -> "route-library/books".equals(r.getId())).findFirst().orElseThrow();
        assertThat(films.isSelected()).isTrue();
        run(books::fire);
        assertThat(app.getCurrentRoute().id()).isEqualTo("library/books");
        assertThat(books.isSelected()).isTrue();
        assertThat(films.isSelected()).isFalse();
        run(quit::fire);
        assertThat(app.quitAsked).isEqualTo(1);
    }

    private static void collect(List<MenuItem> items, List<RadioMenuItem> out) {
        for (MenuItem i : items) {
            if (i instanceof RadioMenuItem r) {
                out.add(r);
            } else if (i instanceof javafx.scene.control.Menu m) {
                collect(m.getItems(), out);
            }
        }
    }

    @Test
    void theHeaderMenuMarksTheActivePage() throws Exception {
        launch(app -> app.name("Notes").version("2.0").layout(AppConfig.Layout.HEADER_MENU)
                .themeSelector(AppConfig.ThemeSelector.SWITCH), ModernFxApplicationTest::inboxAndLibrary);
        Parent root = primary().getScene().getRoot();
        ButtonMfx inbox = all(root, ButtonMfx.class).stream().filter(b -> b.getText().equals("Inbox")).findFirst()
                .orElseThrow();
        ButtonMfx library = all(root, ButtonMfx.class).stream().filter(b -> b.getText().equals("Library")).findFirst()
                .orElseThrow();
        assertThat(inbox.getVariant()).isEqualTo(ButtonMfx.Variant.SECONDARY);
        run(() -> app.navigate("library/films/recent"));
        assertThat(inbox.getVariant()).isEqualTo(ButtonMfx.Variant.GHOST);
        assertThat(library.getVariant()).isEqualTo(ButtonMfx.Variant.SECONDARY);
        assertThat(all(root, Label.class)).extracting(Label::getText).contains("Notes", "2.0", "recent view");
        assertThat(all(root, SwitchMfx.class)).hasSize(1);
    }

    @Test
    void theVersionGoesWhereTheAppSaysOrNowhere() throws Exception {
        launch(app -> app.name("Notes").version("3.1").versionPlacement(AppConfig.VersionPlacement.TITLE)
                .layout(AppConfig.Layout.HEADER_MENU), ModernFxApplicationTest::library);
        assertThat(primary().getTitle()).isEqualTo("Notes 3.1");
        assertThat(all(primary().getScene().getRoot(), Label.class)).extracting(Label::getText).doesNotContain("3.1");
        run(() -> {
            try {
                app.stop();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        launch(app -> app.name("Notes"), ModernFxApplicationTest::library);
        assertThat(primary().getTitle()).isEqualTo("Notes");
        assertThat(all(primary().getScene().getRoot(), io.joshuasalcedo.swafx.ui.core.badge.BadgeMfx.class)).isEmpty();
    }

    // ------------------------------------------------------------------ the custom title bar

    @Test
    void theCustomTitleBarMovesResizesMinimizesMaximizesAndCloses() throws Exception {
        launch(app -> app.title("Bar").content(new Label()).titleBar(true).size(640, 400).minSize(300, 200));
        Stage stage = primary();
        assertThat(stage.getStyle()).isEqualTo(StageStyle.UNDECORATED);
        TitleBar bar = all(stage.getScene().getRoot(), TitleBar.class).getFirst();
        assertThat(all(bar, Label.class)).extracting(Label::getText).contains("Bar");
        run(() -> {
            stage.setX(100);
            stage.setY(100);
        });

        // drag the bar: the window follows the pointer
        run(() -> {
            mouse(bar, MouseEvent.MOUSE_PRESSED, 50, 10, 150, 110);
            mouse(bar, MouseEvent.MOUSE_DRAGGED, 50, 10, 250, 160);
            mouse(bar, MouseEvent.MOUSE_RELEASED, 50, 10, 250, 160);
        });
        assertThat(stage.getX()).isEqualTo(200);
        assertThat(stage.getY()).isEqualTo(150);

        // drag the right edge: wider, but not under the min width
        Scene scene = stage.getScene();
        run(() -> {
            double x = scene.getWidth() - 2;
            mouse(scene.getRoot(), MouseEvent.MOUSE_MOVED, x, 200, 200 + x, 350);
            mouse(scene.getRoot(), MouseEvent.MOUSE_PRESSED, x, 200, 200 + x, 350);
            mouse(scene.getRoot(), MouseEvent.MOUSE_DRAGGED, x, 200, 200 + x + 60, 350);
            mouse(scene.getRoot(), MouseEvent.MOUSE_RELEASED, x, 200, 200 + x + 60, 350);
        });
        assertThat(stage.getWidth()).isEqualTo(700);
        run(() -> {
            double x = scene.getWidth() - 2;
            mouse(scene.getRoot(), MouseEvent.MOUSE_PRESSED, x, 200, 900, 350);
            mouse(scene.getRoot(), MouseEvent.MOUSE_DRAGGED, x, 200, 100, 350);
            mouse(scene.getRoot(), MouseEvent.MOUSE_RELEASED, x, 200, 100, 350);
        });
        assertThat(stage.getWidth()).isEqualTo(300);

        List<ButtonMfx> buttons = all(bar, ButtonMfx.class);
        ButtonMfx minimize = buttons.get(0);
        ButtonMfx maximize = buttons.get(1);
        ButtonMfx close = buttons.get(2);
        Rectangle2D before = new Rectangle2D(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight());
        run(maximize::fire);
        Rectangle2D area = Screen.getScreensForRectangle(before).getFirst().getVisualBounds();
        assertThat(new Rectangle2D(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight())).isEqualTo(area);
        assertThat(maximize.getAccessibleText()).isEqualTo("Restore");
        run(maximize::fire);
        assertThat(new Rectangle2D(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight())).isEqualTo(before);

        run(minimize::fire);
        assertThat(stage.isIconified()).isTrue();
        run(() -> stage.setIconified(false));

        app.allowQuit = false;
        run(close::fire);
        assertThat(app.quitAsked).as("the close button asks to quit, like the system's").isEqualTo(1);
        assertThat(stage.isShowing()).isTrue();
        app.allowQuit = true;
        run(close::fire);
        assertThat(app.exits).isEqualTo(1);
        assertThat(stage.isShowing()).isFalse();
    }

    @Test
    void managedWindowsGetTheTitleBarUnlessTheySayOtherwise() throws Exception {
        launch(app -> app.title("Bar").content(new Label()).titleBar(true));
        ManagedWindow doc = fx(() -> app.openWindow(WindowSpec.multiple("doc", w -> new Label()).title("Doc")
                .onCloseRequest(w -> false)));
        ManagedWindow plain = fx(() -> app.openWindow(WindowSpec.multiple("plain", w -> new Label()).titleBar(false)));
        assertThat(doc.stage().getStyle()).isEqualTo(StageStyle.UNDECORATED);
        assertThat(plain.stage().getStyle()).isEqualTo(StageStyle.DECORATED);
        TitleBar bar = all(doc.scene().getRoot(), TitleBar.class).getFirst();
        ButtonMfx close = all(bar, ButtonMfx.class).getLast();
        run(close::fire);
        assertThat(doc.isShowing()).as("its close request said no").isTrue();
    }

    private static void mouse(Node target, javafx.event.EventType<MouseEvent> type, double x, double y, double screenX,
            double screenY) {
        Event.fireEvent(target, new MouseEvent(type, x, y, screenX, screenY, MouseButton.PRIMARY, 1, false, false,
                false, false, true, false, false, false, false, false, null));
    }
}
