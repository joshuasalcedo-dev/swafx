package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.scene.Node;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarHeader` (`data-slot="sidebar-header"`): the top of the sidebar, a column with `gap-2 p-2`.
/// It stays put while the [SidebarContentMfx] scrolls.
@NullMarked
public class SidebarHeaderMfx extends VBox {

    /// The style class every SidebarHeaderMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-header";

    public SidebarHeaderMfx() {
        this(new Node[0]);
    }

    public SidebarHeaderMfx(Node... children) {
        super(children);
        getStyleClass().add(STYLE_CLASS);
    }
}
