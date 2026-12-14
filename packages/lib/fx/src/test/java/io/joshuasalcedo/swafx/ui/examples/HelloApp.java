package io.joshuasalcedo.swafx.ui.examples;

import io.joshuasalcedo.swafx.ui.AppConfig;
import io.joshuasalcedo.swafx.ui.ModernFxApplication;
import javafx.scene.control.Label;

/// The smallest ModernFX app: a title and a view. Native decorations, the system's light or dark theme, Quit on
/// Ctrl+Q and on the close button.
public class HelloApp extends ModernFxApplication {

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    protected void configure(AppConfig app) {
        app.title("Hello").content(new Label("Hello, world"));
    }
}
