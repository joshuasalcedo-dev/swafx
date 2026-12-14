package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.scene.Node;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarMenuSubItem` (`<li data-slot="sidebar-menu-sub-item">`): one row of a [SidebarMenuSubMfx],
/// usually a [SidebarMenuSubButtonMfx], and maybe a nested [SidebarMenuSubMfx] under it.
@NullMarked
public class SidebarMenuSubItemMfx extends VBox {

    /// The style class every SidebarMenuSubItemMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-menu-sub-item";

    public SidebarMenuSubItemMfx() {
        this(new Node[0]);
    }

    public SidebarMenuSubItemMfx(Node... children) {
        super(children);
        getStyleClass().add(STYLE_CLASS);
        setMinWidth(0);
    }
}
