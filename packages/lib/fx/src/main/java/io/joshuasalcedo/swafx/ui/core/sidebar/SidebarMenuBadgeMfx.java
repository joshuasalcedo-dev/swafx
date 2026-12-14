package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.scene.control.Label;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarMenuBadge` (`data-slot="sidebar-menu-badge"`): a count at the right end of a
/// [SidebarMenuItemMfx], `h-5 min-w-5 text-xs font-medium tabular-nums`. It doesn't take the mouse
/// (`pointer-events-none`) and hides in icon mode.
@NullMarked
public class SidebarMenuBadgeMfx extends Label {

    /// The style class every SidebarMenuBadgeMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-menu-badge";

    public SidebarMenuBadgeMfx() {
        this("");
    }

    public SidebarMenuBadgeMfx(String text) {
        super(text);
        getStyleClass().add(STYLE_CLASS);
        setMouseTransparent(true);
        SidebarMfx.whenIconMode(this, icon -> setVisible(!icon));
    }
}
