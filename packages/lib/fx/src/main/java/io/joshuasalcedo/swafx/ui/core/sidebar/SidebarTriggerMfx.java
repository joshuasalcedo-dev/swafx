package io.joshuasalcedo.swafx.ui.core.sidebar;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import javafx.scene.control.ContentDisplay;
import org.jspecify.annotations.NullMarked;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

/// shadcn's `SidebarTrigger` (`data-slot="sidebar-trigger"`): a ghost `icon-sm` [ButtonMfx] with the panel icon
/// that toggles the sidebar of the [SidebarProviderMfx] it's in. As in shadcn, your own `onAction` runs first,
/// then the toggle. Put it outside the sidebar (in the [SidebarInsetMfx]) so it stays reachable when the sidebar is
/// collapsed or hidden.
@NullMarked
public class SidebarTriggerMfx extends ButtonMfx {

    /// The style class every SidebarTriggerMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-trigger";

    public SidebarTriggerMfx() {
        super("", icon());
        variant(Variant.GHOST).size(Size.ICON_SM);
        getStyleClass().add(STYLE_CLASS);
        setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        // shadcn's <span className="sr-only">Toggle Sidebar</span>
        setAccessibleText("Toggle Sidebar");
    }

    private static FontIcon icon() {
        FontIcon i = new FontIcon(Feather.SIDEBAR);
        i.setIconSize(16);
        return i;
    }

    /// Runs `onAction`, then toggles the sidebar (shadcn: `onClick?.(event); toggleSidebar()`).
    @Override
    public void fire() {
        super.fire();
        if (!isDisabled()) {
            SidebarProviderMfx.useSidebar(this).toggleSidebar();
        }
    }
}
