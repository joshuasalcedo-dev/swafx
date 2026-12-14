package io.joshuasalcedo.swafx.ui.core.sidebar;

import io.joshuasalcedo.swafx.ui.core.skeleton.SkeletonMfx;
import java.util.concurrent.ThreadLocalRandom;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarMenuSkeleton` (`data-slot="sidebar-menu-skeleton"`): a loading row, `h-8 gap-2 px-2`, with a
/// [SkeletonMfx] for the text at a random 50–89% of the row's width, and one for the icon when `showIcon`.
@NullMarked
public class SidebarMenuSkeletonMfx extends HBox {

    /// The style class every SidebarMenuSkeletonMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-menu-skeleton";

    private final boolean showIcon;

    public SidebarMenuSkeletonMfx() {
        this(false);
    }

    /// `showIcon` (default `false`): a square for the icon before the text.
    public SidebarMenuSkeletonMfx(boolean showIcon) {
        this.showIcon = showIcon;
        getStyleClass().add(STYLE_CLASS);
        if (showIcon) {
            SkeletonMfx icon = new SkeletonMfx();
            icon.getStyleClass().add("mfx-sidebar-menu-skeleton-icon");
            getChildren().add(icon);
        }
        SkeletonMfx text = new SkeletonMfx();
        text.getStyleClass().add("mfx-sidebar-menu-skeleton-text");
        HBox.setHgrow(text, Priority.ALWAYS);
        // shadcn: `${Math.floor(Math.random() * 40) + 50}%`
        double width = (ThreadLocalRandom.current().nextInt(40) + 50) / 100.0;
        widthProperty().addListener((obs, old, w) -> text.setMaxWidth(w.doubleValue() * width));
        getChildren().add(text);
    }

    public boolean isShowIcon() {
        return showIcon;
    }
}
