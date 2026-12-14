// Made from shadcn's card.tsx by tools/GenerateComponent.java. Ordinary code now: edit it.
package io.joshuasalcedo.swafx.ui.core.card;

import io.joshuasalcedo.swafx.utils.tailwind.Tw;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.Node;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;

/// shadcn's `Card` (`data-slot="card"`, card.tsx), as a JavaFX VBox.
/// The look is in `components.css` (style class `mfx-card`).
///
/// Left out (JavaFX has no equivalent): `has-[>img:first-child]:pt-0` `*:[img:first-child]:rounded-t-xl` `*:[img:last-child]:rounded-b-xl`
@NullMarked
public class CardMfx extends VBox {

    /// The style class every CardMfx has.
    public static final String STYLE_CLASS = "mfx-card";

    /// shadcn's `size`: `default`, `sm`.
    public enum Size {
        DEFAULT("mfx-card-size-default"),
        SM("mfx-card-size-sm");

        private final String styleClass;

        Size(String styleClass) {
            this.styleClass = styleClass;
        }

        /// The style class this value puts on the Card.
        public String styleClass() {
            return styleClass;
        }
    }

    private final ObjectProperty<Size> sizeVariant = new SimpleObjectProperty<>(this, "size", Size.DEFAULT);
    private CardHeaderMfx header;
    private CardContentMfx content;
    private CardFooterMfx footer;

    public CardMfx size(Size value) {
        sizeVariant.set(value);
        return this;
    }

    public ObjectProperty<Size> sizeProperty() {
        return sizeVariant;
    }

    public void setSize(Size value) {
        size(value);
    }

    public Size getSize() {
        return sizeVariant.get();
    }

    public CardMfx() {
        this(new Node[0]);
    }

    public CardMfx(Node... children) {
        header = new CardHeaderMfx();
        content = new CardContentMfx();
        footer = new CardFooterMfx();
        getChildren().setAll(header, content, footer);
        getStyleClass().add(STYLE_CLASS);
        getStyleClass().add(sizeVariant.get().styleClass());
        sizeVariant.addListener((obs, old, now) -> {
            getStyleClass().remove(old.styleClass());
            getStyleClass().add(now.styleClass());
        });
        Tw.apply(this, "overflow-hidden rounded-xl");
        add(children);
    }

    public CardHeaderMfx header() {
        return header;
    }

    public CardHeaderMfx getHeader() {
        return header;
    }

    public CardContentMfx content() {
        return content;
    }

    public CardContentMfx getContent() {
        return content;
    }

    public CardFooterMfx footer() {
        return footer;
    }

    public CardFooterMfx getFooter() {
        return footer;
    }

    /// Adds a card part, replacing its default slot when the node has a matching type.
    public CardMfx add(Node... nodes) {
        for (Node node : nodes) {
            if (node instanceof CardHeaderMfx part) {
                getChildren().set(getChildren().indexOf(header), part);
                header = part;
            } else if (node instanceof CardContentMfx part) {
                getChildren().set(getChildren().indexOf(content), part);
                content = part;
            } else if (node instanceof CardFooterMfx part) {
                getChildren().set(getChildren().indexOf(footer), part);
                footer = part;
            } else {
                getChildren().add(getChildren().indexOf(footer), node);
            }
        }
        return this;
    }
}
