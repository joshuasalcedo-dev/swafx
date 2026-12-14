package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.scene.Node;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarFooter` (`data-slot="sidebar-footer"`): the bottom of the sidebar, a column with `gap-2 p-2`.
@NullMarked
public class SidebarFooterMfx extends VBox {

    /// The style class every SidebarFooterMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-footer";

    public SidebarFooterMfx() {
        this(new Node[0]);
    }

    public SidebarFooterMfx(Node... children) {
        super(children);
        getStyleClass().add(STYLE_CLASS);
    }
}
