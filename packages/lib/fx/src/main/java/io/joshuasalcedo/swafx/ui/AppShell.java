package io.joshuasalcedo.swafx.ui;

import io.joshuasalcedo.swafx.ui.core.badge.BadgeMfx;
import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.ui.core.menu.MenubarMfx;
import io.joshuasalcedo.swafx.ui.core.scrollarea.ScrollAreaMfx;
import io.joshuasalcedo.swafx.ui.core.separator.SeparatorMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarContentMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarFooterMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarGroupContentMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarGroupLabelMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarGroupMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarHeaderMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarInsetMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuActionMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuButtonMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuItemMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuSubButtonMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuSubItemMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuSubMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarProviderMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarRailMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarSeparatorMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarTriggerMfx;
import io.joshuasalcedo.swafx.ui.core.toggle.SwitchMfx;
import io.joshuasalcedo.swafx.ui.core.tooltip.TooltipMfx;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

/// Builds the primary window's content for an [AppConfig.Layout]: the navigation, the in-app header, the content
/// area that shows the current page, the footer. Keeps the navigation's active item on the current page, and
/// rebuilds the navigation when pages are added after the window is up.
@NullMarked
final class AppShell {

    private final ModernFxApplication app;
    private final AppConfig config;
    /// The content area: the current view, in a scroll area for [AppConfig.ContentLayout#SCROLL].
    private final StackPane contentHost = new StackPane();
    private final VBox scrollColumn = new VBox();
    /// Each route's "is the current route" flag, kept by [#follow()].
    private final Map<String, List<Consumer<Boolean>>> active = new LinkedHashMap<>();
    /// Whether each route with children has its sub menu open (sidebar).
    private final Map<String, BooleanProperty> expanded = new LinkedHashMap<>();
    private final AppConfig.Layout layout;
    /// The parts the navigation is rebuilt into.
    private final SidebarContentMfx sidebarContent = new SidebarContentMfx();
    private final MenubarMfx menubar = new MenubarMfx();
    private final List<Menu> fixedMenus = new ArrayList<>();
    private @Nullable Menu viewMenu;
    private final HBox headerNav = new HBox();
    /// The sidebar sections made from the pages, replaced when pages are added.
    private List<Node> pageSections = List.of();
    private boolean rebuildPending;

    private AppShell(ModernFxApplication app, AppConfig config) {
        this.app = app;
        this.config = config;
        AppConfig.Layout set = config.getLayout();
        layout = set != null ? set
                : app.topRoutes().isEmpty() && config.getSidebar() == null ? AppConfig.Layout.NONE
                : AppConfig.Layout.SIDEBAR;
    }

    static Parent build(ModernFxApplication app, AppConfig config) {
        return new AppShell(app, config).build();
    }

    private Parent build() {
        contentHost.getStyleClass().add("mfx-app-content");
        VBox.setVgrow(contentHost, Priority.ALWAYS);
        if (config.getContentLayout() == AppConfig.ContentLayout.SCROLL) {
            scrollColumn.getStyleClass().add("mfx-app-scroll-content");
            ScrollAreaMfx scroll = new ScrollAreaMfx(scrollColumn);
            contentHost.getChildren().add(scroll);
        }
        Parent root = switch (layout) {
            case NONE -> column(header(List.of()));
            case SIDEBAR -> sidebarLayout();
            case MENU_BAR -> column(menuBar(), header(List.of()));
            case HEADER_MENU -> column(header(headerNavigation()));
        };
        fillNavigation();
        follow();
        app.onRoutesChanged(this::rebuildLater);
        app.onCurrentContentChanged(() -> {
            Route now = app.getCurrentRoute();
            if (now != null) {
                show(now);
            }
        });
        return root;
    }

    /// Pages added (or relabelled) after the window is up: rebuild the navigation once, after the current batch.
    private void rebuildLater() {
        if (rebuildPending) {
            return;
        }
        rebuildPending = true;
        javafx.application.Platform.runLater(() -> {
            rebuildPending = false;
            fillNavigation();
            Route now = app.getCurrentRoute();
            if (now != null) {
                mark(now);
            }
        });
    }

    /// (Re)fills the navigation from the app's pages, keeping which sub menus are open.
    private void fillNavigation() {
        Map<String, Boolean> open = new LinkedHashMap<>();
        expanded.forEach((id, p) -> open.put(id, p.get()));
        active.clear();
        expanded.clear();
        switch (layout) {
            case SIDEBAR -> {
                if (config.getSidebar() == null) {
                    fillSidebar();
                }
            }
            case MENU_BAR -> fillMenuBar();
            case HEADER_MENU -> fillHeaderNav();
            case NONE -> {
            }
        }
        open.forEach((id, was) -> {
            BooleanProperty p = expanded.get(id);
            if (p != null && was) {
                p.set(true);
            }
        });
    }

    // ------------------------------------------------------------------ content and frame

    /// Shows the current route's view (or the config's content) now and on each navigation, and marks the
    /// navigation's active item.
    private void follow() {
        Route now = app.getCurrentRoute();
        if (now == null) {
            Node content = config.getContent();
            show(content != null ? content : new StackPane());
        } else {
            show(now);
        }
        app.currentRouteProperty().addListener((obs, old, route) -> {
            if (route != null) {
                show(route);
            }
        });
    }

    private void show(Route route) {
        mark(route);
        show(route.isPage() ? route.open() : new StackPane());
    }

    /// Marks the route's items active (and only those), and opens the sub menus above it and its own.
    private void mark(Route route) {
        active.forEach((id, flags) -> flags.forEach(f -> f.accept(id.equals(route.id()))));
        for (Route r = route; r != null; r = app.parentOf(r)) {
            BooleanProperty open = expanded.get(r.id());
            if (open != null) {
                open.set(true);
            }
        }
    }

    private void show(Node view) {
        if (config.getContentLayout() == AppConfig.ContentLayout.SCROLL) {
            scrollColumn.getChildren().setAll(view);
        } else {
            contentHost.getChildren().setAll(view);
        }
    }

    private void onActive(Route route, Consumer<Boolean> flag) {
        active.computeIfAbsent(route.id(), k -> new ArrayList<>()).add(flag);
    }

    private VBox column(@Nullable Node... top) {
        VBox column = new VBox();
        column.getStyleClass().add("mfx-app-shell");
        for (Node n : top) {
            if (n != null) {
                column.getChildren().add(n);
            }
        }
        column.getChildren().add(contentHost);
        Node footer = footer();
        if (footer != null) {
            column.getChildren().add(footer);
        }
        return column;
    }

    /// The in-app header: `leading` (sidebar trigger, brand, navigation), the config's header, the commands shown
    /// with the navigation and the theme selector (except where the sidebar or menu bar has them). Null when empty
    /// or turned off.
    private @Nullable Node header(List<Node> leading) {
        if (!config.isShowHeader()) {
            return null;
        }
        HBox bar = new HBox();
        bar.getStyleClass().add("mfx-app-header");
        bar.getChildren().addAll(leading);
        if (config.getHeader() != null) {
            Node extra = config.getHeader();
            HBox.setHgrow(extra, Priority.ALWAYS);
            bar.getChildren().add(extra);
        }
        boolean navLayout = layout == AppConfig.Layout.HEADER_MENU || layout == AppConfig.Layout.NONE;
        List<Node> trailing = new ArrayList<>();
        if (navLayout) {
            for (AppCommand c : app.commands()) {
                if (c.isInNavigation()) {
                    ButtonMfx b = new ButtonMfx(c.label(), c.icon() == null ? null : icon(c.icon()))
                            .variant(ButtonMfx.Variant.GHOST).size(ButtonMfx.Size.SM);
                    b.setOnAction(e -> c.run());
                    trailing.add(b);
                }
            }
            if (config.getThemeSelector() != AppConfig.ThemeSelector.NONE) {
                trailing.add(app.createThemeSelector(config.getThemeSelector()));
            }
        }
        if (bar.getChildren().isEmpty() && trailing.isEmpty()) {
            return null;
        }
        if (!trailing.isEmpty()) {
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            bar.getChildren().add(spacer);
            bar.getChildren().addAll(trailing);
        }
        bar.setMinHeight(Region.USE_PREF_SIZE);
        return bar;
    }

    private @Nullable Node footer() {
        Node extra = config.getFooter();
        BadgeMfx badge = config.getVersionPlacement() == AppConfig.VersionPlacement.FOOTER ? versionBadge() : null;
        if (extra == null && badge == null) {
            return null;
        }
        HBox bar = new HBox();
        bar.getStyleClass().add("mfx-app-footer");
        if (extra != null) {
            HBox.setHgrow(extra, Priority.ALWAYS);
            bar.getChildren().add(extra);
        }
        if (badge != null) {
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            bar.getChildren().addAll(spacer, badge);
        }
        bar.setMinHeight(Region.USE_PREF_SIZE);
        return bar;
    }

    // ------------------------------------------------------------------ branding

    static Node letterMark(String name, double size) {
        String letter = name.isBlank() ? "?" : name.strip().substring(0, 1).toUpperCase();
        Label mark = new Label(letter);
        mark.getStyleClass().add("mfx-app-logo-letter");
        mark.setStyle("-fx-font-size: " + Math.round(size * 0.45) + "px;");
        StackPane logo = new StackPane(mark);
        logo.getStyleClass().add("mfx-app-logo");
        logo.setMinSize(size, size);
        logo.setPrefSize(size, size);
        logo.setMaxSize(size, size);
        return logo;
    }

    private @Nullable BadgeMfx versionBadge() {
        String version = config.getVersion();
        if (version == null) {
            return null;
        }
        BadgeMfx badge = new BadgeMfx(version).variant(BadgeMfx.Variant.SECONDARY);
        badge.getStyleClass().add("mfx-app-version");
        badge.setMouseTransparent(true);
        return badge;
    }

    private @Nullable BadgeMfx brandBadge() {
        return config.getVersionPlacement() == AppConfig.VersionPlacement.BRAND ? versionBadge() : null;
    }

    /// Logo, name and maybe the version, for the header and the menu bar.
    private Node brand() {
        Label name = new Label(config.getName());
        name.getStyleClass().add("mfx-app-name");
        HBox brand = new HBox(app.logo(24), name);
        BadgeMfx badge = brandBadge();
        if (badge != null) {
            brand.getChildren().add(badge);
        }
        brand.getStyleClass().add("mfx-app-brand");
        return brand;
    }

    private static FontIcon icon(Ikon ikon) {
        FontIcon i = new FontIcon(ikon);
        i.setIconSize(16);
        return i;
    }

    // ------------------------------------------------------------------ SIDEBAR

    private Parent sidebarLayout() {
        SidebarMfx own = config.getSidebar();
        SidebarMfx nav = own != null ? own : generatedSidebar();
        Consumer<SidebarMfx> customize = config.getSidebarCustomizer();
        if (customize != null) {
            customize.accept(nav);
        }
        // links: an href is a page's path; the current page's link is active
        nav.setOnHref(this::openHref);
        Route now = app.getCurrentRoute();
        nav.setActiveHref(now == null ? null : now.id());
        app.currentRouteProperty().addListener((obs, old, route) -> nav.setActiveHref(route == null ? null : route.id()));
        app.sidebarBuilt(nav);

        // the inset: the trigger stays in the header, so it's reachable when the sidebar is collapsed or a sheet
        SeparatorMfx line = new SeparatorMfx().orientation(SeparatorMfx.Orientation.VERTICAL);
        line.setMaxHeight(16);
        Node header = header(List.of(new SidebarTriggerMfx(), line));
        SidebarInsetMfx inset = new SidebarInsetMfx();
        if (header != null) {
            inset.getChildren().add(header);
        }
        inset.getChildren().add(contentHost);
        Node footerBar = footer();
        if (footerBar != null) {
            inset.getChildren().add(footerBar);
        }
        return new SidebarProviderMfx(nav, inset);
    }

    /// A link in the sidebar: opens the page at its path, and on a narrow window closes the sheet.
    private void openHref(String path) {
        app.navigate(path);
        SidebarProviderMfx provider = contentHost.getParent() == null ? null : SidebarProviderMfx.find(contentHost);
        if (provider != null && provider.isMobile()) {
            provider.setOpenMobile(false);
        }
    }

    /// The sidebar made from the pages: brand, a section per group, the commands and theme selector, the rail.
    private SidebarMfx generatedSidebar() {
        SidebarMfx nav = new SidebarMfx().variant(config.getSidebarVariant())
                .collapsible(config.getSidebarCollapsible()).side(config.getSidebarSide());
        // the header: the brand as shadcn's team-switcher button, with the version badge at the end of its row
        SidebarMenuButtonMfx brand = new SidebarMenuButtonMfx(config.getName(), app.logo(32))
                .size(SidebarMenuButtonMfx.Size.LG).tooltip(config.getName()
                        + (config.getVersion() == null ? "" : " " + config.getVersion()));
        brand.getStyleClass().add("mfx-app-name");
        brand.setFocusTraversable(false);
        SidebarMenuItemMfx brandItem = new SidebarMenuItemMfx(brand);
        BadgeMfx badge = brandBadge();
        if (badge != null) {
            brandItem.getRow().add(badge);
            StackPane.setAlignment(badge, Pos.CENTER_RIGHT);
            StackPane.setMargin(badge, new Insets(0, 8, 0, 0));
            badge.visibleProperty().bind(nav.iconModeProperty().not());
            // room for the badge, except in icon mode where the button is a square
            brand.styleProperty().bind(Bindings.when(nav.iconModeProperty()).then("")
                    .otherwise("-fx-padding: 8 48 8 8;"));
        }
        nav.add(new SidebarHeaderMfx(new SidebarMenuMfx(brandItem)));

        nav.add(sidebarContent);

        // the footer: commands shown with the navigation, the theme selector
        List<Node> footer = new ArrayList<>();
        SidebarMenuMfx commandMenu = new SidebarMenuMfx();
        for (AppCommand c : app.commands()) {
            if (c.isInNavigation()) {
                SidebarMenuButtonMfx b = new SidebarMenuButtonMfx(c.label(), c.icon() == null ? null : icon(c.icon()))
                        .tooltip(c.label());
                b.setOnAction(e -> c.run());
                commandMenu.getChildren().add(new SidebarMenuItemMfx(b));
            }
        }
        if (!commandMenu.getChildren().isEmpty()) {
            footer.add(commandMenu);
        }
        if (config.getThemeSelector() != AppConfig.ThemeSelector.NONE) {
            Node selector = app.createThemeSelector(config.getThemeSelector());
            if (selector instanceof SwitchMfx toggle) {
                // collapsed to icons there's only room for the switch itself
                nav.iconModeProperty().addListener((obs, old, icon) -> toggle.setText(icon ? "" : "Dark mode"));
                TooltipMfx.install(toggle, "Dark mode");
            }
            footer.add(selector);
        }
        if (!footer.isEmpty()) {
            nav.add(new SidebarSeparatorMfx(), new SidebarFooterMfx(footer.toArray(Node[]::new)));
        }
        nav.add(new SidebarRailMfx());
        return nav;
    }

    /// The pages: a labelled section per top-level group, the top-level pages together.
    private void fillSidebar() {
        List<Node> sections = new ArrayList<>();
        SidebarMenuMfx loose = null;
        for (Route top : app.topRoutes()) {
            if (!top.isPage() && !top.children().isEmpty()) {
                loose = null;
                SidebarMenuMfx menu = new SidebarMenuMfx();
                for (Route r : top.children()) {
                    menu.getChildren().add(menuItem(r));
                }
                sections.add(new SidebarGroupMfx(new SidebarGroupLabelMfx(top.label()), new SidebarGroupContentMfx(menu)));
            } else {
                if (loose == null) {
                    loose = new SidebarMenuMfx();
                    sections.add(new SidebarGroupMfx(new SidebarGroupContentMfx(loose)));
                }
                loose.getChildren().add(menuItem(top));
            }
        }
        // only the sections made from the pages: what the app added to the content stays, after them
        sidebarContent.getItems().removeAll(pageSections);
        sidebarContent.getItems().addAll(0, sections);
        pageSections = sections;
    }

    private SidebarMenuItemMfx menuItem(Route route) {
        SidebarMenuButtonMfx button = new SidebarMenuButtonMfx(route.label(),
                route.icon() == null ? null : icon(route.icon())).tooltip(route.label());
        button.getStyleClass().addAll(route.styleClasses());
        SidebarMenuItemMfx item = new SidebarMenuItemMfx(button);
        if (route.isPage()) {
            onActive(route, button::setActive);
        }
        if (route.children().isEmpty()) {
            button.setOnAction(e -> open(route));
            return item;
        }
        BooleanProperty open = new SimpleBooleanProperty(false);
        expanded.put(route.id(), open);
        SidebarMenuSubMfx sub = subMenu(route.children());
        sub.visibleProperty().bind(open);
        sub.managedProperty().bind(open);
        FontIcon chevron = icon(Feather.CHEVRON_RIGHT);
        chevron.rotateProperty().bind(Bindings.when(open).then(90).otherwise(0));
        SidebarMenuActionMfx toggle = new SidebarMenuActionMfx(chevron);
        toggle.setAccessibleText("Show what's in " + route.label());
        toggle.setOnAction(e -> open.set(!open.get()));
        button.setOnAction(e -> {
            if (route.isPage()) {
                open(route);
            } else {
                open.set(!open.get());
            }
        });
        item.add(toggle, sub);
        return item;
    }

    private SidebarMenuSubMfx subMenu(List<Route> routes) {
        SidebarMenuSubMfx sub = new SidebarMenuSubMfx();
        for (Route route : routes) {
            SidebarMenuSubButtonMfx button = new SidebarMenuSubButtonMfx(route.label(),
                    route.icon() == null ? null : icon(route.icon()));
            button.getStyleClass().addAll(route.styleClasses());
            if (route.isPage()) {
                onActive(route, button::setActive);
                button.setOnAction(e -> open(route));
            } else {
                // only the parent of what's under it: a heading
                button.setMouseTransparent(true);
                button.setFocusTraversable(false);
                button.getStyleClass().add("mfx-app-route-heading");
            }
            SidebarMenuSubItemMfx item = new SidebarMenuSubItemMfx(button);
            if (!route.children().isEmpty()) {
                item.getChildren().add(subMenu(route.children()));
            }
            sub.getChildren().add(item);
        }
        return sub;
    }

    /// A click in the navigation: opens the route, and on a narrow window closes the sheet the sidebar is in.
    private void open(Route route) {
        app.navigate(route.id());
        SidebarProviderMfx provider = contentHost.getParent() == null ? null
                : SidebarProviderMfx.find(contentHost);
        if (provider != null && provider.isMobile()) {
            provider.setOpenMobile(false);
        }
    }

    // ------------------------------------------------------------------ MENU_BAR

    private Node menuBar() {
        Map<String, Menu> menus = new LinkedHashMap<>();
        for (AppCommand c : app.commands()) {
            Menu menu = menus.computeIfAbsent(c.menu(), Menu::new);
            MenuItem item = new MenuItem(c.label(), c.icon() == null ? null : icon(c.icon()));
            item.setId("command-" + c.id());
            if (c.accelerator() != null) {
                item.setAccelerator(c.accelerator());
            }
            item.setOnAction(e -> c.run());
            if (c.id().equals("quit") && !menu.getItems().isEmpty()) {
                menu.getItems().add(new SeparatorMenuItem());
            }
            menu.getItems().add(item);
        }
        fixedMenus.addAll(menus.values());
        if (config.getThemeSelector() != AppConfig.ThemeSelector.NONE) {
            Menu theme = new Menu("Theme");
            ToggleGroup modes = new ToggleGroup();
            for (ThemeMfx.Mode mode : ThemeMfx.Mode.values()) {
                RadioMenuItem item = new RadioMenuItem(mode.name().charAt(0) + mode.name().substring(1).toLowerCase());
                item.setToggleGroup(modes);
                item.setSelected(app.getThemeMode() == mode);
                item.setOnAction(e -> app.setThemeMode(mode));
                app.themeModeProperty().addListener((obs, old, now) -> item.setSelected(now == mode));
                theme.getItems().add(item);
            }
            Menu view = menus.get("View");
            if (view != null) {
                view.getItems().add(theme);
            } else {
                viewMenu = new Menu("View", null, theme);
            }
        }
        menubar.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(menubar, Priority.ALWAYS);
        HBox row = new HBox(brand(), menubar);
        row.getStyleClass().add("mfx-app-menubar-row");
        row.setMinHeight(Region.USE_PREF_SIZE);
        return row;
    }

    /// The menus: the commands' (File...), then Go for the top-level pages and one per top-level group, then View.
    private void fillMenuBar() {
        ToggleGroup group = new ToggleGroup();
        Menu go = null;
        List<Menu> routeMenus = new ArrayList<>();
        for (Route top : app.topRoutes()) {
            if (!top.isPage() && !top.children().isEmpty()) {
                Menu menu = new Menu(top.label());
                for (Route r : top.children()) {
                    menu.getItems().add(menuItem(r, group));
                }
                routeMenus.add(menu);
            } else {
                if (go == null) {
                    go = new Menu("Go");
                    routeMenus.add(0, go);
                }
                go.getItems().add(menuItem(top, group));
            }
        }
        List<Menu> all = new ArrayList<>(fixedMenus);
        all.addAll(routeMenus);
        if (viewMenu != null) {
            all.add(viewMenu);
        }
        menubar.getMenus().setAll(all);
    }

    private MenuItem menuItem(Route route, ToggleGroup group) {
        if (route.children().isEmpty()) {
            return radio(route, group);
        }
        Menu menu = new Menu(route.label(), route.icon() == null ? null : icon(route.icon()));
        if (route.isPage()) {
            menu.getItems().addAll(radio(route, group), new SeparatorMenuItem());
        }
        for (Route child : route.children()) {
            menu.getItems().add(menuItem(child, group));
        }
        return menu;
    }

    private RadioMenuItem radio(Route route, ToggleGroup group) {
        RadioMenuItem item = new RadioMenuItem(route.label(), route.icon() == null ? null : icon(route.icon()));
        item.setId("route-" + route.id());
        item.setToggleGroup(group);
        item.setDisable(!route.isPage());
        item.setOnAction(e -> app.navigate(route.id()));
        onActive(route, item::setSelected);
        return item;
    }

    // ------------------------------------------------------------------ HEADER_MENU

    private List<Node> headerNavigation() {
        headerNav.getStyleClass().add("mfx-app-header-nav");
        return List.of(brand(), headerNav);
    }

    /// A button per top-level page, a dropdown per top-level group.
    private void fillHeaderNav() {
        List<Node> out = new ArrayList<>();
        for (Route top : app.topRoutes()) {
            if (top.children().isEmpty()) {
                ButtonMfx b = new ButtonMfx(top.label(), top.icon() == null ? null : icon(top.icon()))
                        .variant(ButtonMfx.Variant.GHOST).size(ButtonMfx.Size.SM);
                b.getStyleClass().addAll(top.styleClasses());
                b.setOnAction(e -> app.navigate(top.id()));
                onActive(top, on -> b.variant(on ? ButtonMfx.Variant.SECONDARY : ButtonMfx.Variant.GHOST));
                out.add(b);
            } else {
                // a dropdown with the group's routes; it looks active while one of them is open
                ButtonMfx b = new ButtonMfx(top.label(), icon(Feather.CHEVRON_DOWN))
                        .variant(ButtonMfx.Variant.GHOST).size(ButtonMfx.Size.SM);
                b.setContentDisplay(ContentDisplay.RIGHT);
                ContextMenu menu = new ContextMenu();
                ToggleGroup group = new ToggleGroup();
                if (top.isPage()) {
                    menu.getItems().addAll(radio(top, group), new SeparatorMenuItem());
                }
                for (Route r : top.children()) {
                    menu.getItems().add(menuItem(r, group));
                }
                b.setOnAction(e -> menu.show(b, Side.BOTTOM, 0, 4));
                // active while one of its pages is: every page under it marks it
                for (Route r : app.getRoutes()) {
                    if (r != top && within(r, top)) {
                        onActive(r, on -> {
                            Route now = app.getCurrentRoute();
                            b.variant(now != null && within(now, top) ? ButtonMfx.Variant.SECONDARY
                                    : ButtonMfx.Variant.GHOST);
                        });
                    }
                }
                out.add(b);
            }
        }
        headerNav.getChildren().setAll(out);
    }

    private boolean within(Route route, Route ancestor) {
        for (Route r = route; r != null; r = app.parentOf(r)) {
            if (r == ancestor) {
                return true;
            }
        }
        return false;
    }
}
