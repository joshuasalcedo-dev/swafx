package io.joshuasalcedo.swafx.ui.examples;

import io.joshuasalcedo.swafx.ui.AppCommand;
import io.joshuasalcedo.swafx.ui.AppConfig;
import io.joshuasalcedo.swafx.ui.ManagedWindow;
import io.joshuasalcedo.swafx.ui.ModernFxApplication;
import io.joshuasalcedo.swafx.ui.WindowSpec;
import io.joshuasalcedo.swafx.ui.core.input.InputMfx;
import io.joshuasalcedo.swafx.ui.core.textarea.TextareaMfx;
import java.util.HashSet;
import java.util.Set;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

/// An app with pages: a sidebar made from the pages' paths (a group, a page under a page), a Settings window owned by the main one, document
/// windows that refuse to close with unsaved changes, and a quit that asks first.
public class NotesApp extends ModernFxApplication {

    /// Documents with unsaved changes, by window id.
    final Set<String> unsaved = new HashSet<>();
    /// What the "Discard unsaved changes?" question answers (a real app would show an AlertDialogMfx).
    boolean discard;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    protected void configure(AppConfig app) {
        app.name("Notes").version("1.2")
                .themeSelector(AppConfig.ThemeSelector.SWITCH)
                .size(960, 640)
                .command(AppCommand.of("new", "New note", this::newNote).icon(Feather.FILE_PLUS)
                                .accelerator("Shortcut+N").inNavigation(),
                        AppCommand.of("settings", "Settings", this::openSettings).icon(Feather.SETTINGS)
                                .accelerator("Shortcut+Comma").inNavigation());
        // the pages: their paths make the sidebar
        page("inbox", () -> new Label("Inbox")).label("Inbox").icon(Feather.INBOX);
        page("library/books", () -> new Label("Books")).label("Books").icon(Feather.BOOK);
        page("library/films", () -> new Label("Films")).label("Films").icon(Feather.FILM);
        page("library/films/recent", () -> new Label("Recent")).label("Recent");
        group("library").label("Library");
    }

    /// One Settings window, owned by the main one: opening it again brings it to the front.
    public ManagedWindow openSettings() {
        return openWindow(WindowSpec.single("settings",
                        w -> new VBox(16, new Label("Theme"), createThemeSelector(AppConfig.ThemeSelector.MODES)))
                .title("Settings").ownedByPrimary().size(420, 240).resizable(false));
    }

    /// A new document window each time; it won't close while it has unsaved changes unless they're discarded.
    public ManagedWindow newNote() {
        return openWindow(WindowSpec.multiple("note", w -> {
            TextareaMfx text = new TextareaMfx("Write something");
            text.textProperty().addListener((obs, old, now) -> unsaved.add(w.id()));
            return new VBox(8, new InputMfx("Title"), text);
        }).title("Untitled").onCloseRequest(w -> !unsaved.contains(w.id()) || discard));
    }

    @Override
    protected boolean onQuitRequested() {
        return unsaved.isEmpty() || discard;
    }
}
