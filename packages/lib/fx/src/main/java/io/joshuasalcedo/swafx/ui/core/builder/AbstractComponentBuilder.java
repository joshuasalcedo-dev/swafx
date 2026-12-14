package io.joshuasalcedo.swafx.ui.core.builder;

import io.joshuasalcedo.swafx.ui.core.tooltip.TooltipMfx;
import io.joshuasalcedo.swafx.utils.tailwind.Tw;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;

/// The base of ModernFX's component builders (`SidebarMfx.builder()`, `ButtonMfx.builder("Save")`...): what every
/// component can be given, as steps applied in order when [#build()] makes the node. A subclass makes the node
/// ([#create()]) and adds its own options, each a step too.
///
/// ```java
/// ButtonMfx save = ButtonMfx.builder("Save").icon(Feather.SAVE).onAction(this::save)
///         .id("save").tooltip("Save (Ctrl+S)").tw("w-full").build();
/// ```
///
/// A builder can [#build()] more than once: each call makes a new node with the same steps.
///
/// @param <N> the component it builds
/// @param <B> the builder itself, so the common options return it
@NullMarked
public abstract class AbstractComponentBuilder<N extends Node, B extends AbstractComponentBuilder<N, B>> {

    private final List<Consumer<? super N>> steps = new ArrayList<>();

    /// Makes the node, before the steps run.
    protected abstract N create();

    /// This builder, typed as the subclass.
    @SuppressWarnings("unchecked")
    protected final B self() {
        return (B) this;
    }

    /// Adds a step: run on the node, in order, when it's built.
    protected final B step(Consumer<? super N> step) {
        steps.add(Objects.requireNonNull(step));
        return self();
    }

    /// Makes the node and runs every step on it.
    public final N build() {
        N node = create();
        for (Consumer<? super N> step : steps) {
            step.accept(node);
        }
        return node;
    }

    // ------------------------------------------------------------------ what every node can be given

    public B id(String id) {
        return step(n -> n.setId(id));
    }

    /// Adds JavaFX style classes.
    public B styleClass(String... classes) {
        return step(n -> n.getStyleClass().addAll(classes));
    }

    /// Adds Tailwind classes ([Tw#apply]): `"w-full gap-2 text-muted-foreground"`.
    public B tw(String classes) {
        return step(n -> Tw.apply(n, classes));
    }

    /// An inline style, for what no class covers.
    public B style(String style) {
        return step(n -> n.setStyle(style));
    }

    /// A tooltip ([TooltipMfx]).
    public B tooltip(String text) {
        return step(n -> TooltipMfx.install(n, text));
    }

    public B disabled(boolean disabled) {
        return step(n -> n.setDisable(disabled));
    }

    /// Shown or not; a hidden node takes no space either.
    public B visible(boolean visible) {
        return step(n -> {
            n.setVisible(visible);
            n.setManaged(visible);
        });
    }

    /// Grows to take the space left in an HBox or a VBox.
    public B grow() {
        return step(n -> {
            HBox.setHgrow(n, Priority.ALWAYS);
            VBox.setVgrow(n, Priority.ALWAYS);
        });
    }

    /// The preferred size (Regions and Controls).
    public B prefSize(double width, double height) {
        return step(n -> {
            if (n instanceof Region r) {
                r.setPrefSize(width, height);
            }
        });
    }

    /// As wide as its container lets it be (Regions and Controls).
    public B fillWidth() {
        return step(n -> {
            if (n instanceof Region r) {
                r.setMaxWidth(Double.MAX_VALUE);
            }
        });
    }

    public B userData(Object data) {
        return step(n -> n.setUserData(data));
    }

    /// Anything else, on the built node: the way out for what the builder doesn't have.
    public B configure(Consumer<? super N> configure) {
        return step(configure);
    }
}
