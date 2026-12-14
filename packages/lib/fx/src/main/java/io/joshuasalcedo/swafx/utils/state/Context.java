package io.joshuasalcedo.swafx.utils.state;

import java.util.Objects;
import java.util.Optional;
import javafx.scene.Node;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// A key for a value that's shared, React's `createContext`: declare it once, provide its value in a
/// [ContextProvider], and read it anywhere that provider reaches. Each `Context` object is its own key: two
/// with the same name are still two contexts.
///
/// ```java
/// public final class UserContext {
///     public static final Context<User> USER = Context.of("user", User.class);
/// }
///
/// context().provide(UserContext.USER, signedIn);                     // in the app
/// User me = UserContext.USER.from(anyNodeInTheWindow);               // in a view
/// name.textProperty().bind(context().property(UserContext.USER).map(User::name));
/// ```
///
/// @param <T> the value's type
@NullMarked
public final class Context<T> {

    private final String name;
    private final Class<T> type;
    private final @Nullable T defaultValue;

    private Context(String name, Class<T> type, @Nullable T defaultValue) {
        this.name = Objects.requireNonNull(name, "name");
        this.type = Objects.requireNonNull(type, "type");
        this.defaultValue = defaultValue;
    }

    /// A context with no default: reading it where nothing provides it throws.
    public static <T> Context<T> of(String name, Class<T> type) {
        return new Context<>(name, type, null);
    }

    /// A context with a default: what reading it gives where nothing provides it.
    public static <T> Context<T> of(String name, Class<T> type, T defaultValue) {
        return new Context<>(name, type, Objects.requireNonNull(defaultValue, "defaultValue"));
    }

    public String name() {
        return name;
    }

    public Class<T> type() {
        return type;
    }

    public Optional<T> defaultValue() {
        return Optional.ofNullable(defaultValue);
    }

    /// The value for `node`: from the nearest [ContextProvider] above it (its window's app, or the global one).
    public T from(Node node) {
        return ContextProvider.of(node).get(this);
    }

    /// The value for `node`, if anything provides it (or there's a default).
    public Optional<T> find(Node node) {
        return ContextProvider.of(node).find(this);
    }

    T cast(Object value) {
        return type.cast(value);
    }

    @Override
    public String toString() {
        return "Context[" + name + "]";
    }
}
