package io.joshuasalcedo.swafx.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.stage.Stage;
import org.jspecify.annotations.NullMarked;

/// The app's secondary windows: opens, finds and closes them. Single-instance windows ([WindowSpec#single]) open
/// once and come to the front when opened again; multiple-instance ones ([WindowSpec#multiple]) open each time.
/// A window leaves [#getWindows()] as soon as it closes. Call it on the JavaFX Application Thread.
///
/// ```java
/// windows().open(WindowSpec.single("settings", w -> new SettingsView()).title("Settings").ownedByPrimary());
/// windows().find("settings").ifPresent(ManagedWindow::focus);
/// windows().getWindows().addListener((ListChangeListener<ManagedWindow>) c -> updateWindowMenu());
/// ```
///
/// Windows embedded in a scene are a different thing: see `DesktopPane` and `InternalWindow`.
@NullMarked
public final class WindowManager {

    private final ModernFxApplication app;
    private final ObservableList<ManagedWindow> windows = FXCollections.observableArrayList();
    private final ObservableList<ManagedWindow> readOnly = FXCollections.unmodifiableObservableList(windows);
    private int counter;

    WindowManager(ModernFxApplication app) {
        this.app = app;
    }

    /// Opens the window, or brings the open one to the front for a single-instance spec.
    public ManagedWindow open(WindowSpec spec) {
        Objects.requireNonNull(spec, "spec");
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("open windows on the JavaFX Application Thread");
        }
        if (spec.isSingle()) {
            Optional<ManagedWindow> open = find(spec.key());
            if (open.isPresent()) {
                open.get().focus();
                return open.get();
            }
        }
        app.requireRunning();
        ManagedWindow window = new ManagedWindow(spec.key() + "#" + (++counter), spec, new Stage());
        windows.add(window);
        try {
            app.setUpWindow(window);
        } catch (RuntimeException | Error e) {
            // half made: let go of what it holds
            windows.remove(window);
            app.releaseWindow(window);
            window.stage().close();
            throw e;
        }
        return window;
    }

    /// The first open window with this key.
    public Optional<ManagedWindow> find(String key) {
        return windows.stream().filter(w -> w.key().equals(key)).findFirst();
    }

    /// Every open window with this key, in the order they opened.
    public List<ManagedWindow> findAll(String key) {
        return windows.stream().filter(w -> w.key().equals(key)).toList();
    }

    /// The open windows, in the order they opened: read-only, and observable.
    public ObservableList<ManagedWindow> getWindows() {
        return readOnly;
    }

    /// Asks every window with this key to close. Returns whether they all did.
    public boolean close(String key) {
        boolean all = true;
        for (ManagedWindow w : findAll(key)) {
            all &= w.requestClose();
        }
        return all;
    }

    void closed(ManagedWindow window) {
        windows.remove(window);
        app.releaseWindow(window);
    }

    /// Whether every open window agrees to close.
    boolean allAgreeToClose() {
        for (ManagedWindow w : new ArrayList<>(windows)) {
            if (!w.allowsClose()) {
                return false;
            }
        }
        return true;
    }

    /// Closes every window without asking.
    void closeAll() {
        for (ManagedWindow w : new ArrayList<>(windows)) {
            w.close();
            // a window that wasn't showing yet sends no hidden event
            closed(w);
        }
    }
}
