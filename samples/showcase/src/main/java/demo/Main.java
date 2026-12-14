package demo;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;

public final class Main {
    public static void main(String[] args) {
        Application.launch(Showcase.class, args);
    }

    public static final class Showcase extends Application {
        @Override public void start(Stage stage) throws Exception {
            var loader = new FXMLLoader(Main.class.getResource("Studio.fxml"));
            var scene = new Scene(loader.load(), 1200, 780);
            ThemeMfx.install(scene);
            stage.setTitle("SwaFX Studio");
            stage.setMinWidth(1120);
            stage.setMinHeight(700);
            stage.setScene(scene);
            StudioController studio = loader.getController();
            stage.setOnCloseRequest(event -> studio.close());
            stage.show();
        }
    }
}
