package io.joshuasalcedo.swafx.ui.dev;

import io.joshuasalcedo.swafx.ui.AppConfig;
import io.joshuasalcedo.swafx.ui.ManagedWindow;
import io.joshuasalcedo.swafx.ui.ModernFxApplication;
import io.joshuasalcedo.swafx.ui.Route;
import io.joshuasalcedo.swafx.ui.core.scrollarea.ScrollAreaMfx;
import io.joshuasalcedo.swafx.utils.tailwind.Tw;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.jspecify.annotations.NullMarked;

/// The State tab: the app, its config, its page and windows, the theme, the JVM.
@NullMarked
final class StatePanel extends ScrollAreaMfx {

    private final ModernFxApplication app;
    private final VBox sections = new VBox();
    private final long started = System.nanoTime();
    private final Map<String, Label> values = new LinkedHashMap<>();

    StatePanel(ModernFxApplication app) {
        super(new VBox());
        this.app = app;
        setContent(sections);
        Tw.set(sections, "p-4 gap-6");
        getStyleClass().add("mfx-devtools-state");
        refresh();
    }

    /// The facts, by section.
    private Map<String, Map<String, String>> facts() {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        AppConfig c = app.config();
        Map<String, String> appFacts = new LinkedHashMap<>();
        appFacts.put("Class", app.getClass().getName());
        appFacts.put("Name", c.getName());
        appFacts.put("Version", c.getVersion() == null ? "—" : c.getVersion());
        appFacts.put("Layout", c.getLayout() == null ? "default" : c.getLayout().name());
        appFacts.put("Content", c.getContentLayout().name());
        appFacts.put("Quitting", String.valueOf(app.isQuitting()));
        appFacts.put("Uptime", uptime());
        out.put("App", appFacts);

        Map<String, String> nav = new LinkedHashMap<>();
        Route current = app.getCurrentRoute();
        nav.put("Current page", current == null ? "—" : current.id() + " (" + current.label() + ")");
        List<Route> routes = app.getRoutes();
        nav.put("Pages", String.valueOf(routes.stream().filter(Route::isPage).count()));
        nav.put("Groups", String.valueOf(routes.stream().filter(r -> !r.isPage()).count()));
        nav.put("Pages opened", String.valueOf(routes.stream().filter(r -> r.content() != null).count()));
        out.put("Navigation", nav);

        Map<String, String> context = new LinkedHashMap<>();
        context.put("App provides", describe(app.context().provided()));
        var global = app.context().parent();
        context.put("Global provides", global == null ? "nothing" : describe(global.provided()));
        out.put("Context", context);

        Map<String, String> windows = new LinkedHashMap<>();
        Stage primary = app.getPrimaryStage();
        if (primary != null) {
            windows.put("Primary", String.format("%.0f×%.0f at %.0f,%.0f%s%s", primary.getWidth(), primary.getHeight(),
                    primary.getX(), primary.getY(), primary.isShowing() ? "" : ", hidden",
                    primary.isFocused() ? ", focused" : ""));
        }
        List<ManagedWindow> open = new ArrayList<>(app.windows().getWindows());
        windows.put("Managed", open.isEmpty() ? "none"
                : open.stream().map(ManagedWindow::id).collect(Collectors.joining(", ")));
        out.put("Windows", windows);

        Map<String, String> theme = new LinkedHashMap<>();
        theme.put("Theming", c.isTheme() ? "on" : "off");
        theme.put("Mode", app.getThemeMode().name() + (app.darkProperty().get() ? " (dark)" : " (light)"));
        theme.put("Typography", c.getTypography().sans() + " / " + c.getTypography().mono());
        theme.put("Selector", c.getThemeSelector().name());
        out.put("Theme", theme);

        Map<String, String> jvm = new LinkedHashMap<>();
        jvm.put("Java", System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")");
        jvm.put("JavaFX", String.valueOf(System.getProperty("javafx.runtime.version")));
        jvm.put("OS", System.getProperty("os.name") + " " + System.getProperty("os.version") + " "
                + System.getProperty("os.arch"));
        jvm.put("Modular", app.getClass().getModule().isNamed() ? "yes (" + app.getClass().getModule().getName() + ")"
                : "no (class path)");
        jvm.put("Theme of primary", primary != null && primary.getScene() != null
                ? ThemeMfx.typography(primary.getScene()).toString() : "—");
        out.put("JVM", jvm);
        return out;
    }

    /// `name = value`, one per line, or "nothing".
    private static String describe(Map<String, ? extends @org.jspecify.annotations.Nullable Object> values) {
        if (values.isEmpty()) {
            return "nothing";
        }
        return values.entrySet().stream().map(e -> e.getKey() + " = " + e.getValue())
                .collect(Collectors.joining("\n"));
    }

    private String uptime() {
        Duration d = Duration.ofNanos(System.nanoTime() - started);
        return String.format("%d:%02d:%02d (these tools)", d.toHours(), d.toMinutesPart(), d.toSecondsPart());
    }

    void refresh() {
        Map<String, Map<String, String>> facts = facts();
        if (values.isEmpty()) {
            build(facts);
        }
        facts.forEach((section, rows) -> rows.forEach((key, value) -> {
            Label label = values.get(section + "/" + key);
            if (label != null) {
                label.setText(value);
            }
        }));
    }

    private void build(Map<String, Map<String, String>> facts) {
        facts.forEach((section, rows) -> {
            GridPane grid = new GridPane();
            Tw.set(grid, "gap-x-6 gap-y-1");
            int row = 0;
            for (String key : rows.keySet()) {
                Label name = Tw.set(new Label(key), "text-sm text-muted-foreground");
                name.setMinWidth(140);
                Label value = Tw.set(new Label(), "text-sm font-mono text-foreground");
                value.setWrapText(true);
                values.put(section + "/" + key, value);
                grid.addRow(row++, name, value);
            }
            VBox box = new VBox(Tw.set(new Label(section), "text-sm font-semibold text-foreground"), grid);
            Tw.set(box, "gap-2");
            sections.getChildren().add(box);
        });
    }

    /// The value shown for `section/key`, for tests.
    String value(String section, String key) {
        Label l = values.get(section + "/" + key);
        return l == null ? "" : l.getText();
    }
}
