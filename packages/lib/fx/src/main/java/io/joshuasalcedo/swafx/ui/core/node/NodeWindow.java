package io.joshuasalcedo.swafx.ui.core.node;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.ui.core.window.StageResizer;
import io.joshuasalcedo.swafx.utils.state.ContextProvider;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javafx.beans.property.StringProperty;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

/// A window of its own (a [Stage]) holding a [NodeContainer]: components can be added to it, dragged in from other
/// containers, dragged out again. Its title bar is the system's, ModernFX's, or none.
///
/// ```java
/// NodeWindow tools = new NodeWindow("Tools", NodeWindow.Decoration.CUSTOM)
///         .layout(NodeContainer.Layout.VERTICAL)
///         .add(NodeComponent.of("Search", search), NodeComponent.of("Outline", outline))
///         .size(320, 600);
/// tools.show(anyNodeOfTheMainWindow);   // owned by that window, with its theme, fonts and context
/// ```
///
/// A component taken out of its container floats in a NodeWindow of its own with no title bar: its header moves
/// the window, and the window closes when the component leaves it. Windows without the system's frame (CUSTOM,
/// NONE) are resized from their edges, within [#minSize] and [#maxSize]; a floating component's window takes the
/// component's min and max sizes.
@NullMarked
public class NodeWindow {

    /// The window's title bar.
    public enum Decoration {
        /// The system's frame and title bar.
        SYSTEM,
        /// ModernFX's title bar (drag it to move the window), no system frame.
        CUSTOM,
        /// No title bar at all: move it with a component's header.
        NONE
    }

    private final Stage stage = new Stage();
    private final NodeContainer container = new NodeContainer();
    private final Decoration decoration;
    private final VBox root = new VBox();
    private @Nullable Scene source;
    private @Nullable ChangeListener<Boolean> followTheme;
    private @Nullable ChangeListener<ThemeMfx.LookAndFeel> followLookAndFeel;
    private @Nullable StageResizer resizer;
    private double dragX;
    private double dragY;

    public NodeWindow(String title) {
        this(title, Decoration.SYSTEM);
    }

    public NodeWindow(String title, Decoration decoration) {
        this.decoration = Objects.requireNonNull(decoration);
        stage.setTitle(title);
        if (decoration != Decoration.SYSTEM) {
            stage.initStyle(StageStyle.UNDECORATED);
        }
        root.getStyleClass().add("mfx-node-window");
        if (decoration == Decoration.CUSTOM) {
            root.getChildren().add(titleBar());
        }
        VBox.setVgrow(container, Priority.ALWAYS);
        root.getChildren().add(container);
        stage.setScene(new Scene(new StackPane(root), 480, 360));
        stage.getScene().getProperties().put(NodeWindow.class, this);
        stage.setMinWidth(160);
        stage.setMinHeight(80);
        if (decoration != Decoration.SYSTEM) {
            // no system frame to resize by: resize from the edges ourselves
            resizer = StageResizer.install(stage);
        }
        stage.setOnHidden(e -> unfollowTheme());
    }

    /// The floating window a taken-out component goes into, at `x, y` on the screen.
    static NodeWindow floating(NodeComponent component, double x, double y, NodeContainer from) {
        NodeWindow w = new NodeWindow(component.getTitle(), Decoration.NONE);
        w.root.getStyleClass().add("mfx-node-window-floating");
        w.container.setFloatingHost(true);
        w.container.setLayout(NodeContainer.Layout.FILL);
        // as big as it was, or as it wants to be at that width, plus the window's border
        double width = Math.max(200, component.getWidth());
        double height = Math.max(120, Math.max(component.getHeight(), component.prefHeight(width))) + 2;
        width += 2;
        w.container.add(component);
        // the last one out closes it
        w.container.getComponents().addListener((ListChangeListener<NodeComponent>) c -> {
            if (w.container.getComponents().isEmpty()) {
                w.close();
            }
        });
        w.stage.getScene().getRoot().resize(width, height);
        // the panel's limits are the window's, plus its border
        if (component.getMinWidth() >= 0) {
            w.stage.setMinWidth(component.getMinWidth() + 2);
        }
        if (component.getMinHeight() >= 0) {
            w.stage.setMinHeight(component.getMinHeight() + 2);
        }
        if (component.getMaxWidth() >= 0 && component.getMaxWidth() < Double.MAX_VALUE) {
            w.stage.setMaxWidth(component.getMaxWidth() + 2);
        }
        if (component.getMaxHeight() >= 0 && component.getMaxHeight() < Double.MAX_VALUE) {
            w.stage.setMaxHeight(component.getMaxHeight() + 2);
        }
        width = Math.max(w.stage.getMinWidth(), Math.min(width, w.stage.getMaxWidth()));
        height = Math.max(w.stage.getMinHeight(), Math.min(height, w.stage.getMaxHeight()));
        w.stage.setWidth(width);
        w.stage.setHeight(height);
        w.stage.setX(x);
        w.stage.setY(y);
        w.show(from);
        return w;
    }

    private Node titleBar() {
        Label title = new Label();
        title.textProperty().bind(stage.titleProperty());
        title.getStyleClass().add("mfx-app-titlebar-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        FontIcon x = new FontIcon(Feather.X);
        x.setIconSize(14);
        ButtonMfx close = new ButtonMfx("", x).variant(ButtonMfx.Variant.GHOST).size(ButtonMfx.Size.ICON_SM);
        close.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        close.setAccessibleText("Close");
        close.getStyleClass().add("mfx-app-titlebar-close");
        close.setOnAction(e -> close());
        HBox bar = new HBox(title, spacer, close);
        bar.getStyleClass().addAll("mfx-app-titlebar", "mfx-node-window-titlebar");
        bar.setMinHeight(Region.USE_PREF_SIZE);
        bar.addEventHandler(MouseEvent.MOUSE_PRESSED, e -> {
            dragX = e.getScreenX() - stage.getX();
            dragY = e.getScreenY() - stage.getY();
        });
        bar.addEventHandler(MouseEvent.MOUSE_DRAGGED, e -> {
            if (e.getButton() == MouseButton.PRIMARY) {
                stage.setX(e.getScreenX() - dragX);
                stage.setY(e.getScreenY() - dragY);
            }
        });
        return bar;
    }

    // ------------------------------------------------------------------ showing

    /// Shows it on its own, with ModernFX's theme (following the system's light or dark).
    public NodeWindow show() {
        if (source == null && !stage.getScene().getStylesheets().contains(ThemeMfx.stylesheet("tokens.css"))) {
            ThemeMfx.install(stage.getScene());
        }
        stage.show();
        return this;
    }

    /// Shows it owned by the window `anchor` is in, with that window's theme, fonts and context, following its
    /// light or dark from then on.
    public NodeWindow show(Node anchor) {
        Scene scene = anchor.getScene();
        if (scene != null) {
            if (stage.getOwner() == null && scene.getWindow() != null && !stage.isShowing()) {
                stage.initOwner(scene.getWindow());
            }
            adopt(scene, anchor);
        }
        return show();
    }

    /// Hides the window. Its components go back home, or close if they have none.
    public void close() {
        for (NodeComponent c : new ArrayList<>(container.getComponents())) {
            if (c.getHome() != null && c.getHome() != container && c.getHome().isShowing()) {
                c.dock();
            }
        }
        stage.hide();
    }

    /// The look and the context of `from`'s window: its stylesheets, theme mode and fonts, and its context provider.
    private void adopt(Scene from, Node anchor) {
        source = from;
        Scene mine = stage.getScene();
        List<String> sheets = new ArrayList<>(from.getStylesheets());
        try {
            ThemeMfx.install(mine, ThemeMfx.mode(from));
            ThemeMfx.setTypography(mine, ThemeMfx.typography(from));
            ThemeMfx.setLookAndFeel(mine, ThemeMfx.lookAndFeel(from));
            followTheme = (obs, old, dark) -> ThemeMfx.setMode(mine, ThemeMfx.mode(from));
            ThemeMfx.darkProperty(from).addListener(followTheme);
            followLookAndFeel = (obs, old, look) -> ThemeMfx.setLookAndFeel(mine, look);
            ThemeMfx.lookAndFeelProperty(from).addListener(followLookAndFeel);
            // the app's own stylesheets, after the theme's
            for (String s : sheets) {
                if (!mine.getStylesheets().contains(s) && !s.startsWith("data:")) {
                    mine.getStylesheets().add(s);
                }
            }
        } catch (IllegalStateException noThemeThere) {
            mine.getStylesheets().setAll(sheets);
        }
        ContextProvider.attach(mine, ContextProvider.of(anchor));
    }

    private void unfollowTheme() {
        if (source != null && followTheme != null) {
            try {
                ThemeMfx.darkProperty(source).removeListener(followTheme);
            } catch (IllegalStateException e) {
                // the source has no theme any more
            }
        }
        if (source != null && followLookAndFeel != null) {
            try {
                ThemeMfx.lookAndFeelProperty(source).removeListener(followLookAndFeel);
            } catch (IllegalStateException e) {
                // the source has no theme any more
            }
        }
        followTheme = null;
        followLookAndFeel = null;
    }

    // ------------------------------------------------------------------ what's in it

    public NodeWindow add(NodeComponent... components) {
        container.add(components);
        return this;
    }

    public NodeWindow layout(NodeContainer.Layout layout) {
        container.setLayout(layout);
        return this;
    }

    /// The content's size.
    public NodeWindow size(double width, double height) {
        stage.setWidth(width);
        stage.setHeight(height);
        return this;
    }

    /// The smallest the window can be made. Default 160×80.
    public NodeWindow minSize(double width, double height) {
        stage.setMinWidth(width);
        stage.setMinHeight(height);
        return this;
    }

    /// The largest the window can be made.
    public NodeWindow maxSize(double width, double height) {
        stage.setMaxWidth(width);
        stage.setMaxHeight(height);
        return this;
    }

    /// Whether the window can be resized (from its edges for CUSTOM and NONE, by the system for SYSTEM).
    public NodeWindow resizable(boolean value) {
        stage.setResizable(value);
        return this;
    }

    /// The edge resizing of a CUSTOM or NONE window; null for SYSTEM, which the system resizes.
    public @Nullable StageResizer getResizer() {
        return resizer;
    }

    public NodeWindow owner(Window owner) {
        stage.initOwner(owner);
        return this;
    }

    public NodeWindow title(String title) {
        stage.setTitle(title);
        return this;
    }

    public StringProperty titleProperty() {
        return stage.titleProperty();
    }

    /// The container holding its components: its layout and properties.
    public NodeContainer getContainer() {
        return container;
    }

    /// The window itself, for anything else.
    public Stage getStage() {
        return stage;
    }

    public Decoration getDecoration() {
        return decoration;
    }

    public boolean isShowing() {
        return stage.isShowing();
    }

    /// The NodeWindow a node is in, if any.
    public static @Nullable NodeWindow of(Node node) {
        Scene scene = node.getScene();
        return scene == null ? null : (NodeWindow) scene.getProperties().get(NodeWindow.class);
    }

}
