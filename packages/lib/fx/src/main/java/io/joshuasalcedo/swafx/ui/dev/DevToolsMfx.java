package io.joshuasalcedo.swafx.ui.dev;

import io.joshuasalcedo.swafx.ui.ModernFxApplication;
import io.joshuasalcedo.swafx.ui.core.tab.TabsMfx;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.Scene;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.Duration;
import org.jspecify.annotations.NullMarked;

/// The developer tools: the app's state, its log, its memory, ModernFX's API and its icons, in tabs. A
/// [ModernFxApplication] in dev mode opens them in their own window ([ModernFxApplication#openDevTools()], F12);
/// they're a node, so they can go anywhere else too.
///
/// The State and Memory tabs refresh every second while the tools are showing in a window.
@NullMarked
public class DevToolsMfx extends VBox {

    /// The style class every DevToolsMfx has.
    public static final String STYLE_CLASS = "mfx-devtools";

    private final StatePanel state;
    private final MemoryPanel memory;
    private final TabsMfx tabs;
    private final Timeline ticker;

    public DevToolsMfx(ModernFxApplication app) {
        getStyleClass().add(STYLE_CLASS);
        state = new StatePanel(app);
        memory = new MemoryPanel();
        tabs = new TabsMfx()
                .tab("State", state)
                .tab("Logs", new LogPanel(DevLog.get()))
                .tab("Memory", memory)
                .tab("API", new ApiPanel())
                .tab("Icons", new IconPanel());
        VBox.setVgrow(tabs, Priority.ALWAYS);
        getChildren().add(tabs);
        ticker = new Timeline(new KeyFrame(Duration.seconds(1), e -> refresh()));
        ticker.setCycleCount(Timeline.INDEFINITE);
        // tick only while showing: a closed window lets the tools go
        sceneProperty().flatMap(Scene::windowProperty).flatMap(Window::showingProperty).orElse(false)
                .subscribe(showing -> {
                    if (showing) {
                        refresh();
                        ticker.play();
                    } else {
                        ticker.stop();
                    }
                });
    }

    /// Reads the state and the memory again.
    public void refresh() {
        state.refresh();
        memory.refresh();
    }

    /// The tabs: State, Logs, Memory, API, Icons.
    public TabsMfx getTabs() {
        return tabs;
    }

    boolean isTicking() {
        return ticker.getStatus() == javafx.animation.Animation.Status.RUNNING;
    }
}
