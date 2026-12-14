package io.joshuasalcedo.swafx.ui.core.sidebar;

import atlantafx.base.controls.ModalPane;
import io.joshuasalcedo.swafx.ui.core.modal.ModalMfx;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// shadcn's `Sidebar` (`data-slot="sidebar"`): the panel itself. It owns a [#header()], [#content()] and
/// [#footer()], and must be a direct child of a [SidebarProviderMfx], next to a [SidebarInsetMfx].
///
/// ```java
/// SidebarMfx sidebar = new SidebarMfx(header, content, footer, new SidebarRailMfx())
///         .side(SidebarMfx.Side.LEFT)
///         .variant(SidebarMfx.Variant.FLOATING)
///         .collapsible(SidebarMfx.Collapsible.ICON);
/// SidebarProviderMfx provider = new SidebarProviderMfx(sidebar, new SidebarInsetMfx(main));
/// ```
///
/// - `collapsible` [Collapsible#OFFCANVAS] (shadcn's default) slides the whole panel out of the window;
///   [Collapsible#ICON] narrows it to [SidebarProviderMfx#SIDEBAR_WIDTH_ICON], where menu buttons show only their
///   icon, with their tooltip, and labels, actions, badges and sub menus hide; [Collapsible#NONE] never collapses.
/// - On a narrow window ([SidebarProviderMfx#mobileProperty()]) the panel leaves the row and opens as a sheet
///   from its side, [SidebarProviderMfx#SIDEBAR_WIDTH_MOBILE] wide (except with [Collapsible#NONE]).
/// - A [SidebarRailMfx] among the children goes on the panel's inner edge, not in the column.
/// - shadcn's `dir` (right-to-left) is JavaFX's [#setNodeOrientation], and `className` is the style classes.
@NullMarked
public class SidebarMfx extends Region {

    /// The style class every SidebarMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar";

    /// Put on the panel's inner column (also while it's in the sheet), so its children can find it.
    static final String OWNER = SidebarMfx.class.getName() + ".owner";

    /// shadcn's `side`: `left` (default) or `right`.
    public enum Side {
        LEFT("mfx-sidebar-side-left"),
        RIGHT("mfx-sidebar-side-right");

        private final String styleClass;

        Side(String styleClass) {
            this.styleClass = styleClass;
        }

        /// The style class this value puts on the sidebar.
        public String styleClass() {
            return styleClass;
        }
    }

    /// shadcn's `variant`: `sidebar` (default), `floating` or `inset`.
    public enum Variant {
        SIDEBAR("mfx-sidebar-variant-sidebar"),
        FLOATING("mfx-sidebar-variant-floating"),
        INSET("mfx-sidebar-variant-inset");

        private final String styleClass;

        Variant(String styleClass) {
            this.styleClass = styleClass;
        }

        /// The style class this value puts on the sidebar.
        public String styleClass() {
            return styleClass;
        }
    }

    /// shadcn's `collapsible`: `offcanvas` (default), `icon` or `none`.
    public enum Collapsible {
        OFFCANVAS("mfx-sidebar-collapsible-offcanvas"),
        ICON("mfx-sidebar-collapsible-icon"),
        NONE("mfx-sidebar-collapsible-none");

        private final String styleClass;

        Collapsible(String styleClass) {
            this.styleClass = styleClass;
        }

        /// The style class this value puts on the sidebar.
        public String styleClass() {
            return styleClass;
        }
    }

    private static final PseudoClass COLLAPSED = PseudoClass.getPseudoClass("collapsed");
    private static final PseudoClass ICON_MODE = PseudoClass.getPseudoClass("icon");
    /// shadcn's `duration-200 ease-linear`.
    private static final Duration DURATION = Duration.millis(200);

    private final ObjectProperty<Side> side = new SimpleObjectProperty<>(this, "side", Side.LEFT);
    private final ObjectProperty<Variant> variant = new SimpleObjectProperty<>(this, "variant", Variant.SIDEBAR);
    private final ObjectProperty<Collapsible> collapsible = new SimpleObjectProperty<>(this, "collapsible",
            Collapsible.OFFCANVAS);
    private final ReadOnlyBooleanWrapper iconMode = new ReadOnlyBooleanWrapper(this, "iconMode");

    /// shadcn's `data-sidebar="sidebar"`: the column with the background, inside the clipped container.
    private final VBox inner = new VBox();
    private SidebarHeaderMfx header;
    private SidebarContentMfx content;
    private SidebarFooterMfx footer;
    /// Clips the column; SidebarMfx lays the column out itself, so the Pane mustn't resize it to its pref size.
    private final Pane container = new Pane(inner) {
        @Override
        protected void layoutChildren() {
        }
    };
    private final List<SidebarRailMfx> rails = new ArrayList<>();
    /// 1 when expanded, 0 when collapsed; animated between.
    private final DoubleProperty progress = new SimpleDoubleProperty(this, "progress", 1);
    private final Timeline animation = new Timeline();
    /// The sheet the column moves into on a narrow window.
    private final VBox sheet = new VBox();

    private @Nullable SidebarProviderMfx provider;
    private final ChangeListener<Object> providerChanged = (obs, old, now) -> update(true);
    private final ChangeListener<Boolean> openMobileChanged = (obs, old, now) -> showSheet(now);
    private final ChangeListener<Boolean> layerDisplay = (obs, old, shown) -> {
        // the user closed the sheet: a click outside it, or Escape
        if (old && !shown && provider != null && provider.isOpenMobile()) {
            provider.setOpenMobile(false);
        }
    };
    private @Nullable ModalPane layer;
    private final ObjectProperty<@Nullable Consumer<String>> onHref = new SimpleObjectProperty<>(this, "onHref");
    private final StringProperty activeHref = new SimpleStringProperty(this, "activeHref");

    /// A builder for a sidebar and everything in it: [SidebarBuilder].
    public static SidebarBuilder builder() {
        return new SidebarBuilder();
    }

    public SidebarMfx() {
        this(new javafx.scene.Node[0]);
    }

    public SidebarMfx(Node... children) {
        getStyleClass().add(STYLE_CLASS);
        parentProperty().addListener((obs, oldParent, parent) -> {
            if (parent != null && !(parent instanceof SidebarProviderMfx)) {
                throw new IllegalStateException("SidebarMfx must be a direct child of SidebarProviderMfx.");
            }
        });
        inner.getStyleClass().add("mfx-sidebar-inner");
        inner.getProperties().put(OWNER, this);
        header = new SidebarHeaderMfx();
        content = new SidebarContentMfx();
        footer = new SidebarFooterMfx();
        VBox.setVgrow(content, Priority.ALWAYS);
        inner.getChildren().addAll(header, content, footer);
        sheet.getStyleClass().addAll("mfx-sidebar-sheet");
        sheet.getProperties().put(OWNER, this);
        container.getStyleClass().add("mfx-sidebar-container");
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(container.widthProperty());
        clip.heightProperty().bind(container.heightProperty());
        container.setClip(clip);
        getChildren().add(container);
        add(children);

        // shadcn layers the fixed sidebar above the page: the rail may hang over the inset
        setViewOrder(-1);
        styleClass(side, Side::styleClass);
        styleClass(variant, Variant::styleClass);
        styleClass(collapsible, Collapsible::styleClass);
        side.addListener(providerChanged);
        variant.addListener(providerChanged);
        collapsible.addListener(providerChanged);
        progress.addListener((obs, old, now) -> requestLayout());
        update(false);
        // links: a click on a button with an href goes to onHref (also from the sheet: the column moves with it)
        inner.addEventHandler(ActionEvent.ACTION, e -> {
            String href = hrefOf(e.getTarget());
            Consumer<String> handler = onHref.get();
            if (href != null && handler != null) {
                handler.accept(href);
            }
        });
        activeHref.addListener((obs, old, now) -> markActive());
    }

    private static @Nullable String hrefOf(@Nullable Object target) {
        if (target instanceof SidebarMenuButtonMfx b) {
            return b.getHref();
        }
        if (target instanceof SidebarMenuSubButtonMfx b) {
            return b.getHref();
        }
        return null;
    }

    // ------------------------------------------------------------------ links

    /// Called with a button's href when it's clicked: how the sidebar navigates. A ModernFxApplication sets it to
    /// open the page at that path.
    public ObjectProperty<@Nullable Consumer<String>> onHrefProperty() {
        return onHref;
    }

    public void setOnHref(@Nullable Consumer<String> handler) {
        onHref.set(handler);
    }

    /// The href of where the app is: buttons with this href are active, the other buttons with an href aren't,
    /// and the sub menus holding the active one open. Buttons without an href keep their own `active`.
    public StringProperty activeHrefProperty() {
        return activeHref;
    }

    public void setActiveHref(@Nullable String href) {
        activeHref.set(href);
        markActive();
    }

    /// Marks the buttons again (for buttons added since the active href was set).
    public void markActive() {
        String now = activeHref.get();
        walk(inner, now);
    }

    private static void walk(Node node, @Nullable String now) {
        if (node instanceof SidebarMenuButtonMfx b && b.getHref() != null) {
            b.setActive(b.getHref().equals(now));
        } else if (node instanceof SidebarMenuSubButtonMfx b && b.getHref() != null) {
            boolean on = b.getHref().equals(now);
            b.setActive(on);
            if (on) {
                for (Node n = b.getParent(); n != null; n = n.getParent()) {
                    if (n instanceof SidebarMenuItemMfx item) {
                        item.setExpanded(true);
                        break;
                    }
                }
            }
        }
        if (node instanceof javafx.scene.control.ScrollPane sp && sp.getContent() != null) {
            walk(sp.getContent(), now);
        }
        if (node instanceof javafx.scene.Parent p) {
            for (Node child : p.getChildrenUnmodifiable()) {
                if (!(node instanceof javafx.scene.control.ScrollPane)) {
                    walk(child, now);
                }
            }
        }
    }

    // ------------------------------------------------------------------ adding to it, Swing style

    /// The header: the top, which doesn't scroll. Add to it with `getChildren()`.
    public SidebarHeaderMfx header() {
        return header;
    }

    public SidebarHeaderMfx getHeader() {
        return header;
    }

    /// The content: the part that scrolls, holding the groups.
    public SidebarContentMfx content() {
        return content;
    }

    public SidebarContentMfx getContent() {
        return content;
    }

    /// The footer: the bottom, which doesn't scroll. Add to it with `getChildren()`.
    public SidebarFooterMfx footer() {
        return footer;
    }

    public SidebarFooterMfx getFooter() {
        return footer;
    }

    /// Adds the app's name (and logo) to the header as its large button, and returns the button.
    public SidebarMenuButtonMfx addBrand(String name, @Nullable Node logo) {
        SidebarMenuButtonMfx button = new SidebarMenuButtonMfx(name, logo).size(SidebarMenuButtonMfx.Size.LG)
                .tooltip(name);
        header().getChildren().add(new SidebarMenuMfx(new SidebarMenuItemMfx(button)));
        return button;
    }

    /// Adds a labelled group to the content, and returns it to add items to.
    ///
    /// ```java
    /// SidebarGroupMfx workspace = sidebar.addGroup("Workspace");
    /// workspace.addItem("Home", Feather.HOME).href("home");
    /// ```
    public SidebarGroupMfx addGroup(String label) {
        SidebarGroupMfx group = new SidebarGroupMfx(new SidebarGroupLabelMfx(label));
        content().getItems().add(group);
        return group;
    }

    /// Adds a group without a label.
    public SidebarGroupMfx addGroup() {
        SidebarGroupMfx group = new SidebarGroupMfx();
        content().getItems().add(group);
        return group;
    }

    private <T> void styleClass(ObjectProperty<T> property, java.util.function.Function<T, String> styleClass) {
        getStyleClass().add(styleClass.apply(property.get()));
        property.addListener((obs, old, now) -> {
            getStyleClass().remove(styleClass.apply(old));
            getStyleClass().add(styleClass.apply(now));
        });
    }

    /// Adds children to the column; a [SidebarRailMfx] goes on the edge instead.
    public SidebarMfx add(Node... children) {
        for (Node child : children) {
            if (child instanceof SidebarRailMfx rail) {
                rails.add(rail);
                getChildren().add(rail);
            } else if (child instanceof SidebarHeaderMfx nextHeader) {
                inner.getChildren().set(inner.getChildren().indexOf(header), nextHeader);
                header = nextHeader;
            } else if (child instanceof SidebarContentMfx nextContent) {
                inner.getChildren().set(inner.getChildren().indexOf(content), nextContent);
                content = nextContent;
                VBox.setVgrow(content, Priority.ALWAYS);
            } else if (child instanceof SidebarFooterMfx nextFooter) {
                inner.getChildren().set(inner.getChildren().indexOf(footer), nextFooter);
                footer = nextFooter;
            } else {
                inner.getChildren().add(inner.getChildren().indexOf(footer), child);
            }
        }
        return this;
    }

    /// The column's children: header, content, footer and whatever else was added.
    public ObservableList<Node> getItems() {
        return inner.getChildren();
    }

    void attach(SidebarProviderMfx p) {
        if (provider == p) {
            return;
        }
        if (provider != null) {
            provider.stateProperty().removeListener(providerChanged);
            provider.mobileProperty().removeListener(providerChanged);
            provider.openMobileProperty().removeListener(openMobileChanged);
            provider.sidebarWidthProperty().removeListener(providerChanged);
            provider.sidebarWidthIconProperty().removeListener(providerChanged);
        }
        provider = p;
        p.stateProperty().addListener(providerChanged);
        p.mobileProperty().addListener(providerChanged);
        p.openMobileProperty().addListener(openMobileChanged);
        p.sidebarWidthProperty().addListener(providerChanged);
        p.sidebarWidthIconProperty().addListener(providerChanged);
        sheet.prefWidthProperty().bind(p.sidebarWidthMobileProperty());
        update(false);
    }

    @Nullable SidebarProviderMfx provider() {
        return provider;
    }

    /// The provider that must directly parent this sidebar.
    public SidebarProviderMfx getProvider() {
        if (provider == null) {
            throw new IllegalStateException("SidebarMfx must be attached to a SidebarProviderMfx.");
        }
        return provider;
    }

    private boolean collapsed() {
        return provider != null && provider.getState() == SidebarProviderMfx.State.COLLAPSED
                && getCollapsible() != Collapsible.NONE;
    }

    private boolean sheetMode() {
        return provider != null && provider.isMobile() && getCollapsible() != Collapsible.NONE;
    }

    private void update(boolean animate) {
        boolean collapsed = collapsed();
        boolean mobile = sheetMode();
        pseudoClassStateChanged(COLLAPSED, collapsed);
        iconMode.set(!mobile && collapsed && getCollapsible() == Collapsible.ICON);
        pseudoClassStateChanged(ICON_MODE, iconMode.get());
        Variant v = getVariant();
        setPadding(v == Variant.SIDEBAR ? Insets.EMPTY : new Insets(8));
        setVisible(!mobile);
        setManaged(!mobile);
        if (mobile) {
            if (provider != null && provider.isOpenMobile()) {
                showSheet(true);
            }
        } else {
            if (inner.getParent() != container) {
                hideSheet();
                container.getChildren().setAll(inner);
            }
        }
        double target = collapsed ? 0 : 1;
        animation.stop();
        if (animate && !mobile && getScene() != null && progress.get() != target) {
            animation.getKeyFrames().setAll(new KeyFrame(DURATION, new KeyValue(progress, target, Interpolator.LINEAR)));
            animation.playFromStart();
        } else {
            progress.set(target);
        }
        if (provider != null) {
            provider.layoutChildrenStyles();
        }
        requestLayout();
    }

    // ------------------------------------------------------------------ the sheet (narrow windows)

    private void showSheet(boolean show) {
        if (!sheetMode() || provider == null) {
            return;
        }
        Scene scene = provider.getScene();
        if (scene == null) {
            return;
        }
        ModalPane pane = ModalMfx.layer(scene);
        if (pane.getSkin() == null) {
            // the skin hides the pane when it's made: make it now, not in the next pulse after show()
            pane.applyCss();
        }
        if (layer != pane) {
            if (layer != null) {
                layer.displayProperty().removeListener(layerDisplay);
            }
            layer = pane;
            pane.displayProperty().addListener(layerDisplay);
        }
        if (show) {
            if (inner.getParent() != sheet) {
                sheet.getChildren().setAll(inner);
                VBox.setVgrow(inner, Priority.ALWAYS);
            }
            sheet.setMaxWidth(Region.USE_PREF_SIZE);
            sheet.setMaxHeight(Double.MAX_VALUE);
            if (pane.getContent() != sheet || !pane.isDisplay()) {
                ModalMfx.open(provider, sheet, getSide() == Side.LEFT ? Pos.CENTER_LEFT : Pos.CENTER_RIGHT,
                        getSide() == Side.LEFT ? javafx.geometry.Side.LEFT : javafx.geometry.Side.RIGHT, false);
            }
        } else {
            hideSheet();
        }
    }

    private void hideSheet() {
        if (layer != null && layer.getContent() == sheet && layer.isDisplay()) {
            layer.hide(true);
        }
    }

    // ------------------------------------------------------------------ layout

    private double expandedWidth() {
        return provider != null ? provider.getSidebarWidth() : SidebarProviderMfx.SIDEBAR_WIDTH;
    }

    private double collapsedWidth() {
        return switch (getCollapsible()) {
            case OFFCANVAS -> 0;
            // shadcn: floating and inset add their p-2 and the border: calc(--sidebar-width-icon + spacing(4) + 2px)
            case ICON -> (provider != null ? provider.getSidebarWidthIcon() : SidebarProviderMfx.SIDEBAR_WIDTH_ICON)
                    + (getVariant() == Variant.SIDEBAR ? 0 : 18);
            case NONE -> expandedWidth();
        };
    }

    private double currentWidth() {
        double p = progress.get();
        return collapsedWidth() + (expandedWidth() - collapsedWidth()) * p;
    }

    @Override
    protected double computePrefWidth(double height) {
        return currentWidth();
    }

    @Override
    protected double computeMinWidth(double height) {
        return currentWidth();
    }

    @Override
    protected double computeMaxWidth(double height) {
        return currentWidth();
    }

    @Override
    protected double computePrefHeight(double width) {
        return inner.prefHeight(-1) + snappedTopInset() + snappedBottomInset();
    }

    @Override
    protected double computeMinHeight(double width) {
        return 0;
    }

    @Override
    protected void layoutChildren() {
        double w = getWidth();
        double h = getHeight();
        container.resizeRelocate(0, 0, w, h);
        container.setVisible(w > 0.5);
        if (inner.getParent() == container) {
            double top = snappedTopInset();
            double left = snappedLeftInset();
            double right = snappedRightInset();
            double innerH = Math.max(0, h - top - snappedBottomInset());
            double full = expandedWidth();
            if (getCollapsible() == Collapsible.OFFCANVAS) {
                // the column keeps its width and slides out past the window's edge
                double innerW = full - left - right;
                double x = getSide() == Side.LEFT ? w - full + left : left;
                inner.resizeRelocate(x, top, innerW, innerH);
            } else {
                inner.resizeRelocate(left, top, Math.max(0, w - left - right), innerH);
            }
        }
        for (SidebarRailMfx rail : rails) {
            double rw = SidebarRailMfx.WIDTH;
            // centred on the inner edge: the right edge of a left sidebar
            double x = getSide() == Side.LEFT ? w - rw / 2 : -rw / 2;
            rail.resizeRelocate(x, 0, rw, h);
        }
    }

    // ------------------------------------------------------------------ properties

    public SidebarMfx side(Side value) {
        side.set(value);
        return this;
    }

    /// shadcn's `side`.
    public ObjectProperty<Side> sideProperty() {
        return side;
    }

    public void setSide(Side value) {
        side(value);
    }

    public Side getSide() {
        return side.get();
    }

    public SidebarMfx variant(Variant value) {
        variant.set(value);
        return this;
    }

    /// shadcn's `variant`.
    public ObjectProperty<Variant> variantProperty() {
        return variant;
    }

    public void setVariant(Variant value) {
        variant(value);
    }

    public Variant getVariant() {
        return variant.get();
    }

    public SidebarMfx collapsible(Collapsible value) {
        collapsible.set(value);
        return this;
    }

    /// shadcn's `collapsible`.
    public ObjectProperty<Collapsible> collapsibleProperty() {
        return collapsible;
    }

    public void setCollapsible(Collapsible value) {
        collapsible(value);
    }

    public Collapsible getCollapsible() {
        return collapsible.get();
    }

    /// shadcn's `group-data-[collapsible=icon]`: collapsed to icons, on a wide window. Menu buttons show only
    /// their icon and tooltip; labels, actions, badges and sub menus hide.
    public ReadOnlyBooleanProperty iconModeProperty() {
        return iconMode.getReadOnlyProperty();
    }

    public boolean isIconMode() {
        return iconMode.get();
    }

    // ------------------------------------------------------------------ for the parts

    /// The sidebar `node` is in (also while it shows in the sheet), or null.
    public static @Nullable SidebarMfx of(Node node) {
        for (Node n = node; n != null; n = n.getParent()) {
            if (n instanceof SidebarMfx s) {
                return s;
            }
            if (n.getProperties().get(OWNER) instanceof SidebarMfx s) {
                return s;
            }
        }
        return null;
    }

    /// Calls `apply` with whether the sidebar `node` is in is in icon mode: now, and each time that changes or
    /// `node` moves to another sidebar.
    static void whenIconMode(Node node, Consumer<Boolean> apply) {
        ChangeListener<Boolean> listener = (obs, old, now) -> apply.accept(now);
        SidebarMfx[] current = {null};
        Runnable resolve = () -> {
            SidebarMfx s = of(node);
            if (s != current[0]) {
                if (current[0] != null) {
                    current[0].iconMode.removeListener(listener);
                }
                current[0] = s;
                if (s != null) {
                    s.iconMode.addListener(listener);
                }
            }
            apply.accept(s != null && s.isIconMode());
        };
        node.sceneProperty().addListener((obs, old, scene) -> {
            if (scene != null) {
                resolve.run();
            }
        });
        resolve.run();
    }
}
