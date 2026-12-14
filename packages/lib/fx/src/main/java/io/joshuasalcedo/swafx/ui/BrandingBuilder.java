package io.joshuasalcedo.swafx.ui;

import java.util.function.Supplier;
import javafx.scene.Node;
import javafx.scene.image.Image;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// The branding, for [AppConfig#branding(java.util.function.Consumer)].
///
/// ```java
/// app.branding(b -> b.name("Notes").version("1.2").versionIn(AppConfig.VersionPlacement.TITLE)
///         .logo(() -> new ImageView(logo)).icons(icon16, icon32, icon256));
/// ```
@NullMarked
public final class BrandingBuilder {

    private final AppConfig config;

    BrandingBuilder(AppConfig config) {
        this.config = config;
    }

    public BrandingBuilder name(String name) {
        config.name(name);
        return this;
    }

    /// The window title, when it's not the name.
    public BrandingBuilder title(String title) {
        config.title(title);
        return this;
    }

    public BrandingBuilder version(@Nullable String version) {
        config.version(version);
        return this;
    }

    /// Where the version badge shows: next to the name (the default), in the title, in the footer, or nowhere.
    public BrandingBuilder versionIn(AppConfig.VersionPlacement placement) {
        config.versionPlacement(placement);
        return this;
    }

    /// The in-app logo, made for each place it shows.
    public BrandingBuilder logo(Supplier<Node> logo) {
        config.logo(logo);
        return this;
    }

    /// The windows' icons, in several sizes.
    public BrandingBuilder icons(Image... icons) {
        config.icons(icons);
        return this;
    }
}
