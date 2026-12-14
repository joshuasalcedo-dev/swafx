package io.joshuasalcedo.swafx.ui;

import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;
import io.joshuasalcedo.swafx.utils.theme.typography.Typography;
import org.jspecify.annotations.NullMarked;

/// The theme, for [AppConfig#theme(java.util.function.Consumer)].
///
/// ```java
/// app.theme(t -> t.ios().dark().selector(AppConfig.ThemeSelector.SWITCH).typography(Typography.GEIST));
/// ```
@NullMarked
public final class ThemeBuilder {

    private final AppConfig config;

    ThemeBuilder(AppConfig config) {
        this.config = config;
    }

    /// Follows the system's light or dark setting (the default).
    public ThemeBuilder system() {
        config.themeMode(ThemeMfx.Mode.SYSTEM);
        return this;
    }

    public ThemeBuilder light() {
        config.themeMode(ThemeMfx.Mode.LIGHT);
        return this;
    }

    public ThemeBuilder dark() {
        config.themeMode(ThemeMfx.Mode.DARK);
        return this;
    }

    public ThemeBuilder mode(ThemeMfx.Mode mode) {
        config.themeMode(mode);
        return this;
    }

    /// Uses a fixed control look, regardless of the operating system.
    public ThemeBuilder lookAndFeel(ThemeMfx.LookAndFeel lookAndFeel) {
        config.lookAndFeel(lookAndFeel);
        return this;
    }

    public ThemeBuilder windows() {
        return lookAndFeel(ThemeMfx.LookAndFeel.WINDOWS);
    }

    public ThemeBuilder macOS() {
        return lookAndFeel(ThemeMfx.LookAndFeel.MACOS);
    }

    /// Uses the iOS-inspired control styling on any desktop operating system.
    public ThemeBuilder ios() {
        return lookAndFeel(ThemeMfx.LookAndFeel.IOS);
    }

    /// Returns to ModernFX's default shadcn styling.
    public ThemeBuilder modernFx() {
        return lookAndFeel(ThemeMfx.LookAndFeel.MODERNFX);
    }

    /// The light/dark control the shell shows: none (the default), a switch, or Light / Dark / System.
    public ThemeBuilder selector(AppConfig.ThemeSelector selector) {
        config.themeSelector(selector);
        return this;
    }

    /// The fonts. Default [Typography#GEIST].
    public ThemeBuilder typography(Typography typography) {
        config.typography(typography);
        return this;
    }

    /// No ModernFX theme on the windows: JavaFX's own look.
    public ThemeBuilder off() {
        config.theme(false);
        return this;
    }
}
