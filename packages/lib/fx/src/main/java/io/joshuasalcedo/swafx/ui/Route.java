package io.joshuasalcedo.swafx.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import javafx.scene.Node;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.Ikon;

/// A place in the app's navigation, made by [ModernFxApplication#page(String, Supplier)] (a page) or by the
/// parts of a page's path that have no page of their own (a group). Its id is its path, `"library/films"`; its
/// label is the path's last part unless you set one.
///
/// A page holds its state: its view is made the first time it opens and kept, so what the user typed or scrolled
/// is still there when they come back ([#content()], and [#controller()] for an FXML page). [#reload()] makes a
/// new view the next time it opens. [ModernFxApplication#currentRouteProperty()] is the page showing now.
///
/// ```java
/// page("library/films", FilmsView::new).label("Films").icon(Feather.FILM);
/// group("library").label("Library");
/// ```
@NullMarked
public final class Route {

    private final String id;
    private String label;
    private @Nullable Supplier<Node> view;
    private @Nullable Ikon icon;
    private final List<Route> children = new ArrayList<>();
    private final List<String> styleClasses = new ArrayList<>();
    private @Nullable Runnable changed;
    private @Nullable Node content;
    private @Nullable Object controller;

    Route(String id, String label) {
        this.id = Objects.requireNonNull(id, "id");
        this.label = Objects.requireNonNull(label, "label");
    }

    /// The text in the navigation.
    public Route label(String value) {
        label = Objects.requireNonNull(value);
        fire();
        return this;
    }

    public Route icon(@Nullable Ikon value) {
        icon = value;
        fire();
        return this;
    }

    /// Style classes for this route's item in the navigation, e.g. `text-muted-foreground`.
    public Route styleClass(String... values) {
        styleClasses.addAll(List.of(values));
        fire();
        return this;
    }

    /// The path: `"library/films"`.
    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public @Nullable Ikon icon() {
        return icon;
    }

    public @Nullable Supplier<Node> view() {
        return view;
    }

    /// Whether the route opens a view (false for a group).
    public boolean isPage() {
        return view != null;
    }

    /// The routes under it, in the order they were added.
    public List<Route> children() {
        return Collections.unmodifiableList(children);
    }

    public List<String> styleClasses() {
        return Collections.unmodifiableList(styleClasses);
    }

    /// The page's view, once it has opened; null before (and for a group).
    public @Nullable Node content() {
        return content;
    }

    /// The FXML controller of an FXML page, once it has opened; null otherwise.
    @SuppressWarnings("unchecked")
    public <T> @Nullable T controller() {
        return (T) controller;
    }

    /// Drops the page's view: the next time it opens, a new one is made (and its FXML loaded again). If it's
    /// showing now, it stays until then.
    public Route reload() {
        content = null;
        controller = null;
        return this;
    }

    /// The page's view, made on the first call.
    Node open() {
        Supplier<Node> make = view;
        if (make == null) {
            throw new IllegalStateException(id + " is a group, not a page");
        }
        if (content == null) {
            content = Objects.requireNonNull(make.get(), "the view of " + id);
        }
        return content;
    }

    void controller(@Nullable Object value) {
        controller = value;
    }

    void view(Supplier<Node> value) {
        view = value;
    }

    void add(Route child) {
        children.add(child);
    }

    void onChange(@Nullable Runnable value) {
        changed = value;
    }

    private void fire() {
        if (changed != null) {
            changed.run();
        }
    }

    @Override
    public String toString() {
        return "Route[" + id + "]";
    }
}
