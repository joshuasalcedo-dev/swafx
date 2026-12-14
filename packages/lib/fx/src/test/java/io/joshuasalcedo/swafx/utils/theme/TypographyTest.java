package io.joshuasalcedo.swafx.utils.theme;

import static org.assertj.core.api.Assertions.assertThat;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.utils.tailwind.Tw;
import io.joshuasalcedo.swafx.utils.theme.typography.Typography;
import java.util.concurrent.Callable;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

/// The theme's fonts: Geist by default, each weight in its own family, Geist Mono for `font-mono`, and switching.
class TypographyTest {

    @BeforeAll
    static void toolkit() throws Exception {
        FxToolkit.registerPrimaryStage();
    }

    private static <T> T fx(Callable<T> work) throws Exception {
        T t = WaitForAsyncUtils.asyncFx(work).get();
        WaitForAsyncUtils.waitForFxEvents();
        return t;
    }

    @Test
    void geistByDefaultWithItsWeights() throws Exception {
        Label plain = new Label("plain");
        Label medium = Tw.set(new Label("medium"), "font-medium");
        Label semibold = Tw.set(new Label("semibold"), "text-3xl font-semibold");
        Label bold = Tw.set(new Label("bold"), "font-bold");
        Label mono = Tw.set(new Label("mono"), "font-mono text-sm");
        ButtonMfx button = new ButtonMfx("button");
        VBox root = new VBox(plain, medium, semibold, bold, mono, button);
        Scene scene = fx(() -> {
            Scene s = new Scene(root, 300, 300);
            ThemeMfx.install(s, ThemeMfx.Mode.LIGHT);
            Stage stage = new Stage();
            stage.setScene(s);
            stage.setX(-4000);
            stage.show();
            root.applyCss();
            return s;
        });
        assertThat(ThemeMfx.typography(scene)).isSameAs(Typography.GEIST);
        assertThat(plain.getFont().getName()).isEqualTo("Geist Regular");
        assertThat(medium.getFont().getName()).isEqualTo("Geist Medium");
        assertThat(semibold.getFont().getName()).isEqualTo("Geist SemiBold");
        assertThat(semibold.getFont().getSize()).isEqualTo(30);
        assertThat(bold.getFont().getName()).isEqualTo("Geist Bold");
        assertThat(mono.getFont().getFamily()).startsWith("Geist Mono");
        assertThat(mono.getFont().getSize()).isEqualTo(14);
        assertThat(button.getFont().getName()).as("the button's CSS asks for 500").isEqualTo("Geist Medium");

        fx(() -> {
            ThemeMfx.setTypography(scene, Typography.SYSTEM);
            root.applyCss();
            return null;
        });
        assertThat(plain.getFont().getFamily()).doesNotStartWith("Geist");
        assertThat(mono.getFont().getFamily()).doesNotStartWith("Geist");
        assertThat(scene.getStylesheets().stream().filter(s -> s.startsWith("data:"))).hasSize(1);
        fx(() -> {
            scene.getWindow().hide();
            return null;
        });
    }
}
