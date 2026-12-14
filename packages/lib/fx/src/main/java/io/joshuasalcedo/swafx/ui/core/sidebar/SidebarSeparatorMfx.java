package io.joshuasalcedo.swafx.ui.core.sidebar;

import io.joshuasalcedo.swafx.ui.core.separator.SeparatorMfx;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarSeparator` (`data-slot="sidebar-separator"`): a [SeparatorMfx] in the sidebar's border colour,
/// `mx-2`.
@NullMarked
public class SidebarSeparatorMfx extends SeparatorMfx {

    /// The style class every SidebarSeparatorMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-separator";

    public SidebarSeparatorMfx() {
        getStyleClass().add(STYLE_CLASS);
    }
}
