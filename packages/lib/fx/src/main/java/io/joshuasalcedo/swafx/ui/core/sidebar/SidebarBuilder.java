package io.joshuasalcedo.swafx.ui.core.sidebar;

import io.joshuasalcedo.swafx.ui.core.builder.AbstractComponentBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.Node;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

/// Builds a [SidebarMfx] and everything in it: `SidebarMfx.builder()`. Instead of nesting the parts (header,
/// content, groups, menus, items, buttons) by hand, say what's in it:
///
/// ```java
/// SidebarMfx sidebar = SidebarMfx.builder()
///         .floating().collapseToIcons()
///         .brand("Acme Inc", logo)
///         .search("Search the docs...")
///         .group("Platform", g -> g
///                 .item("Inbox", Feather.INBOX, this::openInbox, i -> i.badge("24").active(true))
///                 .item("Projects", Feather.FOLDER, null, i -> i
///                         .sub("Alpha", this::openAlpha)
///                         .sub("Beta", this::openBeta)
///                         .open(true))
///                 .item("Design", Feather.PEN_TOOL, this::openDesign,
///                         i -> i.action(Feather.MORE_HORIZONTAL, this::designMenu, true)))
///         .group(g -> g.item("Settings", Feather.SETTINGS, this::openSettings))
///         .footer(userButton)
///         .rail()
///         .build();
/// ```
///
/// Put it in a [SidebarProviderMfx] with a [SidebarInsetMfx], as any sidebar.
@NullMarked
public final class SidebarBuilder extends AbstractComponentBuilder<SidebarMfx, SidebarBuilder> {

    private final List<Node> header = new ArrayList<>();
    private final List<GroupBuilder> groups = new ArrayList<>();
    private final List<Node> footer = new ArrayList<>();
    private boolean rail;

    SidebarBuilder() {
    }

    @Override
    protected SidebarMfx create() {
        SidebarMfx sidebar = new SidebarMfx();
        if (!header.isEmpty()) {
            sidebar.add(new SidebarHeaderMfx(header.toArray(Node[]::new)));
        }
        SidebarContentMfx content = new SidebarContentMfx();
        for (GroupBuilder g : groups) {
            content.getItems().add(g.build());
        }
        sidebar.add(content);
        if (!footer.isEmpty()) {
            sidebar.add(new SidebarSeparatorMfx(), new SidebarFooterMfx(footer.toArray(Node[]::new)));
        }
        if (rail) {
            sidebar.add(new SidebarRailMfx());
        }
        return sidebar;
    }

    // ------------------------------------------------------------------ the sidebar

    public SidebarBuilder side(SidebarMfx.Side side) {
        return step(s -> s.side(side));
    }

    public SidebarBuilder right() {
        return side(SidebarMfx.Side.RIGHT);
    }

    public SidebarBuilder variant(SidebarMfx.Variant variant) {
        return step(s -> s.variant(variant));
    }

    public SidebarBuilder floating() {
        return variant(SidebarMfx.Variant.FLOATING);
    }

    public SidebarBuilder inset() {
        return variant(SidebarMfx.Variant.INSET);
    }

    public SidebarBuilder collapsible(SidebarMfx.Collapsible collapsible) {
        return step(s -> s.collapsible(collapsible));
    }

    public SidebarBuilder collapseToIcons() {
        return collapsible(SidebarMfx.Collapsible.ICON);
    }

    public SidebarBuilder fixed() {
        return collapsible(SidebarMfx.Collapsible.NONE);
    }

    /// The strip on the inner edge that toggles the sidebar.
    public SidebarBuilder rail() {
        rail = true;
        return this;
    }

    // ------------------------------------------------------------------ header and footer

    /// Anything in the header, in order.
    public SidebarBuilder header(Node... nodes) {
        header.addAll(List.of(nodes));
        return this;
    }

    /// The app's name and logo as the header's large button.
    public SidebarBuilder brand(String name, @Nullable Node logo) {
        SidebarMenuButtonMfx button = new SidebarMenuButtonMfx(name, logo).size(SidebarMenuButtonMfx.Size.LG)
                .tooltip(name);
        return header(new SidebarMenuMfx(new SidebarMenuItemMfx(button)));
    }

    /// A search field in the header.
    public SidebarBuilder search(String prompt) {
        return header(new SidebarInputMfx(prompt));
    }

    /// Anything in the footer, in order.
    public SidebarBuilder footer(Node... nodes) {
        footer.addAll(List.of(nodes));
        return this;
    }

    // ------------------------------------------------------------------ groups

    /// A labelled group of items.
    public SidebarBuilder group(String label, Consumer<GroupBuilder> items) {
        GroupBuilder g = new GroupBuilder(label);
        items.accept(g);
        groups.add(g);
        return this;
    }

    /// A group without a label.
    public SidebarBuilder group(Consumer<GroupBuilder> items) {
        GroupBuilder g = new GroupBuilder(null);
        items.accept(g);
        groups.add(g);
        return this;
    }

    /// A group: [SidebarGroupMfx] with a label, maybe an action, and a menu of items.
    public static final class GroupBuilder {
        private final @Nullable String label;
        private @Nullable Ikon actionIcon;
        private @Nullable Runnable action;
        private final List<ItemBuilder> items = new ArrayList<>();

        GroupBuilder(@Nullable String label) {
            this.label = label;
        }

        /// An item that runs `onAction` when clicked.
        public GroupBuilder item(String text, @Nullable Ikon icon, @Nullable Runnable onAction) {
            return item(text, icon, onAction, i -> { });
        }

        /// An item, with more: a badge, an action, sub items...
        public GroupBuilder item(String text, @Nullable Ikon icon, @Nullable Runnable onAction,
                Consumer<ItemBuilder> more) {
            ItemBuilder i = new ItemBuilder(text, icon, onAction);
            more.accept(i);
            items.add(i);
            return this;
        }

        /// The small button in the group's corner (`SidebarGroupAction`), such as "Add project".
        public GroupBuilder action(Ikon icon, Runnable onAction) {
            actionIcon = icon;
            action = onAction;
            return this;
        }

        SidebarGroupMfx build() {
            SidebarMenuMfx menu = new SidebarMenuMfx();
            for (ItemBuilder i : items) {
                menu.getChildren().add(i.build());
            }
            List<Node> parts = new ArrayList<>();
            if (label != null) {
                parts.add(new SidebarGroupLabelMfx(label));
            }
            if (actionIcon != null && action != null) {
                SidebarGroupActionMfx a = new SidebarGroupActionMfx(icon(actionIcon));
                Runnable run = action;
                a.setOnAction(e -> run.run());
                parts.add(a);
            }
            parts.add(new SidebarGroupContentMfx(menu));
            return new SidebarGroupMfx(parts.toArray(Node[]::new));
        }
    }

    /// An item: [SidebarMenuItemMfx] with its button, and maybe a badge, an action and sub items.
    public static final class ItemBuilder {
        private final String text;
        private final @Nullable Ikon icon;
        private final @Nullable Runnable onAction;
        private boolean active;
        private @Nullable String badge;
        private @Nullable String tooltip;
        private SidebarMenuButtonMfx.Size size = SidebarMenuButtonMfx.Size.DEFAULT;
        private SidebarMenuButtonMfx.Variant variant = SidebarMenuButtonMfx.Variant.DEFAULT;
        private @Nullable Ikon actionIcon;
        private @Nullable Runnable action;
        private boolean actionOnHover;
        private final List<SubItem> subs = new ArrayList<>();
        private boolean open;
        private @Nullable Consumer<SidebarMenuButtonMfx> button;

        record SubItem(String text, @Nullable Runnable onAction, boolean active) {
        }

        ItemBuilder(String text, @Nullable Ikon icon, @Nullable Runnable onAction) {
            this.text = Objects.requireNonNull(text);
            this.icon = icon;
            this.onAction = onAction;
        }

        public ItemBuilder active(boolean value) {
            active = value;
            return this;
        }

        /// A count at the end of the row.
        public ItemBuilder badge(String value) {
            badge = value;
            return this;
        }

        /// Shown in icon mode. Default: the text.
        public ItemBuilder tooltip(String value) {
            tooltip = value;
            return this;
        }

        public ItemBuilder size(SidebarMenuButtonMfx.Size value) {
            size = value;
            return this;
        }

        public ItemBuilder outline() {
            variant = SidebarMenuButtonMfx.Variant.OUTLINE;
            return this;
        }

        /// The small button at the end of the row; `onHover` shows it only while the row is hovered.
        public ItemBuilder action(Ikon icon, Runnable onAction, boolean onHover) {
            actionIcon = icon;
            action = onAction;
            actionOnHover = onHover;
            return this;
        }

        /// A sub item, in the item's sub menu.
        public ItemBuilder sub(String text, @Nullable Runnable onAction) {
            subs.add(new SubItem(text, onAction, false));
            return this;
        }

        /// A sub item that's the active one.
        public ItemBuilder activeSub(String text, @Nullable Runnable onAction) {
            subs.add(new SubItem(text, onAction, true));
            return this;
        }

        /// Whether the sub menu starts open. Default closed; the chevron opens it.
        public ItemBuilder open(boolean value) {
            open = value;
            return this;
        }

        /// Anything else on the item's button.
        public ItemBuilder button(Consumer<SidebarMenuButtonMfx> configure) {
            button = configure;
            return this;
        }

        SidebarMenuItemMfx build() {
            SidebarMenuButtonMfx b = new SidebarMenuButtonMfx(text, icon == null ? null : icon(icon))
                    .active(active).size(size).variant(variant).tooltip(tooltip != null ? tooltip : text);
            SidebarMenuItemMfx item = new SidebarMenuItemMfx(b);
            if (badge != null) {
                item.add(new SidebarMenuBadgeMfx(badge));
            }
            BooleanProperty isOpen = new SimpleBooleanProperty(open);
            Runnable run = onAction;
            if (run != null) {
                b.setOnAction(e -> run.run());
            } else if (!subs.isEmpty()) {
                b.setOnAction(e -> isOpen.set(!isOpen.get()));
            }
            if (!subs.isEmpty()) {
                SidebarMenuSubMfx menu = new SidebarMenuSubMfx();
                for (SubItem s : subs) {
                    SidebarMenuSubButtonMfx sb = new SidebarMenuSubButtonMfx(s.text()).active(s.active());
                    Runnable subRun = s.onAction();
                    if (subRun != null) {
                        sb.setOnAction(e -> subRun.run());
                    }
                    menu.getChildren().add(new SidebarMenuSubItemMfx(sb));
                }
                menu.visibleProperty().bind(isOpen);
                menu.managedProperty().bind(isOpen);
                if (actionIcon == null) {
                    // the chevron that opens and closes it
                    FontIcon chevron = icon(Feather.CHEVRON_RIGHT);
                    chevron.rotateProperty().bind(Bindings.when(isOpen).then(90).otherwise(0));
                    SidebarMenuActionMfx toggle = new SidebarMenuActionMfx(chevron);
                    toggle.setAccessibleText("Show what's in " + text);
                    toggle.setOnAction(e -> isOpen.set(!isOpen.get()));
                    item.add(toggle);
                }
                item.add(menu);
            }
            if (actionIcon != null && action != null) {
                SidebarMenuActionMfx a = new SidebarMenuActionMfx(icon(actionIcon)).showOnHover(actionOnHover);
                Runnable act = action;
                a.setOnAction(e -> act.run());
                item.add(a);
            }
            if (button != null) {
                button.accept(b);
            }
            return item;
        }
    }

    private static FontIcon icon(Ikon ikon) {
        FontIcon i = new FontIcon(ikon);
        i.setIconSize(16);
        return i;
    }
}
