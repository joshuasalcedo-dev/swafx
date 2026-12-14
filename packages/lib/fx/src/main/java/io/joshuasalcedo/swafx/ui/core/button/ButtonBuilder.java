package io.joshuasalcedo.swafx.ui.core.button;

import io.joshuasalcedo.swafx.ui.core.builder.AbstractComponentBuilder;
import javafx.scene.control.ContentDisplay;
import org.jspecify.annotations.NullMarked;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;

/// Builds a [ButtonMfx]: `ButtonMfx.builder("Save")`.
///
/// ```java
/// ButtonMfx.builder("Delete").destructive().icon(Feather.TRASH_2).onAction(this::delete).build();
/// ButtonMfx.builder("").icon(Feather.SETTINGS).iconOnly().ghost().tooltip("Settings").build();
/// ```
@NullMarked
public final class ButtonBuilder extends AbstractComponentBuilder<ButtonMfx, ButtonBuilder> {

    private final String text;

    ButtonBuilder(String text) {
        this.text = text;
    }

    @Override
    protected ButtonMfx create() {
        return new ButtonMfx(text);
    }

    public ButtonBuilder variant(ButtonMfx.Variant variant) {
        return step(b -> b.variant(variant));
    }

    public ButtonBuilder outline() {
        return variant(ButtonMfx.Variant.OUTLINE);
    }

    public ButtonBuilder secondary() {
        return variant(ButtonMfx.Variant.SECONDARY);
    }

    public ButtonBuilder ghost() {
        return variant(ButtonMfx.Variant.GHOST);
    }

    public ButtonBuilder destructive() {
        return variant(ButtonMfx.Variant.DESTRUCTIVE);
    }

    public ButtonBuilder link() {
        return variant(ButtonMfx.Variant.LINK);
    }

    public ButtonBuilder size(ButtonMfx.Size size) {
        return step(b -> b.size(size));
    }

    /// An icon before the text (16px).
    public ButtonBuilder icon(Ikon icon) {
        return step(b -> {
            FontIcon i = new FontIcon(icon);
            i.setIconSize(16);
            b.setGraphic(i);
        });
    }

    /// The icon after the text.
    public ButtonBuilder iconRight() {
        return step(b -> b.setContentDisplay(ContentDisplay.RIGHT));
    }

    /// Only the icon, as a square button.
    public ButtonBuilder iconOnly() {
        return step(b -> {
            b.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            b.size(ButtonMfx.Size.ICON);
            b.setAccessibleText(text);
        });
    }

    public ButtonBuilder onAction(Runnable action) {
        return step(b -> b.setOnAction(e -> action.run()));
    }

    /// The button Enter presses.
    public ButtonBuilder defaultButton() {
        return step(b -> b.setDefaultButton(true));
    }

    /// The button Escape presses.
    public ButtonBuilder cancelButton() {
        return step(b -> b.setCancelButton(true));
    }
}
