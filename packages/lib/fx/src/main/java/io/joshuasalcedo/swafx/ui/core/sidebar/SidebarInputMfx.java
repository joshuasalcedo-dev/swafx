package io.joshuasalcedo.swafx.ui.core.sidebar;

import io.joshuasalcedo.swafx.ui.core.input.InputMfx;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarInput` (`data-slot="sidebar-input"`): an [InputMfx] for the sidebar, `h-8 w-full
/// bg-background shadow-none`, such as a search field in the header.
@NullMarked
public class SidebarInputMfx extends InputMfx {

    /// The style class every SidebarInputMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-input";

    public SidebarInputMfx() {
        this("");
    }

    public SidebarInputMfx(String prompt) {
        super(prompt);
        getStyleClass().add(STYLE_CLASS);
    }
}
