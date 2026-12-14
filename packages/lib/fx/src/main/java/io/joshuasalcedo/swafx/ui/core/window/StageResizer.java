package io.joshuasalcedo.swafx.ui.core.window;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import javafx.event.EventHandler;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// Resizing from the edges and corners for a window without the system's frame (`StageStyle.UNDECORATED`), which
/// the system doesn't resize. The window's min and max sizes ([Stage#setMinWidth] ... [Stage#setMaxHeight]) are
/// kept; a window that isn't [Stage#isResizable()] isn't resized.
///
/// ```java
/// Stage stage = new Stage(StageStyle.UNDECORATED);
/// stage.setScene(scene);
/// stage.setMinWidth(320);
/// StageResizer resizer = StageResizer.install(stage);   // drag an edge or a corner
/// resizer.uninstall();                                  // and stop
/// ```
@NullMarked
public final class StageResizer {

    /// How close to an edge the pointer must be to resize, by default.
    public static final double EDGE = 6;

    private final Stage stage;
    private final Scene scene;
    private double edge = EDGE;
    private BooleanSupplier active = () -> true;
    private @Nullable Cursor resizing;
    private double startX;
    private double startY;
    private Rectangle2D start = Rectangle2D.EMPTY;
    private boolean cursorSet;

    private final EventHandler<MouseEvent> moved = this::moved;
    private final EventHandler<MouseEvent> pressed = this::pressed;
    private final EventHandler<MouseEvent> dragged = this::dragged;
    private final EventHandler<MouseEvent> released = this::released;
    private final EventHandler<MouseEvent> exited = e -> {
        if (resizing == null) {
            restoreCursor();
        }
    };

    private StageResizer(Stage stage) {
        this.stage = stage;
        this.scene = Objects.requireNonNull(stage.getScene(), "the stage needs its scene first");
    }

    /// Lets the user resize `stage` by dragging its scene's edges and corners.
    public static StageResizer install(Stage stage) {
        StageResizer r = new StageResizer(stage);
        r.scene.addEventFilter(MouseEvent.MOUSE_MOVED, r.moved);
        r.scene.addEventFilter(MouseEvent.MOUSE_PRESSED, r.pressed);
        r.scene.addEventFilter(MouseEvent.MOUSE_DRAGGED, r.dragged);
        r.scene.addEventFilter(MouseEvent.MOUSE_RELEASED, r.released);
        r.scene.addEventFilter(MouseEvent.MOUSE_EXITED_TARGET, r.exited);
        return r;
    }

    /// Stops resizing.
    public void uninstall() {
        scene.removeEventFilter(MouseEvent.MOUSE_MOVED, moved);
        scene.removeEventFilter(MouseEvent.MOUSE_PRESSED, pressed);
        scene.removeEventFilter(MouseEvent.MOUSE_DRAGGED, dragged);
        scene.removeEventFilter(MouseEvent.MOUSE_RELEASED, released);
        scene.removeEventFilter(MouseEvent.MOUSE_EXITED_TARGET, exited);
        restoreCursor();
    }

    /// How close to an edge the pointer must be, in pixels. Default [#EDGE].
    public StageResizer edge(double pixels) {
        edge = pixels;
        return this;
    }

    /// Resizes only while this says so (not while maximized, for example).
    public StageResizer when(BooleanSupplier condition) {
        active = Objects.requireNonNull(condition);
        return this;
    }

    /// Whether a resize is going on.
    public boolean isResizing() {
        return resizing != null;
    }

    // ------------------------------------------------------------------ the pointer

    private @Nullable Cursor edgeAt(double x, double y) {
        if (!stage.isResizable() || !active.getAsBoolean() || stage.isMaximized() || stage.isFullScreen()) {
            return null;
        }
        boolean left = x < edge;
        boolean right = x > scene.getWidth() - edge;
        boolean top = y < edge;
        boolean bottom = y > scene.getHeight() - edge;
        if (top && left) {
            return Cursor.NW_RESIZE;
        }
        if (top && right) {
            return Cursor.NE_RESIZE;
        }
        if (bottom && left) {
            return Cursor.SW_RESIZE;
        }
        if (bottom && right) {
            return Cursor.SE_RESIZE;
        }
        if (left) {
            return Cursor.W_RESIZE;
        }
        if (right) {
            return Cursor.E_RESIZE;
        }
        if (top) {
            return Cursor.N_RESIZE;
        }
        return bottom ? Cursor.S_RESIZE : null;
    }

    private void moved(MouseEvent e) {
        Cursor c = edgeAt(e.getSceneX(), e.getSceneY());
        if (c != null) {
            scene.setCursor(c);
            cursorSet = true;
        } else {
            restoreCursor();
        }
    }

    private void restoreCursor() {
        if (cursorSet) {
            scene.setCursor(Cursor.DEFAULT);
            cursorSet = false;
        }
    }

    private void pressed(MouseEvent e) {
        if (e.getButton() != MouseButton.PRIMARY) {
            return;
        }
        resizing = edgeAt(e.getSceneX(), e.getSceneY());
        if (resizing != null) {
            startX = e.getScreenX();
            startY = e.getScreenY();
            start = new Rectangle2D(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight());
            e.consume();
        }
    }

    private void dragged(MouseEvent e) {
        Cursor c = resizing;
        if (c == null) {
            return;
        }
        e.consume();
        double dx = e.getScreenX() - startX;
        double dy = e.getScreenY() - startY;
        boolean west = c == Cursor.W_RESIZE || c == Cursor.NW_RESIZE || c == Cursor.SW_RESIZE;
        boolean east = c == Cursor.E_RESIZE || c == Cursor.NE_RESIZE || c == Cursor.SE_RESIZE;
        boolean north = c == Cursor.N_RESIZE || c == Cursor.NW_RESIZE || c == Cursor.NE_RESIZE;
        boolean south = c == Cursor.S_RESIZE || c == Cursor.SW_RESIZE || c == Cursor.SE_RESIZE;
        if (east) {
            stage.setWidth(width(start.getWidth() + dx));
        }
        if (south) {
            stage.setHeight(height(start.getHeight() + dy));
        }
        if (west) {
            double w = width(start.getWidth() - dx);
            stage.setX(start.getMaxX() - w);
            stage.setWidth(w);
        }
        if (north) {
            double h = height(start.getHeight() - dy);
            stage.setY(start.getMaxY() - h);
            stage.setHeight(h);
        }
    }

    private void released(MouseEvent e) {
        if (resizing != null) {
            resizing = null;
            e.consume();
        }
    }

    private double width(double w) {
        return clamp(w, stage.getMinWidth(), stage.getMaxWidth());
    }

    private double height(double h) {
        return clamp(h, stage.getMinHeight(), stage.getMaxHeight());
    }

    private static double clamp(double value, double min, double max) {
        double lo = Double.isNaN(min) || min < 0 ? 0 : min;
        double hi = Double.isNaN(max) || max <= 0 ? Double.MAX_VALUE : max;
        return Math.max(lo, Math.min(hi, value));
    }
}
