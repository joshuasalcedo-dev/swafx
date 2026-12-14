package io.joshuasalcedo.swafx.ui.core.webview.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.layout.Region;
import javafx.stage.Popup;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.testfx.util.WaitForAsyncUtils;

/// NativeWindowHandle's fallback, User32.FindWindowW by a temporary title, against real stages: it finds the
/// same HWND as JavaFX's own handle, and gives the stage its title back. Needs real windows (not Monocle), so it
/// runs in the webview-smoke surefire execution; Windows only, and only with `-Dswaswa.fx.windowTests=true`, so a
/// plain `mvn test` opens no real windows.
@EnabledOnOs(OS.WINDOWS)
@EnabledIfSystemProperty(named = "swaswa.fx.windowTests", matches = "true")
class NativeWindowHandleSmokeTest {

    @BeforeAll
    static void startJavaFx() {
        assumeFalse("Monocle".equalsIgnoreCase(System.getProperty("glass.platform")),
                "needs real windows, not the headless Monocle platform");
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // started by another test
        }
        Platform.setImplicitExit(false);
    }

    @Test
    void theTitleLookupFindsTheSameWindowAsJavaFxAndRestoresTheTitle() {
        Stage stage = fx(() -> show("Original title"));
        try {
            long fallback = fx(() -> NativeWindowHandle.of(stage, false));
            long javaFx = fx(() -> NativeWindowHandle.of(stage, true));
            assertThat(fallback).isNotZero();
            assertThat(fallback).as("the same HWND by either path").isEqualTo(javaFx);
            assertThat(NativeWindowHandle.User32.isWindow(fallback)).isTrue();
            assertThat(fx(stage::getTitle)).isEqualTo("Original title");
        } finally {
            fx(() -> close(stage));
        }
    }

    @Test
    void aStageWithoutATitleGetsNoTitleBack() {
        Stage stage = fx(() -> show(null));
        try {
            assertThat(fx(() -> NativeWindowHandle.of(stage, false))).isEqualTo(fx(() -> NativeWindowHandle.of(stage)));
            assertThat(fx(stage::getTitle)).isNull();
        } finally {
            fx(() -> close(stage));
        }
    }

    @Test
    void theTitleLookupNeedsAStage() {
        Stage stage = fx(() -> show("Owner"));
        try {
            Popup popup = fx(() -> {
                Popup p = new Popup();
                Region box = new Region();
                box.setPrefSize(50, 50);
                p.getContent().add(box);
                p.show(stage);
                return p;
            });
            // JavaFX's handle works for a popup too; only the fallback needs a title
            assertThat(fx(() -> NativeWindowHandle.of(popup, true))).isNotZero();
            assertThatThrownBy(() -> fx(() -> NativeWindowHandle.of(popup, false)))
                    .hasRootCauseInstanceOf(IllegalStateException.class)
                    .rootCause().hasMessageContaining("the title lookup needs a Stage");
            fx(() -> {
                popup.hide();
                return null;
            });
        } finally {
            fx(() -> close(stage));
        }
    }

    private static Stage show(String title) {
        Stage stage = new Stage();
        stage.setTitle(title);
        stage.setScene(new Scene(new Region(), 240, 160));
        stage.show();
        return stage;
    }

    private static Void close(Stage stage) {
        stage.close();
        return null;
    }

    private static <T> T fx(Callable<T> action) {
        try {
            return WaitForAsyncUtils.asyncFx(action).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
