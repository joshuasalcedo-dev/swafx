package io.joshuasalcedo.swafx.ui.dev;

import static org.assertj.core.api.Assertions.assertThat;

import io.joshuasalcedo.swafx.ui.AppConfig;
import io.joshuasalcedo.swafx.ui.ManagedWindow;
import io.joshuasalcedo.swafx.ui.ModernFxApplication;
import java.io.PrintStream;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

/// The developer tools: open in dev mode, the log captures, the tabs show the app.
class DevToolsTest {

    static class DevApp extends ModernFxApplication {
        boolean devOn = true;

        @Override
        protected void configure(AppConfig app) {
            app.name("Dev App").dev(devOn);
            page("home", () -> new Label("home"));
            page("other", () -> new Label("other"));
        }

        @Override
        protected void exit() {
        }
    }

    private DevApp app;

    @BeforeAll
    static void toolkit() throws Exception {
        FxToolkit.registerPrimaryStage();
        Platform.setImplicitExit(false);
    }

    @AfterEach
    void stop() throws Exception {
        if (app != null) {
            fx(() -> {
                app.stop();
                return null;
            });
        }
    }

    private static <T> T fx(Callable<T> work) throws Exception {
        T t = WaitForAsyncUtils.asyncFx(work).get();
        WaitForAsyncUtils.waitForFxEvents();
        return t;
    }

    private DevApp launch(boolean dev) throws Exception {
        DevApp a = new DevApp();
        a.devOn = dev;
        app = a;
        a.init();
        fx(() -> {
            a.start(new Stage());
            a.getPrimaryStage().setX(-4000);
            return null;
        });
        return a;
    }

    private DevToolsMfx tools() throws Exception {
        ManagedWindow w = app.windows().find(ModernFxApplication.DEV_TOOLS).orElseThrow();
        return (DevToolsMfx) fx(() -> w.scene().getRoot().getChildrenUnmodifiable().getFirst());
    }

    @SuppressWarnings("unchecked")
    private <T> T tab(String name) throws Exception {
        DevToolsMfx tools = tools();
        Tab tab = tools.getTabs().getTabs().stream().filter(t -> t.getText().equals(name)).findFirst().orElseThrow();
        return (T) tab.getContent();
    }

    @Test
    void devModeOpensTheToolsAndCapturesTheLog() throws Exception {
        PrintStream before = System.out;
        launch(true);
        assertThat(app.isDevMode()).isTrue();
        assertThat(app.windows().find(ModernFxApplication.DEV_TOOLS)).isPresent();
        assertThat(app.getPrimaryStage().getScene().getAccelerators())
                .containsKey(new KeyCodeCombination(KeyCode.F12));
        assertThat(tools().getTabs().getTabs()).extracting(Tab::getText)
                .containsExactly("State", "Logs", "Memory", "API", "Icons");

        // ModernFX's own lifecycle, a logger of the app's, and the console
        fx(() -> {
            app.navigate("other");
            return null;
        });
        Logger.getLogger("com.example").warning("disk almost full");
        System.out.println("printed line");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> DevLog.get().entries().stream()
                .anyMatch(e -> e.message().equals("printed line")));
        assertThat(DevLog.get().entries()).anySatisfy(e -> {
            assertThat(e.logger()).isEqualTo("io.joshuasalcedo.swafx.ui");
            assertThat(e.message()).isEqualTo("navigate to other");
            assertThat(e.level()).isEqualTo(System.Logger.Level.DEBUG);
        });
        assertThat(DevLog.get().entries()).anySatisfy(e -> {
            assertThat(e.logger()).isEqualTo("com.example");
            assertThat(e.level()).isEqualTo(System.Logger.Level.WARNING);
        });
        assertThat(DevLog.get().entries()).anySatisfy(e -> assertThat(e.logger()).isEqualTo("stdout"));
        LogPanel logs = tab("Logs");
        assertThat(logs.shownEntries()).isNotEmpty();

        // stopping lets go of the console
        fx(() -> {
            app.stop();
            return null;
        });
        assertThat(DevLog.get().isInstalled()).isFalse();
        assertThat(System.out).isSameAs(before);
    }

    @Test
    void theTabsShowTheApp() throws Exception {
        launch(true);
        StatePanel state = tab("State");
        fx(() -> {
            app.navigate("other");
            state.refresh();
            return null;
        });
        assertThat(state.value("App", "Name")).isEqualTo("Dev App");
        assertThat(state.value("Navigation", "Current page")).startsWith("other");
        assertThat(state.value("Navigation", "Pages")).isEqualTo("2");
        assertThat(state.value("Windows", "Managed")).contains(ModernFxApplication.DEV_TOOLS);

        MemoryPanel memory = tab("Memory");
        int before = memory.points();
        fx(() -> {
            memory.refresh();
            return null;
        });
        assertThat(memory.points()).isEqualTo(Math.min(before + 1, MemoryPanel.HISTORY));

        ApiPanel api = tab("API");
        assertThat(fx(() -> api.select("ModernFxApplication"))).isTrue();
        assertThat(api.detailText()).contains("ModernFxApplication", "io.joshuasalcedo.swafx.ui.ModernFxApplication")
                .anyMatch(t -> t.contains("openDevTools()"))
                .anyMatch(t -> t.contains("page(String path, Supplier<Node> view)") || t.contains("page(String"));
        assertThat(fx(() -> api.select("ButtonMfx"))).isTrue();
        assertThat(api.detailText()).anyMatch(t -> t.contains("static ButtonBuilder builder("));

        IconPanel icons = tab("Icons");
        assertThat(icons.shownCount()).isEqualTo(IconPanel.Pack.FEATHER.icons.size());
        fx(() -> {
            icons.search("search");
            return null;
        });
        assertThat(icons.shownCount()).isPositive().isLessThan(10);
        fx(() -> {
            icons.pack(IconPanel.Pack.MATERIAL);
            icons.search("");
            return null;
        });
        assertThat(icons.shownCount()).isEqualTo(IconPanel.LIMIT);
        assertThat(IconPanel.constant(org.kordamp.ikonli.feather.Feather.SEARCH)).isEqualTo("Feather.SEARCH");

        // closing the window stops the ticking
        DevToolsMfx tools = tools();
        assertThat(tools.isTicking()).isTrue();
        fx(() -> {
            app.windows().find(ModernFxApplication.DEV_TOOLS).orElseThrow().close();
            return null;
        });
        assertThat(tools.isTicking()).isFalse();
    }

    @Test
    void outsideDevModeThereAreNoTools() throws Exception {
        launch(false);
        assertThat(app.isDevMode()).isFalse();
        assertThat(app.windows().getWindows()).isEmpty();
        assertThat(app.getPrimaryStage().getScene().getAccelerators())
                .doesNotContainKey(new KeyCodeCombination(KeyCode.F12));
        assertThat(DevLog.get().isInstalled()).isFalse();
        // but they can still be opened
        ManagedWindow w = fx(app::openDevTools);
        assertThat(w.isShowing()).isTrue();
    }

    @Test
    void theIndexListsTheLibrary() {
        assertThat(ApiIndex.packages()).containsKeys("ui", "ui.core.sidebar", "ui.dev", "utils.theme.typography");
        assertThat(ApiIndex.packages().get("ui")).contains("ModernFxApplication", "AppConfig", "LayoutBuilder");
        assertThat(ApiIndex.classes("ui.core.sidebar")).extracting(Class::getSimpleName)
                .contains("SidebarMfx", "SidebarBuilder");
    }
}
