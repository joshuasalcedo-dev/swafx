package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.scene.Node;
import javafx.scene.control.Label;
import org.jspecify.annotations.Nullable;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarGroupLabel` (`data-slot="sidebar-group-label"`): a group's title, `h-8 px-2 text-xs
/// font-medium text-sidebar-foreground/70`. It hides in icon mode.
///
/// shadcn's `render` (for example `render={<CollapsibleTrigger />}`) has no JavaFX equivalent; give the label a
/// graphic (a chevron) and pass it as the trigger of a `CollapsibleMfx` to make the group collapsible.
@NullMarked
public class SidebarGroupLabelMfx extends Label {

    /// The style class every SidebarGroupLabelMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-group-label";

    public SidebarGroupLabelMfx() {
        this("");
    }

    public SidebarGroupLabelMfx(String text) {
        this(text, null);
    }


    public SidebarGroupLabelMfx(String text, @Nullable Node graphic) {
        super(text, graphic);
        getStyleClass().add(STYLE_CLASS);
        setMaxWidth(Double.MAX_VALUE);
        SidebarMfx.whenIconMode(this, icon -> {
            setVisible(!icon);
            setManaged(!icon);
        });
    }
}
