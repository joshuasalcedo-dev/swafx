package io.joshuasalcedo.swafx.ui.core.node;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.ui.core.tooltip.TooltipMfx;
import java.util.Objects;
import java.util.function.Supplier;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

/// Anything, wrapped as a panel that a [NodeContainer] holds: a header (its title, a button to take it out of its
/// container or put it back, and one to close it) over its content.
///
/// Drag the header to move it: inside its container it moves (FREE layout) or takes another place (the other
/// layouts); over another container that accepts drops it goes there; dropped outside every container, it floats
/// in a window of its own ([#detach()]). A floating component remembers its home, the container it was in, and goes
/// back there ([#dock()]) with its return button or when dragged back over it.
///
/// ```java
/// NodeComponent search = NodeComponent.of("Search", new InputMfx("Find..."));
/// NodeComponent chart = NodeComponent.from("Sales", salesChart);           // any JavaFX node
/// NodeComponent legacy = NodeComponent.from("Legacy", new JTable(model));  // a Swing component (needs javafx.swing)
/// container.add(search, chart, legacy);
/// ```
@NullMarked
@javafx.beans.DefaultProperty("content")
public class NodeComponent extends VBox {

    /// The style class every NodeComponent has.
    public static final String STYLE_CLASS = "mfx-node-component";

    /// Where the component is.
    public enum State {
        /// In no container yet.
        LOOSE,
        /// In a container.
        DOCKED,
        /// In a floating window of its own.
        FLOATING,
        /// Closed: in nothing, and stays out.
        CLOSED
    }

    private final StringProperty title = new SimpleStringProperty(this, "title", "");
    private final BooleanProperty closable = new SimpleBooleanProperty(this, "closable", true);
    private final BooleanProperty detachable = new SimpleBooleanProperty(this, "detachable", true);
    private final BooleanProperty headerVisible = new SimpleBooleanProperty(this, "headerVisible", true);
    private final ReadOnlyObjectWrapper<@Nullable NodeContainer> container = new ReadOnlyObjectWrapper<>(this, "container");
    private final ReadOnlyObjectWrapper<State> state = new ReadOnlyObjectWrapper<>(this, "state", State.LOOSE);
    private final HBox header = new HBox();
    private final StackPane body = new StackPane();
    private final ButtonMfx move = button(Feather.EXTERNAL_LINK, "Take out");
    private final ButtonMfx close = button(Feather.X, "Close");
    private final javafx.beans.property.ObjectProperty<@Nullable Node> content =
            new javafx.beans.property.SimpleObjectProperty<>(this, "content");
    private @Nullable Runnable onClose;

    /// Where it goes back to: the container it was last docked in, its place there, its position (FREE).
    @Nullable NodeContainer home;
    int homeIndex;
    double freeX = Double.NaN;
    double freeY = Double.NaN;

    public NodeComponent(String title, Node content) {
        this();
        setTitle(title);
        setContent(Objects.requireNonNull(content, "content"));
    }

    public NodeComponent() {
        getStyleClass().add(STYLE_CLASS);
        Label name = new Label();
        name.getStyleClass().add("mfx-node-component-title");
        name.textProperty().bind(this.title);
        name.setMinWidth(0);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        header.getStyleClass().add("mfx-node-component-header");
        header.getChildren().addAll(name, spacer, move, close);
        header.visibleProperty().bind(headerVisible);
        header.managedProperty().bind(headerVisible);
        header.setMinHeight(Region.USE_PREF_SIZE);
        body.getStyleClass().add("mfx-node-component-body");
        content.addListener((obs, old, value) -> {
            if (value == null) body.getChildren().clear();
            else body.getChildren().setAll(value);
        });
        VBox.setVgrow(body, Priority.ALWAYS);
        getChildren().addAll(header, body);

        move.setOnAction(e -> {
            if (getState() == State.FLOATING) {
                dock();
            } else {
                detach();
            }
        });
        close.setOnAction(e -> close());
        for (var p : new javafx.beans.Observable[] {closable, detachable, state, container}) {
            p.addListener(o -> refreshButtons());
        }
        refreshButtons();
        header.setFocusTraversable(true);
        header.accessibleTextProperty().bind(this.title.concat(" panel"));
        header.addEventHandler(KeyEvent.KEY_PRESSED, this::key);
        NodeDrag.install(this, header);
    }

    // ------------------------------------------------------------------ the keyboard

    /// The keys, while the header has the focus (Tab to it, or click it):
    ///
    /// - Alt+arrows: an earlier or later place (a row up or down in a grid); in a FREE container, 10px that way
    ///   (Alt+Shift+arrows: 1px); floating, the window moves.
    /// - Alt+Enter: take it out, or put it back.
    /// - Delete: close it.
    /// - Escape: cancel a drag (with the mouse) halfway.
    private void key(KeyEvent e) {
        NodeContainer c = getContainer();
        KeyCode code = e.getCode();
        boolean arrow = code == KeyCode.UP || code == KeyCode.DOWN || code == KeyCode.LEFT || code == KeyCode.RIGHT;
        if (e.isAltDown() && arrow) {
            e.consume();
            double step = e.isShiftDown() ? 1 : 10;
            double dx = code == KeyCode.LEFT ? -step : code == KeyCode.RIGHT ? step : 0;
            double dy = code == KeyCode.UP ? -step : code == KeyCode.DOWN ? step : 0;
            if (getState() == State.FLOATING && getScene() != null) {
                var w = getScene().getWindow();
                w.setX(w.getX() + dx);
                w.setY(w.getY() + dy);
            } else if (c != null && c.isDraggable()) {
                if (c.getLayout() == NodeContainer.Layout.FREE) {
                    freeX = (Double.isNaN(freeX) ? 0 : freeX) + dx;
                    freeY = (Double.isNaN(freeY) ? 0 : freeY) + dy;
                    c.requestLayout();
                } else {
                    boolean back = code == KeyCode.UP || code == KeyCode.LEFT;
                    boolean rows = c.getLayout() == NodeContainer.Layout.GRID
                            && (code == KeyCode.UP || code == KeyCode.DOWN);
                    int by = rows ? Math.max(1, c.columnsProperty().get()) : 1;
                    c.move(this, back ? -by : by);
                    header.requestFocus();
                }
            }
        } else if (e.isAltDown() && code == KeyCode.ENTER) {
            e.consume();
            if (getState() == State.FLOATING) {
                dock();
            } else {
                detach();
            }
            header.requestFocus();
        } else if (code == KeyCode.DELETE && close.isVisible()) {
            e.consume();
            close();
        }
    }

    // ------------------------------------------------------------------ size

    /// Its preferred size: in a FREE container, its size; in a floating window, the window's first size.
    public NodeComponent size(double width, double height) {
        setPrefSize(width, height);
        return this;
    }

    /// The smallest it may be made: the containers keep it at least this big, and its floating window too.
    public NodeComponent minSize(double width, double height) {
        setMinSize(width, height);
        return this;
    }

    /// The biggest it may be made: in a column it's no wider than this, and its floating window no bigger.
    public NodeComponent maxSize(double width, double height) {
        setMaxSize(width, height);
        return this;
    }

    // ------------------------------------------------------------------ making one

    /// Wraps a JavaFX node, with no title.
    public static NodeComponent of(Node content) {
        return new NodeComponent("", content);
    }

    /// Wraps a JavaFX node.
    public static NodeComponent of(String title, Node content) {
        return new NodeComponent(title, content);
    }

    /// Wraps anything that can be shown: a JavaFX [Node]; a Swing `JComponent` (in a `SwingNode`: the app needs
    /// `javafx.swing` and `java.desktop`); an [Image]; a [Supplier] of any of these; anything else as its text.
    public static NodeComponent from(String title, Object anything) {
        return new NodeComponent(title, toNode(anything));
    }

    static Node toNode(Object anything) {
        Objects.requireNonNull(anything, "anything");
        if (anything instanceof Node node) {
            return node;
        }
        if (anything instanceof Image image) {
            ImageView view = new ImageView(image);
            view.setPreserveRatio(true);
            return view;
        }
        if (anything instanceof Supplier<?> supplier) {
            return toNode(Objects.requireNonNull(supplier.get(), "the supplier gave null"));
        }
        if (isSwing(anything.getClass())) {
            return SwingComponents.wrap(anything);
        }
        Label text = new Label(String.valueOf(anything));
        text.setWrapText(true);
        return text;
    }

    /// Whether the class is a Swing component, without loading Swing when it isn't one.
    private static boolean isSwing(Class<?> type) {
        for (Class<?> t = type; t != null; t = t.getSuperclass()) {
            if (t.getName().equals("javax.swing.JComponent")) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ moving it

    /// Takes it out of its container into a floating window of its own, where it is now on screen. Does nothing if
    /// it's not docked, or it or its container isn't detachable.
    public void detach() {
        NodeContainer c = getContainer();
        if (getState() != State.DOCKED || c == null || !isDetachable() || !c.isDetachable()) {
            return;
        }
        Point2D at = localToScreen(0, 0);
        NodeWindow.floating(this, at == null ? 100 : at.getX(), at == null ? 100 : at.getY(), c);
    }

    /// Puts it back in its home, the container it was last docked in, at its place there. Does nothing if it's in
    /// its home already or the home is gone (not in a showing window).
    public void dock() {
        NodeContainer h = home;
        if (h == null || h == getContainer() || !h.isShowing()) {
            return;
        }
        h.insert(this, Math.min(homeIndex, h.getComponents().size()), freeX, freeY);
    }

    /// Closes it: out of its container (a floating window it was alone in closes too), and calls `onClose`.
    public void close() {
        NodeContainer c = getContainer();
        if (c != null) {
            c.getComponents().remove(this);
        }
        state.set(State.CLOSED);
        if (onClose != null) {
            onClose.run();
        }
    }

    void placed(@Nullable NodeContainer in) {
        container.set(in);
        if (in == null) {
            if (getState() != State.CLOSED) {
                state.set(State.LOOSE);
            }
        } else if (in.isFloatingHost()) {
            state.set(State.FLOATING);
        } else {
            state.set(State.DOCKED);
            home = in;
            homeIndex = in.getComponents().indexOf(this);
        }
        // the container's rules may have changed even when the state didn't
        refreshButtons();
    }

    private void refreshButtons() {
        NodeContainer c = getContainer();
        boolean floating = getState() == State.FLOATING;
        move.setVisible(floating ? home != null : getState() == State.DOCKED && isDetachable() && c != null
                && c.isDetachable());
        move.setManaged(move.isVisible());
        FontIcon icon = new FontIcon(floating ? Feather.CORNER_DOWN_LEFT : Feather.EXTERNAL_LINK);
        icon.setIconSize(14);
        move.setGraphic(icon);
        move.setAccessibleText(floating ? "Put back" : "Take out");
        close.setVisible(isClosable() && (c == null || c.isClosable() || floating));
        close.setManaged(close.isVisible());
    }

    private static ButtonMfx button(Feather icon, String name) {
        FontIcon i = new FontIcon(icon);
        i.setIconSize(14);
        ButtonMfx b = new ButtonMfx("", i).variant(ButtonMfx.Variant.GHOST).size(ButtonMfx.Size.ICON_XS);
        b.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        b.setAccessibleText(name);
        b.setFocusTraversable(false);
        TooltipMfx.install(b, name);
        return b;
    }

    // ------------------------------------------------------------------ properties

    public StringProperty titleProperty() {
        return title;
    }

    public String getTitle() {
        return title.get();
    }

    public NodeComponent title(String value) {
        title.set(value);
        return this;
    }

    /// Whether it can be closed (its container must allow it too).
    public BooleanProperty closableProperty() {
        return closable;
    }

    public boolean isClosable() {
        return closable.get();
    }

    public NodeComponent closable(boolean value) {
        closable.set(value);
        return this;
    }

    /// Whether it can be taken out of its container (its container must allow it too).
    public BooleanProperty detachableProperty() {
        return detachable;
    }

    public boolean isDetachable() {
        return detachable.get();
    }

    public NodeComponent detachable(boolean value) {
        detachable.set(value);
        return this;
    }

    /// Whether the header shows. Without it, the component can't be dragged.
    public BooleanProperty headerVisibleProperty() {
        return headerVisible;
    }

    public NodeComponent headerVisible(boolean value) {
        headerVisible.set(value);
        return this;
    }

    /// Called when it's closed.
    public NodeComponent onClose(@Nullable Runnable action) {
        onClose = action;
        return this;
    }

    /// The container it's in (a floating window's, when floating), or null.
    public ReadOnlyObjectProperty<@Nullable NodeContainer> containerProperty() {
        return container.getReadOnlyProperty();
    }

    public @Nullable NodeContainer getContainer() {
        return container.get();
    }

    public ReadOnlyObjectProperty<State> stateProperty() {
        return state.getReadOnlyProperty();
    }

    public State getState() {
        return state.get();
    }

    /// The container it goes back to with [#dock()], or null.
    public @Nullable NodeContainer getHome() {
        return home;
    }

    /// What it wraps.
    public @Nullable Node getContent() {
        return content.get();
    }

    public void setContent(@Nullable Node value) {
        content.set(value);
    }

    public javafx.beans.property.ObjectProperty<@Nullable Node> contentProperty() {
        return content;
    }

    public void setTitle(String value) {
        title.set(value);
    }

    public void setClosable(boolean value) {
        closable.set(value);
    }

    public void setDetachable(boolean value) {
        detachable.set(value);
    }

    public boolean isHeaderVisible() {
        return headerVisible.get();
    }

    public void setHeaderVisible(boolean value) {
        headerVisible.set(value);
    }

    /// The header: drag it to move the component.
    public HBox getHeader() {
        return header;
    }

    /// Its position in a FREE container, or NaN when it has none yet.
    public Point2D getFreePosition() {
        return new Point2D(freeX, freeY);
    }
}
