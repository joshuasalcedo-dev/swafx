package io.joshuasalcedo.swafx;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testfx.util.WaitForAsyncUtils;
import io.joshuasalcedo.swafx.ui.core.badge.BadgeMfx;
import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.ui.core.input.InputMfx;
import io.joshuasalcedo.swafx.ui.core.label.LabelMfx;
import io.joshuasalcedo.swafx.ui.core.webview.WebviewPaneMfx;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;

class FxmlDemoTest {
    @BeforeAll
    static void start() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyStarted) {
            // The suite shares one JavaFX toolkit.
        }
    }

    @Test
    void loadsStyledControlsAndInvokesController() throws Exception {
        WaitForAsyncUtils.asyncFx(() -> {
            var loader = new FXMLLoader(FxmlDemo.class.getResource("greeting.fxml"));
            var scene = new Scene(loader.load());
            ThemeMfx.install(scene);
            var nodes = loader.getNamespace();
            var button = (ButtonMfx) nodes.get("submit");
            var input = (InputMfx) nodes.get("name");
            var greeting = (LabelMfx) nodes.get("greeting");
            assertThat(((BadgeMfx) nodes.get("badge")).getVariant()).isEqualTo(BadgeMfx.Variant.SECONDARY);
            assertThat(button.getVariant()).isEqualTo(ButtonMfx.Variant.OUTLINE);
            assertThat(button.getSize()).isEqualTo(ButtonMfx.Size.SM);
            button.fire();
            assertThat(greeting.getText()).isEqualTo("Enter your name.");
            input.setText("  Ada  ");
            button.fire();
            assertThat(greeting.getText()).isEqualTo("Hello, Ada!");
            return null;
        }).get();
    }

    @Test
    void fxmlCanUseAnExistingPaneOrConfigureAPlaceholder() throws Exception {
        WaitForAsyncUtils.asyncFx(() -> {
            var browser = new WebviewPaneMfx();
            var loader = new FXMLLoader();
            loader.getNamespace().put("browser", browser);
            String xml = """
                    <?import javafx.scene.layout.StackPane?>
                    <?import io.joshuasalcedo.swafx.ui.core.webview.WebviewPaneMfx?>
                    <StackPane xmlns:fx="http://javafx.com/fxml/1">
                        <fx:reference source="browser"/>
                        <WebviewPaneMfx fx:id="placeholder" html="Hello" hidesForPopups="false"/>
                    </StackPane>
                    """;
            StackPane root = loader.load(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            assertThat(root.getChildren().getFirst()).isSameAs(browser);
            var placeholder = (WebviewPaneMfx) loader.getNamespace().get("placeholder");
            assertThat(placeholder.getHtml()).isEqualTo("Hello");
            assertThat(placeholder.isHidesForPopups()).isFalse();
            browser.dispose();
            placeholder.dispose();
            return null;
        }).get();
    }
}
