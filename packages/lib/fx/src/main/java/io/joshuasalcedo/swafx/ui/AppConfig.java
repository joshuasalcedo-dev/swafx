package io.joshuasalcedo.swafx.ui;

import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMfx;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;
import io.joshuasalcedo.swafx.utils.theme.typography.Typography;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.scene.Node;
import javafx.scene.image.Image;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// How a [ModernFxApplication] looks and behaves: [ModernFxApplication#config()], there from the start with a
/// default for every setting (the name comes from the app's class). Fill it in from the app's constructor,
/// `initialize()` or `configure(AppConfig)`; it's read when the primary window is built, and can't change after
/// that. A single-view app needs only its content:
///
/// ```java
/// app.title("Hello").content(new Label("Hello, world"));
/// ```
///
/// An app with pages adds them with [ModernFxApplication#page(String, java.util.function.Supplier)] and gets a
/// sidebar; the config is for the rest:
///
/// ```java
/// app.name("Notes").version("1.2")
///         .command(AppCommand.of("settings", "Settings", this::openSettings).accelerator("Shortcut+Comma"))
///         .initialRoute("library/films");
/// ```
@NullMarked
public final class AppConfig {

    /// The primary window's preset.
    public enum Layout {
        /// The content alone (or the current page), with the [#header(Node)] and [#footer(Node)] if set.
        NONE,
        /// A collapsible [io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMfx] with the pages, a trigger in the header.
        /// The default for an app with pages.
        SIDEBAR,
        /// A [io.joshuasalcedo.swafx.ui.core.menu.MenubarMfx]: the commands' menus, a menu per group of pages, View.
        MENU_BAR,
        /// A header with the brand, a button per page (a dropdown per group) and the commands.
        HEADER_MENU
    }

    /// How the current view sits in the content area.
    public enum ContentLayout {
        /// Fills the area; the view does its own scrolling.
        FILL,
        /// In a scroll area that scrolls down, with 32px padding.
        SCROLL
    }

    /// Where the version badge shows. Nowhere when there is no [#version(String)].
    public enum VersionPlacement {
        /// Next to the app's name, in the sidebar header or the header (the default).
        BRAND,
        /// After the name in the window title: "Notes 1.2".
        TITLE,
        /// In the footer bar.
        FOOTER,
        /// Nowhere.
        NONE
    }

    /// The light/dark control the shell shows: in the sidebar footer, the header, or the menu bar's View menu.
    public enum ThemeSelector {
        /// None (the mode can still be changed in code).
        NONE,
        /// A "Dark mode" switch.
        SWITCH,
        /// Light, Dark and System.
        MODES
    }

    /// What the primary window's close button does.
    public enum ClosePolicy {
        /// Requests quitting the app ([ModernFxApplication#requestQuit()]): cancelable, then every window closes.
        QUIT,
        /// Closes the primary window only. The app goes on while other windows are open, and then ends or not as
        /// JavaFX's implicit exit says.
        HIDE
    }

    private String name;
    private boolean frozen;
    private @Nullable String title;
    private @Nullable String version;
    private VersionPlacement versionPlacement = VersionPlacement.BRAND;
    private @Nullable Supplier<Node> logo;
    private final List<Image> icons = new ArrayList<>();
    private @Nullable Layout layout;
    private ContentLayout contentLayout = ContentLayout.FILL;
    private @Nullable Node content;
    private @Nullable Node header;
    private @Nullable Node footer;
    private boolean showHeader = true;
    private double width = 1024;
    private double height = 720;
    private double minWidth = 360;
    private double minHeight = 240;
    private double maxWidth = Double.MAX_VALUE;
    private double maxHeight = Double.MAX_VALUE;
    private boolean titleBar;
    private boolean theme = true;
    private ThemeMfx.Mode themeMode = ThemeMfx.Mode.SYSTEM;
    private ThemeMfx.LookAndFeel lookAndFeel = ThemeMfx.LookAndFeel.MODERNFX;
    private ThemeSelector themeSelector = ThemeSelector.NONE;
    private SidebarMfx.Variant sidebarVariant = SidebarMfx.Variant.SIDEBAR;
    private SidebarMfx.Collapsible sidebarCollapsible = SidebarMfx.Collapsible.OFFCANVAS;
    private SidebarMfx.Side sidebarSide = SidebarMfx.Side.LEFT;
    private @Nullable Boolean dev;
    private @Nullable SidebarMfx sidebar;
    private @Nullable Consumer<SidebarMfx> sidebarCustomizer;
    private Typography typography = Typography.GEIST;
    private ClosePolicy closePolicy = ClosePolicy.QUIT;
    private @Nullable String initialRoute;
    private final List<AppCommand> commands = new ArrayList<>();
    private boolean quitCommand = true;

    AppConfig(String name) {
        this.name = name;
    }

    /// Read: from now on the setters throw.
    void freeze() {
        frozen = true;
    }

    private void editable() {
        if (frozen) {
            throw new IllegalStateException("the window is built: set the config in the constructor, initialize() or "
                    + "configure(), or change the window through its Stage");
        }
    }

    // ------------------------------------------------------------------ builders

    /// The layout, in one place: the preset and its options.
    ///
    /// ```java
    /// app.layout(l -> l.sidebar().floating().collapseToIcons().scroll().header(searchField));
    /// ```
    public AppConfig layout(Consumer<LayoutBuilder> layout) {
        editable();
        layout.accept(new LayoutBuilder(this));
        return this;
    }

    /// The theme, in one place: on or off, the mode, the selector, the fonts.
    ///
    /// ```java
    /// app.theme(t -> t.dark().selector(AppConfig.ThemeSelector.MODES).typography(Typography.SYSTEM));
    /// ```
    public AppConfig theme(Consumer<ThemeBuilder> theme) {
        editable();
        theme.accept(new ThemeBuilder(this));
        return this;
    }

    /// The primary window, in one place: size, min size, title bar, what its close button does.
    ///
    /// ```java
    /// app.window(w -> w.size(1200, 800).minSize(640, 480).titleBar());
    /// ```
    public AppConfig window(Consumer<WindowBuilder> window) {
        editable();
        window.accept(new WindowBuilder(this));
        return this;
    }

    /// The branding, in one place: name, title, version and where it shows, logo, icons.
    ///
    /// ```java
    /// app.branding(b -> b.name("Notes").version("1.2").versionIn(AppConfig.VersionPlacement.TITLE));
    /// ```
    public AppConfig branding(Consumer<BrandingBuilder> branding) {
        editable();
        branding.accept(new BrandingBuilder(this));
        return this;
    }

    // ------------------------------------------------------------------ branding

    /// The app's name: the default window title, and the brand in the sidebar and header. Default: the app
    /// class's name in words, without "Application" (`NotesApplication` is "Notes").
    public AppConfig name(String value) {
        editable();
        name = Objects.requireNonNull(value);
        return this;
    }

    public String getName() {
        return name;
    }

    /// The primary window's title. Default: the name (and the version, with [VersionPlacement#TITLE]).
    public AppConfig title(String value) {
        editable();
        title = Objects.requireNonNull(value);
        return this;
    }

    /// The title the primary window gets.
    public String getTitle() {
        String base = title != null ? title : name;
        return versionPlacement == VersionPlacement.TITLE && version != null ? base + " " + version : base;
    }

    /// The version for the badge; no badge without one.
    public AppConfig version(@Nullable String value) {
        editable();
        version = value;
        return this;
    }

    public @Nullable String getVersion() {
        return version;
    }

    public AppConfig versionPlacement(VersionPlacement value) {
        editable();
        versionPlacement = Objects.requireNonNull(value);
        return this;
    }

    public VersionPlacement getVersionPlacement() {
        return versionPlacement;
    }

    /// The in-app logo, made for each place it shows. Default: the name's first letter in a square.
    public AppConfig logo(Supplier<Node> value) {
        editable();
        logo = Objects.requireNonNull(value);
        return this;
    }

    public @Nullable Supplier<Node> getLogo() {
        return logo;
    }

    /// The windows' icons (task bar, title bar), in several sizes. Managed windows get them too.
    public AppConfig icons(Image... values) {
        editable();
        icons.addAll(List.of(values));
        return this;
    }

    public List<Image> getIcons() {
        return Collections.unmodifiableList(icons);
    }

    // ------------------------------------------------------------------ the primary window

    public AppConfig layout(Layout value) {
        editable();
        layout = Objects.requireNonNull(value);
        return this;
    }

    /// The layout set, or null: then SIDEBAR for an app with pages, NONE for one without.
    public @Nullable Layout getLayout() {
        return layout;
    }

    public AppConfig contentLayout(ContentLayout value) {
        editable();
        contentLayout = Objects.requireNonNull(value);
        return this;
    }

    public ContentLayout getContentLayout() {
        return contentLayout;
    }

    /// The view of a single-view app. With pages, the current page shows instead.
    public AppConfig content(Node value) {
        editable();
        content = Objects.requireNonNull(value);
        return this;
    }

    public @Nullable Node getContent() {
        return content;
    }

    /// Extra content for the in-app header (after the sidebar trigger, or in the header bar).
    public AppConfig header(Node value) {
        editable();
        header = Objects.requireNonNull(value);
        return this;
    }

    public @Nullable Node getHeader() {
        return header;
    }

    /// Whether the in-app header bar shows at all. Default true (it shows when it has something in it).
    public AppConfig showHeader(boolean value) {
        editable();
        showHeader = value;
        return this;
    }

    public boolean isShowHeader() {
        return showHeader;
    }

    /// A bar at the bottom of the window, such as a status line.
    public AppConfig footer(Node value) {
        editable();
        footer = Objects.requireNonNull(value);
        return this;
    }

    public @Nullable Node getFooter() {
        return footer;
    }

    /// The primary window's first size: the content's (the scene's), without the system's frame.
    public AppConfig size(double width, double height) {
        editable();
        this.width = width;
        this.height = height;
        return this;
    }

    public double getWidth() {
        return width;
    }

    public double getHeight() {
        return height;
    }

    /// The smallest the primary window can be made.
    public AppConfig minSize(double width, double height) {
        editable();
        minWidth = width;
        minHeight = height;
        return this;
    }

    /// The largest the primary window can be made. Default: no limit.
    public AppConfig maxSize(double width, double height) {
        editable();
        maxWidth = width;
        maxHeight = height;
        return this;
    }

    public double getMaxWidth() {
        return maxWidth;
    }

    public double getMaxHeight() {
        return maxHeight;
    }

    public double getMinWidth() {
        return minWidth;
    }

    public double getMinHeight() {
        return minHeight;
    }

    /// A custom title bar instead of the system's decorations: the logo, the title, and minimize, maximize and
    /// close buttons; drag it to move the window, drag an edge to resize. Managed windows get one too, unless
    /// their [WindowSpec#titleBar(boolean)] says otherwise. Independent of the in-app [#header(Node)].
    public AppConfig titleBar(boolean value) {
        editable();
        titleBar = value;
        return this;
    }

    public boolean isTitleBar() {
        return titleBar;
    }

    public AppConfig closePolicy(ClosePolicy value) {
        editable();
        closePolicy = Objects.requireNonNull(value);
        return this;
    }

    public ClosePolicy getClosePolicy() {
        return closePolicy;
    }

    /// The sidebar's look (SIDEBAR layout): `sidebar` (default), `floating` or `inset`.
    public AppConfig sidebarVariant(SidebarMfx.Variant value) {
        editable();
        sidebarVariant = Objects.requireNonNull(value);
        return this;
    }

    public SidebarMfx.Variant getSidebarVariant() {
        return sidebarVariant;
    }

    /// How the sidebar collapses: off the window (default), to icons, or not at all.
    public AppConfig sidebarCollapsible(SidebarMfx.Collapsible value) {
        editable();
        sidebarCollapsible = Objects.requireNonNull(value);
        return this;
    }

    public SidebarMfx.Collapsible getSidebarCollapsible() {
        return sidebarCollapsible;
    }

    /// Which side the sidebar is on. Default left.
    public AppConfig sidebarSide(SidebarMfx.Side value) {
        editable();
        sidebarSide = Objects.requireNonNull(value);
        return this;
    }

    public SidebarMfx.Side getSidebarSide() {
        return sidebarSide;
    }

    /// Your own sidebar as the navigation (SIDEBAR layout), instead of one made from the pages. Its buttons'
    /// hrefs are page paths: clicking one opens the page, and the one of the current page is marked active.
    ///
    /// ```java
    /// SidebarMfx sidebar = new SidebarMfx();
    /// sidebar.addGroup("Workspace").addItem("Home", Feather.HOME).href("home");
    /// app.sidebar(sidebar);
    /// ```
    public AppConfig sidebar(SidebarMfx value) {
        editable();
        sidebar = Objects.requireNonNull(value);
        layout = Layout.SIDEBAR;
        return this;
    }

    /// Changes the sidebar once it's made (yours or the one made from the pages): add groups, items, footer...
    public AppConfig sidebar(Consumer<SidebarMfx> customize) {
        editable();
        sidebarCustomizer = Objects.requireNonNull(customize);
        if (layout == null) {
            layout = Layout.SIDEBAR;
        }
        return this;
    }

    public @Nullable SidebarMfx getSidebar() {
        return sidebar;
    }

    public @Nullable Consumer<SidebarMfx> getSidebarCustomizer() {
        return sidebarCustomizer;
    }

    // ------------------------------------------------------------------ developer tools

    /// Dev mode: the developer tools window ([ModernFxApplication#openDevTools()]) opens with the app, and F12
    /// toggles it. Default: on when the `modernfx.dev` system property or the `MODERNFX_DEV` environment
    /// variable is `true`, or the app was launched with `--dev`.
    public AppConfig dev(boolean value) {
        editable();
        dev = value;
        return this;
    }

    /// Whether dev mode was set; null when it's left to the property, the variable and `--dev`.
    public @Nullable Boolean getDev() {
        return dev;
    }

    // ------------------------------------------------------------------ theme

    /// Whether the app installs [ThemeMfx] on its windows. Default true.
    public AppConfig theme(boolean value) {
        editable();
        theme = value;
        return this;
    }

    public boolean isTheme() {
        return theme;
    }

    /// The first theme mode. Default [ThemeMfx.Mode#SYSTEM].
    public AppConfig themeMode(ThemeMfx.Mode value) {
        editable();
        themeMode = Objects.requireNonNull(value);
        return this;
    }

    public ThemeMfx.Mode getThemeMode() {
        return themeMode;
    }

    /// The control styling, independent of the operating system. Default [ThemeMfx.LookAndFeel#MODERNFX].
    public AppConfig lookAndFeel(ThemeMfx.LookAndFeel value) {
        editable();
        lookAndFeel = Objects.requireNonNull(value);
        return this;
    }

    public ThemeMfx.LookAndFeel getLookAndFeel() {
        return lookAndFeel;
    }

    /// The fonts of every themed window. Default [Typography#GEIST] (Geist and Geist Mono, bundled); also
    /// [Typography#SYSTEM], or your own with [Typography#of].
    public AppConfig typography(Typography value) {
        editable();
        typography = Objects.requireNonNull(value);
        return this;
    }

    public Typography getTypography() {
        return typography;
    }

    public AppConfig themeSelector(ThemeSelector value) {
        editable();
        themeSelector = Objects.requireNonNull(value);
        return this;
    }

    public ThemeSelector getThemeSelector() {
        return themeSelector;
    }

    // ------------------------------------------------------------------ navigation and commands

    /// The page that opens first, by path or label. Default: the first page added.
    public AppConfig initialRoute(String id) {
        editable();
        initialRoute = Objects.requireNonNull(id);
        return this;
    }

    public @Nullable String getInitialRoute() {
        return initialRoute;
    }

    /// Adds a command: a menu item in the menu bar, a button in the sidebar footer or header (if
    /// [AppCommand#inNavigation()]) and a keyboard shortcut in every managed window.
    public AppConfig command(AppCommand... values) {
        editable();
        commands.addAll(List.of(values));
        return this;
    }

    public List<AppCommand> getCommands() {
        return Collections.unmodifiableList(commands);
    }

    /// Whether the app adds its Quit command (File > Quit, Shortcut+Q). Default true.
    public AppConfig quitCommand(boolean value) {
        editable();
        quitCommand = value;
        return this;
    }

    public boolean isQuitCommand() {
        return quitCommand;
    }
}
