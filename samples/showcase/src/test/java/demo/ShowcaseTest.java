package demo;

import static org.junit.jupiter.api.Assertions.*;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.control.ButtonBase;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import io.joshuasalcedo.swafx.ui.core.mdi.*;
import io.joshuasalcedo.swafx.ui.core.node.*;
import io.joshuasalcedo.swafx.ui.core.input.InputMfx;
import io.joshuasalcedo.swafx.ui.core.label.LabelMfx;

class ShowcaseTest {
    private static void snapshot(javafx.scene.Parent root, String name) throws Exception {
        if (!Boolean.getBoolean("showcase.snapshots")) return;
        root.applyCss();
        root.layout();
        var image = root.snapshot(null, null);
        int w = (int) image.getWidth(), h = (int) image.getHeight();
        assertTrue(w < 1600, "A control extends beyond the scene");
        var pixels = new int[w * h];
        image.getPixelReader().getPixels(0, 0, w, h, javafx.scene.image.PixelFormat.getIntArgbInstance(), pixels, 0, w);
        var png = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        png.setRGB(0, 0, w, h, pixels, 0, w);
        javax.imageio.ImageIO.write(png, "png", new java.io.File("target/" + name + ".png"));
    }

    @Test void loadAndInteract() throws Exception {
        var test = new FutureTask<Void>(() -> {
            var stage = new Stage();
            try {
                new Main.Showcase().start(stage);
                var root = stage.getScene().getRoot();
                root.applyCss();
                root.layout();
                var desktop = (DesktopPane) root.lookup("#workspace");
                snapshot(root, "desktop");
                assertEquals(2, desktop.getInternalWindows().size());
                assertNotNull(desktop.getInternalWindows().getFirst().getContent());
                ((ButtonBase) root.lookup("#newNote")).fire();
                assertEquals(3, desktop.getInternalWindows().size());
                ((ButtonBase) root.lookup("#minimize")).fire();
                ((ButtonBase) root.lookup("#restore")).fire();
                ((ButtonBase) root.lookup("#nodesTab")).fire();
                root.layout();
                var memo = (NodeComponent) root.lookup("#memo");
                assertNotNull(memo.getContent());
                var home = memo.getContainer();
                assertNotNull(home);
                snapshot(root, "nodes");
                ((ButtonBase) root.lookup("#detach")).fire();
                assertNotSame(home, memo.getContainer());
                ((ButtonBase) root.lookup("#dock")).fire();
                assertSame(home, memo.getContainer());
                ((ButtonBase) root.lookup("#controlsTab")).fire();
                ((InputMfx) root.lookup("#name")).setText("Orion");
                assertEquals("Orion", ((LabelMfx) root.lookup("#preview")).getText());
                ((ButtonBase) root.lookup("#themeButton")).fire();
                snapshot(root, "controls");
                var scene = stage.getScene();
                for (String name : java.util.List.of("windows", "macos", "ios", "modern")) {
                    ((ButtonBase) root.lookup("#" + name + "Look")).fire();
                    String expected = name.equals("modern") ? "MODERNFX" : name.toUpperCase(java.util.Locale.ROOT);
                    assertEquals(expected, io.joshuasalcedo.swafx.utils.theme.ThemeMfx.lookAndFeel(scene).name());
                    for (var mode : java.util.List.of(io.joshuasalcedo.swafx.utils.theme.ThemeMfx.Mode.LIGHT,
                            io.joshuasalcedo.swafx.utils.theme.ThemeMfx.Mode.DARK)) {
                        io.joshuasalcedo.swafx.utils.theme.ThemeMfx.setMode(scene, mode);
                        root.applyCss();
                        root.layout();
                        assertEquals(name.equals("modern") ? 0 : 1, scene.getStylesheets().stream()
                                .filter(url -> url.endsWith("/native.css") || url.endsWith("/ios.css")).count());
                        if (!name.equals("modern")) {
                            boolean light = mode == io.joshuasalcedo.swafx.utils.theme.ThemeMfx.Mode.LIGHT;
                            String color = switch (name) {
                                case "windows" -> light ? "#f3f3f3" : "#202020";
                                case "macos" -> light ? "#ececec" : "#323232";
                                default -> light ? "#f2f2f7" : "#000000";
                            };
                            var page = (javafx.scene.layout.Region) root.lookup("#controls");
                            assertEquals(javafx.scene.paint.Color.web(color),
                                    page.getBackground().getFills().getFirst().getFill(), name + " " + mode);
                        }
                        snapshot(root, name + "-" + mode);
                        assertTrue(root.lookup("#shared").lookup(".thumb").getTranslateX() > 0,
                                "Selected switch must stay on the right in " + name + " " + mode);
                    }
                }
                var empty = new InternalWindow();
                var component = new NodeComponent();
                empty.setContent(component);
                assertSame(component, empty.getContent());
                empty.setContent(null);
                assertNull(empty.getContent());
                assertNull(component.getParent());
                return null;
            } finally {
                stage.close();
            }
        });
        Platform.startup(test);
        test.get(45, TimeUnit.SECONDS);
    }
}
