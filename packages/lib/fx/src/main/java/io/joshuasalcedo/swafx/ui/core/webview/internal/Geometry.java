package io.joshuasalcedo.swafx.ui.core.webview.internal;

import java.util.List;
import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Screen;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// From a node's layout bounds to the physical rectangle a native window must cover.
@NullMarked
public final class Geometry {

    /// Within this of a whole pixel, a coordinate counts as on it: keeps 150.00000001 from growing a pixel.
    private static final double EPSILON = 1e-4;

    private Geometry() {
    }

    /// The rectangle in physical pixels: each edge rounded outward (left/top down, right/bottom up), so the
    /// window covers every pixel the node touches; at least 1×1.
    public static PhysicalRect toPhysical(Rectangle2D logical, ScreenMetrics screen) {
        double x0 = screen.platformX() + (logical.getMinX() - screen.logicalX()) * screen.scaleX();
        double y0 = screen.platformY() + (logical.getMinY() - screen.logicalY()) * screen.scaleY();
        double x1 = screen.platformX() + (logical.getMaxX() - screen.logicalX()) * screen.scaleX();
        double y1 = screen.platformY() + (logical.getMaxY() - screen.logicalY()) * screen.scaleY();
        int left = floor(x0);
        int top = floor(y0);
        int right = ceil(x1);
        int bottom = ceil(y1);
        return new PhysicalRect(left, top, Math.max(1, right - left), Math.max(1, bottom - top));
    }

    /// The part of `node` that shows in its scene, in scene coordinates: its layout bounds, cut by every
    /// ancestor's clip (a ScrollPane's viewport is one) and by the scene's own edges. Null when nothing of it
    /// shows: not in a scene, not visible itself or through an ancestor, zero-size, or clipped away.
    public static @Nullable Rectangle2D visibleInScene(Node node) {
        Scene scene = node.getScene();
        if (scene == null) {
            return null;
        }
        for (Node n = node; n != null; n = n.getParent()) {
            if (!n.isVisible()) {
                return null;
            }
        }
        Bounds own = node.getLayoutBounds();
        if (own.getWidth() <= 0 || own.getHeight() <= 0) {
            return null;
        }
        Rectangle2D rect = rect(node.localToScene(own));
        for (Parent p = node.getParent(); p != null && rect != null; p = p.getParent()) {
            Node clip = p.getClip();
            if (clip != null) {
                Rectangle2D clipped = rect(p.localToScene(clip.getBoundsInParent()));
                rect = clipped == null ? null : intersect(rect, clipped);
            }
        }
        if (rect == null) {
            return null;
        }
        return intersect(rect, new Rectangle2D(0, 0, scene.getWidth(), scene.getHeight()));
    }

    /// The monitor most of `logical` (screen coordinates) is on, or the primary one.
    public static Screen screenOf(Rectangle2D logical) {
        List<Screen> screens = Screen.getScreensForRectangle(logical);
        Screen best = Screen.getPrimary();
        double most = -1;
        for (Screen s : screens) {
            Rectangle2D overlap = intersect(logical, s.getBounds());
            double area = overlap == null ? 0 : overlap.getWidth() * overlap.getHeight();
            if (area > most) {
                most = area;
                best = s;
            }
        }
        return best;
    }

    /// The overlap of two rectangles; null when they do not overlap (touching edges do not).
    public static @Nullable Rectangle2D intersect(Rectangle2D a, Rectangle2D b) {
        double minX = Math.max(a.getMinX(), b.getMinX());
        double minY = Math.max(a.getMinY(), b.getMinY());
        double maxX = Math.min(a.getMaxX(), b.getMaxX());
        double maxY = Math.min(a.getMaxY(), b.getMaxY());
        if (maxX - minX <= 0 || maxY - minY <= 0) {
            return null;
        }
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }

    private static @Nullable Rectangle2D rect(Bounds b) {
        if (b.isEmpty() || b.getWidth() <= 0 || b.getHeight() <= 0) {
            return null;
        }
        return new Rectangle2D(b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
    }

    private static int floor(double v) {
        return (int) Math.floor(v + EPSILON);
    }

    private static int ceil(double v) {
        return (int) Math.ceil(v - EPSILON);
    }
}
