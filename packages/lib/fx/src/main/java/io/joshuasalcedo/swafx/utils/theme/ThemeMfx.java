package io.joshuasalcedo.swafx.utils.theme;

import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;
import io.joshuasalcedo.swafx.utils.theme.typography.Typography;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Objects;
import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.scene.Parent;
import javafx.scene.Scene;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// The ModernFX look for a scene: AtlantaFX as the base for every control, shadcn's tokens and components on top,
/// and the Tailwind utilities, in light or dark.
///
/// ```java
/// Scene scene = new Scene(root, 960, 640);
/// ThemeMfx.install(scene);                     // follows the system's light/dark setting
/// ThemeMfx.setLookAndFeel(scene, ThemeMfx.LookAndFeel.IOS); // same iOS-inspired look on any OS
/// ThemeMfx.setMode(scene, ThemeMfx.Mode.DARK);
/// ```
///
/// Dark mode puts the style class `dark` on the scene's root, as shadcn puts it on `<html>`: the tokens switch, and
/// the `dark:` utilities apply. Stylesheets you add to the scene after `install` come later, so they win.
///
/// The text is in [Typography#GEIST] (Geist and Geist Mono, bundled) unless [#setTypography(Scene, Typography)]
/// says otherwise. A font stylesheet made for the typography follows the library's: it sets the family on the
/// root, on `font-sans` and `font-mono`, and wherever the library's stylesheets set a font weight, the family of
/// that weight (see [Typography]). A weight set in your own stylesheet or an inline style shows regular or bold
/// only, unless you also set the weight's family.
@NullMarked
public final class ThemeMfx {

    /// Light, dark, or whatever the operating system is set to (and following it when it changes).
    public enum Mode {
        LIGHT, DARK, SYSTEM
    }

    /// The control styling to use, independent of the operating system. Defaults to ModernFX's shadcn look.
    public enum LookAndFeel {
        MODERNFX,
        IOS,
        WINDOWS,
        MACOS
    }

    /// The style class dark mode puts on the root.
    public static final String DARK = "dark";

    private static final String STATE = ThemeMfx.class.getName();
    private static final String NATIVE_STYLESHEET = stylesheet("native.css");
    private static final List<String> LOOK_CLASSES = List.of("ios-look", "native-look", "windows-look", "macos-look");
    private static final String IOS_STYLESHEET = stylesheet("ios.css");
    private static final List<String> STYLESHEETS = List.of(
            stylesheet("tokens.css"), stylesheet("shadcn.css"), stylesheet("components.css"),
            stylesheet("tailwind.css"));
    private static final String LIGHT_BASE = new PrimerLight().getUserAgentStylesheet();
    private static final String DARK_BASE = new PrimerDark().getUserAgentStylesheet();
    private static final Map<Typography, String> FONT_SHEETS = new ConcurrentHashMap<>();
    private static @Nullable List<String[]> weightRules;

    private ThemeMfx() {
    }

    /// Installs the look on the scene, following the system's light/dark setting.
    public static void install(Scene scene) {
        install(scene, Mode.SYSTEM);
    }

    /// Installs the look on the scene in the given mode.
    public static void install(Scene scene, Mode mode) {
        Objects.requireNonNull(scene, "scene");
        State state = state(scene);
        if (state == null) {
            state = new State(scene);
            scene.getProperties().put(STATE, state);
            List<String> sheets = scene.getStylesheets();
            sheets.removeAll(STYLESHEETS);
            sheets.addAll(0, STYLESHEETS);
            state.applyFonts();
        }
        state.mode = Objects.requireNonNull(mode, "mode");
        state.apply();
    }

    /// Puts the scene's text in this typography (installing the look first if needed).
    public static void setTypography(Scene scene, Typography typography) {
        Objects.requireNonNull(typography, "typography");
        install(scene, mode(scene));
        State state = Objects.requireNonNull(state(scene));
        state.typography = typography;
        state.applyFonts();
    }

    /// The scene's typography ([Typography#GEIST] before `setTypography`).
    public static Typography typography(Scene scene) {
        State state = state(scene);
        return state == null ? Typography.GEIST : state.typography;
    }

    /// The font stylesheet for a typography, as a `data:` URL: the families for the root, `font-sans`,
    /// `font-mono`, and each of the library's rules that sets a font weight.
    public static String fontStylesheet(Typography typography) {
        return FONT_SHEETS.computeIfAbsent(typography, t -> {
            StringBuilder css = new StringBuilder();
            css.append(".root { -fx-font-family: ").append(quote(t.sans())).append("; }\n");
            for (String[] rule : weightRules()) {
                css.append(rule[0]).append(" { -fx-font-family: ").append(quote(t.family(rule[1]))).append("; }\n");
            }
            css.append(".font-sans { -fx-font-family: ").append(quote(t.sans())).append("; }\n");
            css.append(".font-mono { -fx-font-family: ").append(quote(t.mono())).append("; }\n");
            return "data:text/css;base64," + Base64.getEncoder().encodeToString(css.toString()
                    .getBytes(StandardCharsets.UTF_8));
        });
    }

    private static String quote(String family) {
        return "\"" + family.replace("\"", "") + "\"";
    }

    /// The library's rules that set a font weight, as {selectors, weight}, in order.
    private static synchronized List<String[]> weightRules() {
        if (weightRules == null) {
            List<String[]> rules = new ArrayList<>();
            Pattern rule = Pattern.compile("([^{}]+)\\{([^{}]*)}");
            Pattern weight = Pattern.compile("-fx-font-weight\\s*:\\s*([^;}\\s]+)");
            for (String sheet : STYLESHEETS) {
                String css;
                try (InputStream in = URI.create(sheet).toURL().openStream()) {
                    css = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                } catch (IOException e) {
                    throw new UncheckedIOException("couldn't read " + sheet, e);
                }
                css = css.replaceAll("(?s)/\\*.*?\\*/", "");
                Matcher m = rule.matcher(css);
                while (m.find()) {
                    Matcher w = weight.matcher(m.group(2));
                    String selectors = m.group(1).strip();
                    if (w.find() && !selectors.startsWith("@")) {
                        rules.add(new String[] {selectors, w.group(1)});
                    }
                }
            }
            weightRules = List.copyOf(rules);
        }
        return weightRules;
    }

    /// Switches the scene to light, dark or the system's setting.
    public static void setMode(Scene scene, Mode mode) {
        install(scene, mode);
    }

    /// Selects a control look without inspecting the host operating system.
    public static void setLookAndFeel(Scene scene, LookAndFeel lookAndFeel) {
        Objects.requireNonNull(lookAndFeel, "lookAndFeel");
        install(scene, mode(scene));
        State state = Objects.requireNonNull(state(scene));
        state.lookAndFeel.set(lookAndFeel);
        state.applyLookAndFeel();
    }

    /// The scene's selected control look ([LookAndFeel#MODERNFX] before install).
    public static LookAndFeel lookAndFeel(Scene scene) {
        State state = state(scene);
        return state == null ? LookAndFeel.MODERNFX : state.lookAndFeel.get();
    }

    /// The selected look, to keep secondary windows and selectors in sync.
    public static ReadOnlyObjectProperty<LookAndFeel> lookAndFeelProperty(Scene scene) {
        State state = state(scene);
        if (state == null) {
            throw new IllegalStateException("call ThemeMfx.install(scene) first");
        }
        return state.lookAndFeel.getReadOnlyProperty();
    }

    /// The scene's mode (SYSTEM before `install`).
    public static Mode mode(Scene scene) {
        State state = state(scene);
        return state == null ? Mode.SYSTEM : state.mode;
    }

    /// True while the scene shows the dark theme.
    public static boolean isDark(Scene scene) {
        return darkProperty(scene).get();
    }

    /// Whether the scene shows the dark theme, to bind to (e.g. a sun/moon icon).
    public static ReadOnlyBooleanProperty darkProperty(Scene scene) {
        State state = state(scene);
        if (state == null) {
            throw new IllegalStateException("call ThemeMfx.install(scene) first");
        }
        return state.dark.getReadOnlyProperty();
    }

    /// Switches between light and dark (from SYSTEM, to the opposite of what shows now).
    public static void toggle(Scene scene) {
        setMode(scene, isDark(scene) ? Mode.LIGHT : Mode.DARK);
    }

    /// The URL of a library stylesheet: `tokens.css`, `shadcn.css`, `components.css`, `tailwind.css`, `native.css` or `ios.css`.
    public static String stylesheet(String name) {
        var url = ThemeMfx.class.getResource("/io/joshuasalcedo/swafx/" + name);
        if (url == null) {
            throw new IllegalArgumentException("no stylesheet " + name);
        }
        return url.toExternalForm();
    }

    private static @Nullable State state(Scene scene) {
        return (State) scene.getProperties().get(STATE);
    }

    private static final class State {
        private final Scene scene;
        private final ReadOnlyBooleanWrapper dark = new ReadOnlyBooleanWrapper();
        private final ReadOnlyObjectWrapper<LookAndFeel> lookAndFeel =
                new ReadOnlyObjectWrapper<>(LookAndFeel.MODERNFX);
        private Mode mode = Mode.SYSTEM;
        private Typography typography = Typography.GEIST;
        private @Nullable String fontSheet;
        // Kept here so the weak listener lives as long as the scene.
        private final ChangeListener<ColorScheme> systemChanged = (obs, old, now) -> apply();

        State(Scene scene) {
            this.scene = scene;
            Platform.getPreferences().colorSchemeProperty().addListener(new WeakChangeListener<>(systemChanged));
            scene.rootProperty().addListener((obs, old, now) -> {
                if (old != null) {
                    old.getStyleClass().remove(DARK);
                    old.getStyleClass().removeAll(LOOK_CLASSES);
                }
                apply();
            });
        }

        /// Loads the typography's fonts and puts its font stylesheet right after the library's.
        void applyFonts() {
            typography.load();
            String sheet = fontStylesheet(typography);
            List<String> sheets = scene.getStylesheets();
            if (fontSheet != null) {
                sheets.remove(fontSheet);
            }
            int after = sheets.indexOf(STYLESHEETS.getLast());
            sheets.add(after + 1, sheet);
            fontSheet = sheet;
        }

        void apply() {
            boolean isDark = switch (mode) {
                case LIGHT -> false;
                case DARK -> true;
                case SYSTEM -> Platform.getPreferences().getColorScheme() == ColorScheme.DARK;
            };
            scene.setUserAgentStylesheet(isDark ? DARK_BASE : LIGHT_BASE);
            Parent root = scene.getRoot();
            if (root != null) {
                if (isDark && !root.getStyleClass().contains(DARK)) {
                    root.getStyleClass().add(DARK);
                } else if (!isDark) {
                    root.getStyleClass().remove(DARK);
                }
            }
            dark.set(isDark);
            applyLookAndFeel();
        }

        void applyLookAndFeel() {
            Parent root = scene.getRoot();
            if (root != null) {
                var classes = root.getStyleClass();
                classes.removeAll(LOOK_CLASSES);
                switch (lookAndFeel.get()) {
                    case MODERNFX -> { }
                    case IOS -> classes.add("ios-look");
                    case WINDOWS -> classes.addAll("native-look", "windows-look");
                    case MACOS -> classes.addAll("native-look", "macos-look");
                }
            }
            List<String> sheets = scene.getStylesheets();
            sheets.remove(IOS_STYLESHEET);
            sheets.remove(NATIVE_STYLESHEET);
            if (lookAndFeel.get() != LookAndFeel.MODERNFX) {
                int afterTheme = sheets.indexOf(STYLESHEETS.getLast());
                if (fontSheet != null) {
                    afterTheme = Math.max(afterTheme, sheets.indexOf(fontSheet));
                }
                sheets.add(afterTheme + 1, lookAndFeel.get() == LookAndFeel.IOS ? IOS_STYLESHEET : NATIVE_STYLESHEET);
            }
        }
    }
}
