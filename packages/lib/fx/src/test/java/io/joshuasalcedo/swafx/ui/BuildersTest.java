package io.joshuasalcedo.swafx.ui;

import static org.assertj.core.api.Assertions.assertThat;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMfx;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;
import io.joshuasalcedo.swafx.utils.theme.typography.Typography;
import javafx.scene.control.Label;
import org.junit.jupiter.api.Test;

/// The config's builders write the same settings as its setters.
class BuildersTest {

    @org.junit.jupiter.api.BeforeAll
    static void toolkit() throws Exception {
        // labels and buttons need JavaFX started, whatever ran before
        org.testfx.api.FxToolkit.registerPrimaryStage();
    }

    @Test
    void layoutThemeWindowAndBranding() {
        Label search = new Label("search");
        Label status = new Label("status");
        AppConfig app = new AppConfig("X")
                .layout(l -> l.sidebar().floating().collapseToIcons().right().scroll().header(search).footer(status))
                .theme(t -> t.dark().selector(AppConfig.ThemeSelector.MODES).typography(Typography.SYSTEM))
                .window(w -> w.size(1200, 800).minSize(640, 480).maxSize(1600, 1000).titleBar().closeHides()
                        .noQuitCommand())
                .branding(b -> b.name("Notes").title("Notes — main").version("1.2")
                        .versionIn(AppConfig.VersionPlacement.FOOTER));
        assertThat(app.getLayout()).isEqualTo(AppConfig.Layout.SIDEBAR);
        assertThat(app.getSidebarVariant()).isEqualTo(SidebarMfx.Variant.FLOATING);
        assertThat(app.getSidebarCollapsible()).isEqualTo(SidebarMfx.Collapsible.ICON);
        assertThat(app.getSidebarSide()).isEqualTo(SidebarMfx.Side.RIGHT);
        assertThat(app.getContentLayout()).isEqualTo(AppConfig.ContentLayout.SCROLL);
        assertThat(app.getHeader()).isSameAs(search);
        assertThat(app.getFooter()).isSameAs(status);
        assertThat(app.getThemeMode()).isEqualTo(ThemeMfx.Mode.DARK);
        assertThat(app.getThemeSelector()).isEqualTo(AppConfig.ThemeSelector.MODES);
        assertThat(app.getTypography()).isSameAs(Typography.SYSTEM);
        assertThat(app.getWidth()).isEqualTo(1200);
        assertThat(app.getMinHeight()).isEqualTo(480);
        assertThat(app.getMaxWidth()).isEqualTo(1600);
        assertThat(app.getMaxHeight()).isEqualTo(1000);
        assertThat(app.isTitleBar()).isTrue();
        assertThat(app.getClosePolicy()).isEqualTo(AppConfig.ClosePolicy.HIDE);
        assertThat(app.isQuitCommand()).isFalse();
        assertThat(app.getName()).isEqualTo("Notes");
        assertThat(app.getTitle()).isEqualTo("Notes — main");
        assertThat(app.getVersionPlacement()).isEqualTo(AppConfig.VersionPlacement.FOOTER);
    }

    @Test
    void theBuildersAreLockedWithTheConfig() {
        AppConfig app = new AppConfig("X");
        app.freeze();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> app.layout(l -> l.sidebar()))
                .isInstanceOf(IllegalStateException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> app.theme(t -> t.dark()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aButtonFromItsBuilder() {
        int[] clicks = {0};
        var builder = ButtonMfx.builder("Save").outline().icon(org.kordamp.ikonli.feather.Feather.SAVE)
                .onAction(() -> clicks[0]++).id("save").styleClass("extra").tw("w-full");
        ButtonMfx a = builder.build();
        ButtonMfx b = builder.build();
        assertThat(a).isNotSameAs(b);
        assertThat(a.getVariant()).isEqualTo(ButtonMfx.Variant.OUTLINE);
        assertThat(a.getGraphic()).isNotNull();
        assertThat(a.getId()).isEqualTo("save");
        assertThat(a.getStyleClass()).contains("extra", "w-full");
        a.fire();
        b.fire();
        assertThat(clicks[0]).isEqualTo(2);
    }
}
