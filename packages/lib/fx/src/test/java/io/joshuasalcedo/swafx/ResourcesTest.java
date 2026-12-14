package io.joshuasalcedo.swafx;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URL;
import javafx.application.Platform;
import javafx.css.CssParser;
import javafx.scene.text.Font;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import io.joshuasalcedo.swafx.ui.core.mdi.DesktopPane;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;

/// Every bundled resource is where the code looks for it after the move to `io/joshuasalcedo/swafx/**`: each stylesheet
/// resolves and parses, each font loads, and the licence files ship next to the fonts.
class ResourcesTest {

    @BeforeAll
    static void startJavaFx() {
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // started by another test
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"tokens.css", "shadcn.css", "components.css", "tailwind.css", "ios.css", "native.css"})
    void eachLibraryStylesheetResolvesAndParses(String name) throws Exception {
        String url = ThemeMfx.stylesheet(name);
        assertThat(url).endsWith("io/joshuasalcedo/swafx/" + name);
        assertThat(new CssParser().parse(new URL(url)).getRules()).isNotEmpty();
    }

    @Test
    void theDesktopPaneStylesheetResolvesNextToItsClass() throws Exception {
        URL url = DesktopPane.class.getResource("default-desktoppane-stylesheet.css");
        assertThat(url).isNotNull();
        assertThat(url.toExternalForm()).endsWith("io/joshuasalcedo/swafx/ui/core/mdi/default-desktoppane-stylesheet.css");
        assertThat(new CssParser().parse(url).getRules()).isNotEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Geist-Regular", "Geist-Medium", "Geist-SemiBold", "Geist-Bold",
            "GeistMono-Regular", "GeistMono-Medium", "GeistMono-SemiBold", "GeistMono-Bold"})
    void eachBundledFontLoads(String name) {
        URL url = ResourcesTest.class.getResource("/io/joshuasalcedo/swafx/fonts/" + name + ".ttf");
        assertThat(url).as(name).isNotNull();
        Font font = Font.loadFont(url.toExternalForm(), 14);
        assertThat(font).as(name).isNotNull();
        assertThat(font.getFamily()).startsWith(name.startsWith("GeistMono") ? "Geist Mono" : "Geist");
    }

    @Test
    void theFontLicenceShipsWithTheFonts() {
        assertThat(ResourcesTest.class.getResource("/io/joshuasalcedo/swafx/fonts/OFL.txt")).isNotNull();
    }
}
