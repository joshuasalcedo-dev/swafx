package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.scene.Node;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarMenuSub` (`<ul data-slot="sidebar-menu-sub">`): a nested menu under a
/// [SidebarMenuItemMfx]'s button, a column of [SidebarMenuSubItemMfx]s with a line on its left (`mx-3.5 border-l
/// px-2.5 py-0.5 gap-1`). It hides in icon mode. Sub menus can nest: put one in a [SidebarMenuSubItemMfx].
///
/// To make it open and close, as in shadcn's collapsible example, pass the item's button and this to a
/// `CollapsibleMfx`, or bind [#visibleProperty()] and [#managedProperty()] yourself.
@NullMarked
public class SidebarMenuSubMfx extends VBox {

    /// The style class every SidebarMenuSubMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-menu-sub";

    public SidebarMenuSubMfx() {
        this(new Node[0]);
    }

    public SidebarMenuSubMfx(Node... items) {
        super(items);
        getStyleClass().add(STYLE_CLASS);
        setMinWidth(0);
        // hidden in icon mode (zero height, see the CSS), so visible/managed stay the caller's: open or closed
        SidebarMfx.whenIconMode(this, icon -> {
            setOpacity(icon ? 0 : 1);
            setMouseTransparent(icon);
            setFocusTraversable(false);
            getStyleClass().remove("mfx-sidebar-menu-sub-icon-mode");
            if (icon) {
                getStyleClass().add("mfx-sidebar-menu-sub-icon-mode");
            }
        });
    }
}
