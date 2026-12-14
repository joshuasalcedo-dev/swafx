package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// shadcn's `SidebarMenuItem` (`<li data-slot="sidebar-menu-item">`): one row of a [SidebarMenuMfx]. Its
/// [SidebarMenuButtonMfx] fills the row; a [SidebarMenuActionMfx] and a [SidebarMenuBadgeMfx] sit on the row's
/// right end (shadcn's `absolute right-1`), and anything else, such as a [SidebarMenuSubMfx], goes under it.
@NullMarked
public class SidebarMenuItemMfx extends VBox {

    /// The style class every SidebarMenuItemMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-menu-item";

    private final StackPane row = new StackPane();
    private @Nullable SidebarMenuButtonMfx button;

    public SidebarMenuItemMfx() {
        this(new Node[0]);
    }

    public SidebarMenuItemMfx(Node... children) {
        getStyleClass().add(STYLE_CLASS);
        row.getStyleClass().add("mfx-sidebar-menu-item-row");
        row.setAlignment(Pos.CENTER_LEFT);
        getChildren().add(row);
        setMinWidth(0);
        add(children);
    }

    public SidebarMenuItemMfx add(Node... children) {
        for (Node child : children) {
            if (child instanceof SidebarMenuButtonMfx b) {
                button = b;
                b.setMaxWidth(Double.MAX_VALUE);
                row.getChildren().addFirst(b);
            } else if (child instanceof SidebarMenuActionMfx action) {
                row.getChildren().add(action);
                StackPane.setAlignment(action, Pos.CENTER_RIGHT);
                StackPane.setMargin(action, new Insets(0, 4, 0, 0));
                action.attach(this);
                if (button != null) {
                    // shadcn: group-has-data-[sidebar=menu-action]/menu-item:pr-8
                    button.getStyleClass().add("mfx-sidebar-menu-button-with-action");
                }
            } else if (child instanceof SidebarMenuBadgeMfx badge) {
                row.getChildren().add(badge);
                StackPane.setAlignment(badge, Pos.CENTER_RIGHT);
                StackPane.setMargin(badge, new Insets(0, 4, 0, 0));
            } else {
                getChildren().add(child);
            }
        }
        if (button != null && row.getChildren().stream().anyMatch(n -> n instanceof SidebarMenuActionMfx)
                && !button.getStyleClass().contains("mfx-sidebar-menu-button-with-action")) {
            button.getStyleClass().add("mfx-sidebar-menu-button-with-action");
        }
        return this;
    }

    // ------------------------------------------------------------------ Swing style

    private final BooleanProperty expanded = new SimpleBooleanProperty(this, "expanded");
    private @Nullable SidebarMenuSubMfx sub;

    /// Where the item's button goes: [SidebarMenuButtonMfx#href(String)].
    public SidebarMenuItemMfx href(String value) {
        requireButton().href(value);
        return this;
    }

    /// What clicking the item's button does.
    public SidebarMenuItemMfx onAction(Runnable action) {
        requireButton().setOnAction(e -> action.run());
        return this;
    }

    public SidebarMenuItemMfx active(boolean value) {
        requireButton().setActive(value);
        return this;
    }

    /// A count at the end of the row.
    public SidebarMenuItemMfx badge(String text) {
        add(new SidebarMenuBadgeMfx(text));
        return this;
    }

    /// Adds a sub item (the sub menu and its chevron are made the first time), and returns its button: set its
    /// `href` or `onAction` there. Clicking an item without an href or an action opens and closes its sub menu.
    public SidebarMenuSubButtonMfx addSub(String text) {
        if (sub == null) {
            SidebarMenuSubMfx menu = new SidebarMenuSubMfx();
            menu.visibleProperty().bind(expanded);
            menu.managedProperty().bind(expanded);
            org.kordamp.ikonli.javafx.FontIcon chevron = SidebarGroupMfx.icon(org.kordamp.ikonli.feather.Feather.CHEVRON_RIGHT);
            chevron.rotateProperty().bind(javafx.beans.binding.Bindings.when(expanded).then(90).otherwise(0));
            SidebarMenuActionMfx toggle = new SidebarMenuActionMfx(chevron);
            toggle.setAccessibleText("Show what's in " + requireButton().getText());
            toggle.setOnAction(e -> setExpanded(!isExpanded()));
            add(toggle, menu);
            SidebarMenuButtonMfx b = requireButton();
            b.addEventHandler(javafx.event.ActionEvent.ACTION, e -> {
                if (b.getHref() == null && b.getOnAction() == null) {
                    setExpanded(!isExpanded());
                }
            });
            sub = menu;
        }
        SidebarMenuSubButtonMfx button = new SidebarMenuSubButtonMfx(text);
        sub.getChildren().add(new SidebarMenuSubItemMfx(button));
        return button;
    }

    /// Whether the sub menu shows.
    public BooleanProperty expandedProperty() {
        return expanded;
    }

    public boolean isExpanded() {
        return expanded.get();
    }

    public void setExpanded(boolean value) {
        expanded.set(value);
    }

    private SidebarMenuButtonMfx requireButton() {
        if (button == null) {
            throw new IllegalStateException("the item has no SidebarMenuButtonMfx");
        }
        return button;
    }

    /// The item's button, or null.
    public @Nullable SidebarMenuButtonMfx getButton() {
        return button;
    }

    /// The row the button, action and badge are in.
    public ObservableList<Node> getRow() {
        return row.getChildren();
    }
}
