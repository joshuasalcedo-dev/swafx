package io.joshuasalcedo.swafx;

import java.io.IOException;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;

/// A small, standalone form. No native WebView runtime is needed.
public final class FxmlDemo extends Application {
    @Override
    public void start(Stage stage) throws IOException {
        var loader = new FXMLLoader(FxmlDemo.class.getResource("greeting.fxml"));
        var scene = new Scene(loader.load(), 440, 260);
        ThemeMfx.install(scene);
        stage.setTitle("SwaFX · FXML");
        stage.setScene(scene);
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
