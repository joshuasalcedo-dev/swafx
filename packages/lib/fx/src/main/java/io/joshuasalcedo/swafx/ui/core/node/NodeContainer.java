package io.joshuasalcedo.swafx.ui.core.node;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.css.PseudoClass;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// A region that owns [NodeComponent]s and lays them out: freely (dragged anywhere, like a desktop), in a column,
/// in a row, in a grid, or each filling it. Its properties say what may be done with them: dragged, taken out,
/// dropped in from elsewhere, closed.
///
/// ```java
/// NodeContainer tools = new NodeContainer(NodeContainer.Layout.VERTICAL,
///         NodeComponent.of("Search", searchField), NodeComponent.of("Outline", outlineTree));
/// tools.setDetachable(true);       // components can be dragged out into windows of their own
/// tools.setAcceptsDrops(true);     // and dropped back, or others dropped in
///
/// NodeContainer desk = new NodeContainer(NodeContainer.Layout.FREE);
/// desk.add(NodeComponent.of("Notes", notes), 40, 40);   // at a position
/// ```
@NullMarked
@javafx.beans.DefaultProperty("components")
public class NodeContainer extends Region {

    /// The style class every NodeContainer has.
    public static final String STYLE_CLASS = "mfx-node-container";

    /// How the components are placed.
    public enum Layout {
        /// Where they were put or dragged, at their preferred size: a desktop.
        FREE,
        /// One under the other, as wide as the container.
        VERTICAL,
        /// Side by side, as high as the container.
        HORIZONTAL,
        /// In [#columnsProperty()] columns, row by row.
        GRID,
        /// Each filling the container, the last on top (a floating window's).
        FILL
    }

    private static final PseudoClass DROP_TARGET = PseudoClass.getPseudoClass("drop-target");
    /// The containers there are, to find the one under the pointer while dragging.
    private static final Set<NodeContainer> ALL = Collections.newSetFromMap(new WeakHashMap<>());

    private final ObservableList<NodeComponent> components = FXCollections.observableArrayList();
    private final ObjectProperty<Layout> layout = new SimpleObjectProperty<>(this, "layout", Layout.VERTICAL);
    private final IntegerProperty columns = new SimpleIntegerProperty(this, "columns", 2);
    private final DoubleProperty gap = new SimpleDoubleProperty(this, "gap", 8);
    private final BooleanProperty draggable = new SimpleBooleanProperty(this, "draggable", true);
    private final BooleanProperty detachable = new SimpleBooleanProperty(this, "detachable", true);
    private final BooleanProperty acceptsDrops = new SimpleBooleanProperty(this, "acceptsDrops", true);
    private final BooleanProperty closable = new SimpleBooleanProperty(this, "closable", true);
    private final Region indicator = new Region();
    private boolean floatingHost;

    public NodeContainer() {
        this(Layout.VERTICAL);
    }

    public NodeContainer(NodeComponent... components) {
        this(Layout.VERTICAL, components);
    }

    public NodeContainer(Layout layout, NodeComponent... components) {
        getStyleClass().add(STYLE_CLASS);
        this.layout.set(layout);
        indicator.getStyleClass().add("mfx-node-drop-indicator");
        indicator.setManaged(false);
        indicator.setVisible(false);
        indicator.setMouseTransparent(true);
        getChildren().add(indicator);
        this.components.addListener((ListChangeListener<NodeComponent>) c -> sync(c));
        this.layout.addListener(o -> requestLayout());
        columns.addListener(o -> requestLayout());
        gap.addListener(o -> requestLayout());
        for (var p : new BooleanProperty[] {detachable, closable}) {
            // the components' buttons follow what the container allows
            p.addListener(o -> this.components.forEach(n -> n.placed(this)));
        }
        synchronized (ALL) {
            ALL.add(this);
        }
        add(components);
    }

    private void sync(ListChangeListener.Change<? extends NodeComponent> c) {
        while (c.next()) {
            for (NodeComponent removed : c.getRemoved()) {
                if (!components.contains(removed)) {
                    getChildren().remove(removed);
                    if (removed.getContainer() == this) {
                        removed.placed(null);
                    }
                }
            }
            for (NodeComponent added : c.getAddedSubList()) {
                NodeContainer old = added.getContainer();
                if (old != null && old != this) {
                    old.getComponents().remove(added);
                }
                if (!getChildren().contains(added)) {
                    getChildren().add(getChildren().size() - 1, added);
                }
            }
        }
        // children in the components' order, the indicator on top
        List<Node> order = new ArrayList<>(components);
        order.add(indicator);
        if (!getChildren().equals(order)) {
            getChildren().setAll(order);
        }
        for (NodeComponent n : components) {
            n.placed(this);
        }
        requestLayout();
    }

    // ------------------------------------------------------------------ the components

    /// The components, in layout order. Adding one here takes it out of where it was.
    public ObservableList<NodeComponent> getComponents() {
        return components;
    }

    public NodeContainer add(NodeComponent... components) {
        this.components.addAll(components);
        return this;
    }

    /// Adds one at a position (FREE layout; the others ignore it).
    public NodeContainer add(NodeComponent component, double x, double y) {
        component.freeX = x;
        component.freeY = y;
        components.add(component);
        return this;
    }

    /// Moves a component one place earlier (`by` < 0) or later in the order.
    void move(NodeComponent component, int by) {
        int i = components.indexOf(component);
        if (i < 0) {
            return;
        }
        int to = Math.max(0, Math.min(components.size() - 1, i + by));
        if (to != i) {
            components.remove(i);
            components.add(to, component);
        }
    }

    /// Moves a component here at `index` (from wherever it is), at `x, y` in a FREE container.
    void insert(NodeComponent component, int index, double x, double y) {
        if (!Double.isNaN(x)) {
            component.freeX = x;
            component.freeY = y;
        }
        NodeContainer old = component.getContainer();
        if (old == this) {
            components.remove(component);
        } else if (old != null) {
            old.getComponents().remove(component);
        }
        components.add(Math.max(0, Math.min(index, components.size())), component);
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void layoutChildren() {
        double left = snappedLeftInset();
        double top = snappedTopInset();
        double w = Math.max(0, getWidth() - left - snappedRightInset());
        double h = Math.max(0, getHeight() - top - snappedBottomInset());
        double g = gap.get();
        List<NodeComponent> list = components;
        switch (getLayout()) {
            case FREE -> {
                int i = 0;
                for (NodeComponent n : list) {
                    if (Double.isNaN(n.freeX)) {
                        // a cascade for those without a position
                        n.freeX = 16 + (i % 8) * 28;
                        n.freeY = 16 + (i % 8) * 28;
                    }
                    double cw = width(n, Math.min(n.prefWidth(-1), w));
                    double ch = height(n, Math.min(n.prefHeight(cw), h), cw);
                    double x = Math.max(0, Math.min(n.freeX, w - cw));
                    double y = Math.max(0, Math.min(n.freeY, h - ch));
                    n.resizeRelocate(left + x, top + y, cw, ch);
                    i++;
                }
            }
            case VERTICAL -> {
                double y = top;
                for (NodeComponent n : list) {
                    double cw = width(n, w);
                    double ch = height(n, n.prefHeight(cw), cw);
                    n.resizeRelocate(left, y, cw, ch);
                    y += ch + g;
                }
            }
            case HORIZONTAL -> {
                double x = left;
                for (NodeComponent n : list) {
                    double cw = width(n, n.prefWidth(h));
                    n.resizeRelocate(x, top, cw, height(n, h, cw));
                    x += cw + g;
                }
            }
            case GRID -> {
                int cols = Math.max(1, columns.get());
                double cw = (w - g * (cols - 1)) / cols;
                double y = top;
                for (int row = 0; row * cols < list.size(); row++) {
                    double rh = 0;
                    for (int c = 0; c < cols && row * cols + c < list.size(); c++) {
                        rh = Math.max(rh, list.get(row * cols + c).prefHeight(cw));
                    }
                    for (int c = 0; c < cols && row * cols + c < list.size(); c++) {
                        NodeComponent n = list.get(row * cols + c);
                        double nw = width(n, cw);
                        n.resizeRelocate(left + c * (cw + g), y, nw, height(n, rh, nw));
                    }
                    y += rh + g;
                }
            }
            case FILL -> list.forEach(n -> {
                double nw = width(n, w);
                n.resizeRelocate(left, top, nw, height(n, h, nw));
            });
        }
    }

    @Override
    protected double computePrefWidth(double height) {
        double insets = snappedLeftInset() + snappedRightInset();
        List<NodeComponent> list = components;
        double g = gap.get();
        double w = switch (getLayout()) {
            case FREE -> list.stream().mapToDouble(n -> (Double.isNaN(n.freeX) ? 16 : n.freeX) + n.prefWidth(-1))
                    .max().orElse(0);
            case VERTICAL, FILL -> list.stream().mapToDouble(n -> n.prefWidth(-1)).max().orElse(0);
            case HORIZONTAL -> list.stream().mapToDouble(n -> n.prefWidth(-1)).sum() + g * Math.max(0, list.size() - 1);
            case GRID -> {
                int cols = Math.max(1, columns.get());
                double cell = list.stream().mapToDouble(n -> n.prefWidth(-1)).max().orElse(0);
                yield cell * Math.min(cols, list.size()) + g * Math.max(0, Math.min(cols, list.size()) - 1);
            }
        };
        return w + insets;
    }

    @Override
    protected double computePrefHeight(double width) {
        double insets = snappedTopInset() + snappedBottomInset();
        List<NodeComponent> list = components;
        double g = gap.get();
        double h = switch (getLayout()) {
            case FREE -> list.stream().mapToDouble(n -> (Double.isNaN(n.freeY) ? 16 : n.freeY) + n.prefHeight(-1))
                    .max().orElse(0);
            case VERTICAL -> list.stream().mapToDouble(n -> n.prefHeight(-1)).sum() + g * Math.max(0, list.size() - 1);
            case HORIZONTAL, FILL -> list.stream().mapToDouble(n -> n.prefHeight(-1)).max().orElse(0);
            case GRID -> {
                int cols = Math.max(1, columns.get());
                double total = 0;
                for (int row = 0; row * cols < list.size(); row++) {
                    double rh = 0;
                    for (int c = 0; c < cols && row * cols + c < list.size(); c++) {
                        rh = Math.max(rh, list.get(row * cols + c).prefHeight(-1));
                    }
                    total += rh + (row > 0 ? g : 0);
                }
                yield total;
            }
        };
        return h + insets;
    }

    // ------------------------------------------------------------------ min and max

    /// A component's width, kept within the min and max it was given (sizes it computes itself don't limit it).
    private static double width(NodeComponent n, double wanted) {
        return limit(wanted, n.getMinWidth(), n.getMaxWidth(), n.prefWidth(-1));
    }

    private static double height(NodeComponent n, double wanted, double width) {
        return limit(wanted, n.getMinHeight(), n.getMaxHeight(), n.prefHeight(width));
    }

    private static double limit(double wanted, double min, double max, double pref) {
        double lo = min == Region.USE_PREF_SIZE ? pref : min >= 0 ? min : 0;
        double hi = max == Region.USE_PREF_SIZE ? pref : max >= 0 ? max : Double.MAX_VALUE;
        return Math.max(lo, Math.min(hi, wanted));
    }

    // ------------------------------------------------------------------ dropping

    /// Where a component dropped at this point (in the container's coordinates) goes: its index.
    int dropIndex(Point2D local, @Nullable NodeComponent dragged) {
        List<NodeComponent> others = components.stream().filter(n -> n != dragged).toList();
        return switch (getLayout()) {
            case FREE, FILL -> others.size();
            case VERTICAL -> (int) others.stream().filter(n -> n.getBoundsInParent().getCenterY() < local.getY()).count();
            case HORIZONTAL -> (int) others.stream().filter(n -> n.getBoundsInParent().getCenterX() < local.getX()).count();
            case GRID -> {
                int i = 0;
                for (NodeComponent n : others) {
                    Bounds b = n.getBoundsInParent();
                    boolean before = b.getMaxY() < local.getY()
                            || (b.getMinY() <= local.getY() && b.getCenterX() < local.getX());
                    if (before) {
                        i++;
                    }
                }
                yield i;
            }
        };
    }

    /// Shows where a drop at this point would go: the container lights up, and a line marks the place.
    void showDropHint(Point2D local, @Nullable NodeComponent dragged) {
        pseudoClassStateChanged(DROP_TARGET, true);
        List<NodeComponent> others = components.stream().filter(n -> n != dragged).toList();
        int index = dropIndex(local, dragged);
        Layout l = getLayout();
        if (l == Layout.FREE || l == Layout.FILL || others.isEmpty()) {
            indicator.setVisible(false);
            return;
        }
        double g = gap.get();
        double left = snappedLeftInset();
        double top = snappedTopInset();
        double w = getWidth() - left - snappedRightInset();
        double h = getHeight() - top - snappedBottomInset();
        if (l == Layout.VERTICAL) {
            double y = index < others.size() ? others.get(index).getBoundsInParent().getMinY() - g / 2
                    : others.getLast().getBoundsInParent().getMaxY() + g / 2;
            indicator.resizeRelocate(left, y - 1, w, 2);
        } else {
            Bounds b = index < others.size() ? others.get(index).getBoundsInParent() : others.getLast().getBoundsInParent();
            double x = index < others.size() ? b.getMinX() - g / 2 : b.getMaxX() + g / 2;
            double y = l == Layout.GRID ? b.getMinY() : top;
            double height = l == Layout.GRID ? b.getHeight() : h;
            indicator.resizeRelocate(x - 1, y, 2, height);
        }
        indicator.setVisible(true);
        indicator.toFront();
    }

    void hideDropHint() {
        pseudoClassStateChanged(DROP_TARGET, false);
        indicator.setVisible(false);
    }

    /// Whether it's in a window that's showing.
    boolean isShowing() {
        return getScene() != null && getScene().getWindow() != null && getScene().getWindow().isShowing()
                && isVisible();
    }

    /// The container under a point on the screen that takes drops (the innermost, if they're nested), or null.
    static @Nullable NodeContainer at(double screenX, double screenY, @Nullable NodeComponent dragged) {
        NodeContainer best = null;
        double bestArea = Double.MAX_VALUE;
        List<NodeContainer> all;
        synchronized (ALL) {
            all = new ArrayList<>(ALL);
        }
        for (NodeContainer c : all) {
            if (!c.isShowing() || !c.isAcceptsDrops() || (c.floatingHost && c.components.contains(dragged))
                    || (dragged != null && isInside(c, dragged))) {
                continue;
            }
            Bounds b = c.localToScreen(c.getBoundsInLocal());
            if (b != null && b.contains(screenX, screenY)) {
                double area = b.getWidth() * b.getHeight();
                if (area < bestArea) {
                    best = c;
                    bestArea = area;
                }
            }
        }
        return best;
    }

    /// Whether `c` is inside `component` (a container in the dragged component's own content).
    private static boolean isInside(NodeContainer c, NodeComponent component) {
        for (Node n = c.getParent(); n != null; n = n.getParent()) {
            if (n == component) {
                return true;
            }
        }
        return false;
    }

    boolean isFloatingHost() {
        return floatingHost;
    }

    void setFloatingHost(boolean value) {
        floatingHost = value;
    }

    // ------------------------------------------------------------------ properties

    public ObjectProperty<Layout> layoutProperty() {
        return layout;
    }

    public Layout getLayout() {
        return layout.get();
    }

    public void setLayout(Layout value) {
        layout.set(value);
    }

    public NodeContainer layout(Layout value) {
        layout.set(value);
        return this;
    }

    /// The columns of the GRID layout. Default 2.
    public IntegerProperty columnsProperty() {
        return columns;
    }

    public NodeContainer columns(int value) {
        columns.set(value);
        return this;
    }

    /// The space between components. Default 8.
    public DoubleProperty gapProperty() {
        return gap;
    }

    /// Whether the components can be dragged (moved, reordered, taken out). Default true.
    public BooleanProperty draggableProperty() {
        return draggable;
    }

    public boolean isDraggable() {
        return draggable.get();
    }

    public void setDraggable(boolean value) {
        draggable.set(value);
    }

    /// Whether the components can be taken out into windows of their own, or dragged to other containers.
    /// Default true.
    public BooleanProperty detachableProperty() {
        return detachable;
    }

    public boolean isDetachable() {
        return detachable.get();
    }

    public void setDetachable(boolean value) {
        detachable.set(value);
    }

    /// Whether components can be dropped in from elsewhere (their home always takes them back... if this is true).
    /// Default true.
    public BooleanProperty acceptsDropsProperty() {
        return acceptsDrops;
    }

    public boolean isAcceptsDrops() {
        return acceptsDrops.get();
    }

    public void setAcceptsDrops(boolean value) {
        acceptsDrops.set(value);
    }

    /// Whether the components can be closed. Default true.
    public BooleanProperty closableProperty() {
        return closable;
    }

    public boolean isClosable() {
        return closable.get();
    }

    public void setClosable(boolean value) {
        closable.set(value);
    }
}
