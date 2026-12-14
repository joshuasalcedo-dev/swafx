package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.scene.Node;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarMenu` (`<ul data-slot="sidebar-menu">`): a column of [SidebarMenuItemMfx]s, `gap-1`.
@NullMarked
public class SidebarMenuMfx extends VBox {

    /// The style class every SidebarMenuMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-menu";

    public SidebarMenuMfx() {
        this(new Node[0]);
    }

    public SidebarMenuMfx(Node... items) {
        super(items);
        getStyleClass().add(STYLE_CLASS);
        setMinWidth(0);
    }
}
