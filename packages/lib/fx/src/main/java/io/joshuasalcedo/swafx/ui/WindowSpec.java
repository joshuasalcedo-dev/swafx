package io.joshuasalcedo.swafx.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;
import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.stage.Modality;
import javafx.stage.Window;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// What [WindowManager#open(WindowSpec)] opens: a key, the content, and how the window behaves. Each open makes new
/// content in a new scene.
///
/// ```java
/// // one at a time: opening it again brings the open one to the front
/// WindowSpec.single("settings", w -> new SettingsView()).title("Settings").ownedByPrimary().size(480, 360);
/// // as many as wanted
/// WindowSpec.multiple("document", window -> new Editor(window)).title("Untitled")
///         .onCloseRequest(window -> confirmDiscard(window));
/// // a dialog: owned and modal
/// WindowSpec.single("about", w -> new AboutView()).ownedByPrimary().modality(Modality.WINDOW_MODAL).resizable(false);
/// ```
///
/// Defaults: not owned, not modal ([Modality#NONE]), resizable, 640×480, the app's title, icons, title bar and
/// theme.
@NullMarked
public final class WindowSpec {

    private final String key;
    private final boolean single;
    private final Function<ManagedWindow, Node> content;
    private @Nullable String title;
    private double width = 640;
    private double height = 480;
    private double minWidth = 240;
    private double minHeight = 160;
    private double maxWidth = Double.MAX_VALUE;
    private double maxHeight = Double.MAX_VALUE;
    private @Nullable Window owner;
    private boolean ownedByPrimary;
    private Modality modality = Modality.NONE;
    private boolean resizable = true;
    private Predicate<ManagedWindow> onCloseRequest = w -> true;
    private @Nullable Boolean titleBar;
    private boolean themed = true;
    private @Nullable List<Image> icons;

    private WindowSpec(String key, boolean single, Function<ManagedWindow, Node> content) {
        this.key = Objects.requireNonNull(key, "key");
        this.single = single;
        this.content = Objects.requireNonNull(content, "content");
    }

    /// A window that's open at most once (Settings, About). The content gets its window (to close itself, say).
    public static WindowSpec single(String key, Function<ManagedWindow, Node> content) {
        return new WindowSpec(key, true, content);
    }

    /// A window that can be open many times (documents). The content gets its window.
    public static WindowSpec multiple(String key, Function<ManagedWindow, Node> content) {
        return new WindowSpec(key, false, content);
    }

    public WindowSpec title(String value) {
        title = Objects.requireNonNull(value);
        return this;
    }

    /// The content's (scene's) size; the system's frame comes on top.
    public WindowSpec size(double width, double height) {
        this.width = width;
        this.height = height;
        return this;
    }

    public WindowSpec minSize(double width, double height) {
        minWidth = width;
        minHeight = height;
        return this;
    }

    /// The largest the window can be made. Default: no limit.
    public WindowSpec maxSize(double width, double height) {
        maxWidth = width;
        maxHeight = height;
        return this;
    }

    public double getMaxWidth() {
        return maxWidth;
    }

    public double getMaxHeight() {
        return maxHeight;
    }

    /// The owner window: the window stays in front of it and closes with it.
    public WindowSpec owner(@Nullable Window value) {
        owner = value;
        ownedByPrimary = false;
        return this;
    }

    /// Owned by the app's primary window.
    public WindowSpec ownedByPrimary() {
        owner = null;
        ownedByPrimary = true;
        return this;
    }

    /// [Modality#WINDOW_MODAL] blocks the owner, [Modality#APPLICATION_MODAL] every window. Default NONE.
    public WindowSpec modality(Modality value) {
        modality = Objects.requireNonNull(value);
        return this;
    }

    public WindowSpec resizable(boolean value) {
        resizable = value;
        return this;
    }

    /// Asked when the window is about to close (its close button, [ManagedWindow#requestClose()], or quitting
    /// the app): return false to keep it open, for example when a document has unsaved changes.
    public WindowSpec onCloseRequest(Predicate<ManagedWindow> value) {
        onCloseRequest = Objects.requireNonNull(value);
        return this;
    }

    /// Overrides the app's [AppConfig#titleBar(boolean)] for this window.
    public WindowSpec titleBar(boolean value) {
        titleBar = value;
        return this;
    }

    /// Whether the app's theme goes on this window (when the app has theming on). Default true.
    public WindowSpec themed(boolean value) {
        themed = value;
        return this;
    }

    /// Overrides the app's icons for this window.
    public WindowSpec icons(Image... values) {
        icons = List.of(values);
        return this;
    }

    public String key() {
        return key;
    }

    public boolean isSingle() {
        return single;
    }

    Node createContent(ManagedWindow window) {
        return content.apply(window);
    }

    public @Nullable String getTitle() {
        return title;
    }

    public double getWidth() {
        return width;
    }

    public double getHeight() {
        return height;
    }

    public double getMinWidth() {
        return minWidth;
    }

    public double getMinHeight() {
        return minHeight;
    }

    public @Nullable Window getOwner() {
        return owner;
    }

    public boolean isOwnedByPrimary() {
        return ownedByPrimary;
    }

    public Modality getModality() {
        return modality;
    }

    public boolean isResizable() {
        return resizable;
    }

    Predicate<ManagedWindow> getOnCloseRequest() {
        return onCloseRequest;
    }

    public @Nullable Boolean getTitleBar() {
        return titleBar;
    }

    public boolean isThemed() {
        return themed;
    }

    public @Nullable List<Image> getIcons() {
        return icons == null ? null : Collections.unmodifiableList(new ArrayList<>(icons));
    }
}
