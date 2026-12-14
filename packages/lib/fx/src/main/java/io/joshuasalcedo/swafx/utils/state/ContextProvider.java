package io.joshuasalcedo.swafx.utils.state;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.Node;
import javafx.scene.Scene;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// Holds the values of [Context]s: React's `Context.Provider`. A value provided here is the same for everyone
/// reading it here, until it's provided again; [#property(Context)] follows it, to bind a view to it.
///
/// Providers nest: a [#child()] reads what its parent provides and can override some of it, for one window or one
/// part of a screen. A ModernFxApplication has one for the whole app (`context()`, all its windows), whose parent is
/// [#global()].
///
/// ```java
/// ContextProvider app = context();                       // in a ModernFxApplication
/// app.provide(UserContext.USER, signedIn);
/// app.update(CartContext.CART, cart -> cart.with(item));
///
/// // one screen sees another workspace: attach a child provider to its root
/// ContextProvider editing = app.child();
/// editing.provide(WorkspaceContext.WORKSPACE, other);
/// ContextProvider.attach(editorRoot, editing);
/// WorkspaceContext.WORKSPACE.from(anyNodeInTheEditor);  // other
/// ```
///
/// Change values on the JavaFX Application Thread when views are bound to them.
@NullMarked
public final class ContextProvider {

    private static final String KEY = ContextProvider.class.getName();
    private static final ContextProvider GLOBAL = new ContextProvider(null, "global");

    private final @Nullable ContextProvider parent;
    private final String name;
    private final Map<Context<?>, Entry<?>> entries = Collections.synchronizedMap(new IdentityHashMap<>());

    /// A context's value here: provided here, or followed from the parent (or the default).
    private final class Entry<T> {
        final Context<T> context;
        final ReadOnlyObjectWrapper<@Nullable T> value = new ReadOnlyObjectWrapper<>();
        boolean provided;

        Entry(Context<T> context) {
            this.context = context;
            follow();
        }

        void follow() {
            provided = false;
            if (parent != null) {
                value.bind(parent.property(context));
            } else {
                value.unbind();
                value.set(context.defaultValue().orElse(null));
            }
        }

        void provide(@Nullable T v) {
            value.unbind();
            provided = true;
            value.set(v);
        }
    }

    private ContextProvider(@Nullable ContextProvider parent, String name) {
        this.parent = parent;
        this.name = name;
    }

    /// The provider everything falls back to: values provided here are seen everywhere in the JVM.
    public static ContextProvider global() {
        return GLOBAL;
    }

    /// A provider under this one: it reads what this one provides, and what it provides itself wins.
    public ContextProvider child() {
        return child(name + ".child");
    }

    /// A named child (the name shows in the developer tools).
    public ContextProvider child(String name) {
        return new ContextProvider(this, name);
    }

    public @Nullable ContextProvider parent() {
        return parent;
    }

    public String name() {
        return name;
    }

    // ------------------------------------------------------------------ values

    /// Provides a value here (null to provide "nothing", which overrides the parent's). Returns it.
    public <T> @Nullable T provide(Context<T> context, @Nullable T value) {
        Objects.requireNonNull(context, "context");
        if (value != null) {
            context.cast(value);
        }
        entry(context).provide(value);
        return value;
    }

    /// Changes the value from what it is now: `update(CART, cart -> cart.with(item))`. Provides the result here.
    public <T> @Nullable T update(Context<T> context, UnaryOperator<@Nullable T> change) {
        return provide(context, change.apply(entry(context).value.get()));
    }

    /// Stops providing a value here: it follows the parent again (or the default).
    public void clear(Context<?> context) {
        Entry<?> e = entries.get(context);
        if (e != null) {
            e.follow();
        }
    }

    /// The value: provided here, by a parent, or the context's default. Throws if none of them has one.
    public <T> T get(Context<T> context) {
        return find(context).orElseThrow(() -> new NoSuchElementException(
                "nothing provides " + context.name() + " (in " + name + ")"));
    }

    /// The value, if something provides it or the context has a default.
    public <T> Optional<T> find(Context<T> context) {
        return Optional.ofNullable(entry(context).value.get());
    }

    /// The value as a property, to bind to: it changes when the value is provided again, here or by a parent.
    /// Null where nothing provides it and there's no default.
    public <T> ReadOnlyObjectProperty<@Nullable T> property(Context<T> context) {
        return entry(context).value.getReadOnlyProperty();
    }

    /// Whether this provider itself provides the context (not a parent).
    public boolean provides(Context<?> context) {
        Entry<?> e = entries.get(context);
        return e != null && e.provided;
    }

    /// What this provider itself provides, by context name, for showing (the developer tools).
    public Map<String, @Nullable Object> provided() {
        Map<String, @Nullable Object> out = new LinkedHashMap<>();
        synchronized (entries) {
            for (Entry<?> e : entries.values()) {
                if (e.provided) {
                    out.put(e.context.name(), e.value.get());
                }
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private <T> Entry<T> entry(Context<T> context) {
        synchronized (entries) {
            return (Entry<T>) entries.computeIfAbsent(context, c -> new Entry<>((Context<T>) c));
        }
    }

    // ------------------------------------------------------------------ where a node finds its provider

    /// Makes `provider` the one for `node` and everything under it.
    public static void attach(Node node, ContextProvider provider) {
        node.getProperties().put(KEY, Objects.requireNonNull(provider));
    }

    /// Makes `provider` the one for everything in `scene` (a ModernFxApplication does this for its windows).
    public static void attach(Scene scene, ContextProvider provider) {
        scene.getProperties().put(KEY, Objects.requireNonNull(provider));
    }

    /// The provider for `node`: the nearest attached above it, then its scene's, then [#global()].
    public static ContextProvider of(Node node) {
        for (Node n = node; n != null; n = n.getParent()) {
            if (n.getProperties().get(KEY) instanceof ContextProvider p) {
                return p;
            }
        }
        Scene scene = node.getScene();
        if (scene != null && scene.getProperties().get(KEY) instanceof ContextProvider p) {
            return p;
        }
        return GLOBAL;
    }

    @Override
    public String toString() {
        return "ContextProvider[" + name + "]";
    }
}
