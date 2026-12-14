package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.scene.Node;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarGroupContent` (`data-slot="sidebar-group-content"`): what's under a group's label, `w-full
/// text-sm`, usually a [SidebarMenuMfx].
@NullMarked
public class SidebarGroupContentMfx extends VBox {

    /// The style class every SidebarGroupContentMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-group-content";

    public SidebarGroupContentMfx() {
        this(new Node[0]);
    }

    public SidebarGroupContentMfx(Node... children) {
        super(children);
        getStyleClass().add(STYLE_CLASS);
        setMinWidth(0);
    }
}
