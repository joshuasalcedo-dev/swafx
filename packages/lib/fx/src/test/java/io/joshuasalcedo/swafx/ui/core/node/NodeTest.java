package io.joshuasalcedo.swafx.ui.core.node;

import static org.assertj.core.api.Assertions.assertThat;

import io.joshuasalcedo.swafx.utils.state.Context;
import io.joshuasalcedo.swafx.utils.state.ContextProvider;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

/// Node components in containers and windows: layouts, taking out, putting back, dragging between them.
class NodeTest {

    private final List<Stage> stages = new ArrayList<>();

    @BeforeAll
    static void toolkit() throws Exception {
        FxToolkit.registerPrimaryStage();
        Platform.setImplicitExit(false);
    }

    @AfterEach
    void closeAll() throws Exception {
        fx(() -> {
            for (Window w : new ArrayList<>(Window.getWindows())) {
                if (w instanceof Stage s && s != FxToolkit.toolkitContext().getRegisteredStage()) {
                    s.hide();
                }
            }
            return null;
        });
    }

    private static <T> T fx(Callable<T> work) throws Exception {
        T t = WaitForAsyncUtils.asyncFx(work).get();
        WaitForAsyncUtils.waitForFxEvents();
        return t;
    }

    /// A window at a known place with these containers side by side.
    private Stage window(double x, double y, NodeContainer... containers) throws Exception {
        return fx(() -> {
            HBox row = new HBox(16, containers);
            for (NodeContainer c : containers) {
                HBox.setHgrow(c, Priority.ALWAYS);
                c.setPrefSize(400, 400);
            }
            Scene scene = new Scene(new StackPane(row), 840, 420);
            ThemeMfx.install(scene, ThemeMfx.Mode.LIGHT);
            Stage stage = new Stage(StageStyle.UNDECORATED);
            stage.setScene(scene);
            stage.setX(x);
            stage.setY(y);
            stage.show();
            stages.add(stage);
            return stage;
        });
    }

    private static NodeComponent box(String title) {
        Label content = new Label(title + " content");
        content.setPrefSize(160, 60);
        return NodeComponent.of(title, content);
    }

    private static Bounds screen(Node n) throws Exception {
        return fx(() -> n.localToScreen(n.getBoundsInLocal()));
    }

    /// Presses the header at its middle, drags to (x, y) on the screen in steps, releases there.
    private static void drag(NodeComponent c, double x, double y) throws Exception {
        Bounds h = screen(c.getHeader());
        double sx = h.getMinX() + 40;
        double sy = h.getCenterY();
        fx(() -> {
            mouse(c.getHeader(), MouseEvent.MOUSE_PRESSED, sx, sy);
            for (int i = 1; i <= 5; i++) {
                mouse(c.getHeader(), MouseEvent.MOUSE_DRAGGED, sx + (x - sx) * i / 5, sy + (y - sy) * i / 5);
            }
            mouse(c.getHeader(), MouseEvent.MOUSE_RELEASED, x, y);
            return null;
        });
    }

    private static void mouse(Node target, javafx.event.EventType<MouseEvent> type, double sx, double sy) {
        // where the pointer is in the window, as a real event says (the edge resizer looks at it)
        javafx.geometry.Point2D in = target.getScene().getRoot().screenToLocal(sx, sy);
        Event.fireEvent(target, new MouseEvent(type, in.getX(), in.getY(), sx, sy, MouseButton.PRIMARY, 1, false,
                false, false, false,
                type != MouseEvent.MOUSE_RELEASED, false, false, false, false, false, null));
    }

    // ------------------------------------------------------------------ making components

    @Test
    void anythingBecomesAComponent() throws Exception {
        Label label = new Label("x");
        assertThat(NodeComponent.of("Label", label).getContent()).isSameAs(label);
        assertThat(NodeComponent.from("Image", new WritableImage(8, 8)).getContent()).isInstanceOf(ImageView.class);
        assertThat(NodeComponent.from("Text", "just text").getContent()).isInstanceOfSatisfying(Label.class,
                l -> assertThat(l.getText()).isEqualTo("just text"));
        assertThat(NodeComponent.from("Later", (java.util.function.Supplier<Node>) () -> label).getContent())
                .isSameAs(label);
        Node swing = fx(() -> NodeComponent.from("Swing", new javax.swing.JButton("Swing button")).getContent());
        assertThat(swing).isInstanceOf(javafx.embed.swing.SwingNode.class);
    }

    // ------------------------------------------------------------------ layouts

    @Test
    void theLayouts() throws Exception {
        NodeComponent a = box("A");
        NodeComponent b = box("B");
        NodeComponent c = box("C");
        NodeContainer container = new NodeContainer(NodeContainer.Layout.VERTICAL, a, b, c);
        window(-3000, 0, container);
        assertThat(a.getState()).isEqualTo(NodeComponent.State.DOCKED);
        assertThat(a.getBoundsInParent().getMinY()).isLessThan(b.getBoundsInParent().getMinY());
        assertThat(b.getBoundsInParent().getMinY()).isLessThan(c.getBoundsInParent().getMinY());
        assertThat(a.getWidth()).as("as wide as the container").isGreaterThan(300);

        fx(() -> {
            container.layout(NodeContainer.Layout.HORIZONTAL).layout();
            return null;
        });
        assertThat(a.getBoundsInParent().getMinX()).isLessThan(b.getBoundsInParent().getMinX());
        assertThat(a.getBoundsInParent().getMinY()).isEqualTo(b.getBoundsInParent().getMinY());

        fx(() -> {
            container.layout(NodeContainer.Layout.GRID).columns(2).layout();
            return null;
        });
        assertThat(a.getBoundsInParent().getMinY()).isEqualTo(b.getBoundsInParent().getMinY());
        assertThat(c.getLayoutY()).as("the third starts the second row")
                .isGreaterThan(a.getLayoutY() + a.getHeight());

        fx(() -> {
            container.setLayout(NodeContainer.Layout.FREE);
            container.getComponents().clear();
            container.add(a, 50, 70);
            container.layout();
            return null;
        });
        assertThat(a.getLayoutX()).isEqualTo(50 + container.snappedLeftInset());
        assertThat(a.getLayoutY()).isEqualTo(70 + container.snappedTopInset());
        assertThat(b.getState()).isEqualTo(NodeComponent.State.LOOSE);
    }

    // ------------------------------------------------------------------ taking out and putting back

    @Test
    void takenOutItFloatsAndGoesBackToItsPlace() throws Exception {
        NodeComponent a = box("A");
        NodeComponent b = box("B");
        NodeComponent c = box("C");
        NodeContainer home = new NodeContainer(a, b, c);
        window(-3000, 0, home);

        fx(() -> {
            b.detach();
            return null;
        });
        assertThat(b.getState()).isEqualTo(NodeComponent.State.FLOATING);
        assertThat(home.getComponents()).containsExactly(a, c);
        NodeWindow floating = NodeWindow.of(b);
        assertThat(floating).isNotNull();
        assertThat(floating.isShowing()).isTrue();
        assertThat(floating.getDecoration()).isEqualTo(NodeWindow.Decoration.NONE);
        assertThat(floating.getStage().getOwner()).as("owned by the window it came from")
                .isSameAs(home.getScene().getWindow());
        assertThat(b.getHome()).isSameAs(home);

        fx(() -> {
            b.dock();
            return null;
        });
        assertThat(b.getState()).isEqualTo(NodeComponent.State.DOCKED);
        assertThat(home.getComponents()).as("back in its place").containsExactly(a, b, c);
        assertThat(floating.isShowing()).as("the floating window closes when it's empty").isFalse();
    }

    @Test
    void closingTakesItOutForGood() throws Exception {
        int[] closed = {0};
        NodeComponent a = box("A").onClose(() -> closed[0]++);
        NodeComponent b = box("B");
        NodeContainer home = new NodeContainer(a, b);
        window(-3000, 0, home);
        fx(() -> {
            a.close();
            b.detach();
            return null;
        });
        assertThat(a.getState()).isEqualTo(NodeComponent.State.CLOSED);
        assertThat(closed[0]).isEqualTo(1);
        NodeWindow floating = NodeWindow.of(b);
        fx(() -> {
            b.close();
            return null;
        });
        assertThat(floating.isShowing()).isFalse();
        assertThat(home.getComponents()).isEmpty();
    }

    @Test
    void thePropertiesSayWhatCanBeDone() throws Exception {
        NodeComponent a = box("A");
        NodeContainer home = new NodeContainer(a);
        window(-3000, 0, home);
        fx(() -> {
            home.setDetachable(false);
            a.detach();
            return null;
        });
        assertThat(a.getState()).as("not detachable: stays").isEqualTo(NodeComponent.State.DOCKED);
        // dragged out, it stays too
        drag(a, -3000 + 1200, 600);
        assertThat(a.getContainer()).isSameAs(home);
        assertThat(visibleButtons(a)).as("no take-out button").containsExactly("Close");
        fx(() -> {
            home.setClosable(false);
            return null;
        });
        assertThat(visibleButtons(a)).isEmpty();
        fx(() -> {
            home.setDraggable(false);
            home.setLayout(NodeContainer.Layout.FREE);
            home.layout();
            return null;
        });
        double x = a.getFreePosition().getX();
        Bounds h = screen(a.getHeader());
        drag(a, h.getMinX() + 140, h.getCenterY() + 100);
        assertThat(a.getFreePosition().getX()).as("not draggable: doesn't move").isEqualTo(x);
    }

    private static List<String> visibleButtons(NodeComponent c) {
        return c.getHeader().getChildren().stream()
                .filter(n -> n instanceof io.joshuasalcedo.swafx.ui.core.button.ButtonMfx b && b.isVisible())
                .map(n -> ((io.joshuasalcedo.swafx.ui.core.button.ButtonMfx) n).getAccessibleText()).toList();
    }

    // ------------------------------------------------------------------ dragging

    @Test
    void draggingReordersMovesFloatsAndComesBack() throws Exception {
        NodeComponent a = box("A");
        NodeComponent b = box("B");
        NodeComponent c = box("C");
        NodeContainer left = new NodeContainer(NodeContainer.Layout.VERTICAL, a, b, c);
        NodeContainer right = new NodeContainer(NodeContainer.Layout.VERTICAL);
        window(-3000, 0, left, right);

        // within its container: A dropped below C goes last
        Bounds cb = screen(c);
        drag(a, cb.getCenterX(), cb.getMaxY() + 20);
        assertThat(left.getComponents()).containsExactly(b, c, a);

        // to the other container
        Bounds rb = screen(right);
        drag(b, rb.getCenterX(), rb.getMinY() + 40);
        assertThat(right.getComponents()).containsExactly(b);
        assertThat(left.getComponents()).containsExactly(c, a);
        assertThat(b.getHome()).as("its new home").isSameAs(right);

        // outside every container: it floats where it was dropped
        drag(c, -3000 + 1500, 700);
        assertThat(c.getState()).isEqualTo(NodeComponent.State.FLOATING);
        Window floating = c.getScene().getWindow();
        assertThat(floating.getY()).isBetween(600.0, 700.0);
        assertThat(c.getHome()).isSameAs(left);

        // a floating one dragged by its header moves its window, and dropped on its home goes back
        Bounds lb = screen(left);
        drag(c, lb.getCenterX(), lb.getMinY() + 10);
        assertThat(c.getState()).isEqualTo(NodeComponent.State.DOCKED);
        assertThat(left.getComponents()).as("dropped at the top").containsExactly(c, a);
        assertThat(floating.isShowing()).isFalse();
    }

    @Test
    void inAFreeContainerItMovesWithThePointer() throws Exception {
        NodeComponent a = box("A");
        NodeContainer desk = new NodeContainer(NodeContainer.Layout.FREE);
        desk.add(a, 20, 20);
        window(-3000, 0, desk);
        Bounds h = screen(a.getHeader());
        drag(a, h.getMinX() + 40 + 100, h.getCenterY() + 60);
        assertThat(a.getFreePosition().getX()).isCloseTo(120, org.assertj.core.data.Offset.offset(1.0));
        assertThat(a.getFreePosition().getY()).isCloseTo(80, org.assertj.core.data.Offset.offset(1.0));
    }

    // ------------------------------------------------------------------ node windows

    @Test
    void aNodeWindowTakesItsAnchorsLookAndContext() throws Exception {
        Context<String> who = Context.of("who", String.class);
        NodeContainer main = new NodeContainer(box("Main"));
        Stage stage = window(-3000, 0, main);
        ContextProvider provider = ContextProvider.global().child("node-test");
        provider.provide(who, "Ana");
        fx(() -> {
            ThemeMfx.setMode(stage.getScene(), ThemeMfx.Mode.DARK);
            ContextProvider.attach(stage.getScene(), provider);
            return null;
        });
        NodeComponent tool = box("Tool");
        NodeWindow tools = fx(() -> new NodeWindow("Tools", NodeWindow.Decoration.CUSTOM)
                .layout(NodeContainer.Layout.VERTICAL).add(tool).size(320, 300).show(main));
        Scene scene = tools.getStage().getScene();
        assertThat(tools.getStage().getStyle()).isEqualTo(StageStyle.UNDECORATED);
        assertThat(tools.getStage().getOwner()).isSameAs(stage);
        assertThat(ThemeMfx.isDark(scene)).isTrue();
        assertThat(who.from(tool)).isEqualTo("Ana");
        assertThat(fx(() -> scene.lookup(".mfx-node-window-titlebar"))).isNotNull();

        // it follows its anchor's theme
        fx(() -> {
            ThemeMfx.setMode(stage.getScene(), ThemeMfx.Mode.LIGHT);
            return null;
        });
        assertThat(ThemeMfx.isDark(scene)).isFalse();

        // a component taken from the main window into the tool window goes home when the tool window closes
        NodeComponent visitor = main.getComponents().getFirst();
        Bounds tb = screen(tools.getContainer());
        drag(visitor, tb.getCenterX(), tb.getMaxY() - 20);
        assertThat(tools.getContainer().getComponents()).containsExactly(tool, visitor);
        assertThat(visitor.getHome()).isSameAs(tools.getContainer());
        NodeWindow system = fx(() -> new NodeWindow("System").show());
        assertThat(system.getStage().getStyle()).isEqualTo(StageStyle.DECORATED);
        assertThat(fx(() -> system.getStage().getScene().lookup(".mfx-node-window-titlebar"))).isNull();
    }

    // ------------------------------------------------------------------ resizing, sizes, keys

    private static void key(Node target, javafx.scene.input.KeyCode code, boolean shift, boolean alt) {
        Event.fireEvent(target, new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "", code,
                shift, false, alt, false));
    }

    /// Drags a window's right edge by `dx` pixels, as the pointer does.
    private static void dragRightEdge(Stage stage, double dx) throws Exception {
        fx(() -> {
            Scene scene = stage.getScene();
            double x = scene.getWidth() - 2;
            double y = scene.getHeight() / 2;
            double sx = stage.getX() + x;
            double sy = stage.getY() + y;
            fireScene(scene, MouseEvent.MOUSE_MOVED, x, y, sx, sy);
            fireScene(scene, MouseEvent.MOUSE_PRESSED, x, y, sx, sy);
            fireScene(scene, MouseEvent.MOUSE_DRAGGED, x, y, sx + dx, sy);
            fireScene(scene, MouseEvent.MOUSE_RELEASED, x, y, sx + dx, sy);
            return null;
        });
    }

    private static void fireScene(Scene scene, javafx.event.EventType<MouseEvent> type, double x, double y, double sx,
            double sy) {
        Event.fireEvent(scene.getRoot(), new MouseEvent(type, x, y, sx, sy, MouseButton.PRIMARY, 1, false, false,
                false, false, type != MouseEvent.MOUSE_RELEASED && type != MouseEvent.MOUSE_MOVED, false, false, false,
                false, false, null));
    }

    @Test
    void customAndFloatingWindowsResizeFromTheirEdgesWithinTheirLimits() throws Exception {
        NodeWindow custom = fx(() -> new NodeWindow("Custom", NodeWindow.Decoration.CUSTOM).add(box("A"))
                .minSize(300, 200).maxSize(600, 400).size(400, 300).show());
        fx(() -> {
            custom.getStage().setX(-3000);
            return null;
        });
        assertThat(custom.getResizer()).isNotNull();
        dragRightEdge(custom.getStage(), 100);
        assertThat(custom.getStage().getWidth()).isEqualTo(500);
        dragRightEdge(custom.getStage(), 400);
        assertThat(custom.getStage().getWidth()).as("not past its max").isEqualTo(600);
        dragRightEdge(custom.getStage(), -500);
        assertThat(custom.getStage().getWidth()).as("not under its min").isEqualTo(300);

        NodeWindow system = fx(() -> new NodeWindow("System").show());
        assertThat(system.getResizer()).as("the system resizes it").isNull();

        // a floating panel: its window has the panel's limits, plus the border
        NodeComponent panel = box("Panel").minSize(220, 120).maxSize(360, 300);
        NodeContainer home = new NodeContainer(panel);
        window(-3000, 500, home);
        fx(() -> {
            panel.detach();
            return null;
        });
        Stage floating = (Stage) panel.getScene().getWindow();
        assertThat(floating.getMinWidth()).isEqualTo(222);
        assertThat(floating.getMaxWidth()).isEqualTo(362);
        assertThat(floating.getMaxHeight()).isEqualTo(302);
        dragRightEdge(floating, 1000);
        assertThat(floating.getWidth()).isEqualTo(362);
    }

    @Test
    void theLayoutsKeepTheMinAndMax() throws Exception {
        NodeComponent narrow = box("Narrow").maxSize(200, Double.MAX_VALUE);
        NodeComponent tall = box("Tall").minSize(0, 180);
        NodeContainer column = new NodeContainer(NodeContainer.Layout.VERTICAL, narrow, tall);
        window(-3000, 0, column);
        assertThat(column.getWidth()).isGreaterThan(300);
        assertThat(narrow.getWidth()).as("its max, though the column is wider").isEqualTo(200);
        assertThat(tall.getHeight()).as("its min, though it wants less").isEqualTo(180);
        NodeComponent sized = box("Sized").size(260, 140);
        fx(() -> {
            column.setLayout(NodeContainer.Layout.FREE);
            column.add(sized);
            column.layout();
            return null;
        });
        assertThat(sized.getWidth()).isEqualTo(260);
        assertThat(sized.getHeight()).isEqualTo(140);
    }

    @Test
    void theKeysMovePanelsTakeThemOutAndCloseThem() throws Exception {
        NodeComponent a = box("A");
        NodeComponent b = box("B");
        NodeComponent c = box("C");
        NodeComponent d = box("D");
        NodeContainer column = new NodeContainer(NodeContainer.Layout.VERTICAL, a, b, c, d);
        window(-3000, 0, column);
        assertThat(a.getHeader().isFocusTraversable()).isTrue();
        fx(() -> {
            key(a.getHeader(), javafx.scene.input.KeyCode.DOWN, false, true);
            return null;
        });
        assertThat(column.getComponents()).containsExactly(b, a, c, d);
        fx(() -> {
            key(a.getHeader(), javafx.scene.input.KeyCode.UP, false, true);
            return null;
        });
        assertThat(column.getComponents()).containsExactly(a, b, c, d);
        // in a grid, up and down are a row
        fx(() -> {
            column.layout(NodeContainer.Layout.GRID).columns(2);
            key(a.getHeader(), javafx.scene.input.KeyCode.DOWN, false, true);
            return null;
        });
        assertThat(column.getComponents()).containsExactly(b, c, a, d);

        // free: 10px, or 1px with shift
        fx(() -> {
            column.setLayout(NodeContainer.Layout.FREE);
            column.layout();
            return null;
        });
        double x = a.getFreePosition().getX();
        double y = a.getFreePosition().getY();
        fx(() -> {
            key(a.getHeader(), javafx.scene.input.KeyCode.RIGHT, false, true);
            key(a.getHeader(), javafx.scene.input.KeyCode.DOWN, true, true);
            return null;
        });
        assertThat(a.getFreePosition().getX()).isEqualTo(x + 10);
        assertThat(a.getFreePosition().getY()).isEqualTo(y + 1);

        // Alt+Enter out and back; Delete closes
        fx(() -> {
            key(b.getHeader(), javafx.scene.input.KeyCode.ENTER, false, true);
            return null;
        });
        assertThat(b.getState()).isEqualTo(NodeComponent.State.FLOATING);
        Window w = b.getScene().getWindow();
        double wx = w.getX();
        fx(() -> {
            key(b.getHeader(), javafx.scene.input.KeyCode.LEFT, false, true);
            return null;
        });
        assertThat(w.getX()).as("floating: the window moves").isEqualTo(wx - 10);
        fx(() -> {
            key(b.getHeader(), javafx.scene.input.KeyCode.ENTER, false, true);
            return null;
        });
        assertThat(b.getState()).isEqualTo(NodeComponent.State.DOCKED);
        fx(() -> {
            key(d.getHeader(), javafx.scene.input.KeyCode.DELETE, false, false);
            return null;
        });
        assertThat(d.getState()).isEqualTo(NodeComponent.State.CLOSED);
    }

    @Test
    void escapeCancelsADrag() throws Exception {
        NodeComponent a = box("A");
        NodeContainer desk = new NodeContainer(NodeContainer.Layout.FREE);
        desk.add(a, 20, 20);
        window(-3000, 0, desk);
        Bounds h = screen(a.getHeader());
        double sx = h.getMinX() + 40;
        double sy = h.getCenterY();
        fx(() -> {
            mouse(a.getHeader(), MouseEvent.MOUSE_PRESSED, sx, sy);
            mouse(a.getHeader(), MouseEvent.MOUSE_DRAGGED, sx + 80, sy + 50);
            return null;
        });
        assertThat(a.getFreePosition().getX()).as("moving").isGreaterThan(20);
        fx(() -> {
            key(a.getHeader(), javafx.scene.input.KeyCode.ESCAPE, false, false);
            mouse(a.getHeader(), MouseEvent.MOUSE_RELEASED, sx + 80, sy + 50);
            return null;
        });
        assertThat(a.getFreePosition().getX()).as("back where it was").isEqualTo(20);
        assertThat(a.getFreePosition().getY()).isEqualTo(20);
        assertThat(a.getOpacity()).isEqualTo(1);
    }
}
