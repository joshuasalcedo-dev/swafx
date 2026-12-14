package io.joshuasalcedo.swafx.ui;

import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import org.jspecify.annotations.NullMarked;

/// A window opened by [WindowManager#open(WindowSpec)]. It leaves the registry when it closes, however it closes.
/// For anything specialised, use its [#stage()] directly.
@NullMarked
public final class ManagedWindow {

    private final String id;
    private final WindowSpec spec;
    private final Stage stage;

    ManagedWindow(String id, WindowSpec spec, Stage stage) {
        this.id = id;
        this.spec = spec;
        this.stage = stage;
    }

    /// Unique among the app's windows: the key and a number, `document#3`.
    public String id() {
        return id;
    }

    /// The spec's key: `settings`, `document`.
    public String key() {
        return spec.key();
    }

    public WindowSpec spec() {
        return spec;
    }

    public Stage stage() {
        return stage;
    }

    public Scene scene() {
        return stage.getScene();
    }

    public boolean isShowing() {
        return stage.isShowing();
    }

    /// Brings the window to the front (restoring it if minimized) and gives it the focus.
    public void focus() {
        if (stage.isIconified()) {
            stage.setIconified(false);
        }
        stage.show();
        stage.toFront();
        stage.requestFocus();
    }

    /// Closes the window if its [WindowSpec#onCloseRequest] agrees. Returns whether it closed.
    public boolean requestClose() {
        return Windows.requestClose(stage);
    }

    /// Closes the window without asking.
    public void close() {
        stage.close();
    }

    boolean allowsClose() {
        return spec.getOnCloseRequest().test(this);
    }

    @Override
    public String toString() {
        return "ManagedWindow[" + id + "]";
    }

    /// Window helpers shared by the title bar, managed windows and the primary window.
    static final class Windows {

        private Windows() {
        }

        /// What the system close button does: fires the stage's close request; closes it if nothing consumed it.
        static boolean requestClose(Stage stage) {
            if (!stage.isShowing()) {
                return true;
            }
            WindowEvent request = new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST);
            var handler = stage.getOnCloseRequest();
            if (handler != null) {
                handler.handle(request);
            }
            if (request.isConsumed()) {
                return false;
            }
            stage.close();
            return true;
        }
    }
}
