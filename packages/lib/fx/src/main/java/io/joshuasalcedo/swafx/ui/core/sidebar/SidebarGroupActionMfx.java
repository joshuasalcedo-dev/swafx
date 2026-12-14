package io.joshuasalcedo.swafx.ui.core.sidebar;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import javafx.scene.Node;
import javafx.scene.control.ContentDisplay;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarGroupAction` (`data-slot="sidebar-group-action"`): a small square button (`size-5`) in a
/// group's top right corner, such as "Add project". It hides in icon mode. Give it an accessible text, as shadcn
/// does with `<span className="sr-only">`.
@NullMarked
public class SidebarGroupActionMfx extends ButtonMfx {

    /// The style class every SidebarGroupActionMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-group-action";

    public SidebarGroupActionMfx() {
        this(null);
    }

    public SidebarGroupActionMfx(Node icon) {
        super("", icon);
        variant(Variant.GHOST);
        getStyleClass().add(STYLE_CLASS);
        setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        SidebarMfx.whenIconMode(this, iconMode -> setVisible(!iconMode));
    }
}
