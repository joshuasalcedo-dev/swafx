package io.joshuasalcedo.swafx.ui.core.sidebar;

import io.joshuasalcedo.swafx.ui.core.scrollarea.ScrollAreaMfx;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarContent` (`data-slot="sidebar-content"`): the part of the sidebar that scrolls, a
/// [ScrollAreaMfx] around a column of [SidebarGroupMfx]s with `gap-2`. It takes the height the header and footer
/// leave. In icon mode it stops scrolling (shadcn's `overflow-hidden`).
@NullMarked
public class SidebarContentMfx extends ScrollAreaMfx {

    /// The style class every SidebarContentMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-content";

    private final VBox items;

    public SidebarContentMfx() {
        this(new Node[0]);
    }

    public SidebarContentMfx(Node... children) {
        this(new VBox(children));
    }

    private SidebarContentMfx(VBox items) {
        super(items);
        this.items = items;
        getStyleClass().add(STYLE_CLASS);
        items.getStyleClass().add("mfx-sidebar-content-items");
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        setMinHeight(0);
        SidebarMfx.whenIconMode(this, icon -> setVbarPolicy(icon ? ScrollBarPolicy.NEVER : ScrollBarPolicy.AS_NEEDED));
    }

    /// The groups in the content.
    public ObservableList<Node> getItems() {
        return items.getChildren();
    }
}
