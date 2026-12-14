package io.joshuasalcedo.swafx.ui;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.ui.core.window.StageResizer;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.Screen;
import javafx.stage.Stage;
import org.jspecify.annotations.NullMarked;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

/// The custom title bar of an undecorated window ([AppConfig#titleBar(boolean)]): logo, title, and minimize,
/// maximize/restore and close. Drag it to move the window, double-click it to maximize. Close goes through the
/// stage's close request, so the window's close policy applies as with the system's button.
///
/// Maximizing fills the screen's visual bounds (the task bar stays visible) and remembers the bounds to restore;
/// [Stage#maximizedProperty()] isn't used, as an undecorated maximized stage covers the task bar on Windows.
@NullMarked
final class TitleBar extends HBox {

    static final String STYLE_CLASS = "mfx-app-titlebar";
    private static final String RESTORE = TitleBar.class.getName() + ".restore";

    private final Stage stage;
    private final ButtonMfx maximize;
    private double dragX;
    private double dragY;

    TitleBar(Stage stage, Node logo) {
        this.stage = stage;
        getStyleClass().add(STYLE_CLASS);
        Label title = new Label();
        title.getStyleClass().add("mfx-app-titlebar-title");
        title.textProperty().bind(stage.titleProperty());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        ButtonMfx minimize = button(Feather.MINUS, "Minimize");
        minimize.setOnAction(e -> stage.setIconified(true));
        maximize = button(Feather.SQUARE, "Maximize");
        maximize.setOnAction(e -> toggleMaximized(stage));
        maximize.setVisible(stage.isResizable());
        maximize.managedProperty().bind(maximize.visibleProperty());
        stage.resizableProperty().addListener((obs, old, now) -> maximize.setVisible(now));
        ButtonMfx close = button(Feather.X, "Close");
        close.getStyleClass().add("mfx-app-titlebar-close");
        close.setOnAction(e -> ManagedWindow.Windows.requestClose(stage));
        getChildren().addAll(logo, title, spacer, minimize, maximize, close);
        setMinHeight(Region.USE_PREF_SIZE);

        addEventHandler(MouseEvent.MOUSE_PRESSED, e -> {
            dragX = e.getScreenX() - stage.getX();
            dragY = e.getScreenY() - stage.getY();
        });
        addEventHandler(MouseEvent.MOUSE_DRAGGED, e -> {
            if (e.getButton() != MouseButton.PRIMARY || isButton(e)) {
                return;
            }
            if (isMaximized(stage)) {
                // dragging a maximized window restores it under the pointer
                double ratio = dragX / stage.getWidth();
                toggleMaximized(stage);
                dragX = stage.getWidth() * ratio;
            }
            stage.setX(e.getScreenX() - dragX);
            stage.setY(e.getScreenY() - dragY);
        });
        addEventHandler(MouseEvent.MOUSE_CLICKED, e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !isButton(e) && stage.isResizable()) {
                toggleMaximized(stage);
            }
        });
    }

    private static boolean isButton(MouseEvent e) {
        for (Node n = e.getPickResult().getIntersectedNode(); n != null; n = n.getParent()) {
            if (n instanceof ButtonMfx) {
                return true;
            }
        }
        return false;
    }

    private static ButtonMfx button(Feather icon, String name) {
        FontIcon i = new FontIcon(icon);
        i.setIconSize(14);
        ButtonMfx b = new ButtonMfx("", i).variant(ButtonMfx.Variant.GHOST).size(ButtonMfx.Size.ICON_SM);
        b.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        b.setAccessibleText(name);
        b.setFocusTraversable(false);
        b.getStyleClass().add("mfx-app-titlebar-button");
        return b;
    }

    static boolean isMaximized(Stage stage) {
        return stage.getProperties().get(RESTORE) != null;
    }

    /// Maximizes to the visual bounds of the screen the window is on, or restores the bounds it had.
    static void toggleMaximized(Stage stage) {
        if (stage.getProperties().remove(RESTORE) instanceof Rectangle2D before) {
            stage.setX(before.getMinX());
            stage.setY(before.getMinY());
            stage.setWidth(before.getWidth());
            stage.setHeight(before.getHeight());
        } else {
            stage.getProperties().put(RESTORE, new Rectangle2D(stage.getX(), stage.getY(), stage.getWidth(),
                    stage.getHeight()));
            Rectangle2D area = screenOf(stage).getVisualBounds();
            stage.setX(area.getMinX());
            stage.setY(area.getMinY());
            stage.setWidth(area.getWidth());
            stage.setHeight(area.getHeight());
        }
        if (stage.getScene() != null && stage.getScene().lookup("." + STYLE_CLASS) instanceof TitleBar bar) {
            FontIcon icon = new FontIcon(isMaximized(stage) ? Feather.COPY : Feather.SQUARE);
            icon.setIconSize(14);
            bar.maximize.setGraphic(icon);
            bar.maximize.setAccessibleText(isMaximized(stage) ? "Restore" : "Maximize");
        }
    }

    private static Screen screenOf(Stage stage) {
        var screens = Screen.getScreensForRectangle(stage.getX(), stage.getY(), Math.max(1, stage.getWidth()),
                Math.max(1, stage.getHeight()));
        return screens.isEmpty() ? Screen.getPrimary() : screens.getFirst();
    }

    // ------------------------------------------------------------------ resizing from the edges

    /// Lets the user resize an undecorated stage by dragging its edges and corners, within its min and max size,
    /// except while maximized.
    static void installResizer(Scene scene, Stage stage) {
        StageResizer.install(stage).when(() -> !isMaximized(stage));
    }
}
