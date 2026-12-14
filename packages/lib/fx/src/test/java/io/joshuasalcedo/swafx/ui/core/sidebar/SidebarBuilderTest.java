package io.joshuasalcedo.swafx.ui.core.sidebar;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.kordamp.ikonli.feather.Feather;
import org.testfx.api.FxToolkit;

/// A sidebar from its builder has the parts it was told about, wired.
class SidebarBuilderTest {

    @BeforeAll
    static void toolkit() throws Exception {
        FxToolkit.registerPrimaryStage();
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> all(Node root, Class<T> type) {
        List<T> out = new ArrayList<>();
        if (type.isInstance(root)) {
            out.add((T) root);
        }
        if (root instanceof Parent p) {
            for (Node c : p.getChildrenUnmodifiable()) {
                out.addAll(all(c, type));
            }
        }
        if (root instanceof javafx.scene.control.ScrollPane sp && sp.getContent() != null) {
            out.addAll(all(sp.getContent(), type));
        }
        return out;
    }

    @Test
    void theDeclaredPartsAreThereAndWork() {
        List<String> clicked = new ArrayList<>();
        SidebarMfx sidebar = SidebarMfx.builder()
                .floating().collapseToIcons().right()
                .brand("Acme", null)
                .search("Search...")
                .group("Platform", g -> g
                        .action(Feather.PLUS, () -> clicked.add("add"))
                        .item("Inbox", Feather.INBOX, () -> clicked.add("inbox"), i -> i.badge("24").active(true))
                        .item("Projects", Feather.FOLDER, null, i -> i.sub("Alpha", () -> clicked.add("alpha"))
                                .activeSub("Beta", () -> clicked.add("beta")))
                        .item("Design", Feather.PEN_TOOL, () -> clicked.add("design"),
                                i -> i.action(Feather.MORE_HORIZONTAL, () -> clicked.add("more"), true)))
                .group(g -> g.item("Settings", Feather.SETTINGS, () -> clicked.add("settings")))
                .footer(new Label("footer"))
                .rail()
                .id("nav")
                .build();

        assertThat(sidebar.getVariant()).isEqualTo(SidebarMfx.Variant.FLOATING);
        assertThat(sidebar.getCollapsible()).isEqualTo(SidebarMfx.Collapsible.ICON);
        assertThat(sidebar.getSide()).isEqualTo(SidebarMfx.Side.RIGHT);
        assertThat(sidebar.getId()).isEqualTo("nav");
        assertThat(sidebar.getItems()).hasAtLeastOneElementOfType(SidebarHeaderMfx.class)
                .hasAtLeastOneElementOfType(SidebarContentMfx.class).hasAtLeastOneElementOfType(SidebarFooterMfx.class);
        assertThat(all(sidebar, SidebarInputMfx.class)).hasSize(1);
        assertThat(all(sidebar, SidebarGroupLabelMfx.class)).extracting(Label::getText).containsExactly("Platform");
        assertThat(all(sidebar, SidebarMenuBadgeMfx.class)).extracting(Label::getText).containsExactly("24");
        assertThat(all(sidebar, SidebarRailMfx.class)).hasSize(1);

        List<SidebarMenuButtonMfx> buttons = all(sidebar, SidebarMenuButtonMfx.class);
        assertThat(buttons).extracting(SidebarMenuButtonMfx::getText)
                .containsExactly("Acme", "Inbox", "Projects", "Design", "Settings");
        assertThat(buttons.get(1).isActive()).isTrue();
        buttons.get(1).fire();
        buttons.get(4).fire();

        // the sub menu: closed, the item's button opens it (it has no action of its own)
        SidebarMenuSubMfx sub = all(sidebar, SidebarMenuSubMfx.class).getFirst();
        assertThat(sub.isVisible()).isFalse();
        buttons.get(2).fire();
        assertThat(sub.isVisible()).isTrue();
        List<SidebarMenuSubButtonMfx> subs = all(sub, SidebarMenuSubButtonMfx.class);
        assertThat(subs).extracting(SidebarMenuSubButtonMfx::isActive).containsExactly(false, true);
        subs.getFirst().fire();

        all(sidebar, SidebarGroupActionMfx.class).getFirst().fire();
        SidebarMenuActionMfx more = all(sidebar, SidebarMenuActionMfx.class).stream()
                .filter(SidebarMenuActionMfx::isShowOnHover).findFirst().orElseThrow();
        more.fire();
        assertThat(clicked).containsExactly("inbox", "settings", "alpha", "add", "more");
    }
}
