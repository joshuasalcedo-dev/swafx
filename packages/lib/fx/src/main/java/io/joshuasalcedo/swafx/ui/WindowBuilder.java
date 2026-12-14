package io.joshuasalcedo.swafx.ui;

import org.jspecify.annotations.NullMarked;

/// The primary window, for [AppConfig#window(java.util.function.Consumer)].
///
/// ```java
/// app.window(w -> w.size(1200, 800).minSize(640, 480).titleBar().closeHides());
/// ```
@NullMarked
public final class WindowBuilder {

    private final AppConfig config;

    WindowBuilder(AppConfig config) {
        this.config = config;
    }

    /// The first size, of the content (the system's frame comes on top).
    public WindowBuilder size(double width, double height) {
        config.size(width, height);
        return this;
    }

    public WindowBuilder minSize(double width, double height) {
        config.minSize(width, height);
        return this;
    }

    /// The largest the window can be made.
    public WindowBuilder maxSize(double width, double height) {
        config.maxSize(width, height);
        return this;
    }

    /// ModernFX's own title bar instead of the system's decorations.
    public WindowBuilder titleBar() {
        config.titleBar(true);
        return this;
    }

    /// The close button asks to quit the app (the default).
    public WindowBuilder closeQuits() {
        config.closePolicy(AppConfig.ClosePolicy.QUIT);
        return this;
    }

    /// The close button only hides this window.
    public WindowBuilder closeHides() {
        config.closePolicy(AppConfig.ClosePolicy.HIDE);
        return this;
    }

    /// No Quit command (File > Quit, Shortcut+Q).
    public WindowBuilder noQuitCommand() {
        config.quitCommand(false);
        return this;
    }

    /// Dev mode on or off (see [AppConfig#dev(boolean)]).
    public WindowBuilder dev(boolean on) {
        config.dev(on);
        return this;
    }
}
