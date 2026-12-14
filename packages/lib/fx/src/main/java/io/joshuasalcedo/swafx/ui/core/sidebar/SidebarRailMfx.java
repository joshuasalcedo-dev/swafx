package io.joshuasalcedo.swafx.ui.core.sidebar;

import io.joshuasalcedo.swafx.ui.core.tooltip.TooltipMfx;
import javafx.scene.AccessibleRole;
import javafx.scene.Cursor;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarRail` (`data-slot="sidebar-rail"`): a thin strip on the sidebar's inner edge that toggles it
/// when clicked. Not a resize handle, as in shadcn. It shows a line on hover, isn't in the Tab order
/// (`tabIndex={-1}`) and its cursor points the way the sidebar will go. Pass it to [SidebarMfx] with the other
/// children.
@NullMarked
public class SidebarRailMfx extends StackPane {

    /// The style class every SidebarRailMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-rail";

    /// shadcn's `w-4`.
    static final double WIDTH = 16;

    public SidebarRailMfx() {
        getStyleClass().add(STYLE_CLASS);
        Region line = new Region();
        line.getStyleClass().add("mfx-sidebar-rail-line");
        line.setMaxWidth(2);
        line.setMaxHeight(Double.MAX_VALUE);
        getChildren().add(line);
        setFocusTraversable(false);
        setAccessibleRole(AccessibleRole.BUTTON);
        setAccessibleText("Toggle Sidebar");
        TooltipMfx.install(this, "Toggle Sidebar");
        addEventHandler(MouseEvent.MOUSE_ENTERED, e -> setCursor(cursor()));
        addEventHandler(MouseEvent.MOUSE_CLICKED, e -> {
            if (e.getButton() == MouseButton.PRIMARY) {
                SidebarProviderMfx.useSidebar(this).toggleSidebar();
                setCursor(cursor());
            }
        });
    }

    /// shadcn: `in-data-[side=left]:cursor-w-resize`, `[[data-side=left][data-state=collapsed]_&]:cursor-e-resize`.
    private Cursor cursor() {
        SidebarMfx sidebar = SidebarMfx.of(this);
        SidebarProviderMfx provider = SidebarProviderMfx.find(this);
        boolean left = sidebar == null || sidebar.getSide() == SidebarMfx.Side.LEFT;
        boolean collapsed = provider != null && provider.getState() == SidebarProviderMfx.State.COLLAPSED;
        return left != collapsed ? Cursor.W_RESIZE : Cursor.E_RESIZE;
    }
}
