package io.joshuasalcedo.swafx.utils.theme.typography;

import java.net.URL;
import java.util.List;
import java.util.Objects;
import javafx.scene.text.Font;
import org.jspecify.annotations.NullMarked;

/// The fonts a ModernFX scene uses: a sans-serif family for the text, with the families of its medium (500) and
/// semibold (600) weights, and a monospaced family for `font-mono`. [io.joshuasalcedo.swafx.utils.theme.ThemeMfx]
/// installs [#GEIST] by default.
///
/// JavaFX finds a loaded font's regular and bold in one family, but files its other weights under families of
/// their own ("Geist Medium", "Geist SemiBold"), so `-fx-font-weight: 500` alone shows the regular. That's why
/// the medium and semibold families are named here: the theme switches to them wherever the stylesheets ask for
/// those weights.
///
/// ```java
/// // a font of your own, with its weights
/// Typography inter = Typography.of("Inter", "Inter Medium", "Inter SemiBold", "JetBrains Mono",
///         Inter.class.getResource("Inter-Regular.ttf"), Inter.class.getResource("Inter-Medium.ttf"),
///         Inter.class.getResource("Inter-SemiBold.ttf"), Inter.class.getResource("Inter-Bold.ttf"),
///         Inter.class.getResource("JetBrainsMono-Regular.ttf"));
/// ThemeMfx.setTypography(scene, inter);
/// ```
@NullMarked
public final class Typography {

    /// Geist and Geist Mono (SIL Open Font License, bundled in `io/joshuasalcedo/swafx/fonts`): shadcn's fonts.
    public static final Typography GEIST = new Typography("Geist", "Geist Medium", "Geist SemiBold", "Geist Mono",
            List.of(bundled("Geist-Regular"), bundled("Geist-Medium"), bundled("Geist-SemiBold"),
                    bundled("Geist-Bold"), bundled("GeistMono-Regular"), bundled("GeistMono-Medium"),
                    bundled("GeistMono-SemiBold"), bundled("GeistMono-Bold")));

    /// The platform's own font (Segoe UI, San Francisco...), which picks its weights itself, and its monospaced.
    public static final Typography SYSTEM = new Typography("System", "System", "System", "Monospaced", List.of());

    private final String sans;
    private final String medium;
    private final String semiBold;
    private final String mono;
    private final List<URL> files;
    private volatile boolean loaded;

    private Typography(String sans, String medium, String semiBold, String mono, List<URL> files) {
        this.sans = Objects.requireNonNull(sans, "sans");
        this.medium = Objects.requireNonNull(medium, "medium");
        this.semiBold = Objects.requireNonNull(semiBold, "semiBold");
        this.mono = Objects.requireNonNull(mono, "mono");
        this.files = List.copyOf(files);
    }

    /// One family for every weight (500 and 600 show as regular), and a monospaced one. `files` are font files
    /// to load first, if the families aren't installed.
    public static Typography of(String sans, String mono, URL... files) {
        return new Typography(sans, sans, sans, mono, List.of(files));
    }

    /// A family with its medium and semibold families, and a monospaced one. `files` are font files to load
    /// first, if the families aren't installed.
    public static Typography of(String sans, String medium, String semiBold, String mono, URL... files) {
        return new Typography(sans, medium, semiBold, mono, List.of(files));
    }

    /// The family for regular and bold text.
    public String sans() {
        return sans;
    }

    /// The family for weight 500.
    public String medium() {
        return medium;
    }

    /// The family for weight 600.
    public String semiBold() {
        return semiBold;
    }

    /// The family for `font-mono`.
    public String mono() {
        return mono;
    }

    /// The family that shows a CSS font weight (`100`..`900`, `normal`, `bold`).
    public String family(String weight) {
        return switch (weight.strip().toLowerCase()) {
            case "500" -> medium;
            case "600" -> semiBold;
            default -> sans;
        };
    }

    /// Loads the font files, once. Throws if one can't be read as a font.
    public void load() {
        if (loaded) {
            return;
        }
        synchronized (this) {
            if (loaded) {
                return;
            }
            for (URL file : files) {
                if (Font.loadFont(file.toExternalForm(), 14) == null) {
                    throw new IllegalArgumentException("not a font: " + file);
                }
            }
            loaded = true;
        }
    }

    private static URL bundled(String name) {
        URL url = Typography.class.getResource("/io/joshuasalcedo/swafx/fonts/" + name + ".ttf");
        if (url == null) {
            throw new IllegalStateException("the bundled font " + name + " is missing");
        }
        return url;
    }

    @Override
    public String toString() {
        return "Typography[" + sans + ", " + mono + "]";
    }
}
