package io.joshuasalcedo.swafx.ui.core.node;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Popup;
import javafx.stage.Window;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// Dragging a [NodeComponent] by its header: within its container, to another container, out into a window of its
/// own, and (floating) back. Everything works in screen coordinates, so the pointer can leave the window.
@NullMarked
final class NodeDrag {

    /// How far the pointer must move before a press becomes a drag.
    private static final double THRESHOLD = 4;

    private final NodeComponent component;
    private boolean pressed;
    private boolean dragging;
    private double startX;
    private double startY;
    /// The pointer's offset from the component's (or the floating window's) top left corner.
    private double offX;
    private double offY;
    private @Nullable Popup ghost;
    private @Nullable NodeContainer hinted;
    /// Where it was when the drag started, to put it back if the drag is cancelled.
    private double startFreeX;
    private double startFreeY;
    private double startWindowX;
    private double startWindowY;

    private NodeDrag(NodeComponent component) {
        this.component = component;
    }

    static void install(NodeComponent component, Node handle) {
        NodeDrag d = new NodeDrag(component);
        handle.addEventHandler(MouseEvent.MOUSE_PRESSED, d::pressed);
        handle.addEventHandler(MouseEvent.MOUSE_DRAGGED, d::dragged);
        handle.addEventHandler(MouseEvent.MOUSE_RELEASED, d::released);
        handle.addEventHandler(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE && d.pressed) {
                e.consume();
                d.cancel();
            }
        });
    }

    private boolean floating() {
        return component.getState() == NodeComponent.State.FLOATING;
    }

    private void pressed(MouseEvent e) {
        NodeContainer own = component.getContainer();
        if (e.getButton() != MouseButton.PRIMARY || onButton(e) || own == null
                || (!own.isDraggable() && !own.isFloatingHost())) {
            return;
        }
        pressed = true;
        dragging = false;
        startX = e.getScreenX();
        startY = e.getScreenY();
        startFreeX = component.freeX;
        startFreeY = component.freeY;
        if (component.getScene() != null && component.getScene().getWindow() != null) {
            startWindowX = component.getScene().getWindow().getX();
            startWindowY = component.getScene().getWindow().getY();
        }
        // the keys (Escape, Alt+arrows...) go to the header
        if (e.getSource() instanceof Node handle) {
            handle.requestFocus();
        }
        if (floating()) {
            Window w = component.getScene().getWindow();
            offX = e.getScreenX() - w.getX();
            offY = e.getScreenY() - w.getY();
        } else {
            Point2D origin = component.localToScreen(0, 0);
            offX = e.getScreenX() - (origin == null ? 0 : origin.getX());
            offY = e.getScreenY() - (origin == null ? 0 : origin.getY());
        }
        e.consume();
    }

    /// Escape during a drag: everything back where it was, and the release does nothing.
    private void cancel() {
        boolean wasFloating = floating();
        pressed = false;
        dragging = false;
        hideGhost();
        hint(null, 0, 0);
        component.setOpacity(1);
        if (wasFloating && component.getScene() != null) {
            component.getScene().getWindow().setX(startWindowX);
            component.getScene().getWindow().setY(startWindowY);
        } else {
            component.freeX = startFreeX;
            component.freeY = startFreeY;
            NodeContainer own = component.getContainer();
            if (own != null) {
                own.requestLayout();
            }
        }
    }

    private void dragged(MouseEvent e) {
        if (!pressed) {
            return;
        }
        double x = e.getScreenX();
        double y = e.getScreenY();
        if (!dragging && Math.hypot(x - startX, y - startY) < THRESHOLD) {
            return;
        }
        dragging = true;
        e.consume();
        NodeContainer own = component.getContainer();
        if (own == null) {
            return;
        }
        if (floating()) {
            Window w = component.getScene().getWindow();
            w.setX(x - offX);
            w.setY(y - offY);
            hint(NodeContainer.at(x, y, component), x, y);
            return;
        }
        Bounds ownBounds = own.localToScreen(own.getBoundsInLocal());
        boolean inside = ownBounds != null && ownBounds.contains(x, y);
        if (inside) {
            hideGhost();
            if (own.getLayout() == NodeContainer.Layout.FREE) {
                Point2D at = own.screenToLocal(x - offX, y - offY);
                component.freeX = at.getX() - own.snappedLeftInset();
                component.freeY = at.getY() - own.snappedTopInset();
                component.toFront();
                own.requestLayout();
                hint(null, x, y);
            } else {
                component.setOpacity(0.5);
                hint(own, x, y);
            }
        } else if (own.isDetachable() && component.isDetachable()) {
            component.setOpacity(0.5);
            showGhost(x - offX, y - offY);
            NodeContainer target = NodeContainer.at(x, y, component);
            hint(target == own ? null : target, x, y);
        } else {
            hint(null, x, y);
        }
    }

    private void released(MouseEvent e) {
        if (!pressed) {
            return;
        }
        pressed = false;
        boolean wasDragging = dragging;
        dragging = false;
        NodeContainer own = component.getContainer();
        hideGhost();
        hint(null, 0, 0);
        component.setOpacity(1);
        if (!wasDragging || own == null) {
            return;
        }
        e.consume();
        double x = e.getScreenX();
        double y = e.getScreenY();
        NodeContainer target = NodeContainer.at(x, y, component);
        if (floating()) {
            if (target != null) {
                dropInto(target, x, y);
            }
            return;
        }
        Bounds ownBounds = own.localToScreen(own.getBoundsInLocal());
        if (ownBounds != null && ownBounds.contains(x, y)) {
            if (own.getLayout() != NodeContainer.Layout.FREE) {
                own.insert(component, own.dropIndex(own.screenToLocal(x, y), component), Double.NaN, Double.NaN);
            }
            return;
        }
        if (!own.isDetachable() || !component.isDetachable()) {
            return;
        }
        if (target != null && target != own) {
            dropInto(target, x, y);
        } else {
            NodeWindow.floating(component, x - offX, y - offY, own);
        }
    }

    private void dropInto(NodeContainer target, double x, double y) {
        Point2D local = target.screenToLocal(x, y);
        Point2D corner = target.screenToLocal(x - offX, y - offY);
        target.insert(component, target.dropIndex(local, component),
                target.getLayout() == NodeContainer.Layout.FREE ? corner.getX() - target.snappedLeftInset() : Double.NaN,
                corner.getY() - target.snappedTopInset());
    }

    private void hint(@Nullable NodeContainer target, double x, double y) {
        if (hinted != null && hinted != target) {
            hinted.hideDropHint();
        }
        hinted = target;
        if (target != null) {
            target.showDropHint(target.screenToLocal(x, y), component);
        }
    }

    /// A see-through picture of the component under the pointer, while it's outside its container.
    private void showGhost(double x, double y) {
        if (ghost == null) {
            ImageView picture = new ImageView(component.snapshot(null, null));
            picture.setOpacity(0.75);
            picture.setMouseTransparent(true);
            Popup p = new Popup();
            p.getContent().add(picture);
            p.setAutoFix(false);
            p.setAutoHide(false);
            ghost = p;
            Window owner = component.getScene() == null ? null : component.getScene().getWindow();
            if (owner != null) {
                p.show(owner, x, y);
            }
        } else {
            ghost.setX(x);
            ghost.setY(y);
        }
    }

    private void hideGhost() {
        if (ghost != null) {
            ghost.hide();
            ghost = null;
        }
    }

    private static boolean onButton(MouseEvent e) {
        for (Node n = e.getPickResult() == null ? null : e.getPickResult().getIntersectedNode(); n != null;
                n = n.getParent()) {
            if (n instanceof ButtonMfx) {
                return true;
            }
        }
        return false;
    }

    /// For tests: whether a drag is going on.
    boolean isDragging() {
        return dragging;
    }
}
