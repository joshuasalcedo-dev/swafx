package io.joshuasalcedo.swafx;

import static org.assertj.core.api.Assertions.assertThat;

import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarGroupLabelMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuButtonMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMenuSubButtonMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarProviderMfx;
import io.joshuasalcedo.swafx.ui.core.sidebar.SidebarTriggerMfx;
import io.joshuasalcedo.swafx.ui.core.toggle.SwitchMfx;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.application.Platform;
import javafx.stage.Stage;
import io.joshuasalcedo.swafx.ui.ManagedWindow;
import io.joshuasalcedo.swafx.ui.core.segmented.SegmentedControlMfx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

/// The showcase, launched through its ModernFxApplication lifecycle, with its sidebar as the navigation: every
/// page reachable, menu and `show(...)` in step, the trigger, the shortcut, a narrow window, the dark mode switch
/// and the Settings window.
class ShowcaseSidebarTest {

    private ModernFXShowcase showcase;
    private Scene scene;
    private Stage stage;

    @BeforeAll
    static void toolkit() throws Exception {
        FxToolkit.registerPrimaryStage();
        Platform.setImplicitExit(false);
    }

    @BeforeEach
    void launch() throws Exception {
        showcase = new ModernFXShowcase();
        showcase.init();
        WaitForAsyncUtils.asyncFx(() -> {
            showcase.start(new Stage());
            return null;
        }).get();
        WaitForAsyncUtils.waitForFxEvents();
        stage = showcase.getPrimaryStage();
        scene = stage.getScene();
        // off the screen: the test drives it with events, and a real pointer or keyboard mustn't reach it
        fx(() -> {
            stage.setX(-4000);
            stage.setY(0);
        });
    }

    @AfterEach
    void stop() throws Exception {
        WaitForAsyncUtils.asyncFx(() -> {
            showcase.stop();
            return null;
        }).get();
    }

    /// Ctrl+B, as the scene gets it from the keyboard: dispatched to the focus owner (or the root).
    private void ctrlB() {
        fx(() -> {
            Node target = scene.getFocusOwner() != null ? scene.getFocusOwner() : scene.getRoot();
            javafx.event.Event.fireEvent(target, new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,
                    "", "", KeyCode.B, false, true, false, false));
        });
    }

    private static void fx(Runnable run) {
        WaitForAsyncUtils.asyncFx(run);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private static void pause(long millis) {
        WaitForAsyncUtils.sleep(millis, java.util.concurrent.TimeUnit.MILLISECONDS);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private SidebarProviderMfx provider() {
        return all(scene.getRoot(), SidebarProviderMfx.class).getFirst();
    }

    private SidebarMfx nav() {
        return all(provider(), SidebarMfx.class).getFirst();
    }

    /// The menu's buttons, wherever the sidebar's column is (row or sheet).
    private List<ButtonBase> menuButtons() {
        List<ButtonBase> out = new ArrayList<>();
        for (Node n : all(scene.getRoot(), ButtonBase.class)) {
            if ((n instanceof SidebarMenuButtonMfx || n instanceof SidebarMenuSubButtonMfx) && SidebarMfx.of(n) == nav()) {
                out.add((ButtonBase) n);
            }
        }
        return out;
    }

    private static boolean active(ButtonBase b) {
        return b instanceof SidebarMenuButtonMfx m ? m.isActive() : ((SidebarMenuSubButtonMfx) b).isActive();
    }

    private List<ButtonBase> activeButtons() {
        return menuButtons().stream().filter(ShowcaseSidebarTest::active).toList();
    }

    /// The top bar's path label (next to the trigger), which follows the open page.
    private String where() {
        Parent bar = all(scene.getRoot(), SidebarTriggerMfx.class).getFirst().getParent();
        return all(bar, Label.class).getFirst().getText();
    }

    /// Every node of `type` under `root`, read on the FX thread (the graph changes while the sheet opens).
    private static <T> List<T> all(Node root, Class<T> type) {
        if (Platform.isFxApplicationThread()) {
            return walk(root, type);
        }
        try {
            return WaitForAsyncUtils.asyncFx(() -> walk(root, type)).get();
        } catch (InterruptedException | ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> walk(Node root, Class<T> type) {
        List<T> out = new ArrayList<>();
        if (type.isInstance(root)) {
            out.add((T) root);
        }
        if (root instanceof Parent p) {
            for (Node c : p.getChildrenUnmodifiable()) {
                out.addAll(walk(c, type));
            }
        }
        return out;
    }

    private void shot(String name) {
        shot(name, scene);
    }

    private static void shot(String name, Scene scene) {
        String dir = System.getProperty("sidebar.shots");
        if (dir == null) {
            return;
        }
        AtomicReference<WritableImage> img = new AtomicReference<>();
        fx(() -> img.set(scene.snapshot(null)));
        try {
            Files.write(Path.of(dir, name + ".png"), png(img.get()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /// The image as a PNG (RGBA, no filter), without java.desktop: the module doesn't read it.
    private static byte[] png(WritableImage image) throws IOException {
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        for (int y = 0; y < h; y++) {
            raw.write(0);
            for (int x = 0; x < w; x++) {
                int argb = image.getPixelReader().getArgb(x, y);
                raw.write(argb >> 16 & 0xff);
                raw.write(argb >> 8 & 0xff);
                raw.write(argb & 0xff);
                raw.write(argb >>> 24);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
        ByteBuffer header = ByteBuffer.allocate(13).putInt(w).putInt(h).put((byte) 8).put((byte) 6).put((byte) 0)
                .put((byte) 0).put((byte) 0);
        chunk(out, "IHDR", header.array());
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (DeflaterOutputStream z = new DeflaterOutputStream(data)) {
            raw.writeTo(z);
        }
        chunk(out, "IDAT", data.toByteArray());
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        byte[] t = type.getBytes(StandardCharsets.US_ASCII);
        out.write(ByteBuffer.allocate(4).putInt(data.length).array());
        out.write(t);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(t);
        crc.update(data);
        out.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }

    @Test
    void everyPageHasAMenuItemAndShowAndTheMenuAgree() {
        List<String> pages = showcase.pageNames();
        assertThat(pages).contains("ui.core.button", "ui.core.sidebar", "utils.theme");
        // the first page is open, and its item is the active one
        assertThat(where()).isEqualTo("io.joshuasalcedo.swafx." + pages.getFirst());
        assertThat(activeButtons()).hasSize(1);
        shot("01-start");

        for (String pkg : pages) {
            fx(() -> showcase.show(pkg));
            List<ButtonBase> on = activeButtons();
            assertThat(on).as(pkg).hasSize(1);
            assertThat(on.getFirst().getText()).isEqualTo(pkg.substring(pkg.lastIndexOf('.') + 1));
            assertThat(where()).isEqualTo("io.joshuasalcedo.swafx." + pkg);
            // a click on the item opens the same page: go elsewhere, then click it
            ButtonBase item = on.getFirst();
            fx(() -> showcase.show(pkg.equals(pages.getFirst()) ? pages.get(1) : pages.getFirst()));
            assertThat(item.isVisible()).as(pkg + " visible after its parent opened").isTrue();
            fx(item::fire);
            assertThat(where()).as("click on " + pkg).isEqualTo("io.joshuasalcedo.swafx." + pkg);
            assertThat(activeButtons()).containsExactly(item);
        }
        // short names work too
        fx(() -> showcase.show("button"));
        assertThat(where()).isEqualTo("io.joshuasalcedo.swafx.ui.core.button");
        fx(() -> showcase.show("sidebar"));
        shot("02-sidebar-page");
    }

    @Test
    void theTriggerTheShortcutAndCodeShareOneState() {
        SidebarProviderMfx p = provider();
        SidebarTriggerMfx trigger = all(scene.getRoot(), SidebarTriggerMfx.class).getFirst();
        assertThat(p.isOpen()).isTrue();
        assertThat(nav().getWidth()).isEqualTo(SidebarProviderMfx.SIDEBAR_WIDTH);

        fx(trigger::fire);
        pause(400);
        assertThat(p.getState()).isEqualTo(SidebarProviderMfx.State.COLLAPSED);
        assertThat(nav().getWidth()).isZero();
        assertThat(trigger.localToScene(trigger.getBoundsInLocal()).getMinX()).isGreaterThanOrEqualTo(0);
        shot("03-collapsed-offcanvas");

        ctrlB();
        pause(400);
        assertThat(p.isOpen()).isTrue();
        assertThat(nav().getWidth()).isEqualTo(SidebarProviderMfx.SIDEBAR_WIDTH);

        fx(() -> p.setOpen(false));
        pause(400);
        ctrlB();
        pause(400);
        assertThat(p.isOpen()).isTrue();
        fx(p::toggleSidebar);
        pause(400);
        assertThat(p.isOpen()).isFalse();
        fx(trigger::fire);
        pause(400);
        assertThat(p.isOpen()).isTrue();
    }

    @Test
    void iconModeShowsIconsAndTooltipsAndHidesLabels() {
        SidebarProviderMfx p = provider();
        fx(() -> {
            nav().collapsible(SidebarMfx.Collapsible.ICON);
            p.setOpen(false);
        });
        pause(400);
        assertThat(nav().isIconMode()).isTrue();
        assertThat(nav().getWidth()).isEqualTo(SidebarProviderMfx.SIDEBAR_WIDTH_ICON);
        SidebarMenuButtonMfx button = all(nav(), SidebarMenuButtonMfx.class).get(1);
        assertThat(button.getContentDisplay()).isEqualTo(ContentDisplay.GRAPHIC_ONLY);
        assertThat(button.getTooltip()).isNotNull();
        assertThat(all(nav(), SidebarGroupLabelMfx.class)).allMatch(l -> !l.isVisible());
        shot("04-icon");

        fx(() -> nav().variant(SidebarMfx.Variant.INSET));
        pause(100);
        shot("05-icon-inset");
        fx(() -> p.setOpen(true));
        pause(400);
        assertThat(button.getContentDisplay()).isEqualTo(ContentDisplay.LEFT);
        assertThat(button.getTooltip()).isNull();
        shot("06-inset");
        fx(() -> nav().variant(SidebarMfx.Variant.FLOATING));
        pause(100);
        shot("07-floating");
        fx(() -> {
            nav().side(SidebarMfx.Side.RIGHT);
            List<Node> order = new ArrayList<>(p.getChildren());
            order.remove(nav());
            order.add(nav());
            p.getChildren().setAll(order);
        });
        pause(100);
        shot("08-right");
    }

    @Test
    void aNarrowWindowShowsTheSidebarAsASheet() throws Exception {
        SidebarProviderMfx p = provider();
        fx(() -> stage.setWidth(600));
        WaitForAsyncUtils.waitFor(5, java.util.concurrent.TimeUnit.SECONDS, p::isMobile);
        pause(200);
        assertThat(p.isMobile()).isTrue();
        assertThat(nav().isVisible()).isFalse();
        SidebarTriggerMfx trigger = all(scene.getRoot(), SidebarTriggerMfx.class).getFirst();
        fx(trigger::fire);
        pause(500);
        assertThat(p.isOpenMobile()).isTrue();
        assertThat(p.isOpen()).as("the sheet has its own state").isTrue();
        ButtonBase item = menuButtons().stream().filter(b -> "button".equals(b.getText())).findFirst().orElseThrow();
        assertThat(item.getScene()).isSameAs(scene);
        shot("09-sheet");
        fx(item::fire);
        pause(500);
        assertThat(where()).isEqualTo("io.joshuasalcedo.swafx.ui.core.button");
        assertThat(p.isOpenMobile()).as("a click in the sheet closes it").isFalse();

        fx(() -> stage.setWidth(1180));
        // the window manager resizes in its own time
        WaitForAsyncUtils.waitFor(5, java.util.concurrent.TimeUnit.SECONDS, () -> !p.isMobile());
        pause(300);
        assertThat(p.isMobile()).isFalse();
        assertThat(nav().isVisible()).isTrue();
        assertThat(item.getParent()).isNotNull();
        assertThat(SidebarMfx.of(item)).isSameAs(nav());
        assertThat(nav().getWidth()).isEqualTo(SidebarProviderMfx.SIDEBAR_WIDTH);
        ButtonBase other = menuButtons().stream().filter(b -> "card".equals(b.getText())).findFirst().orElseThrow();
        fx(other::fire);
        assertThat(where()).isEqualTo("io.joshuasalcedo.swafx.ui.core.card");
        assertThat(item.localToScene(item.getBoundsInLocal()).getMaxX()).isLessThanOrEqualTo(SidebarProviderMfx.SIDEBAR_WIDTH);
    }

    @Test
    void theDarkModeSwitchIsInTheFooterAndStillWorks() {
        SwitchMfx dark = all(nav(), SwitchMfx.class).getFirst();
        assertThat(SidebarMfx.of(dark)).isSameAs(nav());
        fx(() -> dark.setSelected(!ThemeMfx.isDark(scene)));
        assertThat(ThemeMfx.isDark(scene)).isEqualTo(dark.isSelected());
        shot("10-dark-" + dark.isSelected());
        fx(() -> dark.setSelected(!dark.isSelected()));
        assertThat(ThemeMfx.isDark(scene)).isEqualTo(dark.isSelected());
    }

    @Test
    void settingsOpensOnceStaysOwnedAndSharesTheTheme() {
        ManagedWindow settings = callFx(showcase::openSettings);
        assertThat(settings.stage().getOwner()).isSameAs(stage);
        assertThat(settings.stage().getTitle()).isEqualTo("Settings");
        // reopening (the footer button, or Ctrl+Comma) focuses the open one
        fx(() -> stage.requestFocus());
        ButtonBase gear = menuButtonsIn(scene.getRoot()).stream().filter(b -> "Settings".equals(b.getText()))
                .findFirst().orElseThrow();
        fx(gear::fire);
        assertThat(showcase.windows().findAll("settings")).containsExactly(settings);
        WaitForAsyncUtils.waitForFxEvents();
        Runnable shortcut = scene.getAccelerators().get(javafx.scene.input.KeyCombination.valueOf("Shortcut+Comma"));
        fx(shortcut);
        assertThat(showcase.windows().getWindows()).containsExactly(settings);
        shot("11-settings-window", settings.scene());

        // the theme: Settings' selector changes both windows, the sidebar's switch follows
        @SuppressWarnings("unchecked")
        SegmentedControlMfx<ThemeMfx.Mode> modes = all(settings.scene().getRoot(), SegmentedControlMfx.class).getFirst();
        SwitchMfx dark = all(nav(), SwitchMfx.class).getFirst();
        fx(() -> modes.setValue(ThemeMfx.Mode.LIGHT));
        assertThat(ThemeMfx.isDark(scene)).isFalse();
        assertThat(ThemeMfx.isDark(settings.scene())).isFalse();
        assertThat(dark.isSelected()).isFalse();
        fx(() -> dark.setSelected(true));
        assertThat(ThemeMfx.isDark(settings.scene())).isTrue();
        assertThat(modes.getValue()).isEqualTo(ThemeMfx.Mode.DARK);
        shot("12-settings-dark", settings.scene());

        // closing it leaves the showcase running, and it can open again
        assertThat(callFx(settings::requestClose)).isTrue();
        assertThat(showcase.windows().getWindows()).isEmpty();
        assertThat(stage.isShowing()).isTrue();
        assertThat(showcase.isQuitting()).isFalse();
        ManagedWindow again = callFx(showcase::openSettings);
        assertThat(again).isNotSameAs(settings);
        assertThat(ThemeMfx.isDark(again.scene())).isTrue();
    }

    private List<ButtonBase> menuButtonsIn(Node root) {
        return all(root, ButtonBase.class).stream()
                .filter(b -> b instanceof SidebarMenuButtonMfx || b instanceof SidebarMenuSubButtonMfx).toList();
    }

    private static <T> T callFx(java.util.concurrent.Callable<T> work) {
        try {
            T t = WaitForAsyncUtils.asyncFx(work).get();
            WaitForAsyncUtils.waitForFxEvents();
            return t;
        } catch (InterruptedException | ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }
}
