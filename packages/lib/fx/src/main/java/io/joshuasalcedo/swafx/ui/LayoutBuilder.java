package io.joshuasalcedo.swafx.ui;

import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMfx;
import javafx.scene.Node;
import org.jspecify.annotations.NullMarked;

/// The primary window's layout, for [AppConfig#layout(java.util.function.Consumer)]: pick a preset, then its
/// options.
///
/// ```java
/// app.layout(l -> l.sidebar().floating().collapseToIcons().right()   // the preset and the sidebar's look
///         .scroll()                                                  // the page scrolls, with padding
///         .header(searchField).footer(statusLine));                  // extra bars
/// ```
@NullMarked
public final class LayoutBuilder {

    private final AppConfig config;

    LayoutBuilder(AppConfig config) {
        this.config = config;
    }

    // ------------------------------------------------------------------ the preset

    /// A collapsible sidebar with the pages (the default for an app with pages).
    public LayoutBuilder sidebar() {
        config.layout(AppConfig.Layout.SIDEBAR);
        return this;
    }

    /// A menu bar: the commands' menus, a menu per group of pages, View.
    public LayoutBuilder menuBar() {
        config.layout(AppConfig.Layout.MENU_BAR);
        return this;
    }

    /// A header with the brand, a button per page and a dropdown per group.
    public LayoutBuilder headerMenu() {
        config.layout(AppConfig.Layout.HEADER_MENU);
        return this;
    }

    /// The content alone (the default without pages).
    public LayoutBuilder plain() {
        config.layout(AppConfig.Layout.NONE);
        return this;
    }

    /// Your own sidebar as the navigation: its buttons' hrefs are page paths. See [AppConfig#sidebar(SidebarMfx)].
    public LayoutBuilder sidebar(SidebarMfx sidebar) {
        config.sidebar(sidebar);
        return this;
    }

    /// The sidebar layout, and a change to the sidebar once it's made (yours or the one made from the pages).
    public LayoutBuilder sidebar(java.util.function.Consumer<SidebarMfx> customize) {
        config.layout(AppConfig.Layout.SIDEBAR);
        config.sidebar(customize);
        return this;
    }

    // ------------------------------------------------------------------ the sidebar's look

    /// The sidebar as a panel with a border (the default).
    public LayoutBuilder docked() {
        config.sidebarVariant(SidebarMfx.Variant.SIDEBAR);
        return this;
    }

    /// The sidebar as a floating card.
    public LayoutBuilder floating() {
        config.sidebarVariant(SidebarMfx.Variant.FLOATING);
        return this;
    }

    /// The page as a rounded card inset in the sidebar's colour.
    public LayoutBuilder inset() {
        config.sidebarVariant(SidebarMfx.Variant.INSET);
        return this;
    }

    /// Collapsing slides the sidebar out of the window (the default).
    public LayoutBuilder collapseOffCanvas() {
        config.sidebarCollapsible(SidebarMfx.Collapsible.OFFCANVAS);
        return this;
    }

    /// Collapsing leaves a column of icons, with tooltips.
    public LayoutBuilder collapseToIcons() {
        config.sidebarCollapsible(SidebarMfx.Collapsible.ICON);
        return this;
    }

    /// The sidebar doesn't collapse.
    public LayoutBuilder fixed() {
        config.sidebarCollapsible(SidebarMfx.Collapsible.NONE);
        return this;
    }

    /// The sidebar on the left (the default).
    public LayoutBuilder left() {
        config.sidebarSide(SidebarMfx.Side.LEFT);
        return this;
    }

    /// The sidebar on the right.
    public LayoutBuilder right() {
        config.sidebarSide(SidebarMfx.Side.RIGHT);
        return this;
    }

    // ------------------------------------------------------------------ the content and the bars

    /// The page fills the area and does its own scrolling (the default).
    public LayoutBuilder fill() {
        config.contentLayout(AppConfig.ContentLayout.FILL);
        return this;
    }

    /// The page scrolls down, with 32px padding.
    public LayoutBuilder scroll() {
        config.contentLayout(AppConfig.ContentLayout.SCROLL);
        return this;
    }

    /// The view of a single-view app.
    public LayoutBuilder content(Node view) {
        config.content(view);
        return this;
    }

    /// Extra content for the header bar.
    public LayoutBuilder header(Node node) {
        config.header(node);
        return this;
    }

    /// No header bar.
    public LayoutBuilder noHeader() {
        config.showHeader(false);
        return this;
    }

    /// A bar at the bottom, such as a status line.
    public LayoutBuilder footer(Node node) {
        config.footer(node);
        return this;
    }
}
