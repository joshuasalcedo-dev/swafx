package io.joshuasalcedo.swafx.ui.core.sidebar;

import java.util.function.Consumer;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.css.PseudoClass;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// shadcn's `SidebarProvider` (`data-slot="sidebar-wrapper"`): the row that holds a [SidebarMfx] and a
/// [SidebarInsetMfx], and the one place the sidebar's state lives. The trigger, the rail, the keyboard shortcut
/// and your own code all change the same [#openProperty()] (or [#openMobileProperty()] on a narrow window).
///
/// ```java
/// SidebarMfx sidebar = new SidebarMfx();
/// SidebarInsetMfx inset = new SidebarInsetMfx(new HBox(new SidebarTriggerMfx()), main);
/// SidebarProviderMfx provider = new SidebarProviderMfx(sidebar, inset);
/// provider.setOpen(false);                         // programmatic, the same state the trigger uses
/// SidebarProviderMfx.useSidebar(anyNode).toggleSidebar();
/// ```
///
/// | shadcn                       | here                                                              |
/// |------------------------------|-------------------------------------------------------------------|
/// | `defaultOpen` (`true`)       | the `defaultOpen` constructor argument                            |
/// | `open` / `onOpenChange`      | [#openProperty()] (bind it to control it) / [#onOpenChangeProperty()] |
/// | `style={{"--sidebar-width"}}`| [#sidebarWidthProperty()], [#sidebarWidthMobileProperty()], [#sidebarWidthIconProperty()] |
/// | `useSidebar()`               | [#useSidebar(Node)]: this provider, with the same fields as methods |
/// | `useIsMobile()` (768px)      | [#mobileProperty()]: the scene is narrower than [#MOBILE_BREAKPOINT] |
/// | Ctrl/Cmd + B                 | [#KEYBOARD_SHORTCUT], on while the provider is in a scene          |
/// | the `sidebar_state` cookie   | none: JavaFX has no cookies. Keep [#isOpen()] yourself from [#onOpenChangeProperty()] and pass it as `defaultOpen` |
@NullMarked
public class SidebarProviderMfx extends HBox {

    /// The style class every SidebarProviderMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-wrapper";

    /// shadcn's `SIDEBAR_WIDTH`: 16rem.
    public static final double SIDEBAR_WIDTH = 256;
    /// shadcn's `SIDEBAR_WIDTH_MOBILE`: 18rem.
    public static final double SIDEBAR_WIDTH_MOBILE = 288;
    /// shadcn's `SIDEBAR_WIDTH_ICON`: 3rem.
    public static final double SIDEBAR_WIDTH_ICON = 48;
    /// shadcn's `SIDEBAR_KEYBOARD_SHORTCUT` ("b"): Ctrl+B, or Cmd+B on a Mac.
    public static final KeyCombination KEYBOARD_SHORTCUT = KeyCombination.keyCombination("Shortcut+B");
    /// shadcn's `useIsMobile` breakpoint: below this scene width the sidebar becomes a sheet.
    public static final double MOBILE_BREAKPOINT = 768;

    /// shadcn's `state`: `"expanded"` or `"collapsed"`.
    public enum State {
        EXPANDED,
        COLLAPSED
    }

    private static final PseudoClass INSET = PseudoClass.getPseudoClass("inset");
    private static final PseudoClass MOBILE = PseudoClass.getPseudoClass("mobile");

    private final BooleanProperty open;
    private final BooleanProperty openMobile = new SimpleBooleanProperty(this, "openMobile");
    private final ReadOnlyBooleanWrapper mobile = new ReadOnlyBooleanWrapper(this, "mobile");
    private final ReadOnlyObjectWrapper<State> state = new ReadOnlyObjectWrapper<>(this, "state");
    private final ObjectProperty<@Nullable Consumer<Boolean>> onOpenChange = new SimpleObjectProperty<>(this, "onOpenChange");
    private final DoubleProperty sidebarWidth = new SimpleDoubleProperty(this, "sidebarWidth", SIDEBAR_WIDTH);
    private final DoubleProperty sidebarWidthMobile = new SimpleDoubleProperty(this, "sidebarWidthMobile", SIDEBAR_WIDTH_MOBILE);
    private final DoubleProperty sidebarWidthIcon = new SimpleDoubleProperty(this, "sidebarWidthIcon", SIDEBAR_WIDTH_ICON);

    private final EventHandler<KeyEvent> shortcut = e -> {
        // shadcn: (event.metaKey || event.ctrlKey) && event.key === "b", on any platform
        if (e.getCode() == KeyCode.B && (e.isShortcutDown() || e.isControlDown() || e.isMetaDown())
                && !e.isAltDown() && !e.isShiftDown()) {
            e.consume();
            toggleSidebar();
        }
    };
    private final ChangeListener<Number> sceneWidth = (obs, old, w) -> mobile.set(w.doubleValue() < MOBILE_BREAKPOINT);

    public SidebarProviderMfx() {
        this(true, new SidebarMfx(), new SidebarInsetMfx());
    }

    /// Creates the provider parent for a sidebar and its page content. The sidebar is attached to this provider,
    /// which supplies the state used by its trigger, rail, responsive layout, and keyboard shortcut.
    public SidebarProviderMfx(SidebarMfx sidebar, SidebarInsetMfx inset) {
        this(true, sidebar.getSide() == SidebarMfx.Side.RIGHT ? new Node[] { inset, sidebar }
                : new Node[] { sidebar, inset });
    }

    public SidebarProviderMfx(Node... children) {
        this(true, children);
    }

    /// `defaultOpen`: whether the sidebar starts open on a wide window.

    public SidebarProviderMfx(boolean defaultOpen, Node... children) {
        super(children);
        open = new SimpleBooleanProperty(this, "open", defaultOpen);
        getStyleClass().add(STYLE_CLASS);
        setFillHeight(true);
        setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        state.set(defaultOpen ? State.EXPANDED : State.COLLAPSED);
        open.addListener((obs, was, now) -> {
            state.set(now ? State.EXPANDED : State.COLLAPSED);
            Consumer<Boolean> handler = onOpenChange.get();
            if (handler != null) {
                handler.accept(now);
            }
        });
        mobile.addListener((obs, was, now) -> {
            pseudoClassStateChanged(MOBILE, now);
            if (!now) {
                openMobile.set(false);
            }
            layoutChildrenStyles();
        });
        state.addListener((obs, was, now) -> layoutChildrenStyles());
        sceneProperty().addListener((obs, old, scene) -> {
            if (old != null) {
                old.removeEventFilter(KeyEvent.KEY_PRESSED, shortcut);
                old.widthProperty().removeListener(sceneWidth);
            }
            if (scene != null) {
                scene.addEventFilter(KeyEvent.KEY_PRESSED, shortcut);
                scene.widthProperty().addListener(sceneWidth);
                mobile.set(scene.getWidth() > 0 && scene.getWidth() < MOBILE_BREAKPOINT);
            }
        });
        getChildren().addListener((ListChangeListener<Node>) c -> linkChildren());
        linkChildren();
    }

    private void linkChildren() {
        for (Node child : getChildren()) {
            if (child instanceof SidebarMfx sidebar) {
                sidebar.attach(this);
            } else if (child instanceof SidebarInsetMfx) {
                HBox.setHgrow(child, Priority.ALWAYS);
            }
        }
        layoutChildrenStyles();
    }

    /// The inset variant: the wrapper takes the sidebar's colour and the inset becomes a rounded card with an
    /// 8px margin (no margin on the sidebar's side while it's expanded).
    void layoutChildrenStyles() {
        SidebarMfx sidebar = null;
        for (Node child : getChildren()) {
            if (child instanceof SidebarMfx s) {
                sidebar = s;
            }
        }
        boolean inset = sidebar != null && sidebar.getVariant() == SidebarMfx.Variant.INSET && !isMobile();
        pseudoClassStateChanged(INSET, inset);
        for (Node child : getChildren()) {
            if (child instanceof SidebarInsetMfx main) {
                main.setInsetVariant(inset);
                if (inset) {
                    boolean left = sidebar.getSide() == SidebarMfx.Side.LEFT;
                    boolean expanded = isOpen();
                    double near = expanded ? 0 : 8;
                    HBox.setMargin(main, new Insets(8, left ? 8 : near, 8, left ? near : 8));
                } else {
                    HBox.setMargin(main, Insets.EMPTY);
                }
            }
        }
    }

    // ------------------------------------------------------------------ useSidebar()

    /// shadcn's `useSidebar()`: the provider `node` is in (or the one whose sidebar it is in, also while that
    /// sidebar is showing as the mobile sheet). Throws, as shadcn does, when there is none.
    public static SidebarProviderMfx useSidebar(Node node) {
        SidebarProviderMfx p = find(node);
        if (p == null) {
            throw new IllegalStateException("useSidebar must be used within a SidebarProvider.");
        }
        return p;
    }

    /// The provider `node` is in, or null.
    public static @Nullable SidebarProviderMfx find(Node node) {
        for (Node n = node; n != null; n = n.getParent()) {
            if (n instanceof SidebarProviderMfx p) {
                return p;
            }
            if (n.getProperties().get(SidebarMfx.OWNER) instanceof SidebarMfx s && s.provider() != null) {
                return s.provider();
            }
        }
        return null;
    }

    /// shadcn's `toggleSidebar()`: the sheet on a narrow window, the sidebar otherwise.
    public void toggleSidebar() {
        if (isMobile()) {
            setOpenMobile(!isOpenMobile());
        } else {
            setOpen(!isOpen());
        }
    }

    /// shadcn's `open`: whether the sidebar is expanded (wide windows).
    public BooleanProperty openProperty() {
        return open;
    }

    public boolean isOpen() {
        return open.get();
    }

    /// shadcn's `setOpen`.
    public void setOpen(boolean value) {
        open.set(value);
    }

    /// shadcn's `openMobile`: whether the sheet shows (narrow windows).
    public BooleanProperty openMobileProperty() {
        return openMobile;
    }

    public boolean isOpenMobile() {
        return openMobile.get();
    }

    /// shadcn's `setOpenMobile`.
    public void setOpenMobile(boolean value) {
        openMobile.set(value);
    }

    /// shadcn's `isMobile`.
    public ReadOnlyBooleanProperty mobileProperty() {
        return mobile.getReadOnlyProperty();
    }

    public boolean isMobile() {
        return mobile.get();
    }

    /// shadcn's `state`.
    public ReadOnlyObjectProperty<State> stateProperty() {
        return state.getReadOnlyProperty();
    }

    public State getState() {
        return state.get();
    }

    /// shadcn's `onOpenChange`: called with the new value each time [#openProperty()] changes.
    public ObjectProperty<@Nullable Consumer<Boolean>> onOpenChangeProperty() {
        return onOpenChange;
    }

    public void setOnOpenChange(@Nullable Consumer<Boolean> handler) {
        onOpenChange.set(handler);
    }

    /// `--sidebar-width`.
    public DoubleProperty sidebarWidthProperty() {
        return sidebarWidth;
    }

    /// `SIDEBAR_WIDTH_MOBILE`, the sheet's width.
    public DoubleProperty sidebarWidthMobileProperty() {
        return sidebarWidthMobile;
    }

    /// `--sidebar-width-icon`.
    public DoubleProperty sidebarWidthIconProperty() {
        return sidebarWidthIcon;
    }

    public double getSidebarWidth() {
        return sidebarWidth.get();
    }

    public double getSidebarWidthIcon() {
        return sidebarWidthIcon.get();
    }
}
