package io.joshuasalcedo.swafx;

import java.nio.file.Files;
import java.nio.file.Path;
import javafx.application.Platform;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.ui.core.input.InputMfx;
import io.joshuasalcedo.swafx.ui.core.popover.PopoverMfx;
import io.joshuasalcedo.swafx.ui.core.webview.WebviewPaneMfx;
import io.joshuasalcedo.swafx.utils.tailwind.Tw;

/// The showcase's ui.core.webview page: a [WebviewPaneMfx] in a resizable split, inside a scroll container, with
/// buttons for the URL, the HTML and eval. Without Windows, swaswa-webview or the native library
/// (`-Dswaswa.webview.library.path=...`, which `mvn exec:java` sets) the pane is a placeholder that says why.
@NullMarked
final class WebviewDemo {

    /// The system property naming the native library file (swaswa_webview.dll from `cargo build -p swaswa-webview-dylib`).
    static final String LIBRARY = "swaswa.webview.library.path";

    private static final String SAMPLE = """
            <!doctype html><html><body style="font-family:system-ui;margin:24px;background:#f4f4f5">
            <h2>Hello from WebView2</h2>
            <p>This page is a native window over the JavaFX pane. Resize the split, scroll the box, open the popover.</p>
            <p id="clicks">Clicks: 0</p>
            <button onclick="document.getElementById('clicks').textContent = 'Clicks: ' + (++window.n || (window.n = 1))">
              Click me</button>
            </body></html>""";

    /// One pane for the page, kept across visits: leaving the page detaches it (its view hides), coming back
    /// shows it again.
    private static @Nullable WebviewPaneMfx shared;
    private static final StackPane HOLDER = new StackPane();
    private static @Nullable Label state;

    private WebviewDemo() {
    }

    static Node page() {
        WebviewPaneMfx pane = pane();
        HOLDER.getChildren().setAll(pane);
        HOLDER.setMinSize(160, 120);

        if (state == null) {
            Label s = Tw.set(new Label(), "text-sm text-muted-foreground");
            state = s;
            HOLDER.getChildren().addListener((javafx.collections.ListChangeListener<Node>) c -> follow(s));
        }
        Label stateLine = state;
        Label result = Tw.set(new Label(), "text-sm font-mono");

        InputMfx url = new InputMfx("https://example.com");
        url.setText("https://example.com");
        Tw.set(url, "w-[280px]");
        ButtonMfx go = new ButtonMfx("Open URL");
        go.setOnAction(e -> withPane(p -> p.setUrl(url.getText())));
        ButtonMfx html = new ButtonMfx("Load HTML").variant(ButtonMfx.Variant.OUTLINE);
        html.setOnAction(e -> withPane(p -> p.setHtml(SAMPLE)));
        InputMfx script = new InputMfx("document.title");
        script.setText("document.title");
        Tw.set(script, "w-[200px]");
        ButtonMfx eval = new ButtonMfx("Eval").variant(ButtonMfx.Variant.OUTLINE);
        eval.setOnAction(e -> withPane(p -> p.eval(script.getText()).whenComplete((value, error) ->
                result.setText(error != null ? "failed: " + error.getClass().getSimpleName() : "= " + value))));
        ButtonMfx reload = new ButtonMfx("Reload").variant(ButtonMfx.Variant.GHOST);
        reload.setOnAction(e -> withPane(WebviewPaneMfx::reload));
        PopoverMfx popover = new PopoverMfx(Tw.set(new Label("A popover over the page hides it while it shows."),
                "text-sm p-2"));
        ButtonMfx pop = new ButtonMfx("Popover").variant(ButtonMfx.Variant.GHOST);
        pop.setOnAction(e -> popover.showBelow(pop));

        FlowPane controls = new FlowPane(url, go, html, script, eval, reload, pop);
        Tw.set(controls, "gap-2 items-center");

        Label side = Tw.set(new Label("Drag the divider: the page follows the pane. Scroll this box until the page "
                + "leaves the view: it hides, then comes back."), "text-sm text-muted-foreground p-4");
        side.setWrapText(true);
        SplitPane split = new SplitPane(HOLDER, side);
        split.setOrientation(Orientation.HORIZONTAL);
        split.setDividerPositions(0.7);
        split.setPrefHeight(360);
        split.setMinHeight(360);

        Region above = filler(220, "Scroll down: the page is below.");
        Region below = filler(520, "The page is above.");
        VBox content = new VBox(above, split, below);
        Tw.set(content, "gap-4 p-2");
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(460);
        scroll.setMinHeight(300);
        VBox.setVgrow(scroll, Priority.ALWAYS);

        Label hint = Tw.set(new Label(hint()), "text-sm text-muted-foreground");
        hint.setWrapText(true);
        hint.setVisible(!hint.getText().isEmpty());
        hint.setManaged(hint.isVisible());
        VBox page = new VBox(controls, hint, new VBox(stateLine, result), scroll);
        Tw.set(page, "gap-3");
        follow(stateLine);
        return page;
    }

    private static void withPane(java.util.function.Consumer<WebviewPaneMfx> action) {
        if (!HOLDER.getChildren().isEmpty() && HOLDER.getChildren().getFirst() instanceof WebviewPaneMfx p) {
            action.accept(p);
        }
    }

    /// The state line follows whichever pane the holder has now.
    private static void follow(Label state) {
        state.textProperty().unbind();
        if (!HOLDER.getChildren().isEmpty() && HOLDER.getChildren().getFirst() instanceof WebviewPaneMfx p) {
            state.textProperty().bind(p.stateProperty().asString("State: %s"));
        } else {
            state.setText("State: no pane");
        }
    }

    /// How to get a real page, when this process can't show one.
    private static String hint() {
        if (!WebviewPaneMfx.available()) {
            return "Needs Windows and swaswa-webview on the class path.";
        }
        String property = System.getProperty(LIBRARY);
        if (property == null || property.isBlank() || !Files.isRegularFile(Path.of(property))) {
            return "No native library: run `cargo build -p swaswa-webview-dylib` from the repository root, then "
                    + "`mvn compile exec:java` (it sets -D" + LIBRARY + " to rust-target/debug/swaswa_webview.dll).";
        }
        return "";
    }

    /// The shared pane once the runtime runs; until then (or without one) a placeholder saying why.
    private static WebviewPaneMfx pane() {
        if (shared != null) {
            return shared;
        }
        if (!WebviewPaneMfx.available()) {
            return new WebviewPaneMfx();
        }
        String property = System.getProperty(LIBRARY);
        if (property == null || property.isBlank() || !Files.isRegularFile(Path.of(property))) {
            return new WebviewPaneMfx();
        }
        ShowcaseWebview.pane(Path.of(property), ready -> {
            ready.setHtml(SAMPLE);
            shared = ready;
            Platform.runLater(() -> HOLDER.getChildren().setAll(ready));
        }, why -> HOLDER.getChildren().setAll(Tw.set(new Label(why), "text-sm text-destructive p-4")));
        return new WebviewPaneMfx();
    }

    private static Region filler(double height, String text) {
        Label label = Tw.set(new Label(text), "text-sm text-muted-foreground");
        StackPane box = new StackPane(label);
        box.setMinHeight(height);
        box.setPrefHeight(height);
        Tw.set(box, "bg-muted rounded-md");
        return box;
    }
}
