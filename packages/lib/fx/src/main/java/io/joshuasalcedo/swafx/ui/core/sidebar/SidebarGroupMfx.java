package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;

/// shadcn's `SidebarGroup` (`data-slot="sidebar-group"`): a section of the content, `p-2`, usually a
/// [SidebarGroupLabelMfx], a [SidebarGroupContentMfx] and maybe a [SidebarGroupActionMfx]. The action sits in the
/// top right corner (shadcn's `absolute right-3 top-3.5`), the rest in a column.
@NullMarked
public class SidebarGroupMfx extends StackPane {

    /// The style class every SidebarGroupMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-group";

    private final VBox column = new VBox();

    public SidebarGroupMfx() {
        this(new Node[0]);
    }

    public SidebarGroupMfx(Node... children) {
        getStyleClass().add(STYLE_CLASS);
        column.getStyleClass().add("mfx-sidebar-group-column");
        getChildren().add(column);
        setMinWidth(0);
        add(children);
    }

    public SidebarGroupMfx add(Node... children) {
        for (Node child : children) {
            if (child instanceof SidebarGroupActionMfx action) {
                getChildren().add(action);
                StackPane.setAlignment(action, Pos.TOP_RIGHT);
                // right-3 top-3.5, less the group's p-2
                StackPane.setMargin(action, new Insets(6, 4, 0, 0));
            } else {
                column.getChildren().add(child);
            }
        }
        return this;
    }

    /// Adds an item to the group's menu (made if needed), and returns it: set its `href`, `onAction`, badge or
    /// sub items there.
    public SidebarMenuItemMfx addItem(String text, @Nullable Ikon icon) {
        SidebarMenuItemMfx item = new SidebarMenuItemMfx(new SidebarMenuButtonMfx(text, icon == null ? null : icon(icon))
                .tooltip(text));
        menu().getChildren().add(item);
        return item;
    }

    /// The group's menu (made if needed, in a [SidebarGroupContentMfx]).
    public SidebarMenuMfx menu() {
        for (Node n : column.getChildren()) {
            if (n instanceof SidebarGroupContentMfx c) {
                for (Node m : c.getChildren()) {
                    if (m instanceof SidebarMenuMfx menu) {
                        return menu;
                    }
                }
                SidebarMenuMfx menu = new SidebarMenuMfx();
                c.getChildren().add(menu);
                return menu;
            }
        }
        SidebarMenuMfx menu = new SidebarMenuMfx();
        column.getChildren().add(new SidebarGroupContentMfx(menu));
        return menu;
    }

    static FontIcon icon(Ikon ikon) {
        FontIcon i = new FontIcon(ikon);
        i.setIconSize(16);
        return i;
    }

    /// The group's column: label, content and the rest (not the action).
    public ObservableList<Node> getItems() {
        return column.getChildren();
    }
}
