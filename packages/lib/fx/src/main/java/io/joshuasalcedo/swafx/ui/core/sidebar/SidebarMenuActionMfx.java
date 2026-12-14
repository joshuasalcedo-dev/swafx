package io.joshuasalcedo.swafx.ui.core.sidebar;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.Node;
import javafx.scene.control.ContentDisplay;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// shadcn's `SidebarMenuAction` (`data-slot="sidebar-menu-action"`): a small square button (`w-5`) at the right
/// end of a [SidebarMenuItemMfx], such as a "More" menu. It hides in icon mode.
///
/// `showOnHover` (default `false`): shown only while the item is hovered, the action has the focus, or the item's
/// button is active (shadcn also keeps it while its menu is open: here, while the action is armed or showing a
/// context menu). On a narrow window it always shows, as shadcn's `md:opacity-0` does.
@NullMarked
public class SidebarMenuActionMfx extends ButtonMfx {

    /// The style class every SidebarMenuActionMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-menu-action";

    private final BooleanProperty showOnHover = new SimpleBooleanProperty(this, "showOnHover");
    private @Nullable SidebarMenuItemMfx item;

    public SidebarMenuActionMfx() {
        this(null);
    }

    public SidebarMenuActionMfx(Node icon) {
        super("", icon);
        variant(Variant.GHOST);
        getStyleClass().add(STYLE_CLASS);
        setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        showOnHover.addListener((obs, old, now) -> bindOpacity());
        SidebarMfx.whenIconMode(this, iconMode -> setVisible(!iconMode));
    }

    void attach(SidebarMenuItemMfx owner) {
        item = owner;
        bindOpacity();
    }

    private void bindOpacity() {
        opacityProperty().unbind();
        if (!isShowOnHover() || item == null) {
            setOpacity(1);
            return;
        }
        SidebarMenuItemMfx owner = item;
        opacityProperty().bind(Bindings.createDoubleBinding(() -> {
            SidebarProviderMfx p = SidebarProviderMfx.find(this);
            boolean shown = owner.isHover() || isFocused() || isArmed() || isHover()
                    || (owner.getButton() != null && owner.getButton().isActive())
                    || (p != null && p.isMobile());
            return shown ? 1.0 : 0.0;
        }, owner.hoverProperty(), focusedProperty(), armedProperty(), hoverProperty(), sceneProperty()));
    }

    /// shadcn's `showOnHover`.
    public SidebarMenuActionMfx showOnHover(boolean value) {
        showOnHover.set(value);
        return this;
    }

    public BooleanProperty showOnHoverProperty() {
        return showOnHover;
    }

    public boolean isShowOnHover() {
        return showOnHover.get();
    }
}
