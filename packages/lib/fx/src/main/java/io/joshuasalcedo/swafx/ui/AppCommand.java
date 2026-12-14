package io.joshuasalcedo.swafx.ui;

import java.util.Objects;
import javafx.scene.input.KeyCombination;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.Ikon;

/// Something the app does that isn't a route, such as Settings or Quit. It shows as a menu item in the menu bar
/// (in its [#menu(String)], "File" by default), as a button in the sidebar footer or the header when
/// [#inNavigation()], and its accelerator works in every managed window.
///
/// ```java
/// AppCommand.of("settings", "Settings", this::openSettings).icon(Feather.SETTINGS).accelerator("Shortcut+Comma")
///         .inNavigation();
/// ```
@NullMarked
public final class AppCommand {

    private final String id;
    private final String label;
    private final Runnable action;
    private @Nullable Ikon icon;
    private @Nullable KeyCombination accelerator;
    private String menu = "File";
    private boolean navigation;

    private AppCommand(String id, String label, Runnable action) {
        this.id = Objects.requireNonNull(id);
        this.label = Objects.requireNonNull(label);
        this.action = Objects.requireNonNull(action);
    }

    public static AppCommand of(String id, String label, Runnable action) {
        return new AppCommand(id, label, action);
    }

    public AppCommand icon(@Nullable Ikon value) {
        icon = value;
        return this;
    }

    /// A key combination such as `"Shortcut+Comma"` ([KeyCombination#valueOf(String)]).
    public AppCommand accelerator(String value) {
        accelerator = KeyCombination.valueOf(value);
        return this;
    }

    /// The menu bar menu it goes in. Default "File".
    public AppCommand menu(String value) {
        menu = Objects.requireNonNull(value);
        return this;
    }

    /// Also shows it with the navigation: the sidebar footer, or the header.
    public AppCommand inNavigation() {
        navigation = true;
        return this;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public @Nullable Ikon icon() {
        return icon;
    }

    public @Nullable KeyCombination accelerator() {
        return accelerator;
    }

    public String menu() {
        return menu;
    }

    public boolean isInNavigation() {
        return navigation;
    }

    /// Runs the command.
    public void run() {
        action.run();
    }
}
